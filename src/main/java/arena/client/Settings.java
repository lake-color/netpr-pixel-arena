package arena.client;

import arena.client.ui.Assets;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.prefs.Preferences;

// 내 설정(닉네임, 캐릭터, 덱, 소리) 불러오기와 저장
public final class Settings {
    private final Preferences prefs = Preferences.userNodeForPackage(Settings.class);
    private final GameData data;

    private String nickname;
    private String character;
    private List<String> deck;

    // 저장된 값이 없거나 잘못됐으면 기본값 (첫 캐릭터, 카드 앞 3장)
    Settings(GameData data) {
        this.data = data;
        nickname = prefs.get("nickname", "");
        character = prefs.get("character", "");
        if (data.character(character) == null) character = data.characterIds().get(0);
        deck = new ArrayList<>(Arrays.asList(prefs.get("deck", "").split(",")));
        if (data.validate(new Net.Loadout(character, deck)) != null) deck = new ArrayList<>(data.cardIds().subList(0, Game.CARD_SLOTS));
        Assets.setMuted(prefs.getBoolean("muted", false));
    }

    public String nickname() {
        return nickname;
    }

    public String character() {
        return character;
    }

    // 덱 3장 (바꾸기는 putCard 로만)
    public List<String> deck() {
        return Collections.unmodifiableList(deck);
    }

    // 서버가 확정해 준 닉네임
    void saveNickname(String name) {
        nickname = name;
        prefs.put("nickname", nickname);
    }

    // 캐릭터 고르고 저장
    public void selectCharacter(String id) {
        character = id;
        prefs.put("character", character);
    }

    // 화살표: step = -1 이전, +1 다음
    public void nextCharacter(int step) {
        List<String> ids = data.characterIds();
        selectCharacter(ids.get(Math.floorMod(ids.indexOf(character) + step, ids.size())));
    }

    // 덱 slot 칸에 card 넣고 저장 (이미 덱에 있던 카드면 두 칸을 바꿈)
    public void putCard(int slot, String card) {
        int from = deck.indexOf(card);
        if (from >= 0) deck.set(from, deck.get(slot));
        deck.set(slot, card);
        prefs.put("deck", String.join(",", deck));
    }

    // 소리 켜기·끄기 저장
    public void toggleMuted() {
        Assets.setMuted(!Assets.muted());
        prefs.putBoolean("muted", Assets.muted());
    }

    // 매칭·방 요청에 실어 보낼 캐릭터와 카드
    Net.Loadout loadout() {
        return new Net.Loadout(character, List.copyOf(deck));
    }
}
