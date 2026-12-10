package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Surgery (#135): the kit, anywhere, and the bed. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class SurgeryGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation KIT = ApocMedical.id("surgery_kit");
    private static final BlockPos BED = new BlockPos(0, 1, 0);

    /** A kit takes a part's fracture and heavy bleeding off at once, splinted or not, and leaves what it is not for. */
    @GameTest(template = EMPTY)
    public static void kitOnAPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        ItemStack kits = new ItemStack(MedicalItems.SURGERY_KIT.get(), 2);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kits.getCount() == 2, "a kit with nothing to operate on was spent");
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        body.wound(Part.LEFT_LEG, Injuries.FRACTURE).setTreated(true);
        body.addWound(Part.LEFT_LEG, Injuries.BURN, 1);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 0.5f);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).keySet().equals(java.util.Set.of(Injuries.BURN)), "the left leg should be left with a burn: " + body);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null && kits.getCount() == 1, "one kit did two parts: " + body);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.RIGHT_LEG).isEmpty() && kits.isEmpty(), "a second kit did not do the right leg: " + body);
        leave(player);
        h.succeed();
    }

    /** A kit stops a lethal wound's drain, on the chest, which comes first; on another part it does that part's wounds. */
    @GameTest(template = EMPTY)
    public static void kitOnALethalWound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Drugs.administer(player, player, KIT, Part.LEFT_LEG);
        h.assertTrue(body.wounds(Part.LEFT_LEG).isEmpty() && !body.stabilized(), "on the leg: " + body);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        ItemStack kits = new ItemStack(MedicalItems.SURGERY_KIT.get(), 3);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.stabilized() && !body.wounds(Part.LEFT_LEG).isEmpty(), "in hand, the lethal wound should come first: " + body);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).isEmpty() && kits.getCount() == 1, "in hand, the leg should come second: " + body);
        kits.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kits.getCount() == 1, "a kit on a stopped lethal wound was spent");
        leave(player);
        h.succeed();
    }

    /** A bed brings a disabled part back to a tenth, after its time, and no other. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bedRestoresAPart(GameTestHelper h) {
        ServerPlayer player = atBed(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.RIGHT_ARM, 0);
        body.set(Part.ABDOMEN, 1);
        is(h, operate(h, player, Part.ABDOMEN), "apoc_medical.surgery.nothing_here", "an abdomen that still works");
        is(h, operate(h, player, Part.HEAD), "apoc_medical.surgery.nothing_here", "the head");
        is(h, operate(h, player, null), "apoc_medical.surgery.nothing_here", "no part");
        is(h, operate(h, player, Part.LEFT_LEG), null, "the disabled leg");
        h.runAtTickTime(15, () -> h.assertTrue(body.disabled(Part.LEFT_LEG) && Treatments.underWay(player), "the surgery was over before its time"));
        h.runAtTickTime(25, () -> {
            h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && body.heavy(Part.LEFT_LEG), "the leg should be back to a tenth: " + body);
            h.assertTrue(body.disabled(Part.RIGHT_ARM), "the arm was operated on too: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** A bed ends the lethal wound, leaving the chest at least a tenth. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bedEndsTheLethalWound(GameTestHelper h) {
        ServerPlayer player = atBed(h);
        Body body = lethal(player);
        body.setLethalTicks(200);
        is(h, operate(h, player, Part.CHEST), null, "the chest of a lethal wound");
        h.runAtTickTime(25, () -> {
            h.assertTrue(!body.lethal() && body.fraction(Part.CHEST) >= 0.1f, "the lethal wound should be over, with a tenth of the chest: " + body);
            is(h, operate(h, player, Part.CHEST), "apoc_medical.surgery.nothing_here", "the chest again");
            leave(player);
            h.succeed();
        });
    }

    /** Nothing happens without a bed in reach, nor to a downed player; and it stops if the bed goes, or the player is hurt or walks off. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bedInReach(GameTestHelper h) {
        ServerPlayer player = atBed(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        List<String> wrong = new ArrayList<>();
        is(h, Treatments.operate(player, h.absolutePos(BED).above(), Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "where there is no bed");
        is(h, operate(h, player, Part.LEFT_LEG), null, "at the bed");
        hurt(player, player.damageSources().cactus(), 1);
        if (Treatments.underWay(player)) wrong.add("being hurt did not stop it");
        is(h, operate(h, player, Part.LEFT_LEG), null, "at the bed again");
        Vec3 at = player.position();
        player.moveTo(at.add(12, 0, 0));
        h.runAtTickTime(3, () -> {
            if (Treatments.underWay(player)) wrong.add("walking off did not stop it");
            is(h, operate(h, player, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "a bed twelve blocks off");
            player.moveTo(at);
            is(h, operate(h, player, Part.LEFT_LEG), null, "back at the bed");
            h.setBlock(BED, Blocks.AIR);
        });
        h.runAtTickTime(6, () -> {
            if (Treatments.underWay(player)) wrong.add("the bed going did not stop it");
            h.setBlock(BED, MedicalItems.SURGERY_BED.get());
            Downed.enter(player, body, player.damageSources().generic());
            is(h, operate(h, player, Part.LEFT_LEG), "apoc_medical.downed.refused", "a downed player");
            h.assertTrue(wrong.isEmpty() && body.disabled(Part.LEFT_LEG), wrong + " " + body);
            leave(player);
            h.succeed();
        });
    }

    private static ServerPlayer atBed(GameTestHelper h) {
        h.setBlock(BED, MedicalItems.SURGERY_BED.get());
        return survivor(h);
    }

    /** Got up from being downed, with the lethal wound. */
    private static Body lethal(ServerPlayer player) {
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        return body;
    }

    /** In a second rather than ten. */
    private static @Nullable Component operate(GameTestHelper h, ServerPlayer player, @Nullable Part part) {
        Component[] refusal = new Component[1];
        MedicalConfig.with(MedicalConfig.SURGERY_SECONDS, 1, () -> refusal[0] = Treatments.operate(player, h.absolutePos(BED), part));
        return refusal[0];
    }

    private static void is(GameTestHelper h, @Nullable Component refusal, @Nullable String key, String what) {
        String found = refusal == null ? null : refusal.getContents() instanceof TranslatableContents t ? t.getKey() : refusal.getString();
        h.assertTrue(java.util.Objects.equals(found, key), "operating on " + what + ": expected " + key + ", got " + found);
    }
}
