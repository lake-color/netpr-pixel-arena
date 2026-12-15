package pixelarena.client.ui;

import java.awt.Color;

// 화면 색 모음(코드에 RGB 를 직접 쓰지 않음)
// - 캐릭터·카드 색은 데이터(properties) → Assets.characterColor / cutinColor / cardColor
// - 판·버튼 모양은 구운 그림, 여기는 코드가 직접 칠하는 색만
public final class Colors {
    private Colors() {
    }

    // ----- 기본 팔레트 -----
    public static final Color BG = new Color(17, 19, 29);
    public static final Color PANEL = new Color(30, 33, 48);
    public static final Color PANEL_DEEP = new Color(22, 24, 36); // 판 안 오목한 칸
    public static final Color LINE = new Color(66, 72, 102);
    public static final Color TEXT = new Color(236, 232, 222);
    public static final Color MUTED = new Color(146, 148, 168);
    public static final Color ACCENT = new Color(120, 190, 255);
    public static final Color GOLD = new Color(244, 190, 82);
    public static final Color WARN = new Color(255, 120, 100);
    public static final Color GOOD = new Color(110, 210, 130);
    public static final Color MINE = new Color(70, 150, 255); // 내 것(파랑)
    public static final Color ENEMY = new Color(240, 90, 80); // 상대 것(빨강)
    public static final Color INK = new Color(12, 14, 22); // 글자 뒤 어두운 띠
    public static final Color PALE = new Color(240, 240, 255); // 밝은 글자·막대
    public static final Color KO_RED = new Color(255, 70, 60); // K.O. 도장, 경고

    // ----- 결과(Outcome): 끝 문구 리본 / 결과 판 글자·막대·바탕 -----
    public static final Color WIN_LIGHT = new Color(255, 218, 120);
    public static final Color WIN_MID = new Color(226, 150, 34);
    public static final Color WIN_DARK = new Color(58, 34, 6);
    public static final Color LOSE = new Color(124, 134, 255);
    public static final Color LOSE_LIGHT = new Color(176, 188, 255);
    public static final Color LOSE_MID = new Color(96, 104, 230);
    public static final Color LOSE_DARK = new Color(16, 18, 52);
    public static final Color DRAW = new Color(214, 204, 236);
    public static final Color DRAW_LIGHT = new Color(230, 222, 246);
    public static final Color DRAW_MID = new Color(160, 146, 196);
    public static final Color DRAW_DARK = new Color(36, 30, 54);

    // ----- 대전 HUD(틀은 구운 그림) -----
    public static final Color HP_TRAIL = new Color(255, 236, 200); // 깎인 자리
    public static final Color HP_HIGH = new Color(90, 210, 110);
    public static final Color HP_MID = new Color(235, 200, 70);
    public static final Color HP_LOW = new Color(235, 80, 70);
    public static final Color BASIC_SKILL = new Color(150, 170, 210); // 기본 공격 칸 테두리
    public static final Color COOLING = new Color(90, 94, 110); // 쿨타임 중 테두리
    public static final Color KEY_BG = new Color(10, 12, 18, 220);
    public static final Color KEY_TEXT = new Color(225, 228, 240);
    public static final Color SKILL_NAME = new Color(230, 230, 236);

    // ----- 대전 연출 -----
    public static final Color DMG_ON_ME = new Color(255, 90, 80); // 내가 맞은 피해 숫자
    public static final Color DMG_BIG = new Color(255, 210, 80); // 15 이상
    public static final Color DMG_EDGE = new Color(20, 10, 10);
    public static final Color HURT = new Color(200, 10, 10); // 붉은 가장자리
    public static final Color FOE_PLATE = new Color(12, 12, 20, 200); // 위쪽 상대 체력 판
    public static final Color FOE_PLATE_EDGE = new Color(150, 60, 60, 200);
    public static final Color FOE_BAR_BG = new Color(40, 14, 16);
    public static final Color FOE_TRAIL = new Color(255, 230, 200);
    public static final Color FOE_HP_TOP = new Color(255, 110, 90);
    public static final Color FOE_HP_BOTTOM = new Color(190, 40, 40);
    public static final Color FOE_SHIELD = new Color(235, 240, 255);
    public static final Color TEXT_EDGE = new Color(10, 10, 20); // 리본 글자 테두리

    // ----- 이펙트(그림 위에 코드로 칠하는 색) -----
    public static final Color BAND_FILL = new Color(210, 30, 45); // 직선 판정 띠
    public static final Color GLINT_BLUE_DARK = new Color(6, 10, 40); // 오스카 결계 반짝임: 어두운 곳 → 밝은 곳
    public static final Color GLINT_BLUE = new Color(90, 140, 255);
    public static final Color GLINT_PURPLE_DARK = new Color(18, 4, 40);
    public static final Color GLINT_PURPLE = new Color(165, 95, 255);
    public static final Color FIELD_CENTER = new Color(30, 14, 80); // 오스카 결계 바닥
    public static final Color FIELD_EDGE = new Color(4, 4, 24);
    public static final Color NIGHT = new Color(8, 0, 6); // 페르세포네 궁극기 밤
    public static final Color NIGHT_LIGHT = new Color(255, 235, 240);
    public static final Color SLASH_FLASH = new Color(255, 240, 245); // 마지막 참격
    public static final Color SLASH_FILL = new Color(120, 0, 20);

    // ----- 메인 화면 -----
    public static final Color ROW_SELECTED = new Color(52, 58, 86); // 고른 방 줄

    // ----- Swing 위젯(타이틀·결과·대화상자·키 설정) -----
    public static final Color BUTTON = new Color(52, 57, 82);
    public static final Color BUTTON_ON = new Color(70, 78, 110);
    public static final Color BUTTON_EDGE = new Color(24, 26, 40);
    public static final Color PRIMARY_ON = new Color(196, 140, 52);
    public static final Color PRIMARY_EDGE = new Color(132, 86, 30);
    public static final Color PRIMARY_TEXT = new Color(40, 26, 10);
    public static final Color DANGER = new Color(150, 58, 58);
    public static final Color DANGER_EDGE = new Color(88, 30, 34);
    public static final Color SELECTION = new Color(90, 110, 170); // 입력 칸 선택 영역
    public static final Color KEY_ROW = new Color(36, 40, 58); // 키 설정 줄
    public static final Color TITLE_PANEL = new Color(18, 20, 32, 215);
    public static final Color TOAST = new Color(20, 22, 34);
    public static final Color KO_EDGE = new Color(40, 0, 0);
}
