package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import pixelarena.common.Net;
import pixelarena.server.session.ClientSession;

// 닉네임을 정한 접속자 목록. 닉네임 검사·등록과 방 목록을 보낼 대상을 맡는다.
// 스레드 안전하지 않다. 로비 잠금(GameServer.lobbyLock) 안에서만 호출한다.
public final class PlayerRegistry {
    private final Map<String, ClientSession> sessions = new LinkedHashMap<>(); // 닉네임 → 접속

    // 닉네임 설정 요청. 성공하면 Welcome을 보내고 true.
    public boolean register(ClientSession c, String raw) {
        String nick = raw == null ? "" : raw.strip();
        String error = null;
        if (c.nickname() != null) {
            error = "이미 닉네임을 설정했습니다.";
        } else if (nick.isEmpty() || nick.length() > 12) {
            error = "닉네임은 1~12자로 입력하세요.";
        } else if (nick.chars().anyMatch(Character::isISOControl)) {
            error = "닉네임에 사용할 수 없는 문자가 있습니다.";
        } else if (sessions.containsKey(nick)) {
            error = "이미 사용 중인 닉네임입니다.";
        }
        if (error != null) {
            log("[닉네임 거부] %s: \"%s\" (%s)", c.remote(), nick, error);
            c.send(new Net.Error(error));
            return false;
        }
        c.setNickname(nick);
        sessions.put(nick, c);
        log("[입장] %s (%s) · 접속 %d명", nick, c.remote(), sessions.size());
        c.send(new Net.Welcome(nick));
        return true;
    }

    public void unregister(ClientSession c) {
        if (c.nickname() != null) {
            sessions.remove(c.nickname());
        }
    }

    public int count() {
        return sessions.size();
    }

    Collection<ClientSession> sessions() {
        return sessions.values();
    }
}
