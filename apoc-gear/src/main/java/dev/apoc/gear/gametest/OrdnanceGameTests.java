package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.ClaymoreBlock;
import dev.apoc.gear.ordnance.ClaymoreBlockEntity;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.M57DetonatorItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.OrdnanceBlockItem;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.PlacedChargeBlockEntity;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.gear.ordnance.TripwireTrapBlock;
import dev.apoc.gear.ordnance.TripwireTrapBlockEntity;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Deterministic verification & regression suite for Batch 1 tactical ordnance.
 */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class OrdnanceGameTests {
    private static final String ARENA = "gametest/arena";
    private static final Set<Long> NEWLY_FORCED_CHUNKS = new HashSet<>();

    private OrdnanceGameTests() {}

    /** Force-loads only chunks not already force-loaded by GameTestRunner so neighboring tests keep their tickets. */
    private static void prepareArena(GameTestHelper h) {
        synchronized (NEWLY_FORCED_CHUNKS) {
            for (ChunkPos cp : arenaChunks(h)) {
                if (h.getLevel().setChunkForced(cp.x, cp.z, true)) {
                    NEWLY_FORCED_CHUNKS.add(cp.toLong());
                }
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }

    private static void releaseArena(GameTestHelper h) {
        synchronized (NEWLY_FORCED_CHUNKS) {
            for (ChunkPos cp : arenaChunks(h)) {
                if (NEWLY_FORCED_CHUNKS.remove(cp.toLong())) {
                    h.getLevel().setChunkForced(cp.x, cp.z, false);
                }
            }
        }
    }

    private static Set<ChunkPos> arenaChunks(GameTestHelper h) {
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        chunks.add(new ChunkPos(h.absolutePos(new BlockPos(0, 0, 0))));
        chunks.add(new ChunkPos(h.absolutePos(new BlockPos(15, 0, 0))));
        chunks.add(new ChunkPos(h.absolutePos(new BlockPos(0, 0, 15))));
        chunks.add(new ChunkPos(h.absolutePos(new BlockPos(15, 0, 15))));
        return chunks;
    }

    private static ServerPlayer player(GameTestHelper h, double x, double y, double z, float yaw, float pitch) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "og-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        player.moveTo(at.x, at.y, at.z, yaw, pitch);
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.setYBodyRot(yaw);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.closeContainer();
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
            player.server.getPlayerList().remove(player);
        }
    }

    @GameTest(template = ARENA, batch = "ordnance_frag", timeoutTicks = 200)
    public static void fragAndCoverAndGlass(GameTestHelper h) {
        prepareArena(h);
        for (int y = 1; y <= 3; y++) {
            for (int z = 5; z <= 9; z++) h.setBlock(8, y, z, Blocks.STONE);
        }
        h.setBlock(6, 1, 5, Blocks.GLASS_PANE);
        h.setBlock(6, 1, 9, Blocks.OAK_PLANKS);

        // Verify charge-up throw speed scales with hold duration (Item 6).
        ServerPlayer thrower = player(h, 2.5, 1.0, 2.5, 0, 0);
        try {
            int maxUse = Ordnance.M67_GRENADE.get().getUseDuration(Ordnance.M67_GRENADE.toStack(), thrower);
            Ordnance.M67_GRENADE.get().releaseUsing(new ItemStack(Ordnance.M67_GRENADE.get()), h.getLevel(), thrower, maxUse);
            Ordnance.M67_GRENADE.get().releaseUsing(new ItemStack(Ordnance.M67_GRENADE.get()), h.getLevel(), thrower, maxUse - 20);
            List<ThrownOrdnanceEntity> tossed = h.getLevel().getEntitiesOfClass(
                    ThrownOrdnanceEntity.class, AABB.ofSize(thrower.position(), 8, 8, 8));
            h.assertTrue(tossed.size() == 2, "expected 2 test throws from releaseUsing");
            double tapSpeed = tossed.get(0).getDeltaMovement().length();
            double chargedSpeed = tossed.get(1).getDeltaMovement().length();
            h.assertTrue(chargedSpeed > tapSpeed + 0.35,
                    "charged throw speed (" + chargedSpeed + ") should exceed tap throw (" + tapSpeed + ")");
            tossed.forEach(ThrownOrdnanceEntity::discard);
        } finally {
            leave(thrower);
        }

        Husk exposed = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, 1, 7));
        Husk behindWall = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(10, 1, 7));
        float exposedHp = exposed.getHealth();
        float shelteredHp = behindWall.getHealth();

        ThrownOrdnanceEntity vog = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        vog.setItem(Ordnance.VOG25_GRENADE.toStack());
        vog.setFuse(OrdnanceSpec.VOG25.fuseTicks);
        Vec3 blastAt = h.absoluteVec(new Vec3(6.5, 1.3, 6.0));
        vog.setPos(blastAt.x, blastAt.y, blastAt.z);
        h.getLevel().addFreshEntity(vog);

        AtomicBoolean heardNoise = new AtomicBoolean();
        AtomicBoolean sawStrike = new AtomicBoolean();
        Consumer<NoiseEvent> noiseSub = e -> {
            if (e.kind().equals(OrdnanceSpec.VOG25.noiseKind)) heardNoise.set(true);
        };
        Consumer<AreaStrikeEvent> strikeSub = e -> {
            if (e.kind().equals(OrdnanceSpec.VOG25.noiseKind)) sawStrike.set(true);
        };
        NeoForge.EVENT_BUS.addListener(noiseSub);
        NeoForge.EVENT_BUS.addListener(strikeSub);

        AtomicBoolean verifiedEarlyFuse = new AtomicBoolean();
        h.onEachTick(() -> {
            if (vog.isAlive() && vog.ageTicks() < OrdnanceSpec.VOG25.fuseTicks - 2) {
                if (exposed.getHealth() == exposedHp) verifiedEarlyFuse.set(true);
                else h.fail("exposed husk damaged before VOG-25 fuse elapsed");
            }
        });

        h.succeedWhen(() -> {
            h.assertTrue(!vog.isAlive(), "waiting for VOG-25 detonation (age=" + vog.ageTicks() + ")");
            try {
                h.assertTrue(verifiedEarlyFuse.get(), "VOG-25 exploded too early before fuse duration");
                h.assertTrue(exposed.isDeadOrDying() || exposed.getHealth() < exposedHp, "exposed husk unharmed by VOG-25");
                h.assertTrue(behindWall.getHealth() == shelteredHp, "stone wall failed to shield husk behind cover");
                h.assertBlockState(new BlockPos(6, 1, 5), BlockState::isAir, () -> "glass pane should shatter");
                h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(6, 1, 9));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(8, 1, 7));
                h.assertTrue(heardNoise.get(), "NoiseEvent missing for VOG-25");
                h.assertTrue(sawStrike.get(), "AreaStrikeEvent missing for VOG-25");
            } finally {
                NeoForge.EVENT_BUS.unregister(noiseSub);
                NeoForge.EVENT_BUS.unregister(strikeSub);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_rgn", timeoutTicks = 200)
    public static void rgnImpactSafetyAndDetonation(GameTestHelper h) {
        prepareArena(h);
        for (int y = 1; y <= 3; y++) {
            for (int x = 3; x <= 7; x++) h.setBlock(x, y, 5, Blocks.STONE);
        }

        // Low throw hitting wall at age < 12t: must bounce safely and settle on floor without detonating early.
        ThrownOrdnanceEntity closeRgn = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        closeRgn.setItem(Ordnance.RGN_GRENADE.toStack());
        closeRgn.setFuse(OrdnanceSpec.RGN.fuseTicks);
        Vec3 cPos = h.absoluteVec(new Vec3(5.5, 1.15, 4.3));
        closeRgn.setPos(cPos.x, cPos.y, cPos.z);
        closeRgn.setDeltaMovement(0.0, 0.0, 0.35);
        h.getLevel().addFreshEntity(closeRgn);

        // High drop impacting stone floor at age >= 12t: must impact-detonate well before 70t backup fuse.
        ThrownOrdnanceEntity armedRgn = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        armedRgn.setItem(Ordnance.RGN_GRENADE.toStack());
        armedRgn.setFuse(OrdnanceSpec.RGN.fuseTicks);
        Vec3 aPos = h.absoluteVec(new Vec3(11.5, 6.2, 11.5));
        armedRgn.setPos(aPos.x, aPos.y, aPos.z);
        armedRgn.setDeltaMovement(0.0, 0.05, 0.0);
        h.getLevel().addFreshEntity(armedRgn);

        AtomicBoolean sawSettledBeforeDetonate = new AtomicBoolean();
        h.succeedWhen(() -> {
            h.assertTrue(closeRgn.isAlive(), "close bounced RGN must survive past impact arming window");
            if (closeRgn.isSettled() && closeRgn.ageTicks() >= 30) {
                sawSettledBeforeDetonate.set(true);
            }
            h.assertTrue(!armedRgn.isAlive(), "armed RGN should impact-detonate");
            h.assertTrue(armedRgn.ageTicks() < OrdnanceSpec.RGN.fuseTicks - 10,
                    "armed RGN waited for backup fuse instead of impact detonation (age=" + armedRgn.ageTicks() + ")");
            h.assertTrue(sawSettledBeforeDetonate.get(), "waiting for closeRgn to settle on floor (age=" + closeRgn.ageTicks() + ")");
            closeRgn.discard();
            releaseArena(h);
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_incendiary", timeoutTicks = 200)
    public static void molotovAndThermite(GameTestHelper h) {
        prepareArena(h);
        h.setBlock(4, 1, 5, Blocks.OAK_PLANKS);
        h.setBlock(11, 1, 6, Blocks.OAK_FENCE);
        h.setBlock(12, 1, 7, Blocks.STONE);

        Vec3 mPos = h.absoluteVec(new Vec3(4.5, 2.0, 7.5));
        Husk mollyVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(4, 1, 7));
        float mollyStart = mollyVictim.getHealth();
        ThrownOrdnanceEntity molotov = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        molotov.setItem(Ordnance.MOLOTOV.toStack());
        molotov.setPos(mPos.x, mPos.y, mPos.z);
        molotov.setDeltaMovement(0.0, -0.5, 0.0);
        h.getLevel().addFreshEntity(molotov);

        Husk thermVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 8));
        float thermStart = thermVictim.getHealth();
        ThrownOrdnanceEntity thermite = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        thermite.setItem(Ordnance.AN_M14_THERMITE.toStack());
        thermite.setFuse(OrdnanceSpec.THERMITE.fuseTicks);
        Vec3 tPos = h.absoluteVec(new Vec3(11.5, 1.3, 7.5));
        thermite.setPos(tPos.x, tPos.y, tPos.z);
        h.getLevel().addFreshEntity(thermite);

        h.succeedWhen(() -> {
            h.assertTrue(!h.getLevel().getEntitiesOfClass(HazardZoneEntity.class, AABB.ofSize(mPos, 10, 6, 10)).isEmpty(),
                    "Molotov failed to create HazardZoneEntity");
            h.assertTrue(mollyVictim.getHealth() < mollyStart, "Molotov zone did not burn husk");
            h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(4, 1, 5));

            h.assertTrue(thermite.isBurning(), "waiting for AN-M14 thermite ignition");
            h.assertTrue(thermVictim.getHealth() < thermStart, "Thermite did not burn husk");
            h.assertBlockState(new BlockPos(11, 1, 6), BlockState::isAir,
                    () -> "Thermite should melt #apoc:breakable oak fence");
            h.assertBlockPresent(Blocks.STONE, new BlockPos(12, 1, 7));
            releaseArena(h);
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_c2", timeoutTicks = 200)
    public static void c2BreachesWoodenDoorNotUnbreakable(GameTestHelper h) {
        prepareArena(h);
        h.setBlock(5, 1, 6, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(5, 2, 6, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        // Nearby glass window 2m away must NOT be shattered by focused door-breach C2 (Item 10).
        h.setBlock(3, 1, 6, Blocks.GLASS);

        for (int y = 1; y <= 3; y++) {
            for (int x = 10; x <= 12; x++) h.setBlock(x, y, 6, Blocks.BEDROCK);
        }

        Husk behindDoor = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 4));
        Husk behindBedrock = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 5));
        Husk frontOfBedrock = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 8));
        float doorStart = behindDoor.getHealth();
        float behindBedrockStart = behindBedrock.getHealth();
        float frontBedrockStart = frontOfBedrock.getHealth();

        // Keep placer online so C2's block modification check sees an online placer until detonation.
        ServerPlayer p = player(h, 5.5, 1.0, 10.0, 180, 0);
        try {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.C2_CHARGE.get(), 2));
            BlockPos doorAbs = h.absolutePos(new BlockPos(5, 1, 6));
            var doorHit = new BlockHitResult(Vec3.atCenterOf(doorAbs).add(0, 0, 0.5), Direction.SOUTH, doorAbs, false);
            var interaction = p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, doorHit);
            h.assertTrue(interaction.consumesAction(), "C2 placement against closed oak door failed");
            h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 6)).getValue(DoorBlock.OPEN),
                    "door should remain closed when sticking C2");
            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).is(Ordnance.C2_CHARGE_BLOCK.get()),
                    "C2 block not placed on south face of door");

            BlockPos bedAbs = h.absolutePos(new BlockPos(11, 1, 6));
            var bedHit = new BlockHitResult(Vec3.atCenterOf(bedAbs).add(0, 0, 0.5), Direction.SOUTH, bedAbs, false);
            var bedPlace = p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, bedHit);
            h.assertTrue(bedPlace.consumesAction(), "C2 placement against bedrock failed");
            h.assertTrue(h.getBlockState(new BlockPos(11, 1, 7)).is(Ordnance.C2_CHARGE_BLOCK.get()),
                    "C2 block not placed on bedrock");

            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            BlockPos c2DoorAbs = h.absolutePos(new BlockPos(5, 1, 7));
            p.gameMode.useItemOn(p, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(c2DoorAbs), Direction.SOUTH, c2DoorAbs, false));
            BlockPos c2BedAbs = h.absolutePos(new BlockPos(11, 1, 7));
            p.gameMode.useItemOn(p, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(c2BedAbs), Direction.SOUTH, c2BedAbs, false));

            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(C2ChargeBlock.ARMED), "door C2 should be armed");
            h.assertTrue(h.getBlockState(new BlockPos(11, 1, 7)).getValue(C2ChargeBlock.ARMED), "bedrock C2 should be armed");
        } catch (Throwable t) {
            leave(p);
            releaseArena(h);
            throw t;
        }

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(5, 1, 7), BlockState::isAir, () -> "waiting for door C2 detonation");
            h.assertBlockState(new BlockPos(11, 1, 7), BlockState::isAir, () -> "waiting for bedrock C2 detonation");
            try {
                h.assertBlockState(new BlockPos(5, 1, 6), BlockState::isAir, () -> "lower oak door half should be breached");
                h.assertBlockState(new BlockPos(5, 2, 6), BlockState::isAir, () -> "upper oak door half should be breached");
                h.assertBlockPresent(Blocks.GLASS, new BlockPos(3, 1, 6));
                h.assertTrue(behindDoor.getHealth() < doorStart, "husk behind breached door should take breach damage");
                h.assertTrue(!behindDoor.getActiveEffects().isEmpty(), "husk behind door should receive stun");

                h.assertBlockPresent(Blocks.BEDROCK, new BlockPos(11, 1, 6));
                h.assertTrue(frontOfBedrock.getHealth() < frontBedrockStart,
                        "bedrock C2 actually fired: front husk should take backblast damage");
                h.assertTrue(behindBedrock.getHealth() == behindBedrockStart,
                        "C2 must not damage husk behind unbroken bedrock wall");
            } finally {
                leave(p);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_c4_m57", timeoutTicks = 200)
    public static void c4AndM57DetonatorOwnership(GameTestHelper h) {
        prepareArena(h);
        h.setBlock(6, 1, 6, Blocks.OAK_FENCE);
        h.setBlock(7, 1, 6, Blocks.GLASS);
        // Glass 4.0m east of C4 at (10,1,7): must survive since C4 demolition radius is 3.5m (Item 10).
        h.setBlock(10, 1, 7, Blocks.GLASS);
        h.setBlock(6, 1, 8, Blocks.STONE);

        ServerPlayer owner = player(h, 5.5, 1.0, 9.0, 180, 0);
        ServerPlayer stranger = player(h, 9.5, 1.0, 9.0, 180, 0);
        try {
            BlockPos placeAt = h.absolutePos(new BlockPos(6, 1, 7));
            BlockPos floorTarget = h.absolutePos(new BlockPos(6, 0, 7));
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.C4_CHARGE.get(), 1));
            owner.gameMode.useItemOn(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(floorTarget).add(0, 0.5, 0), Direction.UP, floorTarget, false));
            h.assertTrue(h.getBlockState(new BlockPos(6, 1, 7)).is(Ordnance.C4_CHARGE_BLOCK.get()),
                    "C4 should sit on stone floor");
            h.assertTrue(owner.getInventory().countItem(Ordnance.C4_CHARGE.get()) == 0,
                    "C4 should be consumed when placed");

            // Retrieve it via sneak + empty-hand click -> 1 refunded back to owner.
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            owner.setShiftKeyDown(true);
            owner.gameMode.useItemOn(owner, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(placeAt), Direction.UP, placeAt, false));
            owner.setShiftKeyDown(false);
            h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "sneak-retrieving C4 should remove block");
            h.assertTrue(owner.getInventory().countItem(Ordnance.C4_CHARGE.get()) == 1, "C4 refund missing");

            // Also verify OrdnanceBlockItem uses item.apoc_gear.<id>.desc (Item 12).
            h.assertTrue(((OrdnanceBlockItem) Ordnance.C4_CHARGE.get()).descriptionKey()
                    .equals("item.apoc_gear.c4_charge.desc"), "OrdnanceBlockItem description key mismatch");

            var rePlace = owner.gameMode.useItemOn(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(floorTarget).add(0, 0.5, 0), Direction.UP, floorTarget, false));
            h.assertTrue(rePlace.consumesAction(), "failed to re-place refunded C4");

            stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M57_DETONATOR.get()));
            stranger.gameMode.useItem(stranger, h.getLevel(), stranger.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(!h.getBlockState(new BlockPos(6, 1, 7)).getValue(C4ChargeBlock.ARMED),
                    "stranger M57 armed someone else's C4");

            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M57_DETONATOR.get()));
            owner.gameMode.useItem(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(h.getBlockState(new BlockPos(6, 1, 7)).getValue(C4ChargeBlock.ARMED),
                    "owner M57 failed to arm C4");
        } catch (Throwable t) {
            leave(owner);
            leave(stranger);
            releaseArena(h);
            throw t;
        } finally {
            leave(stranger);
        }

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "waiting for M57 C4 detonation");
            try {
                h.assertBlockState(new BlockPos(6, 1, 6), BlockState::isAir, () -> "C4 should break #apoc:breakable oak fence");
                h.assertBlockState(new BlockPos(7, 1, 6), BlockState::isAir, () -> "C4 should shatter glass within 3.5m");
                h.assertBlockPresent(Blocks.GLASS, new BlockPos(10, 1, 7));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 1, 8));
            } finally {
                leave(owner);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_offline_protect", timeoutTicks = 200)
    public static void offlinePlacerCannotBreakProtectedBlocksOnDelayedDetonation(GameTestHelper h) {
        prepareArena(h);
        // Breakable oak fence at (6,1,6); timed C2 placed & armed against it by a player who immediately disconnects.
        h.setBlock(6, 1, 6, Blocks.OAK_FENCE);
        Husk bystander = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, 1, 8));
        float hpBefore = bystander.getHealth();

        ServerPlayer offlinePlacer = player(h, 8.5, 1.0, 9.0, 180, 0);
        try {
            offlinePlacer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.C2_CHARGE.get()));
            BlockPos fenceAbs = h.absolutePos(new BlockPos(6, 1, 6));
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(fenceAbs).add(0, 0, 0.5), Direction.SOUTH, fenceAbs, false);
            var placed = offlinePlacer.gameMode.useItemOn(offlinePlacer, h.getLevel(), offlinePlacer.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(placed.consumesAction(), "failed placing C2 on fence");
            BlockPos c2Abs = h.absolutePos(new BlockPos(6, 1, 7));
            offlinePlacer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            offlinePlacer.gameMode.useItemOn(offlinePlacer, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(c2Abs), Direction.SOUTH, c2Abs, false));
            h.assertTrue(h.getBlockState(new BlockPos(6, 1, 7)).getValue(C2ChargeBlock.ARMED), "C2 should arm");
        } finally {
            leave(offlinePlacer);
        }

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "waiting for offline-armed C2 detonation");
            try {
                h.assertBlockPresent(Blocks.OAK_FENCE, new BlockPos(6, 1, 6));
                h.assertTrue(bystander.getHealth() < hpBefore, "delayed C2 should still deal entity damage");
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_claymore", timeoutTicks = 200)
    public static void claymoreDirectionalConeAndTriggeredDisarmVeto(GameTestHelper h) {
        prepareArena(h);
        h.setBlock(7, 1, 8, Ordnance.CLAYMORE_BLOCK.get().defaultBlockState().setValue(ClaymoreBlock.FACING, Direction.NORTH));

        Husk behind = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 10));
        float behindHp = behind.getHealth();
        Husk front = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 6));

        ServerPlayer behindDisarmer = player(h, 7.5, 1.0, 9.5, 0, 0);
        AtomicBoolean testedTriggeredVeto = new AtomicBoolean();
        AtomicBoolean verifiedEarlyArmingDelay = new AtomicBoolean();

        h.onEachTick(() -> {
            if (h.getBlockState(new BlockPos(7, 1, 8)).is(Ordnance.CLAYMORE_BLOCK.get())
                    && h.getBlockEntity(new BlockPos(7, 1, 8)) instanceof ClaymoreBlockEntity be) {
                if (!be.isArmed()) {
                    verifiedEarlyArmingDelay.set(true);
                } else if (be.isTriggered() && !testedTriggeredVeto.get()) {
                    testedTriggeredVeto.set(true);
                    behindDisarmer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    behindDisarmer.setShiftKeyDown(true);
                    BlockPos cPos = h.absolutePos(new BlockPos(7, 1, 8));
                    behindDisarmer.gameMode.useItemOn(behindDisarmer, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(cPos), Direction.SOUTH, cPos, false));
                    behindDisarmer.setShiftKeyDown(false);
                    h.assertTrue(behindDisarmer.getInventory().countItem(Ordnance.CLAYMORE.get()) == 0,
                            "triggered Claymore must NOT allow sneak-disarm refund");
                }
            }
        });

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(7, 1, 8), BlockState::isAir, () -> "waiting for Claymore detonation");
            try {
                h.assertTrue(verifiedEarlyArmingDelay.get(), "Claymore must respect 30t arming delay");
                h.assertTrue(testedTriggeredVeto.get(), "triggered disarm veto check did not execute");
                h.assertTrue(front.isDeadOrDying() || front.getHealth() < 10.0F,
                        "front husk should take lethal directional shrapnel");
                h.assertTrue(behind.getHealth() == behindHp,
                        "husk 2m behind Claymore should take zero blast damage");
            } finally {
                leave(behindDisarmer);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_tripwire", timeoutTicks = 200)
    public static void tripwireConnectsAndActivatesThrowable(GameTestHelper h) {
        prepareArena(h);
        ServerPlayer placer = player(h, 6.5, 1.0, 9.0, 180, 0);
        try {
            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.TRIPWIRE_TRAP.get(), 4));
            for (int x = 5; x <= 7; x++) {
                BlockPos belowAbs = h.absolutePos(new BlockPos(x, 0, 7));
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(belowAbs).add(0, 0.5, 0), Direction.UP, belowAbs, false);
                placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            }

            BlockState west = h.getBlockState(new BlockPos(5, 1, 7));
            BlockState mid = h.getBlockState(new BlockPos(6, 1, 7));
            BlockState east = h.getBlockState(new BlockPos(7, 1, 7));
            h.assertTrue(west.is(Ordnance.TRIPWIRE_TRAP_BLOCK.get()) && west.getValue(TripwireTrapBlock.AXIS) == Direction.Axis.X,
                    "west wire missing");
            h.assertTrue(!west.getValue(TripwireTrapBlock.NEG) && west.getValue(TripwireTrapBlock.POS), "west connection mismatch");
            h.assertTrue(mid.getValue(TripwireTrapBlock.NEG) && mid.getValue(TripwireTrapBlock.POS), "middle connection mismatch");
            h.assertTrue(east.getValue(TripwireTrapBlock.NEG) && !east.getValue(TripwireTrapBlock.POS), "east connection mismatch");

            // Non-activatable item (Item 4) must NOT mount onto tripwire.
            BlockPos westAbs = h.absolutePos(new BlockPos(5, 1, 7));
            BlockHitResult westHit = new BlockHitResult(Vec3.atCenterOf(westAbs), Direction.UP, westAbs, false);
            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
            h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED),
                    "non-throwable apple must not mount");

            // Mount VOG-25, verify non-sneaking click while holding APPLE does NOT unload (Item 5).
            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.VOG25_GRENADE.get()));
            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED), "west segment should load");

            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
            placer.setShiftKeyDown(false);
            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED),
                    "holding apple without sneaking must not unload tripwire");

            // Sneak empty-hand unhook -> refund -> remount.
            placer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            placer.setShiftKeyDown(true);
            placer.gameMode.useItemOn(placer, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, westHit);
            placer.setShiftKeyDown(false);
            h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED), "unhook should clear LOADED");
            h.assertTrue(placer.getInventory().countItem(Ordnance.VOG25_GRENADE.get()) == 1, "unhook should refund VOG-25");

            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED), "remount failed");

            // Separate wire at (11,1,11): load M67 then break floor support beneath -> must NOT duplicate wire (Item 1).
            BlockPos suppAbs = h.absolutePos(new BlockPos(11, 0, 11));
            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.TRIPWIRE_TRAP.get()));
            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(suppAbs).add(0, 0.5, 0), Direction.UP, suppAbs, false));
            placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M67_GRENADE.get()));
            BlockPos w2Abs = h.absolutePos(new BlockPos(11, 1, 11));
            placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(w2Abs), Direction.UP, w2Abs, false));
            h.getLevel().destroyBlock(suppAbs, false);
            h.assertBlockState(new BlockPos(11, 1, 11), BlockState::isAir,
                    () -> "breaking support under loaded tripwire must remove tripwire cleanly without duplicating");
            List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(Vec3.atCenterOf(w2Abs), 4, 4, 4));
            long m67Count = drops.stream().filter(d -> d.getItem().is(Ordnance.M67_GRENADE.get())).mapToInt(d -> d.getItem().getCount()).sum();
            h.assertTrue(m67Count == 1, "breaking loaded tripwire should drop 1 mounted M67, got " + m67Count);
        } catch (Throwable t) {
            leave(placer);
            releaseArena(h);
            throw t;
        }

        // Fallback drop wire at (11,1,4) forced with non-activatable item -> must drop intact on trip (Item 4).
        h.setBlock(11, 1, 4, Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState().setValue(TripwireTrapBlock.LOADED, true));
        if (h.getBlockEntity(new BlockPos(11, 1, 4)) instanceof TripwireTrapBlockEntity fallbackBe) {
            fallbackBe.setPayload(new ItemStack(Items.APPLE), OrdnanceBlast.OrdnanceOwner.NONE, 0);
        }

        Husk nearGrenade = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(4, 1, 7));
        float hpBefore = nearGrenade.getHealth();
        Husk highJumper = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 7));
        highJumper.moveTo(h.absoluteVec(new Vec3(7.5, 1.45, 7.5)));

        AtomicBoolean spawnedGroundTripper = new AtomicBoolean();
        AtomicBoolean triggeredFallback = new AtomicBoolean();
        h.onEachTick(() -> {
            if (!spawnedGroundTripper.get()
                    && h.getBlockState(new BlockPos(5, 1, 7)).is(Ordnance.TRIPWIRE_TRAP_BLOCK.get())
                    && h.getBlockEntity(new BlockPos(5, 1, 7)) instanceof TripwireTrapBlockEntity westBe
                    && !westBe.isInGrace()) {
                // Before spawning ground tripper, jumper above wire bounds (y=1.45) must NOT have sprung the wire (Item 11).
                spawnedGroundTripper.set(true);
                h.assertTrue(h.getBlockState(new BlockPos(7, 1, 7)).is(Ordnance.TRIPWIRE_TRAP_BLOCK.get()),
                        "entity above wire shape should not spring tripwire");
                highJumper.discard();
                h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 7));
            }
            if (!triggeredFallback.getAndSet(true)) {
                h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 4));
            }
        });

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(5, 1, 7), BlockState::isAir, () -> "west wire should spring");
            h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "middle wire should spring");
            h.assertBlockState(new BlockPos(7, 1, 7), BlockState::isAir, () -> "east wire should spring");
            h.assertBlockState(new BlockPos(11, 1, 4), BlockState::isAir, () -> "fallback wire should spring");
            h.assertTrue(nearGrenade.isDeadOrDying() || nearGrenade.getHealth() < hpBefore,
                    "waiting for tripped VOG-25 detonation to injure victim");
            Vec3 fbCenter = h.absoluteVec(new Vec3(11.5, 1.2, 4.5));
            List<ItemEntity> fbDrops = h.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(fbCenter, 3, 3, 3));
            h.assertTrue(fbDrops.stream().anyMatch(d -> d.getItem().is(Items.APPLE)),
                    "non-activatable payload must drop cleanly instead of vanishing");
            leave(placer);
            releaseArena(h);
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_veto", timeoutTicks = 120)
    public static void actionEventVeto(GameTestHelper h) {
        prepareArena(h);
        Consumer<PlayerActionEvent> veto = event -> {
            if (event.action().equals(ThrowableOrdnanceItem.ACTION_USE_ORDNANCE)
                    || event.action().equals(M57DetonatorItem.ACTION_DETONATE)) {
                event.deny(Component.literal("test veto"));
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        ServerPlayer p = player(h, 5.5, 1.0, 5.5, 0, 0);
        try {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M67_GRENADE.get()));
            var throwRes = p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(!throwRes.consumesAction(), "vetoed grenade throw should fail");

            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M57_DETONATOR.get()));
            var detRes = p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(!detRes.consumesAction(), "vetoed M57 detonator should fail");
            h.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            leave(p);
            releaseArena(h);
        }
    }
}
