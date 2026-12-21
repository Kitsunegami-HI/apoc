package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * What an outside policy (the squad AI's learned tactics, trained in apoc-rltrainer) tells one companion, for a few
 * ticks ({@link SquadBrain#EVERY}). It counts only where the squad's own rules leave a choice:
 * <ul>
 *   <li>at her fighting job ({@link Job.Kind#FIGHT}): whom she fires at, which of the points the rules rank best she fights
 *   from ({@link Positions#ranked}), how (moving, firing, aiming, peeking, reloading, clearing a jam, switching
 *   between her primary and sidearm, throwing, treating herself) and how she stands;</li>
 *   <li>under free fire in a fight, when the squad gives her someone down or out cold to help up, drag or cover (not on
 *   her player's order, not in a retreat): whether she goes now ({@link MacroAction#RESCUE_OR_DRAG}) or fights on;</li>
 *   <li>under free fire in a fight, when the squad gives her self-treatment ({@link MacroAction#SELF_MEDICATE}) or
 *   treating/covering an ally or a jammed squadmate ({@link MacroAction#SUPPORT_ALLY}): whether she does it now or fights on.</li>
 * </ul>
 * Following, formations, doors, breaching, retreats, orders and those held (待救) stay the rules' alone. With none, or
 * once it runs out, the rules decide as ever; the guards ({@code ReflexGoal}, {@code Spots}, {@code Fight.clearOfFriends},
 * {@code Throws.catches}, holding fire) hold whatever it says.
 */
public record TacticalDirective(
        MacroAction macro,
        @Nullable Positions.Pick pick,
        @Nullable UUID targetId,
        @Nullable Doing.Stance stance,
        Move move,
        boolean trigger,
        boolean ads,
        boolean peek,
        long expiresAt
) {
    /** Direction relative to the primary threat. The pick supplies a navigable destination. */
    public enum Move { HOLD, RELOCATE, ADVANCE, RETREAT }

    public enum MacroAction {
        NONE,
        /** Get down and reload, the magazine not yet dry, if she carries rounds for it. */
        TACTICAL_RELOAD,
        /** A grenade at the target's last known place, if she may throw and it is safe. */
        THROW_FRAG,
        /** A flashbang at the target's last known place, and wait for it before closing in. */
        THROW_FLASH_PUSH,
        /** Smoke between the shooters and her, or one of the squad down. */
        THROW_SMOKE,
        /** Get down at the point and treat herself with what she carries. */
        SELF_MEDICATE,
        /** Go now to the one the squad gave her to help up, drag or cover (otherwise she fights on and it waits). */
        RESCUE_OR_DRAG,
        /** Clear her jammed gun in cover (her chosen point if out of sight, else {@link Jams#where}). */
        CLEAR_JAM,
        /** Draw her sidearm (cutting short a reload or jam) or put it away for her primary. */
        SWAP_WEAPON,
        /** Go now to treat a wounded squadmate/leader or cover one being treated or whose gun is jammed. */
        SUPPORT_ALLY;

        public static MacroAction byOrdinal(int ordinal) {
            MacroAction[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
        }
    }

    private static final ConcurrentHashMap<UUID, TacticalDirective> ACTIVE = new ConcurrentHashMap<>();

    public static void put(UUID companionId, TacticalDirective directive) {
        ACTIVE.put(companionId, directive);
    }

    public static void clear(UUID companionId) {
        ACTIVE.remove(companionId);
    }

    public static void clearAll() {
        ACTIVE.clear();
    }

    public static boolean hasAny() {
        return !ACTIVE.isEmpty();
    }

    /** The directive for {@code her} at {@code now}, if one is in force (one run out is dropped). */
    public static @Nullable TacticalDirective active(CompanionEntity her, long now) {
        TacticalDirective d = ACTIVE.get(her.getUUID());
        if (d == null) return null;
        if (now > d.expiresAt()) {
            ACTIVE.remove(her.getUUID(), d);
            return null;
        }
        return d;
    }
}
