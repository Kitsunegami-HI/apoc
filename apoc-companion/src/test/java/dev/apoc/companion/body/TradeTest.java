package dev.apoc.companion.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.lib.service.Skills;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The trades moved into the skills (the lead, 2026-12-26): the day they were, each shoots her own gun about as well as she did
 * the day before, and nobody treats slower. What was is written here, the data being gone; what is comes from the data, hers
 * and apoc-skills', and both are fired by her own sight ({@link AimTracker}).
 */
class TradeTest {
    private static final Path HERS = Path.of(System.getProperty("apoc.resources")), SKILLS = HERS.resolve("../../../../apoc-skills/src/main/resources").normalize();

    /** What of a companion's shooting a trade changed: degrees, times at first, seconds to settle, what each round of a burst adds. */
    private record Hand(double spread, double first, double settle, double climb) {}

    private static JsonObject json(Path path) throws Exception {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static int start(String specialty, ResourceLocation skill) throws Exception {
        return json(HERS.resolve("data/apoc_companion/apoc_companion/specialties/" + specialty + ".json")).getAsJsonArray(skill.toString()).get(0).getAsInt();
    }

    private static double times(ResourceLocation skill, int level, ResourceLocation what) throws Exception {
        JsonObject full = json(SKILLS.resolve("data/apoc/apoc_skills/skill/" + skill.getPath() + ".json")).getAsJsonObject("companion").getAsJsonObject("times");
        return 1 + (full.get(what.toString()).getAsDouble() - 1) * level / 10;
    }

    private static Hand now(String specialty, ResourceLocation skill, int level) throws Exception {
        JsonObject plain = json(HERS.resolve("data/apoc_companion/apoc_mobs/marksmanship/" + (specialty.equals("marksman") ? "companion_marksman" : "companion") + ".json"));
        return new Hand(plain.get("spread").getAsDouble() * times(skill, level, Skills.SPREAD), plain.get("first").getAsDouble() * times(skill, level, Skills.FIRST_SPREAD),
                plain.get("settle").getAsDouble() * times(skill, level, Skills.SETTLE_TIME), plain.get("burst_climb").getAsDouble() * times(skill, level, Skills.BURST_CLIMB));
    }

    /** Of the rounds fired at a man's chest {@code off} blocks away for {@code seconds}, one every {@code every} ticks at most, the share that hits. */
    private static double hits(Hand hand, int every, int off, double seconds) {
        AimTracker aim = new AimTracker();
        boolean trigger = true;
        long last = -1000;
        double hit = 0;
        int rounds = 0;
        for (int t = 5; t < seconds * 20; t++) {
            aim.cool(t);
            // Fight's own rule: past 24 blocks she lets the sight settle between bursts.
            if (off > 24) trigger = aim.multiplier() < (trigger ? 1.65 : 1.18);
            if (!trigger || t - last < every) continue;
            double strays = hand.spread * (1 + (hand.first - 1) * Math.max(0, 1 - t / 20.0 / hand.settle)) * aim.multiplier();
            hit += within(0.3, strays, off) * within(0.35, strays / 2, off);
            rounds++;
            last = t;
            aim.shot(t, hand.climb);
        }
        return hit / rounds;
    }

    /** How likely one that strays so many degrees (a standard deviation) passes within {@code half} of where it was aimed, {@code off} blocks away. */
    private static double within(double half, double strays, int off) {
        double x = half / (Math.tan(Math.toRadians(strays)) * off) / Math.sqrt(2), t = 1 / (1 + 0.3275911 * x);
        return 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * Math.exp(-x * x);
    }

    private static void asGood(String specialty, ResourceLocation skill, Hand was, int every, List<Integer> off, double least, double most) throws Exception {
        Hand is = now(specialty, skill, start(specialty, skill));
        for (int blocks : off) for (double seconds : every > 10 ? new double[] {4, 8} : new double[] {1, 2, 4, 8}) {
            double before = hits(was, every, blocks, seconds), after = hits(is, every, blocks, seconds);
            assertTrue(after >= before * least && after <= before * most, specialty + " at " + blocks + " blocks for " + seconds + " s: " + after + " of her rounds hit, and " + before + " did");
        }
    }

    @Test
    void theMarksmanWithASnipersRifle() throws Exception {
        asGood("marksman", Skills.SNIPER, new Hand(1.1, 1.4, 1.0, 0.12), 30, List.of(24, 40, 60, 80), 0.97, 1.03);
    }

    @Test
    void theMarksmanWithARifle() throws Exception {
        asGood("marksman", Skills.RIFLE, new Hand(1.1, 1.4, 1.0, 0.12), 2, List.of(12, 20, 30, 45, 60), 0.93, 1.12);
    }

    @Test
    void theAssaultWithASubmachineGun() throws Exception {
        asGood("assault", Skills.SMG, new Hand(1.7, 1.3, 0.8, 0.12), 2, List.of(6, 10, 18, 24), 0.98, 1.25);
    }

    @Test
    void theAssaultWithAShotgun() throws Exception {
        asGood("assault", Skills.SHOTGUN, new Hand(1.7, 1.3, 0.8, 0.12), 16, List.of(5, 8, 12, 15), 0.95, 1.18);
    }

    @Test
    void theSupportWithAMachineGun() throws Exception {
        asGood("support", Skills.MACHINE_GUN, new Hand(1.8, 1.55, 1.25, 0.06), 2, List.of(12, 20, 24, 35, 50), 0.93, 1.35);
    }

    @Test
    void theMedicTreatsAsFast() throws Exception {
        assertEquals(0.75, times(Skills.DRESSING, start("medic", Skills.DRESSING), Skills.USE_TIME), 1e-9);
    }

    /** Every trade's skills are ones companions learn, and there are levels enough for how far she can come. */
    @Test
    void everyTradeIsOfSkillsThereAre() throws Exception {
        for (String specialty : List.of("marksman", "assault", "support", "medic", "breacher")) {
            for (var e : json(HERS.resolve("data/apoc_companion/apoc_companion/specialties/" + specialty + ".json")).entrySet()) {
                ResourceLocation skill = ResourceLocation.parse(e.getKey());
                assertTrue(Skills.ALL.contains(skill), specialty + ": " + skill);
                int cap = e.getValue().getAsJsonArray().get(1).getAsInt();
                assertTrue(json(SKILLS.resolve("data/apoc/apoc_skills/skill/" + skill.getPath() + ".json")).getAsJsonObject("companion").getAsJsonArray("practice").size() >= cap,
                        skill + " has not " + cap + " levels");
            }
        }
    }
}
