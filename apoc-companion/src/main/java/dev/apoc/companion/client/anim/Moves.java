package dev.apoc.companion.client.anim;

import dev.apoc.companion.Doing.Gun;
import dev.apoc.companion.Doing.Lean;
import dev.apoc.companion.Doing.Stance;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * Which clip each layer plays, from what she is doing (the companion spec, sections 5, 6, 9 and 10). Names only: the
 * renderer looks them up in her animation file, through {@link #resolve} (a clip not delivered falls back as the spec's
 * "没有时" column says).
 */
public final class Moves {
    /**
     * What she is doing, as her client sees it.
     *
     * @param forward  her horizontal speed along where her body faces, blocks a tick (back is less than 0)
     * @param sideways her horizontal speed to her left, blocks a tick
     * @param kind     the kind of gun in her hand ({@code pistol}, {@code rifle}, {@code mg}, {@code rpg}); null for none
     * @param shop     she keeps shop: standing still, she waits behind her counter
     * @param carried  she is carried on someone's shoulder ({@code carried_shoulder}, over all else)
     * @param bed      she lies in a bed, laid there down: straight and still ({@code lie_still}, which no file has, so her
     *                 rest pose), over all else but carried
     */
    public record State(boolean downed, boolean climbing, boolean swimming, boolean airborne, boolean rising, Stance stance,
                        double forward, double sideways, boolean shop, @Nullable String kind, Gun gun, boolean reloading,
                        boolean reloadEmpty, Lean lean, boolean carried, boolean bed) {
        /** Not carried, nor on a bed. */
        public State(boolean downed, boolean climbing, boolean swimming, boolean airborne, boolean rising, Stance stance, double forward, double sideways,
                     boolean shop, @Nullable String kind, Gun gun, boolean reloading, boolean reloadEmpty, Lean lean) {
            this(downed, climbing, swimming, airborne, rising, stance, forward, sideways, shop, kind, gun, reloading, reloadEmpty, lean, false, false);
        }

        public double speed() {
            return Math.sqrt(forward * forward + sideways * sideways);
        }

        public boolean moving() {
            return speed() >= MOVING;
        }

        /** Whether a clip of the whole body has her (down, carried, climbing, swimming, lying at rest), so the other layers keep off. */
        public boolean whole() {
            return downed || carried || bed || climbing || swimming || stance == Stance.LIE;
        }
    }

    /** The clips: the base layer's, at {@code baseSpeed}; the upper and lean layers' (null: none). */
    public record Choice(String base, float baseSpeed, @Nullable String upper, @Nullable String lean) {}

    /** Blocks a tick: from here she is moving, and running. */
    static final double MOVING = 0.012, RUNNING = 0.15;
    /** The speeds her walk and run were made for (one step cycle a second, and 0.7 s); faster or slower plays them so. */
    static final double WALK_PACE = 0.11, RUN_PACE = 0.24;

    private Moves() {}

    public static Choice choose(State s) {
        return new Choice(base(s), baseSpeed(s), upper(s), lean(s));
    }

    static String base(State s) {
        if (s.carried) return "carried_shoulder";
        if (s.bed) return "lie_still";
        if (s.downed) return "downed";
        if (s.climbing) return "climb";
        if (s.swimming) return "swim";
        if (s.airborne) return s.rising ? "jump" : "fall";
        boolean moving = s.moving();
        return switch (s.stance) {
            case PRONE -> moving ? "prone_crawl" : "prone_idle";
            case CROUCH -> moving ? "crouch_walk" : "crouch_idle";
            // At rest: sitting, or lying on her side (her own clip, of the whole body); moving, she is up and walking.
            case SIT -> moving ? "walk" : "sit";
            case LIE -> moving ? "walk" : "act_rest";
            case STAND -> {
                if (!moving) yield s.shop ? "shop_idle" : "idle";
                if (Math.abs(s.sideways) > Math.abs(s.forward)) yield s.sideways > 0 ? "strafe_left" : "strafe_right";
                if (s.forward < 0) yield "walk_back";
                yield s.speed() >= RUNNING ? "run" : "walk";
            }
        };
    }

    static float baseSpeed(State s) {
        if (s.whole() || s.airborne || !s.moving()) return 1;
        boolean hurrying = s.stance == Stance.STAND && s.speed() >= RUNNING;
        String base = base(s);
        double pace = hurrying && base.equals("run") ? RUN_PACE : WALK_PACE;
        // Backing off or going sideways at a run (firing as she goes): steps as quick as her run's quickest, not a walk's.
        double most = hurrying && !base.equals("run") ? 2.5 : 1.6;
        return (float) Math.max(0.5, Math.min(most, s.speed() / pace));
    }

    static @Nullable String upper(State s) {
        if (s.whole()) return null;
        boolean running = s.stance == Stance.STAND && s.moving() && s.speed() >= RUNNING && s.forward > 0;
        if (s.kind == null) {
            // Empty-handed, her arms swing as she goes; standing, crouching or lying, they rest.
            if (s.stance != Stance.STAND || !s.moving() || s.airborne) return null;
            return running ? "apoc:unarmed:run" : "apoc:unarmed:walk";
        }
        String k = s.kind;
        if (s.stance == Stance.PRONE) {
            if (s.reloading) return "apoc:prone:reload:" + k;
            return s.gun == Gun.AIM ? "apoc:prone:aim:" + k : "apoc:prone:hold:" + k;
        }
        if (s.reloading) return (s.reloadEmpty ? "apoc:reload_empty:" : "tac:reload:") + k;
        if (s.gun == Gun.AIM) return "tac:aim:" + k;
        if (running) return "tac:run:" + k;
        return s.gun == Gun.HOLD ? "tac:hold:" + k : "apoc:lowered:" + k;
    }

    static @Nullable String lean(State s) {
        if (s.whole() || s.airborne || s.stance == Stance.PRONE || s.speed() >= RUNNING) return null;
        return switch (s.lean) {
            case NONE -> null;
            case LEFT -> "apoc:lean_left";
            case RIGHT -> "apoc:lean_right";
            case OVER -> "apoc:peek_over";
        };
    }

    /** The clip a round fired plays on the upper layer, from the top each time. */
    public static @Nullable String fire(State s) {
        if (s.kind == null || s.whole()) return null;
        if (s.stance == Stance.PRONE) return "apoc:prone:fire:" + s.kind;
        return (s.gun == Gun.AIM ? "tac:aim:fire:" : "tac:hold:fire:") + s.kind;
    }

    /** Clips not delivered and what plays in their place, in order (the spec's "没有时"); then none. */
    private static final Map<String, List<String>> INSTEAD = Map.ofEntries(
            Map.entry("walk_back", List.of("walk")), Map.entry("strafe_left", List.of("walk")), Map.entry("strafe_right", List.of("walk")),
            Map.entry("jump", List.of("idle")), Map.entry("fall", List.of("idle")), Map.entry("land", List.of()),
            Map.entry("shop_idle", List.of("idle")), Map.entry("climb", List.of("idle")), Map.entry("swim", List.of("walk")),
            Map.entry("prone_crawl", List.of("prone_idle", "idle")), Map.entry("prone_idle", List.of("idle")),
            Map.entry("crouch_walk", List.of("crouch_idle", "walk")), Map.entry("crouch_idle", List.of("idle")),
            Map.entry("run", List.of("walk")), Map.entry("downed", List.of()),
            Map.entry("limp_walk_left", List.of("walk")), Map.entry("limp_walk_right", List.of("walk")), Map.entry("drag_walk", List.of("walk")),
            Map.entry("critical_idle", List.of("idle")), Map.entry("critical_walk", List.of("walk")),
            Map.entry("act_flashed", List.of("act_hurt")), Map.entry("carried_shoulder", List.of("downed")), Map.entry("drag_back", List.of("walk_back", "walk")),
            Map.entry("sit", List.of("crouch_idle", "idle")), Map.entry("act_rest", List.of("sit", "crouch_idle", "idle")),
            // The fourth batch (proposed): going in through doors, and hand signals.
            Map.entry("act_door_push", List.of("act_pickup")), Map.entry("act_place_charge", List.of("act_pickup")),
            Map.entry("act_knock_twice", List.of("act_place_charge")),
            Map.entry("act_throw_crouch", List.of("act_throw")), Map.entry("act_sign_stop", List.of("act_welcome")),
            Map.entry("act_sign_come", List.of("act_welcome")), Map.entry("act_sign_enemy", List.of("act_welcome")),
            Map.entry("act_sign_regroup", List.of("act_welcome")), Map.entry("act_sign_point", List.of("act_welcome")),
            // Mending her armour (proposed): her hands at the work in front of her.
            Map.entry("act_repair", List.of("act_med_wrap", "act_heal")),
            // Clearing a jam (proposed): none stands in; her reload clip plays under it on the upper layer (body.Unjamming).
            Map.entry("act_clear_jam", List.of()));

    /** The clip to play for {@code name}: itself if {@code has} it, else what stands in for it; null for none. */
    public static @Nullable String resolve(@Nullable String name, Predicate<String> has) {
        if (name == null) return null;
        if (has.test(name)) return name;
        // A machine gun's or a launcher's, missing, as the rifle's; a dry reload as the other.
        if (name.endsWith(":mg") || name.endsWith(":rpg")) return resolve(name.substring(0, name.lastIndexOf(':')) + ":rifle", has);
        if (name.startsWith("apoc:reload_empty:")) return resolve("tac:reload:" + name.substring("apoc:reload_empty:".length()), has);
        if (name.startsWith("act_med_") || name.startsWith("downed_med_")) return resolve("act_heal", has);
        for (String instead : INSTEAD.getOrDefault(name, List.of())) {
            String r = resolve(instead, has);
            if (r != null) return r;
        }
        return null;
    }
}
