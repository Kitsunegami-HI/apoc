package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.scan.Scan;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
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

    private static void after(ServerPlayer player, Body body, int ticks) {
        for (int i = 0; i < ticks; i++) Suffering.tick(player, body);
    }

    private static void feels(GameTestHelper h, ServerPlayer player, Map<Symptom, Integer> symptoms, float pain) {
        var feel = BodySync.state(player, Bodies.of(player)).feel();
        h.assertTrue(feel.symptoms().felt().equals(symptoms), "feels " + feel.symptoms().felt() + ", expected " + symptoms);
        h.assertTrue(feel.pain() == pain, "in pain " + feel.pain() + ", expected " + pain);
    }
}
