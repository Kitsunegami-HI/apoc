package dev.apoc.companion.brain;

import java.util.Locale;

/**
 * What a companion's weapon is for (the squad AI plan, section 三; the lead: 武器看 TaCZ 的枪类，加上瞄具倍率): how far from
 * the enemy she likes to be, and so which point of her part of the formation she picks ({@link Formation#place}). Each
 * has the band of distances, in blocks, she keeps to ({@link #near} to {@link #far}).
 */
public enum WeaponClass {
    /** 霰弹枪: within 15. */
    SHOTGUN(0, 15),
    /** 冲锋枪: within 25. */
    SMG(0, 25),
    /** 手枪: within 25. */
    PISTOL(0, 25),
    /** 步枪 (and a crossbow): 15 to 50. */
    RIFLE(15, 50),
    /** 精确射手步枪、狙击枪, or any gun with a scope of 4x or more: beyond 40. */
    MARKSMAN(40, 96),
    /** 机枪: 15 to 60. */
    MG(15, 60),
    /** 火箭筒、榴弹发射器: as it comes, from behind; for now as a rifle's band, further back. */
    LAUNCHER(20, 60),
    /** Nothing she can shoot with: a melee weapon or an empty hand. */
    NONE(0, 3);

    /** The least and the most she likes to be from what she fights, in blocks. */
    public final double near, far;

    WeaponClass(double near, double far) {
        this.near = near;
        this.far = far;
    }

    /** Its name in data and lang keys. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The scope power from which a gun counts as a marksman's (design doc: 装了 4 倍以上瞄具的枪). */
    public static final float MARKSMAN_ZOOM = 4;

    /**
     * A gun of TaCZ's type {@code type} ({@code pistol}, {@code smg}, {@code rifle}, {@code shotgun}, {@code sniper},
     * {@code dmr}, {@code mg}, {@code rpg}; another pack's own types count as rifles) whose scope magnifies {@code zoom}
     * times (1 for none): a sniper or marksman rifle, or anything but a launcher with a scope of {@link #MARKSMAN_ZOOM} or
     * more, is a marksman's.
     */
    public static WeaponClass ofGun(String type, float zoom) {
        WeaponClass kind = switch (type) {
            case "shotgun" -> SHOTGUN;
            case "smg" -> SMG;
            case "pistol" -> PISTOL;
            case "sniper", "dmr" -> MARKSMAN;
            case "mg" -> MG;
            case "rpg" -> LAUNCHER;
            default -> RIFLE;
        };
        return kind != LAUNCHER && zoom >= MARKSMAN_ZOOM ? MARKSMAN : kind;
    }
}
