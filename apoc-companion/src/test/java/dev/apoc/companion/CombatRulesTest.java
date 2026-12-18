package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.apoc.companion.body.Throws;
import dev.apoc.companion.brain.Bounding;
import dev.apoc.companion.brain.Callout;
import dev.apoc.companion.brain.PositionScore;
import dev.apoc.companion.brain.Stances;
import dev.apoc.companion.brain.Targeting;
import dev.apoc.companion.brain.Threats;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Specialty;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * The squad's rules in a fight, by their numbers (the squad AI plan, 二 and 六): the callout's clock, metres and height;
 * when to stand, crouch or lie down, and not flipping; whom each fires at; how a point is weighed; the bounds of a retreat;
 * a burst kept off friends; the companions' senses and marksmanship between a gunman's and a veteran's.
 */
class CombatRulesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Vec3 O = Vec3.ZERO;

    // --- the callout

    @Test
    void theClockGoesRoundFromWhereHeFaces() {
        // Facing south (yaw 0): ahead is 12, his right (west, -x) is 3, behind 6, his left (east) 9.
        assertEquals(12, Callout.clock(O, 0, new Vec3(0, 0, 10)));
        assertEquals(3, Callout.clock(O, 0, new Vec3(-10, 0, 0)));
        assertEquals(6, Callout.clock(O, 0, new Vec3(0, 0, -10)));
        assertEquals(9, Callout.clock(O, 0, new Vec3(10, 0, 0)));
        // Ten o'clock: 60° to his left of ahead.
        assertEquals(10, Callout.clock(O, 0, new Vec3(Math.sin(Math.toRadians(60)) * 20, 0, Math.cos(Math.toRadians(60)) * 20)));
        // Facing east (yaw -90): east is 12, south 3.
        assertEquals(12, Callout.clock(O, -90, new Vec3(10, 0, 0)));
        assertEquals(3, Callout.clock(O, -90, new Vec3(0, 0, 10)));
        assertEquals(1, Callout.clock(O, 0, new Vec3(-Math.sin(Math.toRadians(30)) * 10, 0, Math.cos(Math.toRadians(30)) * 10)));
    }

    @Test
    void distancesAreRoundedAsTheyAreCalled() {
        assertEquals(7, Callout.metres(7.3));
        assertEquals(1, Callout.metres(0.2));
        assertEquals(20, Callout.metres(21.9));
        assertEquals(45, Callout.metres(43));
        assertEquals(60, Callout.metres(57));
        assertEquals(Callout.Height.LEVEL, Callout.height(2));
        assertEquals(Callout.Height.HIGH, Callout.height(3));
        assertEquals(Callout.Height.LOW, Callout.height(-4));
    }

    // --- standing, crouching, lying down

    private static Stances.Situation open(double target, boolean shooter, boolean longGun) {
        return new Stances.Situation(false, false, Double.POSITIVE_INFINITY, Stances.Cover.NONE, false, target, shooter, longGun, false);
    }

    @Test
    void sheLiesDownOnlyWhereTheRulesLetHer() {
        assertEquals(Doing.Stance.PRONE, Stances.of(open(35, true, false)), "in the open, far from a bandit: prone");
        assertEquals(Doing.Stance.CROUCH, Stances.of(open(20, true, false)), "mid range: crouching");
        assertEquals(Doing.Stance.CROUCH, Stances.of(open(35, false, false)), "far from the infected, a rifle: no need to lie down");
        assertEquals(Doing.Stance.PRONE, Stances.of(open(35, false, true)), "a marksman's rifle firing far: prone");
        Stances.Situation pinned = new Stances.Situation(false, false, Double.POSITIVE_INFINITY, Stances.Cover.NONE, false, 12, true, false, true);
        assertEquals(Doing.Stance.PRONE, Stances.of(pinned), "pinned down with nowhere to go: prone");
        Stances.Situation infected = new Stances.Situation(false, false, 12, Stances.Cover.NONE, false, 35, true, true, true);
        assertEquals(Doing.Stance.CROUCH, Stances.of(infected), "never prone with the infected within 15");
        Stances.Situation indoors = new Stances.Situation(false, true, Double.POSITIVE_INFINITY, Stances.Cover.NONE, false, 35, true, true, true);
        assertEquals(Doing.Stance.CROUCH, Stances.of(indoors), "never prone indoors");
        Stances.Situation low = new Stances.Situation(false, false, Double.POSITIVE_INFINITY, Stances.Cover.LOW, false, 35, true, false, false);
        assertEquals(Doing.Stance.CROUCH, Stances.of(low), "behind low cover: crouching");
    }

    @Test
    void sheStandsToMoveToFaceTheInfectedCloseAndToLeanFromAHighWall() {
        assertEquals(Doing.Stance.STAND, Stances.of(new Stances.Situation(true, false, 99, Stances.Cover.LOW, false, 20, true, false, false)));
        assertEquals(Doing.Stance.STAND, Stances.of(new Stances.Situation(false, false, 6, Stances.Cover.LOW, false, 6, false, false, false)));
        assertEquals(Doing.Stance.STAND, Stances.of(new Stances.Situation(false, false, 99, Stances.Cover.HIGH, true, 20, true, false, false)));
        assertEquals(Doing.Stance.CROUCH, Stances.of(new Stances.Situation(false, false, 99, Stances.Cover.HIGH, false, 20, true, false, false)));
    }

    @Test
    void sheDoesNotFlipFromOneStanceToAnother() {
        Stances.Keeper k = new Stances.Keeper();
        k.set(Doing.Stance.STAND, 0);
        assertEquals(Doing.Stance.STAND, k.next(Doing.Stance.CROUCH, false, 1), "at once");
        assertEquals(Doing.Stance.STAND, k.next(Doing.Stance.CROUCH, false, 5), "before it settles");
        assertEquals(Doing.Stance.CROUCH, k.next(Doing.Stance.CROUCH, false, 31), "settled and held long enough");
        assertEquals(Doing.Stance.CROUCH, k.next(Doing.Stance.PRONE, false, 45), "held a while once taken");
        assertEquals(Doing.Stance.CROUCH, k.next(Doing.Stance.STAND, false, 46), "a change of mind starts the wait again");
        assertEquals(Doing.Stance.STAND, k.next(Doing.Stance.STAND, true, 47), "forced (the infected close): at once");
        // Back and forth every tick goes nowhere.
        Stances.Keeper f = new Stances.Keeper();
        f.set(Doing.Stance.CROUCH, 0);
        int changes = 0;
        Doing.Stance was = Doing.Stance.CROUCH;
        for (int t = 1; t < 200; t++) {
            Doing.Stance now = f.next(t % 2 == 0 ? Doing.Stance.PRONE : Doing.Stance.CROUCH, false, t);
            if (now != was) changes++;
            was = now;
        }
        assertEquals(0, changes, "she flipped with the rules flipping every tick");
    }

    // --- whom each fires at

    private static Targeting.Shooter shooter(String name, Vec3 at, WeaponClass w, Specialty s) {
        return new Targeting.Shooter(id(name), at, w, s, null, true);
    }

    private static Targeting.Foe infected(String name, Vec3 at) {
        return new Targeting.Foe(id(name), at, Threats.Kind.INFECTED, true, false, false, 20, false, 0, false);
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes());
    }

    @Test
    void twoOnThreeWeakOnesSplit() {
        List<Targeting.Shooter> s = List.of(shooter("a", new Vec3(-2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC),
                shooter("b", new Vec3(2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC));
        List<Targeting.Foe> f = List.of(infected("x", new Vec3(-5, 0, 20)), infected("y", new Vec3(0, 0, 21)), infected("z", new Vec3(5, 0, 20)));
        Map<UUID, UUID> got = Targeting.assign(s, f, Map.of());
        assertEquals(2, got.size());
        assertNotEquals(got.get(id("a")), got.get(id("b")), "both on one weak one while others are left alone");
        // Three on two: never three on one weak one while another is left alone.
        List<Targeting.Shooter> three = List.of(s.get(0), s.get(1), shooter("c", new Vec3(0, 0, -2), WeaponClass.RIFLE, Specialty.MEDIC));
        Map<UUID, UUID> got3 = Targeting.assign(three, f, Map.of());
        assertEquals(3, new java.util.HashSet<>(got3.values()).size(), "three on three weak ones: not each on her own");
        // The nearest to both is the same one: still, one of them goes to another.
        List<Targeting.Shooter> side = List.of(shooter("a", new Vec3(-1, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC),
                shooter("b", new Vec3(1, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC));
        List<Targeting.Foe> ahead = List.of(infected("x", new Vec3(0, 0, 14)), infected("y", new Vec3(-10, 0, 22)), infected("z", new Vec3(10, 0, 22)));
        Map<UUID, UUID> got2 = Targeting.assign(side, ahead, Map.of());
        assertNotEquals(got2.get(id("a")), got2.get(id("b")), "both on the nearest weak one while two are left alone");
    }

    @Test
    void whatThreatensAPlayerComesFirst() {
        List<Targeting.Shooter> s = List.of(shooter("a", new Vec3(-2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC));
        Targeting.Foe far = infected("far", new Vec3(0, 0, 18));
        Targeting.Foe onHim = new Targeting.Foe(id("near"), new Vec3(3, 0, 30), Threats.Kind.INFECTED, true, false, false, 2, true, 0, false);
        assertEquals(id("near"), Targeting.assign(s, List.of(far, onHim), Map.of()).get(id("a")), "the infected on her player first, though further");
        Targeting.Foe shooting = new Targeting.Foe(id("bandit"), new Vec3(0, 0, 40), Threats.Kind.BANDIT, false, true, false, 30, true, 0, false);
        assertEquals(id("bandit"), Targeting.assign(s, List.of(far, shooting), Map.of()).get(id("a")), "the bandit shooting at her player first");
    }

    @Test
    void eachToWhatSuitsHerWeapon() {
        Targeting.Shooter marksman = shooter("m", new Vec3(0, 0, 0), WeaponClass.MARKSMAN, Specialty.MARKSMAN);
        Targeting.Shooter shotgun = shooter("s", new Vec3(2, 0, 0), WeaponClass.SHOTGUN, Specialty.ASSAULT);
        Targeting.Foe close = new Targeting.Foe(id("rusher"), new Vec3(0, 0, 8), Threats.Kind.INFECTED, false, false, false, 8, false, 0, false);
        Targeting.Foe far = new Targeting.Foe(id("sniper"), new Vec3(0, 0, 45), Threats.Kind.BANDIT, false, true, true, 45, false, 0, false);
        Map<UUID, UUID> got = Targeting.assign(List.of(marksman, shotgun), List.of(close, far), Map.of());
        assertEquals(id("sniper"), got.get(id("m")), "the marksman takes their marksman far off");
        assertEquals(id("rusher"), got.get(id("s")), "the shotgun takes the rusher close by");
        Targeting.Shooter mg = shooter("g", new Vec3(0, 0, 0), WeaponClass.MG, Specialty.SUPPORT);
        Targeting.Foe lone = new Targeting.Foe(id("lone"), new Vec3(-15, 0, 25), Threats.Kind.BANDIT, false, true, false, 25, false, 0, false);
        Targeting.Foe pack = new Targeting.Foe(id("pack"), new Vec3(15, 0, 25), Threats.Kind.BANDIT, false, true, false, 25, false, 3, false);
        assertEquals(id("pack"), Targeting.assign(List.of(mg), List.of(lone, pack), Map.of()).get(id("g")), "the machine gun takes the busiest way");
    }

    @Test
    void aFocusMarkPutsEveryoneOnItAndReloadersGetNone() {
        List<Targeting.Shooter> s = List.of(shooter("a", new Vec3(-2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC),
                shooter("b", new Vec3(2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC));
        List<Targeting.Foe> f = List.of(infected("x", new Vec3(-5, 0, 20)), infected("y", new Vec3(5, 0, 20)));
        Map<UUID, UUID> got = Targeting.assign(s, f, Map.of(id("a"), id("y"), id("b"), id("y")));
        assertEquals(id("y"), got.get(id("a")));
        assertEquals(id("y"), got.get(id("b")));
        Targeting.Shooter reloading = new Targeting.Shooter(id("a"), new Vec3(-2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC, id("x"), false);
        Map<UUID, UUID> r = Targeting.assign(List.of(reloading, s.get(1)), f, Map.of());
        assertFalse(r.containsKey(id("a")), "reloading, she was given one");
        assertTrue(r.containsKey(id("b")));
        // What she was on is handed over: the other takes it rather than keep to her own.
        Targeting.Shooter onY = new Targeting.Shooter(id("b"), new Vec3(2, 0, 0), WeaponClass.RIFLE, Specialty.MEDIC, id("y"), true);
        Targeting.Foe handed = new Targeting.Foe(id("x"), new Vec3(-5, 0, 20), Threats.Kind.INFECTED, true, false, false, 20, false, 0, true);
        assertEquals(id("x"), Targeting.assign(List.of(reloading, onY), List.of(handed, f.get(1)), Map.of()).get(id("b")), "her side was not handed over");
    }

    // --- a point to fight from

    @Test
    void aPointIsWeighed() {
        PositionScore.Weights w = PositionScore.weights(true, false);
        PositionScore.Features covered = new PositionScore.Features(1, 1, 1, 0.5, 4, 5, 0, false);
        PositionScore.Features open = new PositionScore.Features(0, 0.6, 1, 0.5, 1, 5, 0, false);
        assertTrue(PositionScore.score(covered, w, 12) > PositionScore.score(open, w, 12), "in the open beat cover against shooters");
        PositionScore.Features blind = new PositionScore.Features(1, 0.15, 1, 0.5, 2, 5, 0, false);
        assertTrue(PositionScore.score(covered, w, 12) > PositionScore.score(blind, w, 12), "cover she cannot shoot from beat cover she can peek from");
        PositionScore.Features near = new PositionScore.Features(0.8, 1, 1, 0.5, 2, 5, 0, false);
        PositionScore.Features far = new PositionScore.Features(0.8, 1, 1, 0.5, 11, 5, 0, false);
        assertTrue(PositionScore.score(near, w, 12) > PositionScore.score(far, w, 12), "the far point beat the same near one");
        PositionScore.Features high = new PositionScore.Features(0.8, 1, 1, 0.5, 2, 5, 3, false);
        assertTrue(PositionScore.score(high, w, 12) > PositionScore.score(near, w, 12), "height counts for nothing");
        PositionScore.Features kept = new PositionScore.Features(0.8, 1, 1, 0.5, 2, 5, 0, true);
        assertTrue(PositionScore.score(kept, w, 12) > PositionScore.score(high, w, 12), "the point she has does not count more");
        // Against the infected alone, cover counts for less than a view.
        PositionScore.Weights infected = PositionScore.weights(false, false);
        assertTrue(PositionScore.score(open, infected, 12) > PositionScore.score(blind, infected, 12));
    }

    @Test
    void theBandFitsTheWeapon() {
        assertEquals(1, PositionScore.band(10, WeaponClass.SHOTGUN));
        assertTrue(PositionScore.band(25, WeaponClass.SHOTGUN) < 0.4);
        assertEquals(1, PositionScore.band(45, WeaponClass.MARKSMAN));
        assertTrue(PositionScore.band(30, WeaponClass.MARKSMAN) < PositionScore.band(38, WeaponClass.MARKSMAN));
        assertEquals(1, PositionScore.band(30, WeaponClass.RIFLE));
        assertTrue(PositionScore.band(5, WeaponClass.RIFLE) < 1);
        assertTrue(PositionScore.onLine(new Vec3(0.5, 0, 5), O, new Vec3(0, 0, 10), 1.2));
        assertFalse(PositionScore.onLine(new Vec3(2, 0, 5), O, new Vec3(0, 0, 10), 1.2));
        assertFalse(PositionScore.onLine(new Vec3(0, 0, -1), O, new Vec3(0, 0, 10), 1.2), "behind the shooter is not in her line");
    }

    // --- a retreat by bounds

    @Test
    void theGunnersKeepThemDownFirstAndTheBoundsGoBack() {
        Bounding.Member mg = new Bounding.Member(id("mg"), WeaponClass.MG, Specialty.SUPPORT);
        Bounding.Member sg = new Bounding.Member(id("sg"), WeaponClass.SHOTGUN, Specialty.ASSAULT);
        Bounding.Member dmr = new Bounding.Member(id("dmr"), WeaponClass.MARKSMAN, Specialty.MEDIC);
        Bounding.Member smg = new Bounding.Member(id("smg"), WeaponClass.SMG, Specialty.MEDIC);
        List<List<java.util.UUID>> split = Bounding.split(List.of(sg, mg, smg, dmr));
        assertEquals(List.of(id("mg"), id("dmr")), split.get(0), "the machine gun and the marksman do not keep them down first");
        assertTrue(split.get(1).containsAll(List.of(id("sg"), id("smg"))), "the close weapons do not move first");
        List<List<java.util.UUID>> alone = Bounding.split(List.of(sg));
        assertTrue(alone.get(0).isEmpty() && alone.get(1).equals(List.of(id("sg"))), "alone, she does not move first");
        List<Vec3> spots = Bounding.spots(O, new Vec3(0, 0, 30), 2);
        assertEquals(2, spots.size());
        for (Vec3 v : spots) assertEquals(Bounding.STEP, v.z, 1e-6, "a bound is not a step back");
        assertTrue(Math.abs(spots.get(0).x - spots.get(1).x) >= 3, "those moving together are bunched");
        List<Vec3> last = Bounding.spots(new Vec3(0, 0, 25), new Vec3(0, 0, 30), 1);
        assertEquals(new Vec3(0, 0, 30), last.getFirst(), "the last bound does not end on the point");
    }

    // --- a burst kept off friends

    @Test
    void aBurstIsKeptOffFriends() {
        Throws.Burst frag = new Throws.Burst(7.5), flash = new Throws.Burst(12);
        Vec3 at = new Vec3(0, 0, 0);
        assertTrue(Throws.catches(at, frag, List.of(new Vec3(5, 1.5, 0))), "a grenade 5 blocks from a friend");
        assertFalse(Throws.catches(at, frag, List.of(new Vec3(9, 1.5, 0))));
        assertTrue(Throws.catches(at, flash, List.of(new Vec3(20, 1.5, 0), new Vec3(10, 1.5, 0))), "a flashbang 10 blocks from a friend");
        assertFalse(Throws.catches(at, flash, List.of(new Vec3(13, 1.5, 0))));
        assertFalse(Throws.catches(at, null, List.of(new Vec3(1, 1.5, 0))), "smoke harms no one");
    }

    // --- her senses and her shooting

    private static JsonObject json(String path) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve(path))) {
            return GsonHelper.parse(r);
        }
    }

    @Test
    void herSensesAndShootingAreBetweenAGunmansAndAVeterans() throws Exception {
        Path mobs = RESOURCES.resolve("../../../../apoc-mobs/src/main/resources").normalize();
        JsonObject gunman, veteran;
        try (Reader r = Files.newBufferedReader(mobs.resolve("data/apoc_mobs/apoc_mobs/senses/gunman.json"))) {
            gunman = GsonHelper.parse(r);
        }
        try (Reader r = Files.newBufferedReader(mobs.resolve("data/apoc_mobs/apoc_mobs/senses/veteran.json"))) {
            veteran = GsonHelper.parse(r);
        }
        JsonObject hers = json("data/apoc_companion/apoc_mobs/senses/companion.json"), marksman = json("data/apoc_companion/apoc_mobs/senses/companion_marksman.json");
        for (String key : List.of("sight", "fov", "memory")) {
            float g = gunman.get(key).getAsFloat(), v = veteran.get(key).getAsFloat(), h = hers.get(key).getAsFloat();
            assertTrue(h >= g && h <= v, key + " " + h + " is not between a gunman's " + g + " and a veteran's " + v);
        }
        float notice = hers.getAsJsonArray("notice").get(0).getAsFloat();
        assertTrue(notice <= gunman.getAsJsonArray("notice").get(0).getAsFloat() && notice >= veteran.getAsJsonArray("notice").get(0).getAsFloat());
        assertTrue(marksman.get("sight").getAsFloat() > hers.get("sight").getAsFloat(), "the marksman does not see further");
        assertTrue(marksman.getAsJsonArray("notice").get(0).getAsFloat() < notice && marksman.getAsJsonArray("notice").get(1).getAsFloat()
                < hers.getAsJsonArray("notice").get(1).getAsFloat(), "the marksman does not notice sooner");
        JsonObject shooting = json("data/apoc_companion/apoc_mobs/marksmanship/companion.json");
        float spread = shooting.get("spread").getAsFloat();
        assertTrue(spread <= 2.0F && spread >= 1.4F, "her spread is not between a gunman's and a veteran's");
        assertTrue(json("data/apoc_companion/apoc_mobs/marksmanship/companion_marksman.json").get("spread").getAsFloat() < spread, "the marksman does not shoot truer");
        assertTrue(json("data/apoc_companion/apoc_mobs/marksmanship/companion_support.json").get("burst_climb").getAsFloat() < shooting.get("burst_climb").getAsFloat(),
                "the support's bursts climb as much");
    }
}
