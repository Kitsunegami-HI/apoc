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
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.drug.SurgeryBedSeat;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Surgery (#135): the kit, anywhere, and the bed, and lying on it. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class SurgeryGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation KIT = ApocMedical.id("surgery_kit");

    /** A kit takes a part's fracture and heavy bleeding off at once, splinted or not, and leaves what it is not for. */
    @GameTest(template = EMPTY)
    public static void kitOnAPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 0, "a kit with nothing to operate on was spent");
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        body.wound(Part.LEFT_LEG, Injuries.FRACTURE).setTreated(true);
        body.addWound(Part.LEFT_LEG, Injuries.BURN, 1);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 0.5f);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).keySet().equals(java.util.Set.of(Injuries.BURN)), "the left leg should be left with a burn: " + body);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null && kit.getDamageValue() == 1, "one kit did two parts: " + body);
        kit.setDamageValue(kit.getMaxDamage() - 1);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.RIGHT_LEG).isEmpty() && kit.isEmpty(), "a second use did not do the right leg or spend the kit: " + body);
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
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.stabilized() && !body.wounds(Part.LEFT_LEG).isEmpty(), "in hand, the lethal wound should come first: " + body);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).isEmpty() && kit.getDamageValue() == 2, "in hand, the leg should come second: " + body);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 2, "a kit on a stopped lethal wound was spent");
        leave(player);
        h.succeed();
    }

    /** On a bed, a disabled part is brought back to a tenth, after its time, and no other. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bedRestoresAPart(GameTestHelper h) {
        ServerPlayer player = lying(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.RIGHT_ARM, 0);
        body.set(Part.ABDOMEN, 1);
        is(h, operate(player, player, Part.ABDOMEN), "apoc_medical.surgery.nothing_here", "an abdomen that still works");
        is(h, operate(player, player, Part.HEAD), "apoc_medical.surgery.nothing_here", "the head");
        is(h, operate(player, player, null), "apoc_medical.surgery.nothing_here", "no part");
        is(h, operate(player, player, Part.LEFT_LEG), null, "the disabled leg");
        h.runAtTickTime(15, () -> h.assertTrue(body.disabled(Part.LEFT_LEG) && Treatments.underWay(player), "the surgery was over before its time"));
        h.runAtTickTime(25, () -> {
            h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && body.heavy(Part.LEFT_LEG), "the leg should be back to a tenth: " + body);
            h.assertTrue(body.disabled(Part.RIGHT_ARM), "the arm was operated on too: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** On a bed the lethal wound is ended, leaving the chest at least a tenth. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bedEndsTheLethalWound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        bed(h);
        lie(h, player, FOOT);
        body.setLethalTicks(200);
        is(h, operate(player, player, Part.CHEST), null, "the chest of a lethal wound");
        h.runAtTickTime(25, () -> {
            h.assertTrue(!body.lethal() && body.fraction(Part.CHEST) >= 0.1f, "the lethal wound should be over, with a tenth of the chest: " + body);
            is(h, operate(player, player, Part.CHEST), "apoc_medical.surgery.nothing_here", "the chest again");
            leave(player);
            h.succeed();
        });
    }

    /** Surgery is for someone lying on a bed, and stops if they get up, or whoever operates is hurt. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void surgeryNeedsTheBed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        bed(h);
        is(h, operate(player, player, Part.LEFT_LEG), "apoc_medical.surgery.no_bed", "someone beside a bed");
        lie(h, player, FOOT);
        is(h, operate(player, player, Part.LEFT_LEG), null, "someone on it");
        hurt(player, player.damageSources().cactus(), 1);
        h.assertFalse(Treatments.underWay(player), "being hurt did not stop it");
        is(h, operate(player, player, Part.LEFT_LEG), null, "someone on it, again");
        player.stopRiding();
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(player), "getting up did not stop it");
            h.assertTrue(body.disabled(Part.LEFT_LEG), "the leg is back: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** Anyone near operates on whoever lies there, and no longer once either is gone. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void othersOperate(GameTestHelper h) {
        ServerPlayer patient = lying(h), medic = survivor(h);
        Body body = Bodies.of(patient);
        body.set(Part.LEFT_LEG, 0);
        Vec3 near = medic.position();
        is(h, operate(medic, patient, Part.LEFT_LEG), null, "someone else");
        medic.moveTo(near.add(8, 0, 0));
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(medic), "walking off did not stop it");
            is(h, operate(medic, patient, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "someone eight blocks off");
            medic.moveTo(near);
            is(h, operate(medic, patient, Part.LEFT_LEG), null, "someone else, back again");
        });
        h.runAtTickTime(30, () -> {
            h.assertTrue(body.fraction(Part.LEFT_LEG) > 0.05f, "the leg was not operated on: " + body);
            leave(patient);
            leave(medic);
            h.succeed();
        });
    }

    /** One at a time lies on a bed, on either half of it, at its head, in the pose for it; getting up puts it off again. */
    @GameTest(template = EMPTY)
    public static void lyingDown(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        bed(h);
        lie(h, one, HEAD);
        tick(one);
        h.assertTrue(Lying.is(one) && one.getPose() == Pose.SLEEPING && !one.isSleeping(), "not lying: " + one.getPose());
        Vec3 at = h.absoluteVec(new Vec3(HEAD.getX() + 0.5, HEAD.getY() + 0.6875, HEAD.getZ() + 0.5));
        h.assertTrue(one.position().distanceTo(at) < 0.01, "lying at " + one.position() + ", not " + at);
        h.assertTrue(one.getBedOrientation() == Direction.SOUTH, "lying the wrong way: " + one.getBedOrientation());
        lie(h, two, FOOT);
        h.assertFalse(Lying.is(two), "two on one bed");
        one.stopRiding();
        tick(one);
        h.assertTrue(one.getPose() == Pose.STANDING && one.getForcedPose() == null, "up, and still lying: " + one.getPose());
        lie(h, two, FOOT);
        h.assertTrue(Lying.is(two), "the bed was not free again");
        leave(one);
        leave(two);
        h.succeed();
    }

    /** Going down, being moved, sneaking, dying and the bed's going all end it, and nothing is left behind. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void gettingUp(GameTestHelper h) {
        ServerPlayer downed = survivor(h), moved = survivor(h), sent = survivor(h), sneaking = survivor(h), dying = survivor(h), bedless = survivor(h);
        bed(h);
        lie(h, downed, FOOT);
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        h.assertFalse(Lying.is(downed), "down, and still lying");
        lie(h, downed, FOOT);
        h.assertFalse(Lying.is(downed), "a downed player lay down");
        lie(h, moved, FOOT);
        h.assertTrue(Lying.is(moved), "the bed was not free");
        moved.teleportTo(h.getLevel(), moved.getX() + 2, moved.getY(), moved.getZ(), 0, 0);
        h.assertFalse(Lying.is(moved), "moved, and still lying");
        lie(h, sneaking, FOOT);
        sneaking.setShiftKeyDown(true);
        h.runAtTickTime(4, () -> {
            h.assertFalse(Lying.is(sneaking), "sneaking, and still lying");
            lie(h, sent, FOOT);
            // As some mods do, leaving them on what they ride.
            sent.teleportTo(sent.getX() + 2, sent.getY(), sent.getZ());
        });
        Vec3 bedside = h.absoluteVec(new Vec3(HEAD.getX() + 2.5, HEAD.getY() + 0.6875, HEAD.getZ() + 0.5));
        h.runAtTickTime(8, () -> {
            h.assertTrue(!Lying.is(sent) && sent.position().distanceTo(bedside) < 0.1, "sent off, and still lying, or brought back: " + sent.position());
            lie(h, dying, FOOT);
            hurt(dying, dying.damageSources().genericKill(), Float.MAX_VALUE);
        });
        h.runAtTickTime(12, () -> {
            h.assertFalse(Lying.is(dying), "dead, and still lying");
            lie(h, bedless, FOOT);
            h.assertTrue(Lying.is(bedless), "the bed was not free");
            h.setBlock(FOOT, Blocks.AIR);
        });
        h.runAtTickTime(16, () -> {
            h.assertBlockPresent(Blocks.AIR, HEAD);
            h.assertFalse(Lying.is(bedless), "the bed gone, and still lying");
            h.assertTrue(h.getLevel().getEntitiesOfClass(SurgeryBedSeat.class, h.getBounds()).isEmpty(), "a seat was left behind");
            for (ServerPlayer p : List.of(downed, moved, sent, sneaking, dying, bedless)) leave(p);
            h.succeed();
        });
    }

    /** The bed is placed as two blocks, goes as two, and drops itself once, whichever is broken; one block of old still works. */
    @GameTest(template = EMPTY)
    public static void twoBlocks(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        BlockPos foot = new BlockPos(1, 1, 0), head = new BlockPos(1, 1, 1);
        h.setBlock(new BlockPos(1, 0, 0), Blocks.STONE);
        for (BlockPos broken : List.of(foot, head)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.SURGERY_BED_ITEM.get()));
            click(h, player, new BlockPos(1, 0, 0));
            h.assertBlockProperty(foot, SurgeryBedBlock.PART, BedPart.FOOT);
            h.assertBlockProperty(head, SurgeryBedBlock.PART, BedPart.HEAD);
            h.assertBlockProperty(head, SurgeryBedBlock.FACING, Direction.SOUTH);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            player.gameMode.destroyBlock(h.absolutePos(broken));
            h.assertBlockPresent(Blocks.AIR, foot);
            h.assertBlockPresent(Blocks.AIR, head);
            List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
            h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(MedicalItems.SURGERY_BED_ITEM), "broken at " + broken + ", it dropped " + drops);
            drops.forEach(ItemEntity::discard);
        }
        h.setBlock(HEAD, MedicalItems.SURGERY_BED.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        lie(h, player, HEAD);
        h.assertTrue(Lying.is(player), "a bed of one block could not be lain on");
        leave(player);
        h.succeed();
    }

    /** Lying on a bed, parts recover three times as fast, for the same food; heavily hurt ones still only to half. */
    @GameTest(template = EMPTY, timeoutTicks = 150)
    public static void recoveringOnABed(GameTestHelper h) {
        ServerPlayer lying = lying(h), standing = survivor(h);
        for (ServerPlayer p : List.of(lying, standing)) {
            Body body = Bodies.of(p);
            for (Part part : Part.ALL) body.set(part, body.max(part) * (part == Part.LEFT_LEG ? 0.49f : 0.6f));
            Bodies.apply(p, body);
            p.getFoodData().setFoodLevel(20);
            p.getFoodData().setSaturation(0);
        }
        float before = Bodies.of(standing).total();
        h.runAtTickTime(85, () -> {
            float stood = Bodies.of(standing).total() - before, lay = Bodies.of(lying).total() - before;
            h.assertTrue(stood > 0 && Math.abs(lay / stood - 3) < 0.1f, "recovered " + lay + " lying and " + stood + " standing");
            h.assertTrue(lying.getFoodData().getExhaustionLevel() == standing.getFoodData().getExhaustionLevel(), "at a different cost");
            h.assertTrue(Math.abs(Bodies.of(lying).fraction(Part.LEFT_LEG) - 0.5f) < 1e-3f, "a heavily hurt leg should recover to half: " + Bodies.of(lying));
            leave(lying);
            leave(standing);
            h.succeed();
        });
    }

    private static final BlockPos FOOT = new BlockPos(0, 1, 0), HEAD = new BlockPos(0, 1, 1);

    /** A bed in the corner, its head to the south. */
    static void bed(GameTestHelper h) {
        BlockState bed = MedicalItems.SURGERY_BED.get().defaultBlockState().setValue(SurgeryBedBlock.FACING, Direction.SOUTH);
        h.setBlock(FOOT, bed.setValue(SurgeryBedBlock.PART, BedPart.FOOT));
        h.setBlock(HEAD, bed.setValue(SurgeryBedBlock.PART, BedPart.HEAD));
    }

    /** Uses the block at {@code pos}, as a player does who lies down on it. */
    private static void lie(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        click(h, player, pos);
    }

    private static void click(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false);
        if (!NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, at, hit)).isCanceled()) {
            player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }
    }

    /** A player on a bed. */
    static ServerPlayer lying(GameTestHelper h) {
        bed(h);
        ServerPlayer player = survivor(h);
        lie(h, player, FOOT);
        return player;
    }

    private static void tick(ServerPlayer player) {
        player.tickCount++;
        player.doTick();
    }

    /** Got up from being downed, with the lethal wound. */
    private static Body lethal(ServerPlayer player) {
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        return body;
    }

    /** In a second rather than ten. */
    static @Nullable Component operate(ServerPlayer user, ServerPlayer patient, @Nullable Part part) {
        Component[] refusal = new Component[1];
        MedicalConfig.with(MedicalConfig.SURGERY_SECONDS, 1, () -> refusal[0] = Treatments.operate(user, patient.getId(), part));
        return refusal[0];
    }

    private static void is(GameTestHelper h, @Nullable Component refusal, @Nullable String key, String what) {
        String found = refusal == null ? null : refusal.getContents() instanceof TranslatableContents t ? t.getKey() : refusal.getString();
        h.assertTrue(java.util.Objects.equals(found, key), "operating on " + what + ": expected " + key + ", got " + found);
    }
}
