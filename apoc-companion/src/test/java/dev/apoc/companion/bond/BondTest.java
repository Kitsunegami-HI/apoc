package dev.apoc.companion.bond;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import dev.apoc.companion.bond.Bond.Event;
import dev.apoc.companion.face.Face;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

final class BondTest {
    private static final Path ROOT = Path.of(System.getProperty("apoc.resources"));
    private static final ResourceLocation WORLD = ResourceLocation.parse("minecraft:overworld");
    private static final Disposition.Response POSITIVE = new Disposition.Response(6, 2, 8, Face.HAPPY);
    private static final Disposition.Response NEGATIVE = new Disposition.Response(-2, -5, -17, Face.SAD);

    private static Bond add(Bond b, Event e, long at) {
        return b.remember(e, e == Event.HIT ? NEGATIVE : POSITIVE, at, WORLD, new BlockPos(2, 63, 3));
    }

    @Test void cooldownSurvivesSavingAndDoesNotEraseTheFirstOccasion() {
        Bond once = Bond.load(add(Bond.NEW, Event.FOOD, 1).save());
        assertSame(once, add(once, Event.FOOD, 12000));
        Bond twice = add(once, Event.FOOD, 12001);
        var food = twice.memories().get(Event.FOOD);
        assertEquals(1, food.first());
        assertEquals(12001, food.last());
        assertEquals(2, food.times());
        assertEquals(twice, Bond.load(twice.save()));
    }

    @Test void moodSettlesWithoutErodingTrustOrAffection() {
        Bond b = add(Bond.NEW, Event.MEAL, 20);
        assertEquals(8, b.mood(619));
        assertEquals(7, b.mood(620));
        assertEquals(0, b.mood(90000));
        Bond low = add(b, Event.HIT, 620);
        assertEquals(-10, low.mood(620));
        assertEquals(0, low.mood(90000));
        assertEquals(4, low.affection());
        assertEquals(0, low.trust());
        assertSame(low, add(low, Event.RESCUE, 900));
        assertEquals(2, add(low, Event.RESCUE, 3020).trust());
    }

    @Test void oneRecordPerKindAndBoundedScores() {
        Bond b = add(Bond.NEW, Event.RESCUE, 1);
        for (int i = 1; i <= 100; i++) b = add(b, Event.MEAL, i * 12000L);
        assertEquals(100, b.affection());
        assertEquals(100, b.trust());
        assertEquals(2, b.recent().size());
        assertEquals(Event.RESCUE, b.recent().getLast().event());
        assertEquals(100, b.recent().getFirst().times());
        assertTrue(b.confides() && b.close());
    }

    @Test void defaultsAndBrokenRecordsAreLocal() {
        assertEquals(Bond.NEW, Bond.load(new CompoundTag()));
        CompoundTag saved = add(add(Bond.NEW, Event.COVER, 20), Event.MEAL, 30).save();
        saved.getCompound("cover").putString("dimension", "bad id");
        saved.putInt("trust", 999);
        saved.putInt("feeling", -1000);
        Bond read = Bond.load(saved);
        assertEquals(Set.of(Event.MEAL), read.memories().keySet());
        assertEquals(100, read.trust());
        assertEquals(-50, read.feeling());
    }

    private static Disposition load(String who) throws Exception {
        var obj = GsonHelper.parse(Files.readString(ROOT.resolve("data/apoc_companion/apoc_companion/bonds/" + who + ".json")));
        var profile = Disposition.CODEC.parse(JsonOps.INSTANCE, obj).getOrThrow();
        obj.remove("hit");
        assertTrue(Disposition.CODEC.parse(JsonOps.INSTANCE, obj).error().isPresent());
        return profile;
    }

    @Test void breachingIsAnOptionalMemoryAndSurvivesRecall() throws Exception {
        var profile = load("uzuki_akari");
        var opened = profile.to(Event.BREACH);
        assertTrue(opened.trust() > opened.affection());
        assertEquals(Face.LISTEN, profile.to(Event.POINT).face());
        assertEquals(Face.FLUSTERED, profile.to(Event.COMPANY).face());
        assertTrue(profile.to(Event.COVER).trust() > profile.to(Event.MEAL).trust());
        var first = Bond.NEW.remember(Event.BREACH, opened, 100, WORLD, BlockPos.ZERO);
        var restored = Bond.load(first.save());
        assertEquals(first, restored);
        assertSame(restored, restored.remember(Event.BREACH, opened, 12099, WORLD, BlockPos.ZERO));
        var second = restored.remember(Event.BREACH, opened, 12100, WORLD, BlockPos.ZERO);
        assertTrue(second.confides());
        assertEquals(2, second.memories().get(Event.BREACH).times());
        assertNull(load("kotoba").to(Event.BREACH));
    }

    @Test void allPersonalitiesHaveUniquePrioritiesAndTranslations() throws Exception {
        assertTrue(load("nekoyashiki").to(Event.COMPANY).affection() > load("senryou").to(Event.COMPANY).affection());
        assertTrue(load("senryou").to(Event.FOOD).affection() > load("nekoyashiki").to(Event.FOOD).affection());
        assertTrue(load("kosaka_akane").to(Event.COVER).trust() > load("kotoba").to(Event.COVER).trust());
        assertTrue(load("kotoba").to(Event.AID).affection() > load("kosaka_akane").to(Event.AID).affection());
        for (String lang : List.of("zh_cn", "en_us")) {
            var text = GsonHelper.parse(Files.readString(ROOT.resolve("assets/apoc_companion/lang/" + lang + ".json")));
            for (String who : List.of("senryou", "nekoyashiki", "kotoba", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui")) {
                var id = ResourceLocation.parse("apoc_companion:" + who);
                Disposition profile = load(who);
                assertEquals(who.equals("uzuki_akari"), profile.to(Event.BREACH) != null);
                for (var e : Event.values()) {
                    if (e == Event.JOINT_RESCUE) assertEquals(who.equals("makino_haru"), profile.to(e) != null);
                    if (e == Event.SHARED_FIND) assertEquals(who.equals("haibara_yui"), profile.to(e) != null);
                    if ((e == Event.BREACH || e == Event.JOINT_RESCUE || e == Event.SHARED_FIND) && profile.to(e) == null) continue;
                    if ((who.equals("uzuki_akari") || who.equals("makino_haru") || who.equals("haibara_yui")) && List.of(Event.MEAL, Event.FOOD, Event.POINT, Event.COMPANY).contains(e))
                        assertTrue(text.has(Disposition.words(id, e.key() + "_close")));
                    assertTrue(text.has(Disposition.words(id, e.key())));
                    assertTrue(text.has("apoc_companion.bond.event." + e.key()));
                }
                for (String key : List.of("low", "close")) assertTrue(text.has(Disposition.words(id, key)));
            }
        }
    }
}
