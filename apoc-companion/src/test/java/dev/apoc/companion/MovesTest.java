package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.apoc.companion.Doing.Gun;
import dev.apoc.companion.Doing.Lean;
import dev.apoc.companion.Doing.Stance;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.anim.Moves;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * Which clip each layer plays for what she does (the companion spec, sections 6, 9 and 10), what stands in for a clip not
 * delivered, and the animator's speed, restart and start-at, on her own animation file.
 */
class MovesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    private static JsonObject json(String path) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/" + path))) {
            return GsonHelper.parse(r);
        }
    }

    /** Standing still, empty-handed, keeping no shop. */
    private static Moves.State still() {
        return new Moves.State(false, false, false, false, false, Stance.STAND, 0, 0, false, null, Gun.LOWERED, false, false, Lean.NONE);
    }

    private static Moves.State moving(double forward, double sideways) {
        return new Moves.State(false, false, false, false, false, Stance.STAND, forward, sideways, false, null, Gun.LOWERED, false, false, Lean.NONE);
    }

    private static Moves.State armed(String kind, Gun gun, Stance stance, double forward, boolean reloading, boolean dry) {
        return new Moves.State(false, false, false, false, false, stance, forward, 0, false, kind, gun, reloading, dry, Lean.NONE);
    }

    @Test
    void herBodyGoesAsSheMoves() {
        assertEquals("idle", Moves.choose(still()).base());
        assertEquals("shop_idle", Moves.choose(new Moves.State(false, false, false, false, false, Stance.STAND, 0, 0, true, null, Gun.LOWERED,
                false, false, Lean.NONE)).base(), "keeping shop, standing still");
        assertEquals("walk", Moves.choose(moving(0.1, 0)).base());
        assertEquals("run", Moves.choose(moving(0.25, 0)).base());
        assertEquals("walk_back", Moves.choose(moving(-0.1, 0)).base());
        assertEquals("strafe_left", Moves.choose(moving(0.02, 0.1)).base());
        assertEquals("strafe_right", Moves.choose(moving(0.02, -0.1)).base());
        assertEquals("crouch_walk", Moves.choose(armed(null, Gun.LOWERED, Stance.CROUCH, 0.05, false, false)).base());
        assertEquals("prone_idle", Moves.choose(armed(null, Gun.LOWERED, Stance.PRONE, 0, false, false)).base());
        assertEquals("downed", Moves.choose(new Moves.State(true, false, false, false, false, Stance.STAND, 0.1, 0, false, "rifle", Gun.AIM,
                false, false, Lean.LEFT)).base());
        // Carried on a shoulder (down or held), her whole body is the carried clip, nothing over it; the downed clip stands in.
        Moves.Choice carried = Moves.choose(new Moves.State(true, false, false, false, false, Stance.STAND, 0.1, 0, false, "rifle", Gun.AIM, false, false, Lean.NONE, true, false));
        assertEquals("carried_shoulder", carried.base());
        assertNull(carried.upper());
        // Laid in a bed, she lies straight and still: her rest pose (no file has the clip), nothing over it.
        Moves.Choice bed = Moves.choose(new Moves.State(true, false, false, false, false, Stance.STAND, 0, 0, false, "rifle", Gun.AIM, false, false, Lean.NONE, false, true));
        assertEquals("lie_still", bed.base());
        assertNull(bed.upper());
        assertNull(Moves.resolve("lie_still", n -> true && !n.equals("lie_still")));
        assertEquals("downed", Moves.resolve("carried_shoulder", "downed"::equals));
        assertEquals("climb", Moves.choose(new Moves.State(false, true, false, false, false, Stance.STAND, 0, 0, false, null, Gun.LOWERED,
                false, false, Lean.NONE)).base());
        assertEquals("jump", Moves.choose(new Moves.State(false, false, false, true, true, Stance.STAND, 0.1, 0, false, null, Gun.LOWERED,
                false, false, Lean.NONE)).base());
        assertEquals("fall", Moves.choose(new Moves.State(false, false, false, true, false, Stance.STAND, 0.1, 0, false, null, Gun.LOWERED,
                false, false, Lean.NONE)).base());
        // Her steps keep pace with how fast she goes: faster than her walk was made for, faster.
        assertTrue(Moves.choose(moving(0.13, 0)).baseSpeed() > Moves.choose(moving(0.08, 0)).baseSpeed(), "her walk does not keep pace");
        assertTrue(Moves.choose(moving(0.3, 0)).baseSpeed() > Moves.choose(moving(0.2, 0)).baseSpeed(), "her run does not keep pace");
        assertEquals(1, Moves.choose(still()).baseSpeed(), 1e-6);
        // Backing off at a run as she fires, she steps as quickly as she runs (0.7 s a cycle, 1.6 times): not gliding in a walk.
        Moves.Choice back = Moves.choose(moving(-0.48, 0.05)), left = Moves.choose(moving(-0.05, 0.48));
        assertEquals("walk_back", back.base());
        assertEquals("strafe_left", left.base());
        assertEquals(1.6 / 0.7, back.baseSpeed() / 1.13, 0.2, "she glides backwards");
        assertEquals(1.6 / 0.7, left.baseSpeed() / 1.04, 0.2, "she glides sideways");
    }

    @Test
    void herArmsGoWithWhatSheHolds() {
        assertNull(Moves.choose(still()).upper(), "standing empty-handed, her arms are not at rest");
        assertEquals("apoc:unarmed:walk", Moves.choose(moving(0.1, 0)).upper());
        assertEquals("apoc:unarmed:run", Moves.choose(moving(0.25, 0)).upper());
        assertEquals("apoc:lowered:rifle", Moves.choose(armed("rifle", Gun.LOWERED, Stance.STAND, 0, false, false)).upper());
        assertEquals("tac:hold:pistol", Moves.choose(armed("pistol", Gun.HOLD, Stance.STAND, 0.1, false, false)).upper());
        assertEquals("tac:aim:mg", Moves.choose(armed("mg", Gun.AIM, Stance.CROUCH, 0, false, false)).upper());
        assertEquals("tac:run:rifle", Moves.choose(armed("rifle", Gun.HOLD, Stance.STAND, 0.25, false, false)).upper());
        assertEquals("tac:aim:rifle", Moves.choose(armed("rifle", Gun.AIM, Stance.STAND, 0.25, false, false)).upper(), "aiming, she runs not with her gun up");
        assertEquals("tac:reload:rifle", Moves.choose(armed("rifle", Gun.AIM, Stance.STAND, 0, true, false)).upper());
        assertEquals("apoc:reload_empty:pistol", Moves.choose(armed("pistol", Gun.HOLD, Stance.STAND, 0, true, true)).upper());
        assertEquals("apoc:prone:aim:rifle", Moves.choose(armed("rifle", Gun.AIM, Stance.PRONE, 0, false, false)).upper());
        assertEquals("apoc:prone:reload:rifle", Moves.choose(armed("rifle", Gun.AIM, Stance.PRONE, 0, true, false)).upper());
        assertEquals("tac:aim:fire:rifle", Moves.fire(armed("rifle", Gun.AIM, Stance.STAND, 0, false, false)));
        assertEquals("tac:hold:fire:pistol", Moves.fire(armed("pistol", Gun.HOLD, Stance.STAND, 0.1, false, false)));
        assertEquals("apoc:prone:fire:mg", Moves.fire(armed("mg", Gun.AIM, Stance.PRONE, 0, false, false)));
        assertNull(Moves.fire(still()), "a round fired from no gun");
        // Lying, climbing or swimming, the whole body is the base layer's.
        assertNull(Moves.choose(new Moves.State(true, false, false, false, false, Stance.STAND, 0, 0, false, "rifle", Gun.AIM, false, false, Lean.NONE)).upper());
    }

    /** At rest she sits, or lies on her side (her own clip, of the whole body: no gun in her arms); moving, she is up. */
    @Test
    void atRestSheSitsOrLies() {
        assertEquals("sit", Moves.choose(armed("rifle", Gun.LOWERED, Stance.SIT, 0, false, false)).base());
        assertEquals("apoc:lowered:rifle", Moves.choose(armed("rifle", Gun.LOWERED, Stance.SIT, 0, false, false)).upper(), "sitting, her gun is not down");
        assertEquals("act_rest", Moves.choose(armed("rifle", Gun.LOWERED, Stance.LIE, 0, false, false)).base());
        assertNull(Moves.choose(armed("rifle", Gun.LOWERED, Stance.LIE, 0, false, false)).upper(), "lying, her arms are her gun's");
        assertNull(Moves.choose(armed("rifle", Gun.LOWERED, Stance.LIE, 0, false, false)).lean());
        assertEquals("walk", Moves.choose(armed("rifle", Gun.LOWERED, Stance.LIE, 0.1, false, false)).base());
        assertEquals("crouch_idle", Moves.resolve("sit", Set.of("idle", "crouch_idle")::contains), "no sitting clip, she does not crouch");
    }

    @Test
    void sheLeansOnlyWhereSheCan() {
        Moves.State leaning = new Moves.State(false, false, false, false, false, Stance.CROUCH, 0, 0, false, "rifle", Gun.AIM, false, false, Lean.RIGHT);
        assertEquals("apoc:lean_right", Moves.choose(leaning).lean());
        assertEquals("apoc:peek_over", Moves.choose(new Moves.State(false, false, false, false, false, Stance.CROUCH, 0, 0, false, "rifle",
                Gun.AIM, false, false, Lean.OVER)).lean());
        assertNull(Moves.choose(new Moves.State(false, false, false, false, false, Stance.PRONE, 0, 0, false, "rifle", Gun.AIM, false, false,
                Lean.LEFT)).lean(), "lying, she leans");
        assertNull(Moves.choose(new Moves.State(false, false, false, false, false, Stance.STAND, 0.25, 0, false, "rifle", Gun.HOLD, false,
                false, Lean.LEFT)).lean(), "running, she leans");
    }

    @Test
    void whatStandsInForAClipNotDelivered() throws Exception {
        Set<String> all = Clip.read(json("animations/senryou_field.animation.json")).keySet();
        // Her file has every clip the spec names: each is itself.
        for (String name : new String[] {"walk_back", "shop_idle", "apoc:unarmed:run", "tac:aim:mg", "apoc:reload_empty:rpg", "act_med_kit",
                "downed_med_wrap", "apoc:bolt:rifle", "climb", "land"}) {
            assertEquals(name, Moves.resolve(name, all::contains), name + " is not in her file");
        }
        // A companion with only the first batch.
        Set<String> first = Set.of("idle", "walk", "run", "crouch_idle", "act_heal", "tac:aim:rifle", "tac:reload:rifle", "tac:reload:pistol");
        assertEquals("walk", Moves.resolve("walk_back", first::contains));
        assertEquals("walk", Moves.resolve("strafe_left", first::contains));
        assertEquals("idle", Moves.resolve("shop_idle", first::contains));
        assertEquals("tac:aim:rifle", Moves.resolve("tac:aim:mg", first::contains), "a machine gun's as the rifle's");
        assertEquals("tac:reload:pistol", Moves.resolve("apoc:reload_empty:pistol", first::contains), "a dry reload as the other");
        assertEquals("act_heal", Moves.resolve("act_med_wrap", first::contains));
        assertEquals("idle", Moves.resolve("crouch_idle", Set.of("idle")::contains));
        assertNull(Moves.resolve("land", first::contains), "a landing with none to play");
        assertNull(Moves.resolve("apoc:lean_left", first::contains));
        assertNull(Moves.resolve(null, first::contains));
    }

    @Test
    void theAnimatorKeepsItsPlaceAtAnotherSpeed() throws Exception {
        Map<String, Clip> clips = Clip.read(json("animations/senryou_field.animation.json"));
        Rig rig = new Rig(GeoJson.bake(json("geo/" + Outfit.FIELD.model() + ".geo.json")));
        Animator animator = new Animator("base", "upper");
        animator.play("base", clips.get("walk"), 0, 0);
        assertEquals(0.4F, animator.time("base", 0.4F), 1e-5);
        animator.speed("base", 2, 0.4F);
        assertEquals(0.4F, animator.time("base", 0.4F), 1e-5, "changing its speed moved it");
        assertEquals(0.6F, animator.time("base", 0.5F), 1e-5, "at twice the speed it went not twice as far");
        // Started in step with another layer: from where that one is.
        animator.play("upper", clips.get("apoc:unarmed:walk"), 0, 0.5F, animator.time("base", 0.5F));
        assertEquals(0.6F, animator.time("upper", 0.5F), 1e-5, "it did not start in step");
        // Playing it again does nothing; restarting it begins it again.
        animator.play("upper", clips.get("apoc:unarmed:walk"), 0, 0.7F);
        assertEquals(0.8F, animator.time("upper", 0.7F), 1e-5, "playing the clip it plays started it over");
        animator.restart("upper", clips.get("apoc:unarmed:walk"), 0, 0.7F);
        assertEquals(0, animator.time("upper", 0.7F), 1e-5, "restarting it did not begin it again");
        animator.apply(rig, 0.9F);
        // A clip played once at a speed ends at its length over that speed.
        Clip fire = clips.get("tac:aim:fire:rifle");
        animator.restart("upper", fire, 0, 1);
        animator.speed("upper", 0.5F, 1);
        animator.apply(rig, 1 + fire.length() * 1.5F);
        assertEquals(fire, animator.playing("upper"), "at half speed it ended at its own length");
        animator.apply(rig, 1 + fire.length() * 2.1F);
        assertNull(animator.playing("upper"), "at half speed it did not end at twice its length");
    }
}
