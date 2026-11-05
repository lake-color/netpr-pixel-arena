package pixelarena.client.render;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import javax.swing.JPanel;
import pixelarena.client.input.KeyBinding;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.net.ClientSeat;
import pixelarena.shared.data.CharacterDefinition;
import pixelarena.shared.data.GameData;
import pixelarena.shared.data.SkillDefinition;
import pixelarena.shared.model.AbilitySlot;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.PlayerSnapshot;
import pixelarena.shared.model.ProjectileSnapshot;
import pixelarena.shared.model.Side;
import pixelarena.shared.protocol.Message;
import pixelarena.shared.rules.GameRules;

/**
 * 플레이어 한 명의 시점 화면. 서버 상태(월드 좌표)를 {@link ViewTransform}으로 바꿔
 * 자기 진영이 아래에 오도록 그린다. 화면 아래에는 HUD(체력바 → 스킬 쿨타임 순)를 둔다.
 *
 * <p>EDT에서만 그린다. 상태는 {@link ClientSeat}의 volatile 스냅숏을 읽는다.
 */
public final class GameView extends JPanel {
    private static final int HUD_HEIGHT = 128;
    private static final long FLASH_NANOS = 350_000_000L;

    private static final Color MY_COLOR = new Color(70, 150, 255);
    private static final Color ENEMY_COLOR = new Color(240, 90, 80);
    private static final Color FIELD_COLOR = new Color(34, 52, 44);
    private static final Color HUD_BG = new Color(22, 24, 30);

    private final ClientSeat seat;
    private final GameData data;
    private final Assets assets;
    private final KeyMappings mappings;
    private final List<Flash> flashes = new ArrayList<>();

    private record Flash(double viewX, double viewY, GameEventType type, boolean mine, long startNanos) {
    }

    public GameView(ClientSeat seat, GameData data, Assets assets, KeyMappings mappings) {
        this.seat = seat;
        this.data = data;
        this.assets = assets;
        this.mappings = mappings;
        setBackground(Color.BLACK);
        setFocusable(true);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintView(g);
        } finally {
            g.dispose();
        }
    }

    private void paintView(Graphics2D g) {
        GameSnapshot snap = seat.snapshot();
        int mySlot = seat.slot();
        if (snap == null || mySlot < 0) {
            drawCentered(g, "서버 상태를 기다리는 중...", getWidth() / 2, getHeight() / 2, Color.LIGHT_GRAY, 16);
            return;
        }
        ViewTransform view = new ViewTransform(Side.ofSlot(mySlot), GameRules.FIELD_WIDTH, GameRules.FIELD_HEIGHT);

        int fieldAreaH = Math.max(100, getHeight() - HUD_HEIGHT);
        double scale = Math.min(getWidth() / (double) GameRules.FIELD_WIDTH, fieldAreaH / (double) GameRules.FIELD_HEIGHT);
        int fieldW = (int) Math.round(GameRules.FIELD_WIDTH * scale);
        int fieldH = (int) Math.round(GameRules.FIELD_HEIGHT * scale);
        int ox = (getWidth() - fieldW) / 2;
        int oy = (fieldAreaH - fieldH) / 2;

        Graphics2D field = (Graphics2D) g.create(ox, oy, fieldW, fieldH);
        try {
            drawField(field, fieldW, fieldH);
            field.scale(scale, scale);
            collectFlashes(view, mySlot);
            for (ProjectileSnapshot p : snap.projectiles()) {
                drawProjectile(field, view, p, p.ownerSlot() == mySlot);
            }
            for (PlayerSnapshot p : snap.players()) {
                drawPlayer(field, view, p, p.slot() == mySlot);
            }
            drawFlashes(field);
        } finally {
            field.dispose();
        }

        PlayerSnapshot me = snap.player(mySlot).orElse(null);
        if (me != null) {
            drawHud(g, me, ox, fieldAreaH, fieldW);
        }
        drawResultOverlay(g, mySlot, ox, oy, fieldW, fieldH);
    }

    // ===== 전장 =====

    private void drawField(Graphics2D g, int w, int h) {
        Optional<BufferedImage> skin = assets.arenaSkin(GameRules.DEFAULT_ARENA_SKIN);
        if (skin.isPresent()) {
            // 스킨도 시점 기준으로 그린다: 이미지 아래쪽 = 내 진영.
            g.drawImage(skin.get(), 0, 0, w, h, null);
            return;
        }
        // 임시 전장: 에셋이 없을 때의 도형 표현
        g.setColor(FIELD_COLOR);
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(255, 80, 70, 28));
        g.fillRect(0, 0, w, h / 2);
        g.setColor(new Color(70, 150, 255, 28));
        g.fillRect(0, h / 2, w, h - h / 2);
        g.setColor(new Color(255, 255, 255, 22));
        int gridStep = Math.max(8, w / 12);
        for (int x = 0; x < w; x += gridStep) {
            g.drawLine(x, 0, x, h);
        }
        for (int y = 0; y < h; y += gridStep) {
            g.drawLine(0, y, w, y);
        }
        g.setColor(new Color(255, 255, 255, 90));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{10f, 8f}, 0f));
        g.drawLine(0, h / 2, w, h / 2);
        g.setStroke(new BasicStroke(1f));
        drawCentered(g, "상대 진영", w / 2, 22, new Color(255, 160, 150, 140), 13);
        drawCentered(g, "내 진영", w / 2, h - 12, new Color(150, 200, 255, 140), 13);
        g.setColor(new Color(255, 255, 255, 60));
        g.drawRect(0, 0, w - 1, h - 1);
    }

    private void drawPlayer(Graphics2D g, ViewTransform view, PlayerSnapshot p, boolean mine) {
        Point2D.Double pos = view.toView(p.x(), p.y());
        Point2D.Double face = view.directionToView(p.facingX(), p.facingY());
        CharacterDefinition character = data.findCharacter(p.characterId()).orElse(null);
        double r = character != null ? character.radius() : 18;
        Optional<BufferedImage> img = character != null ? assets.image(character.image()) : Optional.empty();
        Color color = mine ? MY_COLOR : ENEMY_COLOR;

        if (img.isPresent()) {
            drawRotatedImage(g, img.get(), pos.x, pos.y, r * 2.4, face.x, face.y);
        } else {
            g.setColor(color);
            g.fill(new Ellipse2D.Double(pos.x - r, pos.y - r, r * 2, r * 2));
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(pos.x - r, pos.y - r, r * 2, r * 2));
        }
        // 정면 표시
        g.setColor(new Color(255, 255, 255, 200));
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine((int) pos.x, (int) pos.y, (int) (pos.x + face.x * (r + 10)), (int) (pos.y + face.y * (r + 10)));
        g.setStroke(new BasicStroke(1f));

        // 머리 위 이름 + 상대 체력(내 체력은 HUD)
        String name = (mine ? "나" : "상대") + (character != null ? " · " + character.name() : "");
        drawCentered(g, name, (int) pos.x, (int) (pos.y - r - 16), Color.WHITE, 12);
        if (!mine) {
            int bw = (int) (r * 2.4);
            int bx = (int) (pos.x - bw / 2.0);
            int by = (int) (pos.y - r - 12);
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(bx, by, bw, 5);
            g.setColor(ENEMY_COLOR);
            g.fillRect(bx, by, (int) (bw * hpRatio(p)), 5);
        }
    }

    private void drawProjectile(Graphics2D g, ViewTransform view, ProjectileSnapshot p, boolean mine) {
        Point2D.Double pos = view.toView(p.x(), p.y());
        Point2D.Double vel = view.directionToView(p.vx(), p.vy());
        Optional<BufferedImage> img = data.findSkill(p.skillId()).flatMap(s -> assets.image(s.image()));
        double r = p.radius();
        if (img.isPresent()) {
            drawRotatedImage(g, img.get(), pos.x, pos.y, r * 2.2, vel.x, vel.y);
            return;
        }
        g.setColor(mine ? new Color(140, 220, 255) : new Color(255, 170, 80));
        g.fill(new Ellipse2D.Double(pos.x - r, pos.y - r, r * 2, r * 2));
    }

    /** 이미지 위쪽이 진행 방향을 향하도록 회전해서 그린다. */
    private static void drawRotatedImage(Graphics2D g, BufferedImage img, double cx, double cy, double size,
                                         double dirX, double dirY) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        if (dirX != 0 || dirY != 0) {
            g.rotate(Math.atan2(dirY, dirX) + Math.PI / 2);
        }
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(saved);
    }

    // ===== 피격·발사 효과 =====

    private void collectFlashes(ViewTransform view, int mySlot) {
        long now = System.nanoTime();
        for (Message.GameEvent e : seat.drainEvents()) {
            if (e.type() == GameEventType.ABILITY_USED) {
                continue;
            }
            Point2D.Double pos = view.toView(e.x(), e.y());
            flashes.add(new Flash(pos.x, pos.y, e.type(), e.slot() == mySlot, now));
        }
        flashes.removeIf(f -> now - f.startNanos() > FLASH_NANOS);
    }

    private void drawFlashes(Graphics2D g) {
        long now = System.nanoTime();
        Iterator<Flash> it = flashes.iterator();
        while (it.hasNext()) {
            Flash f = it.next();
            double t = (now - f.startNanos()) / (double) FLASH_NANOS;
            if (t >= 1) {
                continue;
            }
            double r = (f.type() == GameEventType.DEFEATED ? 60 : 24) * (0.4 + t);
            int alpha = (int) (220 * (1 - t));
            Color base = f.mine() ? ENEMY_COLOR : Color.WHITE; // 내가 맞으면 붉게
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha));
            g.setStroke(new BasicStroke(3f));
            g.draw(new Ellipse2D.Double(f.viewX() - r, f.viewY() - r, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
    }

    // ===== HUD: 체력바(위) → 스킬 쿨타임(아래) =====

    private void drawHud(Graphics2D g, PlayerSnapshot me, int x, int top, int width) {
        g.setColor(HUD_BG);
        g.fillRect(0, top, getWidth(), getHeight() - top);

        int pad = 10;
        int hpY = top + 10;
        int hpH = 18;
        int hpW = width - pad * 2;
        g.setColor(new Color(60, 20, 20));
        g.fillRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        g.setColor(new Color(90, 210, 110));
        g.fillRoundRect(x + pad, hpY, (int) (hpW * hpRatio(me)), hpH, 8, 8);
        g.setColor(Color.WHITE);
        g.drawRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        drawCentered(g, "HP " + me.hp() + " / " + me.maxHp(), x + width / 2, hpY + hpH - 4, Color.WHITE, 12);

        // 스킬 1·2·3, 궁극기, 기본 공격 순서. 궁극기·기본 공격 표시 위치는 임시 배치.
        AbilitySlot[] order = {AbilitySlot.SKILL_1, AbilitySlot.SKILL_2, AbilitySlot.SKILL_3,
                AbilitySlot.ULTIMATE, AbilitySlot.BASIC};
        int gap = 6;
        int boxY = hpY + hpH + 10;
        int boxH = top + HUD_HEIGHT - boxY - 8;
        int boxW = (width - pad * 2 - gap * (order.length - 1)) / order.length;
        for (int i = 0; i < order.length; i++) {
            int bx = x + pad + i * (boxW + gap);
            drawAbilityBox(g, me, order[i], bx, boxY, boxW, boxH);
        }
    }

    private void drawAbilityBox(Graphics2D g, PlayerSnapshot me, AbilitySlot slot, int x, int y, int w, int h) {
        SkillDefinition skill = data.findSkill(me.abilityId(slot)).orElse(null);
        boolean isUlt = slot == AbilitySlot.ULTIMATE;
        g.setColor(isUlt ? new Color(70, 50, 20) : new Color(40, 44, 56));
        g.fillRoundRect(x, y, w, h, 10, 10);

        Optional<BufferedImage> icon = skill != null ? assets.image(skill.image()) : Optional.empty();
        icon.ifPresent(img -> g.drawImage(img, x + 4, y + 4, w - 8, h - 8, null));

        int remaining = me.remainingMs(slot);
        int total = Math.max(1, me.totalMs(slot));
        if (remaining > 0) {
            double ratio = Math.min(1.0, remaining / (double) total);
            g.setColor(new Color(0, 0, 0, 170));
            g.fill(new Arc2D.Double(x - w * 0.2, y - h * 0.2, w * 1.4, h * 1.4, 90, ratio * 360, Arc2D.PIE));
            drawCentered(g, String.format("%.1f", remaining / 1000.0), x + w / 2, y + h / 2 + 6, Color.WHITE, 15);
        }
        g.setColor(remaining == 0 ? (isUlt ? new Color(255, 200, 80) : new Color(140, 220, 255)) : Color.GRAY);
        g.drawRoundRect(x, y, w, h, 10, 10);

        drawCentered(g, slot.label(), x + w / 2, y + 13, Color.WHITE, 11);
        if (skill != null) {
            drawCentered(g, skill.name(), x + w / 2, y + h - 18, new Color(220, 220, 220), 10);
        }
        String key = mappings.get(seat.profile(), slot.action()).map(KeyBinding::displayName).orElse("키 없음");
        drawCentered(g, "[" + key + "]", x + w / 2, y + h - 5, new Color(170, 170, 170), 10);
    }

    private void drawResultOverlay(Graphics2D g, int mySlot, int ox, int oy, int w, int h) {
        Message.GameResult result = seat.result();
        if (result == null) {
            return;
        }
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(ox, oy, w, h);
        String title;
        Color color;
        if (result.winnerSlot() < 0) {
            title = "무승부";
            color = Color.LIGHT_GRAY;
        } else if (result.winnerSlot() == mySlot) {
            title = "승리!";
            color = new Color(255, 220, 90);
        } else {
            title = "패배";
            color = ENEMY_COLOR;
        }
        drawCentered(g, title, ox + w / 2, oy + h / 2, color, 42);
        drawCentered(g, result.reason(), ox + w / 2, oy + h / 2 + 34, Color.WHITE, 14);
    }

    private static double hpRatio(PlayerSnapshot p) {
        return p.maxHp() <= 0 ? 0 : Math.max(0, Math.min(1, p.hp() / (double) p.maxHp()));
    }

    private static void drawCentered(Graphics2D g, String text, int cx, int baselineY, Color color, int size) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(0, 0, 0, Math.min(160, color.getAlpha())));
        g.drawString(text, cx - fm.stringWidth(text) / 2 + 1, baselineY + 1);
        g.setColor(color);
        g.drawString(text, cx - fm.stringWidth(text) / 2, baselineY);
    }
}
