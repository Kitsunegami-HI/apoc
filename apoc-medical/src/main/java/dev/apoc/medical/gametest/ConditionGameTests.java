package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.data.Condition;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.injury.Injuries;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a story or a commission can ask of a player's body ({@code InjuryConditions}), and the commands a story does things to it by. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ConditionGameTests {
    private ConditionGameTests() {}

    private static boolean holds(ServerPlayer player, String condition) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(condition)).getOrThrow().test(player);
    }

    private static String injured(String injury, String more) {
        return "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:" + injury + "\"" + more + "}";
    }

    /** Injured: that injury, on that part if one is said, until it is treated; a splinted fracture is. */
    @GameTest(template = "gametest/empty")
    public static void injuredUntilTreated(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        h.assertFalse(holds(player, injured("fracture", "")), "unhurt, he has a fracture");
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        h.assertTrue(holds(player, injured("fracture", "")) && holds(player, injured("fracture", ", \"part\": \"left_leg\"")), "his broken leg does not count");
        h.assertFalse(holds(player, injured("fracture", ", \"part\": \"right_leg\"")) || holds(player, injured("light_bleed", "")), "the other leg is broken too, or it bleeds");
        new ItemStack(MedicalItems.SPLINT.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null && !holds(player, injured("fracture", "")), "splinted, it counts still");
        leave(player);
        h.succeed();
    }

    /** Bleeding: as long as blood is lost; not with a tourniquet on, though the wound is there still. */
    @GameTest(template = "gametest/empty")
    public static void bleedingTillItIsHeldBack(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        String bleeding = "{\"type\": \"apoc_medical:bleeding\"}";
        h.assertFalse(holds(player, bleeding), "unhurt, he bleeds");
        Bodies.of(player).addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        h.assertTrue(holds(player, bleeding), "with a heavy bleed he does not");
        new ItemStack(MedicalItems.TOURNIQUET.get()).finishUsingItem(h.getLevel(), player);
        h.assertFalse(holds(player, bleeding), "with a tourniquet on he bleeds");
        h.assertTrue(holds(player, injured("heavy_bleed", "")), "with a tourniquet on the wound is gone");
        leave(player);
        h.succeed();
    }

    /** A light bleed given as {@code lasting} does not stop by itself, struck again or not, nor after a restart; a bandage ends it as any. */
    @GameTest(template = "gametest/empty")
    public static void aLastingBleedWaitsForABandage(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        for (String more : List.of("left_arm apoc_medical:light_bleed 1 lasting", "right_arm apoc_medical:light_bleed 1")) {
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2), "apoc_medical injure @s " + more);
        }
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 0.5f);
        int long_ = 2 * Injuries.get(Injuries.LIGHT_BLEED).duration();
        for (int i = 0; i < long_; i++) Injuries.age(body);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null && body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) == null, "after a long time he has " + body);
        Body read = new Body();
        read.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(read.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED).lasting(), "read back in it is one like any other");
        new ItemStack(MedicalItems.BANDAGE.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "a bandage does not end it");
        leave(player);
        h.succeed();
    }

    /**
     * {@code faint} lays out whoever has a body, not only players; until he helps her up she stays so, and then has no wound of
     * it. The use key he did it with does nothing more to her until he has let it go.
     */
    @GameTest(template = "gametest/empty", timeoutTicks = 400)
    public static void oneLaidOutIsWokenByHand(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2), "apoc_medical faint " + sheep.getStringUUID() + " 100000");
        h.assertTrue(Downed.fainted(sheep) && !Downed.is(sheep), "she is not out cold");
        h.startSequence().thenIdle(100).thenExecute(() -> h.assertTrue(Downed.fainted(sheep), "she came to by herself")).thenWaitUntil(() -> {
            player.interactOn(sheep, InteractionHand.MAIN_HAND);
            h.assertFalse(Downed.fainted(sheep), "she is out cold still");
        }).thenExecute(() -> {
            h.assertTrue(!Bodies.of(sheep).lethal() && !Downed.is(sheep), "woken she is hurt to death");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        }).thenExecuteFor(40, () -> {
            player.interactOn(sheep, InteractionHand.MAIN_HAND);
            h.assertFalse(sheep.isSheared(), "with the key held on he shears her");
        }).thenIdle(20).thenExecute(() -> {
            player.interactOn(sheep, InteractionHand.MAIN_HAND);
            h.assertTrue(sheep.isSheared(), "pressed anew it does nothing either");
            leave(player);
        }).thenSucceed();
    }
}
