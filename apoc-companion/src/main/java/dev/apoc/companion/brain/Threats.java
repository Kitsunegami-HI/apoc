package dev.apoc.companion.brain;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.bandit.Bandit;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;

/**
 * What an enemy is, as the squad sorts them in a fight (the squad AI plan, 六): its kind, for a callout ({@code {kind}}) and
 * for whom to send at it; whether it shoots (cover matters against it, and it can pin them down); whether it is one of the
 * plain infected that one shooter deals with; whether it is one of their marksmen.
 */
public final class Threats {
    /** The plain infected up to this much health are weak: one shooter is enough for one. */
    static final float WEAK = 30;

    public enum Kind {
        INFECTED, ELITE, BANDIT, BOSS, OTHER;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private Threats() {}

    public static Kind kind(LivingEntity e) {
        if (e.getType().is(ApocTags.Entities.BOSS)) return Kind.BOSS;
        if (e.getType().is(ApocTags.Entities.ELITE)) return Kind.ELITE;
        if (e instanceof Bandit) return Kind.BANDIT;
        if (e.getType().is(ApocTags.Entities.INFECTED)) return Kind.INFECTED;
        return Kind.OTHER;
    }

    /** Whether {@code e} fights from afar: a bandit with a gun in hand, anything that shoots or throws, a player. */
    public static boolean shoots(LivingEntity e) {
        if (e instanceof Bandit b) {
            if (b.hands().armed()) return true;
            try {
                return dev.apoc.mobs.bandit.gun.Firearms.of(b.getMainHandItem()) != null;
            } catch (LinkageError ignored) {
                return false;
            }
        }
        return e instanceof RangedAttackMob || e instanceof Player;
    }

    /** Whether {@code e} is one of the plain infected, no more than {@link #WEAK} health: one of them on it is enough. */
    public static boolean weak(LivingEntity e) {
        return kind(e) == Kind.INFECTED && e.getMaxHealth() <= WEAK;
    }

    /** Whether {@code e} is a marksman of theirs: a bandit who keeps his distance (his tactics' {@code keep_off}). */
    public static boolean marksman(LivingEntity e) {
        return e instanceof Bandit b && b.tier().fighting().keepOff() > 0;
    }

    /** What {@code e} is called in a callout: its kind, or its own name for one of no kind. */
    public static Component name(LivingEntity e) {
        Kind kind = kind(e);
        return kind == Kind.OTHER ? e.getType().getDescription() : Component.translatable("apoc_companion.squad.kind." + kind.key());
    }
}
