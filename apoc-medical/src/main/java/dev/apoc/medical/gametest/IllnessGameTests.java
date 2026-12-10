package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.illness.Catching;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.scan.Scan;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Illnesses (M2.5): a clock, stages, and symptoms they share. With the tests' own, {@code gametest/ague}. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class IllnessGameTests {
    private static final String EMPTY = "gametest/empty";
    /** Ten seconds of nothing, twenty of fever, coughing and aches, thirty of being weak, nauseous and aching all over. */
    private static final ResourceLocation AGUE = ApocMedical.id("gametest/ague");

    /** It goes through its stages by the clock, and passes. The player is told what they feel; the aches are in the pain. */
    @GameTest(template = EMPTY)
    public static void goesThroughItsStages(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        body.setIllness(AGUE, 0);
        feels(h, player, Map.of(), 0);
        after(player, body, 199);
        feels(h, player, Map.of(), 0);
        after(player, body, 1);
        feels(h, player, Map.of(Symptom.FEVER, 2, Symptom.COUGH, 1), 1);
        h.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == walk && Conditions.canSprint(player), "a fever slows");
        after(player, body, 400);
        feels(h, player, Map.of(Symptom.WEAKNESS, 2, Symptom.NAUSEA, 1), 3);
        h.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) < walk * 0.75 && !Conditions.canSprint(player), "bad weakness does not slow");
        after(player, body, 600);
        h.assertTrue(body.illnesses().isEmpty(), "it did not pass");
        feels(h, player, Map.of(), 0);
        h.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == walk && Conditions.canSprint(player), "still weak once it passed");
        leave(player);
        h.succeed();
    }

    /** Of several illnesses at once, each symptom is as bad as the worst of them has it. */
    @GameTest(template = EMPTY)
    public static void theWorstOfEach(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setIllness(AGUE, 600);
        body.setDrugLoad(75);
        // Nauseous from both, worse from the drugs.
        feels(h, player, Map.of(Symptom.WEAKNESS, 2, Symptom.NAUSEA, 2, Symptom.DIZZINESS, 1, Symptom.TREMOR, 1), 3);
        body.setDrugLoad(0);
        feels(h, player, Map.of(Symptom.WEAKNESS, 2, Symptom.NAUSEA, 1), 3);
        leave(player);
        h.succeed();
    }

    /** The scanner names one that does not show yet; the body keeps it through a save, and one no longer in the data does nothing. */
    @GameTest(template = EMPTY)
    public static void scannedAndSaved(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        ResourceLocation gone = ApocMedical.id("gametest/no_such_illness");
        body.setIllness(AGUE, 100);
        body.setIllness(gone, 5);
        Body loaded = new Body();
        loaded.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(loaded.illnesses().equals(Map.of(AGUE, 100, gone, 5)), "saved as " + loaded.illnesses());
        Scan scan = Scan.of(7, body);
        h.assertTrue(scan.others().equals(List.of(AGUE, gone)) && !scan.clear(), "scanned as " + scan);
        feels(h, player, Map.of(), 0);
        leave(player);
        h.succeed();
    }

    /** Switched off, whoever was ill no longer is. */
    @GameTest(template = EMPTY)
    public static void withoutIllness(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setIllness(AGUE, 600);
        MedicalConfig.without(Subsystem.ILLNESS, () -> Suffering.tick(player, body));
        h.assertTrue(body.illnesses().isEmpty(), "still ill of " + body.illnesses());
        feels(h, player, Map.of(), 0);
        leave(player);
        h.succeed();
    }

    /** The infection and an overdose are not caught but follow from what the body has. */
    @GameTest(template = EMPTY)
    public static void whatCanBeCaught(GameTestHelper h) {
        h.assertTrue(Illnesses.catchable().contains(AGUE) && !Illnesses.catchable().contains(Illnesses.INFECTION)
                && !Illnesses.catchable().contains(Illnesses.OVERDOSE), "can be caught: " + Illnesses.catchable());
        h.succeed();
    }

    /** A cold: in powder snow anywhere, in water only where it is cold. */
    @GameTest(template = EMPTY)
    public static void catchingACold(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        MedicalConfig.with(MedicalConfig.COLD_CHANCE, 1.0, () -> {
            player.setTicksFrozen(10);
            h.assertTrue(catches(player, Catching.COLD), "no cold from powder snow");
            player.setTicksFrozen(0);
            h.setBlock(1, 1, 1, Blocks.WATER);
            player.doTick();
            player.setTicksFrozen(0);
            h.assertTrue(player.isInWater(), "not in the water");
            h.assertFalse(catches(player, Catching.COLD), "a cold from bathing in the plains");
            // All around as well: which biome a block is in is blurred over a few blocks.
            FillBiomeCommand.fill(h.getLevel(), player.blockPosition().offset(-8, -8, -8), player.blockPosition().offset(8, 8, 8),
                    h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SNOWY_PLAINS));
            h.assertTrue(catches(player, Catching.COLD), "no cold from bathing in the snow");
            h.setBlock(1, 1, 1, Blocks.AIR);
            player.doTick();
            player.setTicksFrozen(0);
            h.assertFalse(catches(player, Catching.COLD), "a cold from standing in the dry");
            player.setTicksFrozen(10);
            body.setIllness(Catching.COLD, 500);
            Catching.second(player, body);
            h.assertTrue(body.illnesses().get(Catching.COLD) == 500, "a second cold started the first over");
        });
        body.setIllness(Catching.COLD, -1);
        MedicalConfig.with(MedicalConfig.COLD_CHANCE, 0.0, () -> h.assertFalse(catches(player, Catching.COLD), "a cold at a chance of 0"));
        MedicalConfig.with(MedicalConfig.COLD_CHANCE, 1.0, () -> MedicalConfig.without(Subsystem.ILLNESS,
                () -> h.assertFalse(catches(player, Catching.COLD), "a cold with illness off")));
        leave(player);
        h.succeed();
    }

    /** A wound goes bad while it bleeds, not once it is treated or held back. */
    @GameTest(template = EMPTY)
    public static void woundsGoBad(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        MedicalConfig.with(MedicalConfig.WOUND_INFECTION_CHANCE, 1.0, () -> {
            h.assertFalse(catches(player, Catching.WOUND_INFECTION), "a wound infection without a wound");
            body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
            h.assertTrue(catches(player, Catching.WOUND_INFECTION), "a bleeding wound did not go bad");
            body.drugs().add(new Dose(ApocMedical.id("tourniquet"), Part.LEFT_LEG));
            h.assertFalse(catches(player, Catching.WOUND_INFECTION), "a wound under a tourniquet went bad");
            body.drugs().clear();
            body.wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED).setTreated(true);
            h.assertFalse(catches(player, Catching.WOUND_INFECTION), "a treated wound went bad");
        });
        leave(player);
        h.succeed();
    }

    /** Typhoid comes of raw and rotten food. */
    @GameTest(template = EMPTY)
    public static void dirtyFood(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        MedicalConfig.with(MedicalConfig.DIRTY_FOOD_CHANCE, 1.0, () -> {
            for (Item food : List.of(Items.BREAD, Items.COOKED_BEEF)) {
                eat(player, food);
                h.assertTrue(body.illnesses().isEmpty(), food + " gave " + body.illnesses());
            }
            for (Item food : List.of(Items.BEEF, Items.ROTTEN_FLESH)) {
                eat(player, food);
                h.assertTrue(body.illnesses().equals(Map.of(Catching.TYPHOID, 0)), food + " gave " + body.illnesses());
                body.setIllness(Catching.TYPHOID, -1);
            }
        });
        leave(player);
        h.succeed();
    }

    /** What cures what: each medicine its own, antibiotics at any stage, a disinfectant only early in a wound's infection. */
    @GameTest(template = EMPTY)
    public static void cures(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        // Well into the last stage of each.
        int late = 20 * 1150;
        for (ResourceLocation illness : List.of(Catching.COLD, Catching.WOUND_INFECTION, Catching.TYPHOID)) {
            cured(h, player, MedicalItems.COLD_MEDICINE.get(), illness, late, illness.equals(Catching.COLD));
            cured(h, player, MedicalItems.STOMACH_MEDICINE.get(), illness, late, illness.equals(Catching.TYPHOID));
            cured(h, player, MedicalItems.ANTIBIOTICS.get(), illness, late, !illness.equals(Catching.COLD));
            cured(h, player, MedicalItems.DISINFECTANT.get(), illness, late, false);
        }
        cured(h, player, MedicalItems.DISINFECTANT.get(), Catching.WOUND_INFECTION, 20 * 779, true);
        cured(h, player, MedicalItems.DISINFECTANT.get(), Catching.WOUND_INFECTION, 20 * 780, false);
        leave(player);
        h.succeed();
    }

    /** A cough is heard, a bad one twice as far. */
    @GameTest(template = EMPTY)
    public static void coughsAreHeard(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        List<Float> heard = new ArrayList<>();
        Consumer<NoiseEvent> listener = e -> {
            if (e.source() == player && e.kind().equals(Suffering.COUGH_NOISE)) heard.add(e.loudness());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, NoiseEvent.class, listener);
        try {
            Suffering.cough(player, Symptom.MILD);
            Suffering.cough(player, Symptom.BAD);
            h.assertTrue(heard.equals(List.of(8f, 16f)), "heard " + heard);
            heard.clear();
            Body body = Bodies.of(player);
            for (int i = 0; i < 20000; i++) {
                body.setIllness(Catching.COLD, 20 * 200);
                Suffering.tick(player, body);
            }
            // Once in twenty seconds, so about fifty times.
            h.assertTrue(heard.size() > 20 && heard.size() < 100, "coughed " + heard.size() + " times in 1000 s");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        leave(player);
        h.succeed();
    }

    /** Whether a second as things are gives {@code illness}; well again after. */
    private static boolean catches(ServerPlayer player, ResourceLocation illness) {
        Body body = Bodies.of(player);
        Catching.second(player, body);
        boolean caught = body.illnesses().containsKey(illness);
        body.setIllness(illness, -1);
        return caught;
    }

    private static void eat(ServerPlayer player, Item food) {
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, new ItemStack(food), 0, ItemStack.EMPTY));
    }

    private static void cured(GameTestHelper h, ServerPlayer player, Item drug, ResourceLocation illness, int ticks, boolean cures) {
        Body body = Bodies.of(player);
        body.setDrugLoad(0);
        body.setIllness(illness, ticks);
        new ItemStack(drug).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.illnesses().isEmpty() == cures, drug + (cures ? " did not cure " : " cured ") + illness + " after " + ticks / 20 + " s");
        body.setIllness(illness, -1);
    }

    private static void after(ServerPlayer player, Body body, int ticks) {
        for (int i = 0; i < ticks; i++) Suffering.tick(player, body);
    }

    private static void feels(GameTestHelper h, ServerPlayer player, Map<Symptom, Integer> symptoms, float pain) {
        var feel = BodySync.state(player, Bodies.of(player)).feel();
        h.assertTrue(feel.symptoms().felt().equals(symptoms), "feels " + feel.symptoms().felt() + ", expected " + symptoms);
        h.assertTrue(feel.pain() == pain, "in pain " + feel.pain() + ", expected " + pain);
    }
}
