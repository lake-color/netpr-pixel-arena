package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import pixelarena.common.Game.Loadout;
import pixelarena.common.Net;
import pixelarena.common.Net.Connection;
import pixelarena.common.Net.Msg;

// 접속한 클라이언트 하나. 받은 메시지를 로비(PlayerRegistry·Matchmaker)나 진행 중인 경기(MatchRunner)로 넘긴다.
// 로비 메시지는 모든 접속이 함께 쓰는 로비 잠금 안에서 처리한다. (잠금 순서: 로비 → MatchRunner)
final class ClientSession implements Connection.Listener {
    private final Connection conn;
    private final Object lobbyLock;
    private final PlayerRegistry players;
    private final Matchmaker matchmaker;
    private volatile String nickname;      // Hello 전에는 null
    private volatile Loadout loadout;      // 마지막으로 검증을 통과한 설정
    private volatile MatchRunner match;   // 경기 중이면 not null. MatchRunner가 시작·끝날 때 정한다.
    private volatile int slot;

    ClientSession(Connection conn, Object lobbyLock, PlayerRegistry players, Matchmaker matchmaker) {
        this.conn = conn;
        this.lobbyLock = lobbyLock;
        this.players = players;
        this.matchmaker = matchmaker;
    }

    String nickname() {
        return nickname;
    }

    void setNickname(String nickname) {
        this.nickname = nickname;
    }

    Loadout loadout() {
        return loadout;
    }

    void setLoadout(Loadout loadout) {
        this.loadout = loadout;
    }

    MatchRunner match() {
        return match;
    }

    void joinMatch(MatchRunner match, int slot) {
        this.slot = slot;
        this.match = match;
    }

    void leaveMatch() {
        match = null;
    }

    String remote() {
        return conn.remote();
    }

    String name() {
        return nickname != null ? nickname : conn.remote();
    }

    void send(Msg msg) {
        conn.send(msg);
    }

    @Override
    public void onMessage(Connection c, Msg msg) {
        // 경기 중 메시지는 로비 잠금 없이 해당 경기로 바로 보낸다.
        if (msg instanceof Net.Input in) {
            MatchRunner m = match;
            if (m != null) {
                m.input(slot, in.mask());
            }
            return;
        }
        if (msg instanceof Net.Surrender) {
            MatchRunner m = match;
            if (m != null) {
                m.surrender(slot);
            }
            return;
        }
        synchronized (lobbyLock) {
            if (msg instanceof Net.Hello hello) {
                if (players.register(this, hello.nickname())) {
                    send(matchmaker.roomList());
                }
                return;
            }
            if (nickname == null) {
                send(new Net.Error("먼저 닉네임을 설정하세요."));
                return;
            }
            switch (msg) {
                case Net.QueueJoin m -> matchmaker.queueJoin(this, m.loadout());
                case Net.QueueLeave m -> matchmaker.queueLeave(this);
                case Net.RoomListRequest m -> send(matchmaker.roomList());
                case Net.RoomCreate m -> matchmaker.roomCreate(this, m.name(), m.loadout());
                case Net.RoomJoin m -> matchmaker.roomJoin(this, m.roomId(), m.loadout());
                case Net.RoomLeave m -> matchmaker.roomLeave(this);
                case Net.RoomReady m -> matchmaker.roomReady(this, m.ready());
                case Net.RoomArena m -> matchmaker.roomArena(this, m.arena());
                default -> send(new Net.Error("처리할 수 없는 요청입니다."));
            }
        }
    }

    @Override
    public void onClosed(Connection c) {
        synchronized (lobbyLock) {
            players.unregister(this);
            matchmaker.leave(this);
            log("[퇴장] %s · 접속 %d명", name(), players.count());
        }
        MatchRunner m = match;
        if (m != null) {
            m.leave(slot);
        }
    }
}
