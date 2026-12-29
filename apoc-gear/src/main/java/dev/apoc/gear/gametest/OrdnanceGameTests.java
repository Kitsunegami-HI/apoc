package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.fx.Smokes;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ordnance.ActiveCharges;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.ClaymoreBlock;
import dev.apoc.gear.ordnance.ClaymoreBlockEntity;
import dev.apoc.gear.ordnance.GlowStickBlockEntity;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.M57DetonatorItem;
import dev.apoc.gear.ordnance.OptiwandItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.OrdnanceBlockItem;
import dev.apoc.gear.ordnance.OrdnanceDamage;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.PlacedChargeBlockEntity;
import dev.apoc.gear.ordnance.RangefinderItem;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.gear.ordnance.ThrownGlowStickEntity;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.gear.ordnance.TripwireTrapBlock;
import dev.apoc.gear.ordnance.TripwireTrapBlockEntity;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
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
            if (!vog.isAlive() && vog.ageTicks() < OrdnanceSpec.VOG25.fuseTicks) {
                h.fail("VOG-25 detonated prematurely at age=" + vog.ageTicks());
            }
            if (vog.isAlive() && vog.ageTicks() < OrdnanceSpec.VOG25.fuseTicks - 2) {
                if (exposed.getHealth() == exposedHp) verifiedEarlyFuse.set(true);
                else h.fail("exposed husk damaged before VOG-25 fuse elapsed");
            }
        });

        h.succeedWhen(() -> {
            h.assertTrue(!vog.isAlive(), "waiting for VOG-25 detonation (age=" + vog.ageTicks() + ")");
            try {
                h.assertTrue(vog.ageTicks() >= OrdnanceSpec.VOG25.fuseTicks,
                        "VOG-25 detonated before fuse elapsed (age=" + vog.ageTicks() + ")");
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

        AtomicBoolean sawBounceBeforeArm = new AtomicBoolean();
        AtomicBoolean sawSettledBeforeDetonate = new AtomicBoolean();
        h.onEachTick(() -> {
            if (closeRgn.isAlive() && closeRgn.ageTicks() < OrdnanceSpec.RGN.impactArmTicks
                    && closeRgn.getDeltaMovement().z < -0.02) {
                sawBounceBeforeArm.set(true);
            }
            if (!armedRgn.isAlive() && armedRgn.ageTicks() < OrdnanceSpec.RGN.impactArmTicks) {
                h.fail("armed RGN detonated before impact arming delay (age=" + armedRgn.ageTicks() + ")");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(closeRgn.isAlive(), "close bounced RGN must survive past impact arming window");
            if (closeRgn.isSettled() && closeRgn.ageTicks() >= 30) {
                sawSettledBeforeDetonate.set(true);
            }
            h.assertTrue(!armedRgn.isAlive(), "armed RGN should impact-detonate");
            h.assertTrue(armedRgn.ageTicks() >= OrdnanceSpec.RGN.impactArmTicks,
                    "armed RGN detonated before arming window (age=" + armedRgn.ageTicks() + ")");
            h.assertTrue(armedRgn.ageTicks() < OrdnanceSpec.RGN.fuseTicks - 10,
                    "armed RGN waited for backup fuse instead of impact detonation (age=" + armedRgn.ageTicks() + ")");
            h.assertTrue(armedRgn.getY() <= h.absoluteVec(new Vec3(0, 1.8, 0)).y,
                    "armed RGN detonated mid-air instead of ground impact (y=" + armedRgn.getY() + ")");
            h.assertTrue(sawBounceBeforeArm.get(), "closeRgn did not rebound off wall as expected");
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

    @GameTest(template = ARENA, batch = "ordnance_stale_m57")
    public static void stalePositionsCannotTriggerReplacements(GameTestHelper h) {
        prepareArena(h);
        ServerPlayer player = player(h, 5.5, 1.0, 9.0, 180, 0);
        ServerLevel level = h.getLevel();
        try {
            h.setBlock(6, 1, 7, Ordnance.C4_CHARGE_BLOCK.get().defaultBlockState().setValue(C4ChargeBlock.FACING, Direction.UP));
            h.setBlock(8, 1, 7, Ordnance.CLAYMORE_BLOCK.get());
            BlockPos a = h.absolutePos(new BlockPos(6, 1, 7));
            BlockPos b = h.absolutePos(new BlockPos(8, 1, 7));
            var charge = (PlacedChargeBlockEntity) level.getBlockEntity(a);
            var mine = (ClaymoreBlockEntity) level.getBlockEntity(b);
            charge.setOwner(new OrdnanceBlast.OrdnanceOwner(UUID.randomUUID(), true));
            // Both positions used to belong to the player. One is now another player's, the other unowned.
            UUID id = player.getUUID();
            ActiveCharges.track(id, level, a);
            ActiveCharges.track(id, level, b);
            h.assertTrue(ActiveCharges.inLevel(id, level).size() == 2, "missing stale candidates");
            h.assertTrue(M57DetonatorItem.detonateOwned(level, player) == 0, "accepted a stale position");
            h.assertTrue(!charge.isArmed() && !mine.isTriggered(), "replacement was triggered");
            charge.setOwner(OrdnanceBlast.OrdnanceOwner.of(player));
            mine.setOwner(OrdnanceBlast.OrdnanceOwner.of(player));
            h.assertTrue(M57DetonatorItem.detonateOwned(level, player) == 2, "owner cannot trigger both devices");
            h.assertTrue(charge.isArmed() && mine.isTriggered(), "owner's devices unchanged");
            h.succeed();
        } finally {
            leave(player);
            releaseArena(h);
        }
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
                // On the floor it blows a 3 x 3 hole into the stone floor under it (the owner is online and allowed).
                for (int x = 5; x <= 7; x++) {
                    for (int z = 6; z <= 8; z++) {
                        BlockPos floor = new BlockPos(x, 0, z);
                        h.assertBlockState(floor, BlockState::isAir, () -> "C4 should blow the stone floor at " + floor);
                    }
                }
                h.assertBlockPresent(Blocks.STONE, new BlockPos(4, 0, 7));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 0, 9));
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
        float frontStartHp = front.getHealth();

        // Second Claymore atop a breakable oak plank support: breaking support once triggered must not drop item or cancel blast.
        h.setBlock(12, 1, 8, Blocks.OAK_PLANKS);
        h.setBlock(12, 1, 6, Blocks.STONE);
        h.setBlock(12, 2, 8, Ordnance.CLAYMORE_BLOCK.get().defaultBlockState().setValue(ClaymoreBlock.FACING, Direction.NORTH));
        Husk front2 = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(12, 2, 6));

        ServerPlayer behindDisarmer = player(h, 7.5, 1.0, 9.5, 0, 0);
        AtomicInteger preTriggerTicks = new AtomicInteger();
        AtomicBoolean testedTriggeredVeto = new AtomicBoolean();
        AtomicBoolean brokeTriggeredSupport = new AtomicBoolean();

        h.onEachTick(() -> {
            if (h.getBlockState(new BlockPos(7, 1, 8)).is(Ordnance.CLAYMORE_BLOCK.get())
                    && h.getBlockEntity(new BlockPos(7, 1, 8)) instanceof ClaymoreBlockEntity be) {
                if (!be.isArmed()) {
                    preTriggerTicks.incrementAndGet();
                    if (front.getHealth() < frontStartHp) {
                        h.fail("Claymore damaged front husk during 30t arming delay");
                    }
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
            if (!brokeTriggeredSupport.get()
                    && h.getBlockState(new BlockPos(12, 2, 8)).is(Ordnance.CLAYMORE_BLOCK.get())
                    && h.getBlockEntity(new BlockPos(12, 2, 8)) instanceof ClaymoreBlockEntity be2
                    && be2.isTriggered()) {
                brokeTriggeredSupport.set(true);
                float before = front2.getHealth();
                h.getLevel().destroyBlock(h.absolutePos(new BlockPos(12, 1, 8)), false);
                // The same tick: it went off where it stood, instead of floating until its countdown ran out.
                h.assertBlockState(new BlockPos(12, 2, 8), BlockState::isAir,
                        () -> "triggered Claymore must go off the tick its support goes");
                h.assertTrue(front2.isDeadOrDying() || front2.getHealth() < before,
                        "triggered Claymore must detonate the tick its support goes");
            }
        });

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(7, 1, 8), BlockState::isAir, () -> "waiting for Claymore detonation");
            h.assertBlockState(new BlockPos(12, 2, 8), BlockState::isAir, () -> "waiting for support-broken Claymore detonation");
            try {
                h.assertTrue(preTriggerTicks.get() >= 29,
                        "Claymore must stay unarmed for 30t arming delay (preTriggerTicks=" + preTriggerTicks.get() + ")");
                h.assertTrue(testedTriggeredVeto.get(), "triggered disarm veto check did not execute");
                h.assertTrue(brokeTriggeredSupport.get(), "triggered support break check did not execute");
                h.assertTrue(front.isDeadOrDying() || front.getHealth() < 10.0F,
                        "front husk should take lethal directional shrapnel");
                h.assertTrue(behind.getHealth() == behindHp,
                        "husk 2m behind Claymore should take zero blast damage");
                h.assertTrue(front2.isDeadOrDying() || front2.getHealth() < 10.0F,
                        "triggered Claymore with support broken must still detonate");
                List<ItemEntity> claymoreDrops = h.getLevel().getEntitiesOfClass(
                        ItemEntity.class, AABB.ofSize(h.absoluteVec(new Vec3(12.5, 2.2, 8.5)), 6, 6, 6));
                h.assertTrue(claymoreDrops.stream().noneMatch(d -> d.getItem().is(Ordnance.CLAYMORE.get())),
                        "breaking support under triggered Claymore must NEVER refund claymore item");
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
        Vec3 fbCenter = h.absoluteVec(new Vec3(11.5, 1.2, 4.5));

        AtomicReference<Husk> jumperRef = new AtomicReference<>();
        AtomicInteger hoverTicks = new AtomicInteger();
        AtomicBoolean spawnedGroundTripper = new AtomicBoolean();
        AtomicBoolean triggeredFallback = new AtomicBoolean();
        AtomicBoolean sawFallbackApple = new AtomicBoolean();
        h.onEachTick(() -> {
            if (!spawnedGroundTripper.get()
                    && h.getBlockState(new BlockPos(5, 1, 7)).is(Ordnance.TRIPWIRE_TRAP_BLOCK.get())
                    && h.getBlockEntity(new BlockPos(5, 1, 7)) instanceof TripwireTrapBlockEntity westBe
                    && !westBe.isInGrace()) {
                // Keep a no-gravity husk strictly inside the same block space above the wire VoxelShape for 6 live ticks.
                Husk jumper = jumperRef.get();
                if (jumper == null) {
                    jumper = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 2, 7));
                    jumper.setNoGravity(true);
                    jumper.setDeltaMovement(Vec3.ZERO);
                    jumper.moveTo(h.absoluteVec(new Vec3(7.5, 1.45, 7.5)));
                    jumperRef.set(jumper);
                } else {
                    jumper.setDeltaMovement(Vec3.ZERO);
                    if (hoverTicks.incrementAndGet() >= 6) {
                        h.assertTrue(h.getBlockState(new BlockPos(7, 1, 7)).is(Ordnance.TRIPWIRE_TRAP_BLOCK.get()),
                                "entity hovering above wire shape for 6t must not spring tripwire");
                        jumper.discard();
                        spawnedGroundTripper.set(true);
                        h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 7));
                    }
                }
            }
            if (!triggeredFallback.getAndSet(true)) {
                h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 4));
            }
            if (!sawFallbackApple.get() && h.getBlockState(new BlockPos(11, 1, 4)).isAir()) {
                List<ItemEntity> fbDrops = h.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(fbCenter, 8, 6, 8));
                for (ItemEntity d : fbDrops) {
                    if (d.getItem().is(Items.APPLE)) {
                        sawFallbackApple.set(true);
                        d.discard();
                        break;
                    }
                }
            }
        });

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(5, 1, 7), BlockState::isAir, () -> "west wire should spring");
            h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "middle wire should spring");
            h.assertBlockState(new BlockPos(7, 1, 7), BlockState::isAir, () -> "east wire should spring");
            h.assertBlockState(new BlockPos(11, 1, 4), BlockState::isAir, () -> "fallback wire should spring");
            h.assertTrue(nearGrenade.isDeadOrDying() || nearGrenade.getHealth() < hpBefore,
                    "waiting for tripped VOG-25 detonation to injure victim");
            h.assertTrue(sawFallbackApple.get(),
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

    @GameTest(template = ARENA, batch = "ordnance_flashbang", timeoutTicks = 70)
    public static void flashbangLosFacingAndEyeProtection(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> seenRef = new AtomicReference<>();
        AtomicReference<Husk> walledRef = new AtomicReference<>();
        AtomicReference<Husk> farRef = new AtomicReference<>();

        h.runAtTickTime(2, () -> {
            for (int z = 5; z <= 9; z++) {
                for (int y = 1; y <= 3; y++) {
                    h.setBlock(5, y, z, Blocks.STONE);
                }
            }
            Husk seen = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 2));
            Husk walled = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 2));
            Husk far = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(14, 1, 14));
            seenRef.set(seen);
            walledRef.set(walled);
            farRef.set(far);

            Vec3 flashAt = h.absoluteVec(new Vec3(7.5, 1.25, 7.5));
            ServerPlayer viewer = player(h, 7.5, 1.0, 12.5, 180.0F, 0.0F);
            try {
                viewer.setYRot(180.0F);
                viewer.setYHeadRot(180.0F);
                int facingHold = OrdnanceBlast.computeFlashHoldTicks(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG);
                OrdnanceBlast.StunHit facingStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG, 1.0F);
                viewer.setYRot(90.0F);
                viewer.setYHeadRot(90.0F);
                int sideHold = OrdnanceBlast.computeFlashHoldTicks(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG);
                OrdnanceBlast.StunHit sideStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG, 1.0F);
                viewer.setYRot(0.0F);
                viewer.setYHeadRot(0.0F);
                int awayFarHold = OrdnanceBlast.computeFlashHoldTicks(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG);
                OrdnanceBlast.StunHit awayStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG, 1.0F);

                viewer.setYRot(180.0F);
                viewer.setYHeadRot(180.0F);
                Gear.of(viewer).set(GearSlot.EYES, new ItemStack(ApocGear.TACTICAL_GOGGLES.get()));
                int gogglesHold = OrdnanceBlast.computeFlashHoldTicks(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG);
                OrdnanceBlast.StunHit gogglesStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.M84_FLASHBANG, 1.0F);

                OrdnanceBlast.StunHit zaryaStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.ZARYA3_FLASHBANG, 1.0F);
                OrdnanceBlast.StunHit nineBangStun = OrdnanceBlast.computeStun(viewer, flashAt, OrdnanceSpec.NINE_BANG, 0.85F);
                OrdnanceBlast.StunHit walledStun = OrdnanceBlast.computeStun(
                        viewer, h.absoluteVec(new Vec3(3.5, 1.25, 7.5)), OrdnanceSpec.M84_FLASHBANG, 1.0F);

                h.assertTrue(facingHold > sideHold && sideHold > awayFarHold && awayFarHold == 0,
                        "expected facing > side > away(0) at 5m, got " + facingHold + "/" + sideHold + "/" + awayFarHold);
                h.assertTrue(gogglesHold > 0 && gogglesHold < facingHold,
                        "expected eye protection to shorten flash hold (" + gogglesHold + " vs " + facingHold + ")");
                h.assertTrue(facingStun.active() && facingStun.equals(sideStun) && facingStun.equals(awayStun),
                        "concussion must NOT diminish when facing away: " + facingStun + " / " + sideStun + " / " + awayStun);
                h.assertTrue(facingStun.equals(gogglesStun),
                        "eye protection must NOT diminish acoustic concussion: " + gogglesStun + " vs " + facingStun);
                h.assertTrue(zaryaStun.strength() > facingStun.strength() && facingStun.strength() > nineBangStun.strength()
                                && nineBangStun.active(),
                        "expected Zarya-3 > M84 > 9-Bang concussion strength: "
                                + zaryaStun + " / " + facingStun + " / " + nineBangStun);
                h.assertTrue(zaryaStun.holdTicks() > facingStun.holdTicks() && facingStun.holdTicks() > nineBangStun.holdTicks(),
                        "expected Zarya-3 > M84 > 9-Bang concussion hold ticks");
                h.assertTrue(!walledStun.active(), "solid wall should block stun concussion");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            } finally {
                leave(viewer);
            }

            // Wall at x=2 blocks walled (1,1,2) from flash at (2.5, 1.05, 2.5); far (14,1,14) is ~16.9m (> 12m reach).
            for (int z = 1; z <= 4; z++) {
                for (int y = 1; y <= 3; y++) {
                    h.setBlock(2, y, z, Blocks.STONE);
                }
            }

            ThrownOrdnanceEntity flash = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            flash.setItem(new ItemStack(Ordnance.M84_FLASHBANG.get()));
            flash.setFuse(6);
            Vec3 p = h.absoluteVec(new Vec3(3.5, 1.05, 2.5));
            flash.setPos(p.x, p.y, p.z);
            h.getLevel().addFreshEntity(flash);
        });

        h.runAtTickTime(14, () -> {
            try {
                Husk seen = seenRef.get();
                Husk walled = walledRef.get();
                Husk far = farRef.get();
                h.assertTrue(seen != null && seen.hasEffect(MobEffects.BLINDNESS) && seen.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "open-LOS husk should be blinded and slowed by M84");
                h.assertTrue(seen.getHealth() == seen.getMaxHealth(), "M84 flashbang should deal zero HP damage");
                h.assertTrue(walled != null && !walled.hasEffect(MobEffects.BLINDNESS),
                        "wall-shielded husk should not be blinded");
                h.assertTrue(far != null && !far.hasEffect(MobEffects.BLINDNESS),
                        "far husk beyond 12m radius should not be blinded");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_nine_bang", timeoutTicks = 90)
    public static void nineBangMultiPopPersistence(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<ThrownOrdnanceEntity> bangRef = new AtomicReference<>();
        AtomicReference<Husk> lateVictimRef = new AtomicReference<>();

        h.runAtTickTime(2, () -> {
            ThrownOrdnanceEntity nine = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            nine.setItem(new ItemStack(Ordnance.NINE_BANG.get()));
            nine.setFuse(4);
            Vec3 p = h.absoluteVec(new Vec3(7.5, 1.1, 7.5));
            nine.setPos(p.x, p.y, p.z);
            h.getLevel().addFreshEntity(nine);
            bangRef.set(nine);
        });

        // Spawn a fresh victim well after bang #1 (t=6) to verify later sub-bangs are still firing around t=24-40.
        h.runAtTickTime(20, () -> {
            Husk late = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(9, 1, 7));
            lateVictimRef.set(late);
        });

        h.runAtTickTime(34, () -> {
            try {
                ThrownOrdnanceEntity nine = bangRef.get();
                Husk late = lateVictimRef.get();
                h.assertTrue(nine != null && !nine.isRemoved(), "9-Bang should still be mid-sequence around tick 34");
                h.assertTrue(late != null && late.hasEffect(MobEffects.BLINDNESS),
                        "late target near active 9-Bang should be blinded by follow-up sub-bang");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });

        h.runAtTickTime(65, () -> {
            try {
                ThrownOrdnanceEntity nine = bangRef.get();
                h.assertTrue(nine != null && nine.isRemoved(), "9-Bang should discard after 9 bangs finish");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_stinger", timeoutTicks = 60)
    public static void stingerBluntKnockbackAndSlow(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> victimRef = new AtomicReference<>();
        AtomicReference<Vec3> startPosRef = new AtomicReference<>();
        AtomicReference<Float> startHpRef = new AtomicReference<>(0.0F);

        h.runAtTickTime(2, () -> {
            Husk victim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(9, 1, 7));
            victimRef.set(victim);
            startPosRef.set(victim.position());
            startHpRef.set(victim.getHealth());

            ThrownOrdnanceEntity stinger = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            stinger.setItem(new ItemStack(Ordnance.STINGER_GRENADE.get()));
            stinger.setFuse(5);
            Vec3 p = h.absoluteVec(new Vec3(7.5, 1.1, 7.5));
            stinger.setPos(p.x, p.y, p.z);
            h.getLevel().addFreshEntity(stinger);
        });

        h.runAtTickTime(18, () -> {
            try {
                Husk victim = victimRef.get();
                h.assertTrue(victim != null && victim.isAlive(), "Stinger rubber blast must be non-lethal");
                h.assertTrue(victim.getHealth() < startHpRef.get(), "Stinger should inflict low blunt sting damage");
                h.assertTrue(victim.position().distanceTo(startPosRef.get()) > 0.35,
                        "Stinger should physically push victim outward");
                h.assertTrue(victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && victim.hasEffect(MobEffects.WEAKNESS),
                        "Stinger should apply Slowness and Weakness");
                h.assertTrue(victim.getLastDamageSource() != null && victim.getLastDamageSource().is(OrdnanceDamage.RUBBER_PELLET),
                        "expected RUBBER_PELLET damage type");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_cs_gas", timeoutTicks = 120)
    public static void csGasHurtsUnprotectedAndSpendsGasMaskFilter(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> bareRef = new AtomicReference<>();
        AtomicReference<Husk> maskedRef = new AtomicReference<>();
        AtomicReference<Husk> spentRef = new AtomicReference<>();
        AtomicReference<Float> bareHpRef = new AtomicReference<>(0.0F);
        AtomicReference<Float> maskedHpRef = new AtomicReference<>(0.0F);

        h.runAtTickTime(2, () -> {
            Husk bare = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 7));
            Husk masked = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, 1, 7));
            ItemStack freshMask = new ItemStack(ApocGear.GAS_MASK.get());
            freshMask.setDamageValue(0);
            Gear.of(masked).set(GearSlot.FACE, freshMask);

            Husk spent = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 8));
            ItemStack spentMask = new ItemStack(ApocGear.GAS_MASK.get());
            spentMask.setDamageValue(spentMask.getMaxDamage());
            Gear.of(spent).set(GearSlot.FACE, spentMask);

            bareRef.set(bare);
            maskedRef.set(masked);
            spentRef.set(spent);
            bareHpRef.set(bare.getHealth());
            maskedHpRef.set(masked.getHealth());

            HazardZoneEntity gas = HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(7.5, 1.0, 7.5)), null,
                    HazardZoneEntity.Kind.CS_GAS, 4.5, 90);
            h.getLevel().addFreshEntity(gas);
        });

        h.runAtTickTime(50, () -> {
            try {
                Husk bare = bareRef.get();
                Husk masked = maskedRef.get();
                Husk spent = spentRef.get();
                h.assertTrue(bare != null && bare.getHealth() < bareHpRef.get()
                                && bare.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && bare.hasEffect(MobEffects.WEAKNESS),
                        "unprotected husk in CS gas should take sting damage and debuffs");
                ItemStack maskAfter = Gear.of(masked).get(GearSlot.FACE);
                h.assertTrue(masked.getHealth() == maskedHpRef.get()
                                && !masked.hasEffect(MobEffects.WEAKNESS) && !masked.hasEffect(MobEffects.BLINDNESS),
                        "filtered gas mask should completely protect wearer from CS tear gas");
                h.assertTrue(maskAfter.getDamageValue() > 0 && maskAfter.getDamageValue() < maskAfter.getMaxDamage(),
                        "filter durability should decrement inside CS gas, got " + maskAfter.getDamageValue());
                h.assertTrue(spent != null && spent.hasEffect(MobEffects.WEAKNESS),
                        "spent filter gas mask (damage == maxDamage) should cease protecting");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_smoke", timeoutTicks = 70)
    public static void smokeCloudBlindsMobsInside(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> inSmokeRef = new AtomicReference<>();
        AtomicReference<Husk> outsideRef = new AtomicReference<>();

        h.runAtTickTime(2, () -> {
            inSmokeRef.set(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 7)));
            outsideRef.set(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(14, 1, 7)));

            ThrownOrdnanceEntity smoke = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            smoke.setItem(new ItemStack(Ordnance.M18_SMOKE_GREEN.get()));
            smoke.setFuse(5);
            Vec3 p = h.absoluteVec(new Vec3(7.5, 1.05, 7.5));
            smoke.setPos(p.x, p.y, p.z);
            h.getLevel().addFreshEntity(smoke);
        });

        h.runAtTickTime(30, () -> {
            try {
                Husk inSmoke = inSmokeRef.get();
                Husk outside = outsideRef.get();
                var zones = h.getLevel().getEntitiesOfClass(HazardZoneEntity.class,
                        new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16))),
                        z -> z.kind() == HazardZoneEntity.Kind.SMOKE_GREEN);
                h.assertTrue(zones.size() == 1, "expected M18 green smoke HazardZoneEntity, found " + zones.size());
                h.assertTrue(inSmoke != null && inSmoke.hasEffect(MobEffects.BLINDNESS),
                        "mob inside dense tactical smoke should receive blindness");
                h.assertTrue(outside != null && !outside.hasEffect(MobEffects.BLINDNESS),
                        "mob outside smoke radius must remain unblinded");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_lights", timeoutTicks = 70)
    public static void chemlightsIrZeroLightAndRoadFlare(GameTestHelper h) {
        prepareArena(h);
        h.runAtTickTime(2, () -> {
            ServerPlayer thrower = player(h, 5.5, 1.0, 5.5, 0.0F, 40.0F);
            try {
                thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.CHEMLIGHT_GREEN.get(), 2));
                thrower.gameMode.useItem(thrower, h.getLevel(), thrower.getMainHandItem(), InteractionHand.MAIN_HAND);
            } finally {
                leave(thrower);
            }
            var projectiles = h.getLevel().getEntitiesOfClass(ThrownGlowStickEntity.class,
                    new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16))));
            h.assertTrue(projectiles.size() == 1, "throwing chemlight should spawn ThrownGlowStickEntity");

            h.setBlock(3, 1, 3, Ordnance.CHEMLIGHT_GREEN_BLOCK.get().defaultBlockState());
            h.setBlock(4, 1, 3, Ordnance.CHEMLIGHT_IR_BLOCK.get().defaultBlockState());
            h.setBlock(5, 1, 3, Ordnance.ROAD_FLARE_BLOCK.get().defaultBlockState());
        });

        h.runAtTickTime(12, () -> {
            try {
                BlockState green = h.getBlockState(new BlockPos(3, 1, 3));
                BlockState ir = h.getBlockState(new BlockPos(4, 1, 3));
                BlockState flare = h.getBlockState(new BlockPos(5, 1, 3));
                h.assertTrue(green.getLightEmission(h.getLevel(), h.absolutePos(new BlockPos(3, 1, 3))) == 9,
                        "green chemlight light level should be 9");
                h.assertTrue(ir.getLightEmission(h.getLevel(), h.absolutePos(new BlockPos(4, 1, 3))) == 0,
                        "IR chemlight must emit ZERO block light to bare eyes and mobs");
                h.assertTrue(flare.getLightEmission(h.getLevel(), h.absolutePos(new BlockPos(5, 1, 3))) == 14,
                        "lit road flare should emit light level 14");

                if (h.getBlockEntity(new BlockPos(5, 1, 3)) instanceof GlowStickBlockEntity be) {
                    be.setRemainingTicks(0);
                } else {
                    h.fail("expected GlowStickBlockEntity on road flare");
                }
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });

        h.runAtTickTime(16, () -> {
            try {
                assertAir(h, 5, 1, 3, "a burned-out road flare should be gone");
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,
                                new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16)))).isEmpty(),
                        "a burned-out road flare leaves no item");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_decoy_tags", timeoutTicks = 90)
    public static void decoyNoiseTagsProjectileItemAndTripwireMountsBatch2(GameTestHelper h) {
        prepareArena(h);
        AtomicInteger decoyNoises = new AtomicInteger();
        AtomicReference<Husk> trapTargetRef = new AtomicReference<>();
        Consumer<NoiseEvent> noiseListener = ev -> {
            if (ev.kind().equals(OrdnanceSpec.DECOY.noiseKind) && ev.loudness() >= 70.0F) {
                decoyNoises.incrementAndGet();
            }
        };
        NeoForge.EVENT_BUS.addListener(noiseListener);

        h.runAtTickTime(2, () -> {
            try {
                // Verify Bandit thrower integration: ProjectileItem + #apoc_mobs:grenades & #apoc_mobs:flashbangs.
                TagKey<net.minecraft.world.item.Item> mobGrenades = TagKey.create(
                        Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "grenades"));
                TagKey<net.minecraft.world.item.Item> mobFlashbangs = TagKey.create(
                        Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "flashbangs"));
                h.assertTrue(new ItemStack(Ordnance.M67_GRENADE.get()).is(mobGrenades)
                                && new ItemStack(Ordnance.M84_FLASHBANG.get()).is(mobFlashbangs)
                                && new ItemStack(Ordnance.NINE_BANG.get()).is(mobFlashbangs),
                        "apoc-gear ordnance should belong to #apoc_mobs:grenades and #apoc_mobs:flashbangs");
                TagKey<net.minecraft.world.item.Item> mobSmokes = TagKey.create(
                        Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "smokes"));
                TagKey<net.minecraft.world.item.Item> mobDecoys = TagKey.create(
                        Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "decoys"));
                h.assertTrue(new ItemStack(Ordnance.M18_SMOKE_GREEN.get()).is(mobSmokes)
                                && new ItemStack(Ordnance.RDG2B_SMOKE.get()).is(mobSmokes)
                                && new ItemStack(Ordnance.DECOY_GRENADE.get()).is(mobDecoys)
                                && !new ItemStack(Ordnance.DECOY_GRENADE.get()).is(mobSmokes),
                        "apoc-gear smokes and its decoy should belong to #apoc_mobs:smokes and #apoc_mobs:decoys");
                Projectile p = ((ProjectileItem) Ordnance.M84_FLASHBANG.get()).asProjectile(
                        h.getLevel(), h.absoluteVec(new Vec3(4.5, 2.0, 4.5)),
                        new ItemStack(Ordnance.M84_FLASHBANG.get()), Direction.NORTH);
                h.assertTrue(p instanceof ThrownOrdnanceEntity t
                                && OrdnanceSpec.fromStack(t.getItem()) == OrdnanceSpec.M84_FLASHBANG,
                        "ProjectileItem.asProjectile should instantiate ThrownOrdnanceEntity");

                // Start a decoy grenade
                ThrownOrdnanceEntity decoy = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
                decoy.setItem(new ItemStack(Ordnance.DECOY_GRENADE.get()));
                decoy.setFuse(3);
                Vec3 dp = h.absoluteVec(new Vec3(3.5, 1.1, 3.5));
                decoy.setPos(dp.x, dp.y, dp.z);
                h.getLevel().addFreshEntity(decoy);

                // Mount M84 flashbang onto a tripwire_trap!
                ServerPlayer placer = player(h, 10.5, 1.0, 9.0, 180.0F, 0.0F);
                try {
                    BlockPos belowAbs = h.absolutePos(new BlockPos(10, 0, 7));
                    placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.TRIPWIRE_TRAP.get()));
                    placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(belowAbs).add(0, 0.5, 0), Direction.UP, belowAbs, false));

                    placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M84_FLASHBANG.get()));
                    BlockPos wireAbs = h.absolutePos(new BlockPos(10, 1, 7));
                    placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(wireAbs), Direction.UP, wireAbs, false));
                    h.assertTrue(h.getBlockState(new BlockPos(10, 1, 7)).getValue(TripwireTrapBlock.LOADED),
                            "Batch 2 M84 flashbang should mount cleanly onto tripwire_trap");
                } finally {
                    leave(placer);
                }
            } catch (Throwable t) {
                NeoForge.EVENT_BUS.unregister(noiseListener);
                releaseArena(h);
                throw t;
            }
        });

        h.runAtTickTime(22, () -> trapTargetRef.set(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(10, 1, 7))));

        h.runAtTickTime(60, () -> {
            try {
                Husk victim = trapTargetRef.get();
                h.assertTrue(decoyNoises.get() >= 2,
                        "decoy should emit multiple simulated gunfire NoiseEvents, saw " + decoyNoises.get());
                h.assertBlockState(new BlockPos(10, 1, 7), BlockState::isAir, () -> "tripwire should snap");
                h.assertTrue(victim != null && victim.hasEffect(MobEffects.BLINDNESS),
                        "mounted M84 flashbang on tripwire should blind triggering victim");
                h.succeed();
            } finally {
                NeoForge.EVENT_BUS.unregister(noiseListener);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_recon", timeoutTicks = 120)
    public static void reconActionVetoAndOptiwandProbeView(GameTestHelper h) {
        prepareArena(h);
        Consumer<PlayerActionEvent> veto = event -> {
            if (event.action().equals(RangefinderItem.ACTION_RECON)) {
                event.deny(Component.literal("recon veto"));
            }
        };
        h.setBlock(7, 1, 7, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(7, 2, 7, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        ServerPlayer p = player(h, 7.5, 1.0, 9.0, 180.0F, 0.0F);
        try {
            BlockPos door = OptiwandItem.findTargetDoor(h.getLevel(), p, OptiwandItem.PROBE_REACH);
            h.assertTrue(door != null && door.equals(h.absolutePos(new BlockPos(7, 1, 7))),
                    "Optiwand should locate lower door half through block raycast");
            OptiwandItem.ProbeView view = OptiwandItem.computeProbeView(h.getLevel(), p, door);
            h.assertTrue(view != null && view.cameraPos().z < door.getZ() + 0.5,
                    "Optiwand probe camera should sit on far side of closed door");

            RangefinderItem.Reading reading = RangefinderItem.measure(h.getLevel(), p, 1.0F);
            h.assertTrue(reading.hit() && reading.distance() < 5.0,
                    "Rangefinder laser should measure close door obstacle, got " + reading.distance());

            NeoForge.EVENT_BUS.addListener(veto);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.RANGEFINDER.get()));
            h.assertTrue(!p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND).consumesAction(),
                    "vetoed rangefinder should fail");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.OPTIWAND.get()));
            h.assertTrue(!p.gameMode.useItem(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND).consumesAction(),
                    "vetoed optiwand should fail");
            h.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            leave(p);
            releaseArena(h);
        }
    }

    @GameTest(template = ARENA, batch = "ordnance_hardening", timeoutTicks = 200)
    public static void dispenserRemovedNpcSplitDoorAndBlockedJoinSafety(GameTestHelper h) {
        prepareArena(h);

        // 1. Dispenser throw (ownerless) respects position-based ExplosionEvent.Detonate protection.
        h.setBlock(3, 1, 2, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        if (h.getBlockEntity(new BlockPos(3, 1, 2)) instanceof DispenserBlockEntity disp) {
            disp.setItem(0, Ordnance.M67_GRENADE.toStack());
        }
        for (int z = 1; z <= 3; z++) {
            h.setBlock(7, 1, z, Blocks.STONE);
            h.setBlock(7, 2, z, Blocks.STONE);
        }
        h.setBlock(6, 1, 1, Blocks.GLASS);
        h.setBlock(6, 1, 3, Blocks.GLASS);
        BlockPos protectedGlassAbs = h.absolutePos(new BlockPos(6, 1, 1));
        Husk dispVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 4));
        float dispStartHp = dispVictim.getHealth();
        h.setBlock(2, 1, 2, Blocks.REDSTONE_BLOCK);

        // 2. Removed NPC owner refuses block edits on delayed fuse while still dealing entity damage.
        Husk removedNpc = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(12, 1, 3));
        Husk npcVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(12, 1, 4));
        float npcStartHp = npcVictim.getHealth();
        h.setBlock(12, 1, 2, Blocks.GLASS);
        ThrownOrdnanceEntity npcGrenade = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
        npcGrenade.setItem(Ordnance.M67_GRENADE.toStack());
        npcGrenade.setOwner(removedNpc);
        npcGrenade.setFuse(6);
        Vec3 npcPos = h.absoluteVec(new Vec3(12.5, 1.3, 3.5));
        npcGrenade.setPos(npcPos.x, npcPos.y, npcPos.z);
        h.getLevel().addFreshEntity(npcGrenade);
        removedNpc.discard();

        // 3. Split-protection wooden door: canceling BreakEvent on UPPER preserves BOTH halves atomically.
        h.setBlock(5, 1, 8, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(5, 2, 8, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos upperDoorAbs = h.absolutePos(new BlockPos(5, 2, 8));
        ServerPlayer doorPlacer = player(h, 5.5, 1.0, 11.0, 180, 0);
        try {
            doorPlacer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.C2_CHARGE.get()));
            BlockPos lowerDoorAbs = h.absolutePos(new BlockPos(5, 1, 8));
            doorPlacer.gameMode.useItemOn(doorPlacer, h.getLevel(), doorPlacer.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(lowerDoorAbs).add(0, 0, 0.5), Direction.SOUTH, lowerDoorAbs, false));
            h.assertTrue(h.getBlockState(new BlockPos(5, 1, 9)).is(Ordnance.C2_CHARGE_BLOCK.get()), "C2 should stick to door");
            if (h.getBlockEntity(new BlockPos(5, 1, 9)) instanceof PlacedChargeBlockEntity be) {
                be.arm(6);
            }
        } catch (Throwable t) {
            leave(doorPlacer);
            releaseArena(h);
            throw t;
        }

        // 4. Blocked entity spawn on tripwire activation drops mounted item cleanly instead of losing it.
        h.setBlock(12, 1, 12, Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState().setValue(TripwireTrapBlock.LOADED, true));
        if (h.getBlockEntity(new BlockPos(12, 1, 12)) instanceof TripwireTrapBlockEntity tripBe) {
            tripBe.setPayload(Ordnance.M67_GRENADE.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, 0);
        }
        Vec3 blockedWirePos = h.absoluteVec(new Vec3(12.5, 1.2, 12.5));

        AtomicBoolean sawProtectedGlassEvent = new AtomicBoolean();
        Consumer<ExplosionEvent.Detonate> expProtect = e -> {
            if (e.getAffectedBlocks().removeIf(protectedGlassAbs::equals)) {
                sawProtectedGlassEvent.set(true);
            }
        };
        AtomicBoolean sawUpperDoorBreakEvent = new AtomicBoolean();
        Consumer<BlockEvent.BreakEvent> upperDoorProtect = e -> {
            if (e.getPos().equals(upperDoorAbs)) {
                sawUpperDoorBreakEvent.set(true);
                e.setCanceled(true);
            }
        };
        AtomicBoolean sawBlockedJoin = new AtomicBoolean();
        Consumer<EntityJoinLevelEvent> blockTripSpawn = e -> {
            if (!e.loadedFromDisk()
                    && e.getEntity() instanceof ThrownOrdnanceEntity te
                    && te.position().distanceToSqr(blockedWirePos) < 4.0) {
                sawBlockedJoin.set(true);
                e.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, expProtect);
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, upperDoorProtect);
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, blockTripSpawn);

        h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(12, 1, 12));
        AtomicBoolean capturedBlockedDrop = new AtomicBoolean();
        h.onEachTick(() -> {
            if (!capturedBlockedDrop.get() && h.getBlockState(new BlockPos(12, 1, 12)).isAir()) {
                List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(
                        ItemEntity.class, AABB.ofSize(blockedWirePos, 6, 4, 6));
                if (drops.stream().anyMatch(d -> d.getItem().is(Ordnance.M67_GRENADE.get()))) {
                    capturedBlockedDrop.set(true);
                }
            }
        });

        h.succeedWhen(() -> {
            h.assertBlockState(new BlockPos(6, 1, 3), BlockState::isAir, () -> "waiting for dispensed M67 detonation");
            h.assertTrue(!npcGrenade.isAlive(), "waiting for removed-NPC grenade detonation");
            h.assertBlockState(new BlockPos(5, 1, 9), BlockState::isAir, () -> "waiting for split-door C2 detonation");
            h.assertBlockState(new BlockPos(12, 1, 12), BlockState::isAir, () -> "waiting for blocked-spawn tripwire");
            try {
                h.assertTrue(dispVictim.getHealth() < dispStartHp,
                        "dispensed M67 should still deal entity damage");
                h.assertTrue(sawProtectedGlassEvent.get(), "ExplosionEvent.Detonate did not run for protected glass");
                h.assertBlockPresent(Blocks.GLASS, new BlockPos(6, 1, 1));

                h.assertBlockPresent(Blocks.GLASS, new BlockPos(12, 1, 2));
                h.assertTrue(npcVictim.getHealth() < npcStartHp,
                        "removed-NPC grenade should still deal entity damage");

                h.assertTrue(sawUpperDoorBreakEvent.get(), "BreakEvent did not run for upper oak door half");
                h.assertBlockPresent(Blocks.OAK_DOOR, new BlockPos(5, 1, 8));
                h.assertBlockPresent(Blocks.OAK_DOOR, new BlockPos(5, 2, 8));

                h.assertTrue(sawBlockedJoin.get(), "blocked tripwire EntityJoinLevelEvent should have fired");
                h.assertTrue(capturedBlockedDrop.get(),
                        "tripwire must drop mounted grenade when entity spawn is cancelled");
            } finally {
                NeoForge.EVENT_BUS.unregister(expProtect);
                NeoForge.EVENT_BUS.unregister(upperDoorProtect);
                NeoForge.EVENT_BUS.unregister(blockTripSpawn);
                leave(doorPlacer);
                releaseArena(h);
            }
        });
    }

    // ---- Charges open holes, through one explosion event per blast.

    /** Sets {@code state} at {@code rel} and fires the charge there with no owner; returns how many Detonate events it posted. */
    private static int fireCharge(GameTestHelper h, BlockPos rel, BlockState state, Consumer<ExplosionEvent.Detonate> listener) {
        h.setBlock(rel, state);
        BlockPos abs = h.absolutePos(rel);
        BlockState placed = h.getLevel().getBlockState(abs);
        AtomicInteger posted = new AtomicInteger();
        Consumer<ExplosionEvent.Detonate> count = e -> {
            posted.incrementAndGet();
            listener.accept(e);
        };
        NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, count);
        try {
            if (placed.getBlock() instanceof C2ChargeBlock c2) {
                c2.detonate(h.getLevel(), abs, placed, OrdnanceBlast.OrdnanceOwner.NONE);
            } else if (placed.getBlock() instanceof C4ChargeBlock c4) {
                c4.detonate(h.getLevel(), abs, placed, OrdnanceBlast.OrdnanceOwner.NONE);
            } else {
                h.fail("no charge stands at " + rel);
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(count);
        }
        return posted.get();
    }

    private static void assertAir(GameTestHelper h, int x, int y, int z, String what) {
        h.assertBlockState(new BlockPos(x, y, z), BlockState::isAir, () -> what + " at " + x + "," + y + "," + z);
    }

    @GameTest(template = ARENA, batch = "ordnance_c2_hole", timeoutTicks = 60)
    public static void c2OpensWalkableHoleButNotThroughStone(GameTestHelper h) {
        prepareArena(h);
        h.runAtTickTime(2, () -> {
            try {
                // A: dirt in front, planks behind, three tall: a 1 x 2 opening through both.
                for (int x = 1; x <= 3; x++) {
                    for (int y = 1; y <= 3; y++) {
                        h.setBlock(x, y, 7, Blocks.DIRT);
                        h.setBlock(x, y, 6, Blocks.OAK_PLANKS);
                    }
                }
                BlockState south = Ordnance.C2_CHARGE_BLOCK.get().defaultBlockState().setValue(C2ChargeBlock.FACING, Direction.SOUTH);
                int a = fireCharge(h, new BlockPos(2, 1, 8), south, e -> {});
                h.assertTrue(a == 1, "C2 should post exactly one Detonate, posted " + a);
                assertAir(h, 2, 1, 7, "C2 should break the dirt it sticks to");
                assertAir(h, 2, 2, 7, "C2 should break the dirt above it (two tall)");
                assertAir(h, 2, 1, 6, "C2 should break the planks behind");
                assertAir(h, 2, 2, 6, "C2 should break the planks behind, above");
                h.assertBlockPresent(Blocks.DIRT, new BlockPos(2, 3, 7));
                h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(2, 3, 6));
                h.assertBlockPresent(Blocks.DIRT, new BlockPos(1, 1, 7));
                h.assertBlockPresent(Blocks.DIRT, new BlockPos(3, 1, 7));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(2, 0, 7));

                // B: a two-tall dirt wall under stone; stuck to the upper block, the opening takes the one below.
                for (int x = 6; x <= 8; x++) {
                    h.setBlock(x, 1, 7, Blocks.DIRT);
                    h.setBlock(x, 2, 7, Blocks.DIRT);
                    h.setBlock(x, 3, 7, Blocks.STONE);
                }
                int b = fireCharge(h, new BlockPos(7, 2, 8), south, e -> {});
                h.assertTrue(b == 1, "C2 should post exactly one Detonate, posted " + b);
                assertAir(h, 7, 2, 7, "C2 should break the dirt it sticks to");
                assertAir(h, 7, 1, 7, "C2 should take the dirt below when the one above is stone");
                h.assertBlockPresent(Blocks.STONE, new BlockPos(7, 3, 7));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(7, 0, 7));

                // C: two-thick stone stays whole.
                for (int x = 11; x <= 13; x++) {
                    for (int y = 1; y <= 3; y++) {
                        h.setBlock(x, y, 7, Blocks.STONE);
                        h.setBlock(x, y, 6, Blocks.STONE);
                    }
                }
                fireCharge(h, new BlockPos(12, 1, 8), south, e -> {});
                for (int y = 1; y <= 2; y++) {
                    h.assertBlockPresent(Blocks.STONE, new BlockPos(12, y, 7));
                    h.assertBlockPresent(Blocks.STONE, new BlockPos(12, y, 6));
                }

                // D: lying on a floor of two stacked planks, it breaks the one under it and the one beyond.
                h.setBlock(7, 1, 12, Blocks.OAK_PLANKS);
                h.setBlock(7, 2, 12, Blocks.OAK_PLANKS);
                BlockState up = Ordnance.C2_CHARGE_BLOCK.get().defaultBlockState().setValue(C2ChargeBlock.FACING, Direction.UP);
                int d = fireCharge(h, new BlockPos(7, 3, 12), up, e -> {});
                h.assertTrue(d == 1, "C2 should post exactly one Detonate, posted " + d);
                assertAir(h, 7, 2, 12, "floor C2 should break the planks it lies on");
                assertAir(h, 7, 1, 12, "floor C2 should break the planks beyond");
                h.assertBlockPresent(Blocks.STONE, new BlockPos(7, 0, 12));
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_c4_hole", timeoutTicks = 60)
    public static void c4BlowsHoleThroughStoneAndIronDoorButNotObsidian(GameTestHelper h) {
        prepareArena(h);
        h.runAtTickTime(2, () -> {
            try {
                for (int x = 3; x <= 9; x++) {
                    for (int y = 1; y <= 3; y++) {
                        h.setBlock(x, y, 6, Blocks.STONE);
                        h.setBlock(x, y, 5, Blocks.STONE);
                    }
                }
                h.setBlock(6, 1, 4, Blocks.STONE);
                h.setBlock(7, 1, 6, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                h.setBlock(7, 2, 6, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                h.setBlock(5, 2, 6, Blocks.OBSIDIAN);
                h.setBlock(8, 1, 8, Blocks.GLASS);
                h.setBlock(4, 1, 8, Blocks.OAK_FENCE);
                // A shulker box with something in it, in the hole: it drops whole, not blown to nothing.
                h.setBlock(5, 1, 5, Blocks.SHULKER_BOX);
                if (h.getBlockEntity(new BlockPos(5, 1, 5)) instanceof net.minecraft.world.Container box) {
                    box.setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
                }

                // A protection-like listener keeps one block of the hole; everything else in it goes, in one event.
                BlockPos kept = h.absolutePos(new BlockPos(6, 2, 6));
                BlockState c4 = Ordnance.C4_CHARGE_BLOCK.get().defaultBlockState().setValue(C4ChargeBlock.FACING, Direction.SOUTH);
                int posted = fireCharge(h, new BlockPos(6, 1, 7), c4, e -> e.getAffectedBlocks().removeIf(kept::equals));
                h.assertTrue(posted == 1, "C4 hole and barricade clearing should be one Detonate, posted " + posted);
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 2, 6));

                for (int x = 5; x <= 7; x++) {
                    assertAir(h, x, 0, 6, "C4 hole, front, floor row");
                    assertAir(h, x, 0, 5, "C4 hole, behind, floor row");
                    assertAir(h, x, 1, 6, "C4 hole, front");
                    assertAir(h, x, 1, 5, "C4 hole, behind");
                }
                assertAir(h, 7, 2, 6, "C4 should take the iron door's upper half");
                assertAir(h, 7, 2, 5, "C4 hole, behind the iron door");
                h.assertBlockPresent(Blocks.OBSIDIAN, new BlockPos(5, 2, 6));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(5, 2, 5));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 1, 4));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 3, 6));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(4, 1, 6));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(8, 1, 6));
                assertAir(h, 8, 1, 8, "C4 should still shatter glass within 3.5m");
                assertAir(h, 4, 1, 8, "C4 should still break the oak fence within 3.5m");
                List<ItemEntity> dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class,
                        new AABB(h.absoluteVec(new Vec3(0, -2, 0)), h.absoluteVec(new Vec3(16, 6, 16))));
                h.assertTrue(dropped.size() == 1 && dropped.get(0).getItem().is(Blocks.SHULKER_BOX.asItem())
                                && !dropped.get(0).getItem().getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER,
                                        net.minecraft.world.item.component.ItemContainerContents.EMPTY).copyOne().isEmpty(),
                        "blown blocks (the iron door too) must drop nothing but the shulker box, its diamonds inside: " + dropped);
                dropped.forEach(e -> e.discard());

                // A door goes whole or not at all: a listener keeping its upper half keeps the lower half too. (The
                // door's floor is obsidian, so it stays standing: a kept door whose floor is blown falls off on its own.)
                for (int x = 11; x <= 13; x++) {
                    for (int y = 1; y <= 3; y++) h.setBlock(x, y, 12, Blocks.STONE);
                }
                h.setBlock(12, 0, 12, Blocks.OBSIDIAN);
                h.setBlock(12, 1, 12, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                h.setBlock(12, 2, 12, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                BlockPos upper = h.absolutePos(new BlockPos(12, 2, 12));
                fireCharge(h, new BlockPos(12, 1, 13), c4, e -> e.getAffectedBlocks().removeIf(upper::equals));
                h.assertBlockPresent(Blocks.IRON_DOOR, new BlockPos(12, 2, 12));
                h.assertBlockPresent(Blocks.IRON_DOOR, new BlockPos(12, 1, 12));
                assertAir(h, 11, 1, 12, "the rest of the second hole still goes");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    // ---- Glow sticks that cannot become a block lie there as the thrown entity.

    private static ThrownGlowStickEntity dropStick(GameTestHelper h, ItemStack stack, Vec3 rel, ServerPlayer owner) {
        ThrownGlowStickEntity stick = new ThrownGlowStickEntity(Ordnance.THROWN_GLOW_STICK.get(), h.getLevel());
        stick.setItem(stack);
        if (owner != null) stick.setOwner(owner);
        Vec3 at = h.absoluteVec(rel);
        stick.setPos(at.x, at.y, at.z);
        stick.setDeltaMovement(0.0, -0.3, 0.0);
        h.getLevel().addFreshEntity(stick);
        return stick;
    }

    @GameTest(template = ARENA, batch = "ordnance_glow_entity", timeoutTicks = 80)
    public static void glowStickRestsAsEntityWhereItCannotBecomeABlock(GameTestHelper h) {
        prepareArena(h);
        BlockPos refusedAbs = h.absolutePos(new BlockPos(9, 1, 9));
        AtomicReference<Entity> placer = new AtomicReference<>();
        Consumer<BlockEvent.EntityPlaceEvent> refuse = e -> {
            if (e.getPos().equals(refusedAbs)) {
                placer.set(e.getEntity());
                e.setCanceled(true);
            }
        };
        Consumer<EntityJoinLevelEvent> noSticks = e -> {
            if (!e.loadedFromDisk() && e.getEntity() instanceof ThrownGlowStickEntity) e.setCanceled(true);
        };
        AtomicReference<ServerPlayer> throwerRef = new AtomicReference<>();
        AtomicReference<ThrownGlowStickEntity> onSlabRef = new AtomicReference<>();
        AtomicReference<ThrownGlowStickEntity> refusedRef = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, refuse);
        Runnable cleanup = () -> {
            NeoForge.EVENT_BUS.unregister(refuse);
            NeoForge.EVENT_BUS.unregister(noSticks);
            if (throwerRef.get() != null) leave(throwerRef.get());
            releaseArena(h);
        };

        h.runAtTickTime(2, () -> {
            try {
                ServerPlayer thrower = player(h, 2.5, 1.0, 2.5, 0.0F, 0.0F);
                throwerRef.set(thrower);
                // A throw that never gets into the level spends nothing.
                thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.CHEMLIGHT_GREEN.get(), 2));
                NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, noSticks);
                thrower.gameMode.useItem(thrower, h.getLevel(), thrower.getMainHandItem(), InteractionHand.MAIN_HAND);
                NeoForge.EVENT_BUS.unregister(noSticks);
                h.assertTrue(thrower.getMainHandItem().getCount() == 2,
                        "a chemlight whose entity was refused must not be spent, have " + thrower.getMainHandItem().getCount());
                thrower.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

                h.setBlock(4, 1, 4, Blocks.STONE_SLAB);
                onSlabRef.set(dropStick(h, new ItemStack(Ordnance.CHEMLIGHT_GREEN.get()), new Vec3(4.5, 2.2, 4.5), null));
                refusedRef.set(dropStick(h, new ItemStack(Ordnance.CHEMLIGHT_RED.get()), new Vec3(9.5, 1.6, 9.5), thrower));
                dropStick(h, new ItemStack(Ordnance.CHEMLIGHT_BLUE.get()), new Vec3(12.5, 1.6, 12.5), null);
            } catch (Throwable t) {
                cleanup.run();
                throw t;
            }
        });

        h.runAtTickTime(20, () -> {
            try {
                ThrownGlowStickEntity onSlab = onSlabRef.get();
                h.assertTrue(onSlab.isAlive() && onSlab.isResting(), "a stick on a slab (no sturdy floor) should lie there as an entity");
                h.assertTrue(Math.abs(onSlab.getY() - h.absoluteVec(new Vec3(0, 1.5, 0)).y) < 0.05,
                        "the stick should lie on top of the slab, y=" + onSlab.getY());
                h.assertBlockPresent(Blocks.STONE_SLAB, new BlockPos(4, 1, 4));
                assertAir(h, 4, 2, 4, "no glow block above the slab");

                ThrownGlowStickEntity refused = refusedRef.get();
                h.assertTrue(refused.isAlive() && refused.isResting(), "a stick whose placing was refused should lie there as an entity");
                assertAir(h, 9, 1, 9, "a refused placing must leave no block");
                h.assertTrue(placer.get() == throwerRef.get(), "the place event should name the thrower, got " + placer.get());

                h.assertTrue(h.getBlockState(new BlockPos(12, 1, 12)).is(Ordnance.CHEMLIGHT_BLUE_BLOCK.get()),
                        "a stick on a sturdy floor still becomes a block");
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,
                                new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16)))).isEmpty(),
                        "no stick may pop as an item");

                ServerPlayer thrower = throwerRef.get();
                InteractionResult picked = thrower.interactOn(refused, InteractionHand.MAIN_HAND);
                h.assertTrue(picked.consumesAction() && refused.isRemoved(), "right-clicking a lying chemlight should pick it up");
                h.assertTrue(thrower.getInventory().countItem(Ordnance.CHEMLIGHT_RED.get()) == 1,
                        "the picked-up chemlight should be in the inventory");

                // Its ground goes: it falls.
                h.setBlock(4, 1, 4, Blocks.AIR);
            } catch (Throwable t) {
                cleanup.run();
                throw t;
            }
        });

        h.runAtTickTime(36, () -> {
            try {
                ThrownGlowStickEntity onSlab = onSlabRef.get();
                h.assertTrue(onSlab.isAlive() && onSlab.isResting()
                                && Math.abs(onSlab.getY() - h.absoluteVec(new Vec3(0, 1.0, 0)).y) < 0.05,
                        "a lying stick whose ground goes should fall to the floor, y=" + onSlab.getY());
                h.succeed();
            } finally {
                cleanup.run();
            }
        });
    }

    /**
     * A chemlight a player puts down or throws glows its time and is gone, as a block (its scheduled tick, which goes with
     * it if it is picked up first) and lying as an entity; one a structure or a command puts there glows for good; a road
     * flare is not timed so, it burns out.
     */
    @GameTest(template = ARENA, batch = "ordnance_chemlight_time", timeoutTicks = 60)
    public static void chemlightsGoOutAfterTheirTime(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<ThrownGlowStickEntity> lyingRef = new AtomicReference<>();
        AtomicReference<ThrownGlowStickEntity> flareRef = new AtomicReference<>();
        BlockPos green = new BlockPos(3, 1, 3), ir = new BlockPos(5, 1, 3), flare = new BlockPos(7, 1, 3);
        BlockPos thrown = new BlockPos(11, 1, 3);
        h.runAtTickTime(2, () -> {
            try {
                // Set there as a structure or a command sets blocks: not timed.
                h.setBlock(green, Ordnance.CHEMLIGHT_GREEN_BLOCK.get().defaultBlockState());
                h.setBlock(flare, Ordnance.ROAD_FLARE_BLOCK.get().defaultBlockState());
                ServerLevel level = h.getLevel();
                h.assertTrue(!level.getBlockTicks().hasScheduledTick(h.absolutePos(green), Ordnance.CHEMLIGHT_GREEN_BLOCK.get()),
                        "a chemlight a structure or a command put there should glow for good");
                h.assertTrue(!level.getBlockTicks().hasScheduledTick(h.absolutePos(flare), Ordnance.ROAD_FLARE_BLOCK.get()),
                        "a road flare burns out instead");

                ServerPlayer picker = player(h, 5.5, 1.0, 4.5, 180.0F, 60.0F);
                try {
                    // Put down by hand (sneak + right-click on the floor): timed.
                    picker.setShiftKeyDown(true);
                    picker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.CHEMLIGHT_IR.get()));
                    BlockPos floor = h.absolutePos(ir.below());
                    picker.gameMode.useItemOn(picker, level, picker.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false));
                    h.assertTrue(h.getBlockState(ir).is(Ordnance.CHEMLIGHT_IR_BLOCK.get()), "sneak + right-click should put the chemlight down");
                    h.assertTrue(level.getBlockTicks().hasScheduledTick(h.absolutePos(ir), Ordnance.CHEMLIGHT_IR_BLOCK.get()),
                            "a chemlight put down by hand should have its glow timed");
                    picker.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

                    // Picked up first, its tick goes with it: one put down there again is timed afresh.
                    BlockState irState = h.getBlockState(ir);
                    irState.useWithoutItem(level, picker, new BlockHitResult(Vec3.atCenterOf(h.absolutePos(ir)), Direction.UP,
                            h.absolutePos(ir), false));
                    assertAir(h, 5, 1, 3, "a picked-up chemlight leaves no block");
                    h.assertTrue(!level.getBlockTicks().hasScheduledTick(h.absolutePos(ir), Ordnance.CHEMLIGHT_IR_BLOCK.get()),
                            "a picked-up chemlight's glow should not stay timed where it lay");
                } finally {
                    leave(picker);
                }

                dropStick(h, new ItemStack(Ordnance.CHEMLIGHT_BLUE.get()), new Vec3(11.5, 1.6, 3.5), null);
                h.setBlock(6, 1, 6, Blocks.STONE_SLAB);
                lyingRef.set(dropStick(h, new ItemStack(Ordnance.CHEMLIGHT_GREEN.get()), new Vec3(6.5, 2.2, 6.5), null));
                h.setBlock(9, 1, 6, Blocks.STONE_SLAB);
                flareRef.set(dropStick(h, new ItemStack(Ordnance.ROAD_FLARE.get()), new Vec3(9.5, 2.2, 6.5), null));
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(14, () -> {
            try {
                // Thrown onto a floor that holds it: a block, timed; its time comes and it is gone, leaving nothing.
                ServerLevel level = h.getLevel();
                h.assertTrue(h.getBlockState(thrown).is(Ordnance.CHEMLIGHT_BLUE_BLOCK.get()), "a thrown chemlight should become a block");
                h.assertTrue(level.getBlockTicks().hasScheduledTick(h.absolutePos(thrown), Ordnance.CHEMLIGHT_BLUE_BLOCK.get()),
                        "a thrown chemlight should have its glow timed");
                h.getBlockState(thrown).tick(level, h.absolutePos(thrown), level.random);
                assertAir(h, 11, 1, 3, "a chemlight whose glow is spent should be gone");
                h.assertTrue(h.getBlockState(green).is(Ordnance.CHEMLIGHT_GREEN_BLOCK.get()), "an untimed chemlight should still glow");

                ThrownGlowStickEntity lying = lyingRef.get();
                h.assertTrue(lying.isAlive() && lying.isResting(), "a chemlight on a slab should lie there as an entity");
                h.assertTrue(lying.glowedTicks() > 0, "a lying chemlight should count its glow");
                lying.setGlowedTicks(GearConfig.chemlightTicks() - 3);
                flareRef.get().setGlowedTicks(GearConfig.chemlightTicks() - 3);
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(20, () -> {
            try {
                h.assertTrue(lyingRef.get().isRemoved(), "a lying chemlight whose glow is spent should be gone");
                h.assertTrue(flareRef.get().isAlive(), "a lying road flare goes when it burns out, not on a chemlight's time");
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,
                                new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16)))).isEmpty(),
                        "a spent chemlight leaves no item");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_flare_entity", timeoutTicks = 90)
    public static void roadFlareEntityBurnsOutAndLeavesNothing(GameTestHelper h) {
        prepareArena(h);
        AtomicInteger flareNoise = new AtomicInteger();
        Consumer<NoiseEvent> heard = e -> {
            if (e.kind().equals(ApocGear.id("road_flare"))) flareNoise.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, heard);
        AtomicReference<ThrownGlowStickEntity> flareRef = new AtomicReference<>();
        Runnable cleanup = () -> {
            NeoForge.EVENT_BUS.unregister(heard);
            releaseArena(h);
        };

        h.runAtTickTime(2, () -> {
            h.setBlock(6, 1, 6, Blocks.STONE_SLAB);
            flareRef.set(dropStick(h, new ItemStack(Ordnance.ROAD_FLARE.get()), new Vec3(6.5, 2.2, 6.5), null));
        });
        h.runAtTickTime(10, () -> {
            try {
                ThrownGlowStickEntity flare = flareRef.get();
                h.assertTrue(flare.isAlive() && flare.isResting(), "a road flare on a slab should lie there burning");
                flare.setBurnTicks(40);
                flareNoise.set(0);
            } catch (Throwable t) {
                cleanup.run();
                throw t;
            }
        });
        h.runAtTickTime(15, () -> {
            try {
                h.assertTrue(flareNoise.get() >= 1, "a burning flare entity should make noise like the block");
                h.assertTrue(flareRef.get().isAlive(), "the flare should still burn");
            } catch (Throwable t) {
                cleanup.run();
                throw t;
            }
        });
        h.runAtTickTime(60, () -> {
            try {
                h.assertTrue(flareRef.get().isRemoved(), "a burnt-out flare entity should be gone");
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,
                                new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(16, 6, 16)))).isEmpty(),
                        "a burnt-out flare leaves no item");
                assertAir(h, 6, 2, 6, "a burnt-out flare leaves no block");
                h.succeed();
            } finally {
                cleanup.run();
            }
        });
    }

    // ---- Hazard zones.

    /** A whole gas suit (chainmail here) lets none in, mask or no mask; with a piece missing or worn through it is as good as none. */
    @GameTest(template = ARENA, batch = "ordnance_cs_suit", timeoutTicks = 80)
    public static void aWholeSuitKeepsTearGasOut(GameTestHelper h) {
        prepareArena(h);
        List<Husk> husks = new ArrayList<>();
        List<Item> suit = List.of(Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS);
        List<EquipmentSlot> slots = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
        h.runAtTickTime(2, () -> {
            for (int k = 0; k < 4; k++) {
                Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6 + k % 2 * 2, 1, 6 + k / 2 * 2));
                for (int i = 0; i < 4; i++) husk.setItemSlot(slots.get(i), new ItemStack(suit.get(i)));
                husks.add(husk);
            }
            ItemStack worn = husks.get(1).getItemBySlot(EquipmentSlot.LEGS);
            worn.setDamageValue(worn.getMaxDamage() - 1);
            husks.get(2).setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            ItemStack mask = new ItemStack(ApocGear.GAS_MASK.get());
            mask.setDamageValue(mask.getMaxDamage());
            Gear.of(husks.get(3)).set(GearSlot.FACE, mask);
            husks.get(3).setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            h.getLevel().addFreshEntity(HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(7.5, 1.0, 7.5)), null, HazardZoneEntity.Kind.CS_GAS, 4.5, 60));
        });
        h.runAtTickTime(50, () -> {
            try {
                Husk whole = husks.get(0);
                h.assertTrue(whole.getHealth() == whole.getMaxHealth() && !whole.hasEffect(MobEffects.WEAKNESS) && !whole.hasEffect(MobEffects.BLINDNESS),
                        "gas got into a whole suit: " + whole.getHealth() + ", " + whole.getActiveEffects());
                String[] leaks = {"", "a piece worn through", "a piece of something else", "no chest piece and a spent mask"};
                for (int k = 1; k < 4; k++) {
                    h.assertTrue(husks.get(k).getHealth() < husks.get(k).getMaxHealth() && husks.get(k).hasEffect(MobEffects.WEAKNESS), "gas kept out with " + leaks[k]);
                }
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_cs_floor", timeoutTicks = 80)
    public static void tearGasNeverTakesATargetBelowTwoHealth(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> nearFloorRef = new AtomicReference<>();
        AtomicReference<Husk> belowFloorRef = new AtomicReference<>();
        h.runAtTickTime(2, () -> {
            Husk nearFloor = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 7));
            nearFloor.setHealth(2.5F);
            Husk belowFloor = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 7));
            belowFloor.setHealth(1.5F);
            nearFloorRef.set(nearFloor);
            belowFloorRef.set(belowFloor);
            h.getLevel().addFreshEntity(HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(7.5, 1.0, 7.5)), null, HazardZoneEntity.Kind.CS_GAS, 4.5, 60));
        });
        h.runAtTickTime(50, () -> {
            try {
                Husk nearFloor = nearFloorRef.get();
                Husk belowFloor = belowFloorRef.get();
                h.assertTrue(nearFloor.isAlive() && nearFloor.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "the husk should have stood in the gas");
                h.assertTrue(Math.abs(nearFloor.getHealth() - 2.0F) < 1.0E-4F,
                        "CS gas should sting down to 2 HP and no further, have " + nearFloor.getHealth());
                h.assertTrue(belowFloor.isAlive() && belowFloor.getHealth() == 1.5F,
                        "CS gas should not hurt a target already below 2 HP, have " + belowFloor.getHealth());
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_zone_smoke", timeoutTicks = 40)
    public static void hazardZoneSmokeLivesExactlyAsLongAsTheZone(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<HazardZoneEntity> unloadedRef = new AtomicReference<>();
        AtomicReference<HazardZoneEntity> discardedRef = new AtomicReference<>();
        AtomicInteger lost = new AtomicInteger();
        h.runAtTickTime(2, () -> {
            HazardZoneEntity unloaded = HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(4.5, 1.0, 4.5)), null, HazardZoneEntity.Kind.SMOKE_WHITE, 3.0, 200);
            HazardZoneEntity discarded = HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(11.5, 1.0, 11.5)), null, HazardZoneEntity.Kind.CS_GAS, 3.0, 200);
            h.getLevel().addFreshEntity(unloaded);
            h.getLevel().addFreshEntity(discarded);
            unloadedRef.set(unloaded);
            discardedRef.set(discarded);
        });
        h.runAtTickTime(5, () -> {
            try {
                int handle = unloadedRef.get().smokeHandle();
                h.assertTrue(handle > 0 && Smokes.active(handle), "a smoke zone should hold a live fx cloud");
                // The fx loses the cloud while the zone still has time.
                Smokes.remove(handle);
                lost.set(handle);
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(8, () -> {
            try {
                HazardZoneEntity unloaded = unloadedRef.get();
                int again = unloaded.smokeHandle();
                h.assertTrue(again > 0 && again != lost.get() && Smokes.active(again),
                        "a zone with time left should draw its lost cloud again");
                // As vanilla unloads a chunk's entities: setRemoved, which passes remove().
                unloaded.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                h.assertTrue(!Smokes.active(again), "a zone unloaded with its chunk must release its fx cloud");

                HazardZoneEntity discarded = discardedRef.get();
                int gas = discarded.smokeHandle();
                h.assertTrue(gas > 0 && Smokes.active(gas), "a CS zone should hold a live fx cloud");
                discarded.discard();
                h.assertTrue(!Smokes.active(gas), "a discarded zone must release its fx cloud");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = "ordnance_zone_age", timeoutTicks = 80)
    public static void hazardZonePulsesGoBySavedAgeAcrossReload(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> maskedRef = new AtomicReference<>();
        AtomicReference<Husk> bareRef = new AtomicReference<>();
        h.runAtTickTime(2, () -> {
            Husk masked = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, 1, 7));
            ItemStack mask = new ItemStack(ApocGear.GAS_MASK.get());
            mask.setDamageValue(0);
            Gear.of(masked).set(GearSlot.FACE, mask);
            Husk bare = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 7));
            maskedRef.set(masked);
            bareRef.set(bare);

            // A CS zone saved at age 41 (its filter pulse at age 41 already spent) and loaded back.
            HazardZoneEntity saved = HazardZoneEntity.cloud(
                    h.getLevel(), h.absoluteVec(new Vec3(7.5, 1.0, 7.5)), null, HazardZoneEntity.Kind.CS_GAS, 4.5, 200);
            CompoundTag tag = saved.saveWithoutId(new CompoundTag());
            tag.putInt("Age", 41);
            tag.putInt("RemainingTicks", 159);
            HazardZoneEntity loaded = new HazardZoneEntity(Ordnance.HAZARD_ZONE.get(), h.getLevel());
            loaded.load(tag);
            h.getLevel().addFreshEntity(loaded);
        });
        h.runAtTickTime(14, () -> {
            try {
                h.assertTrue(Gear.of(maskedRef.get()).get(GearSlot.FACE).getDamageValue() == 0,
                        "a reloaded zone must not spend a filter point again before its next due age");
                h.assertTrue(bareRef.get().getHealth() == bareRef.get().getMaxHealth(),
                        "a reloaded zone must not pulse before its next due age (61)");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(34, () -> {
            try {
                h.assertTrue(bareRef.get().getHealth() < bareRef.get().getMaxHealth(), "the zone should pulse at age 61");
                h.assertTrue(Gear.of(maskedRef.get()).get(GearSlot.FACE).getDamageValue() == 0,
                        "age 61 is a pulse but no filter spend");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(54, () -> {
            try {
                int spent = Gear.of(maskedRef.get()).get(GearSlot.FACE).getDamageValue();
                h.assertTrue(spent == 1, "the filter should be spent once, at age 81; spent " + spent);
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }
}
