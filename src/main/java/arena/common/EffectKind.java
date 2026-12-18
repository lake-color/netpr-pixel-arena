package arena.common;

// 화면에 보낼 이펙트 종류
// - owner = 그리는 캐릭터(클라이언트가 이 값으로 그 캐릭터 그림 클래스에 넘김), null = 카드·공통
// - ground = 캐릭터 아래(바닥)에 그림
public enum EffectKind {
    NOVA_AIM("nova"), NOVA_LASER("nova"), NOVA_BLAST("nova"), NOVA_BLAST_EMPOWERED("nova"),
    RYUHEON_DAGGER("ryuheon"), RYUHEON_STUCK("ryuheon", true), RYUHEON_LINE("ryuheon", true),
    RYUHEON_RETURN("ryuheon"), RYUHEON_HIT("ryuheon"), RYUHEON_SLASH("ryuheon"), RYUHEON_STRIKE("ryuheon"), RYUHEON_SHURIKEN("ryuheon"),
    OSCAR_LASER("oscar_crucia"), OSCAR_HIT("oscar_crucia"), OSCAR_FIELD("oscar_crucia", true),
    OSCAR_FIELD_HIT("oscar_crucia"),
    PERSEPHONE_BEAM("persephone"), PERSEPHONE_BURST("persephone"), PERSEPHONE_ROOT("persephone"),
    PERSEPHONE_THRONE("persephone", true), PERSEPHONE_NIGHT("persephone", true), PERSEPHONE_SLASH_WARN("persephone", true),
    PERSEPHONE_SLASH("persephone"), PERSEPHONE_FINAL_WARN("persephone"), PERSEPHONE_FINAL("persephone"),
    NAZAR_TENTACLE_WARN("nazar", true), NAZAR_TENTACLE("nazar"), NAZAR_MARK("nazar", true), NAZAR_LINK("nazar"),
    EXPLODE(null), METEOR_WARN(null, true), METEOR_IMPACT(null), BLINK(null), BARRIER(null), HASTE(null, true),
    HEAL(null), SLOWED(null, true);

    public final String owner;
    public final boolean ground;

    EffectKind(String owner) {
        this(owner, false);
    }

    EffectKind(String owner, boolean ground) {
        this.owner = owner;
        this.ground = ground;
    }
}
