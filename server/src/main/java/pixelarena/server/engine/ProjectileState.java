package pixelarena.server.engine;

import pixelarena.shared.data.SkillDefinition;

/** 서버 측 투사체 상태(월드 좌표). */
final class ProjectileState {
    final int id;
    final int ownerSlot;
    final SkillDefinition skill;
    double x;
    double y;
    final double vx;
    final double vy;
    double traveled;

    ProjectileState(int id, int ownerSlot, SkillDefinition skill, double x, double y, double vx, double vy) {
        this.id = id;
        this.ownerSlot = ownerSlot;
        this.skill = skill;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }
}
