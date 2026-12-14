package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.ClaymoreBlock;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.M57DetonatorItem;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.ThrowableOrdnanceItem;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.gear.ordnance.TripwireTrapBlock;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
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
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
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
 * Verification tests for Batch 1 tactical ordnance: frag fuse & cover occlusion, glass shattering vs structural safety,
 * RGN impact arming delay, Molotov & thermite, C2 door breaching & bedrock boundary, C4 + M57 ownership, Claymore
 * directional cone, and connected tripwire chain activation.
 */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class OrdnanceGameTests {
    private static final String ARENA = "gametest/arena";
    private static final String BATCH = "apoc_gear_ordnance";
    private static final Map<Long, Integer> FORCED_CHUNK_REFS = new HashMap<>();

    private OrdnanceGameTests() {}

    /**
     * GameTest structures often straddle chunk borders where entity ticking is inactive once no player stands inside
     * that specific chunk. Ref-counted force-loading keeps shared border chunks active until the last overlapping
     * test releases them.
     */
    private static void prepareArena(GameTestHelper h) {
        synchronized (FORCED_CHUNK_REFS) {
            for (ChunkPos cp : arenaChunks(h)) {
                long key = cp.toLong();
                int refs = FORCED_CHUNK_REFS.getOrDefault(key, 0) + 1;
                FORCED_CHUNK_REFS.put(key, refs);
                if (refs == 1) {
                    h.getLevel().setChunkForced(cp.x, cp.z, true);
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
        synchronized (FORCED_CHUNK_REFS) {
            for (ChunkPos cp : arenaChunks(h)) {
                long key = cp.toLong();
                int refs = FORCED_CHUNK_REFS.getOrDefault(key, 0) - 1;
                if (refs <= 0) {
                    FORCED_CHUNK_REFS.remove(key);
                    h.getLevel().setChunkForced(cp.x, cp.z, false);
                } else {
                    FORCED_CHUNK_REFS.put(key, refs);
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
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.closeContainer();
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
            player.server.getPlayerList().remove(player);
        }
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 140)
    public static void fragAndCoverAndGlass(GameTestHelper h) {
        prepareArena(h);
        // Stone wall separating exposed husk (x=6,z=7) from sheltered husk (x=10,z=7); glass pane + oak planks nearby.
        for (int y = 1; y <= 3; y++) {
            for (int z = 5; z <= 9; z++) h.setBlock(8, y, z, Blocks.STONE);
        }
        h.setBlock(6, 1, 5, Blocks.GLASS_PANE);
        h.setBlock(6, 1, 9, Blocks.OAK_PLANKS);

        AtomicReference<Husk> exposedRef = new AtomicReference<>();
        AtomicReference<Husk> behindRef = new AtomicReference<>();
        AtomicReference<ThrownOrdnanceEntity> vogRef = new AtomicReference<>();
        AtomicReference<Float> exposedHpRef = new AtomicReference<>(0.0F);
        AtomicReference<Float> shelteredHpRef = new AtomicReference<>(0.0F);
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

        h.runAtTickTime(2, () -> {
            Husk exposed = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(6, 1, 7));
            Husk behindWall = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(10, 1, 7));
            exposedRef.set(exposed);
            behindRef.set(behindWall);
            exposedHpRef.set(exposed.getHealth());
            shelteredHpRef.set(behindWall.getHealth());

            ThrownOrdnanceEntity vog = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            vog.setItem(Ordnance.VOG25_GRENADE.toStack());
            vog.setFuse(OrdnanceSpec.VOG25.fuseTicks);
            Vec3 blastAt = h.absoluteVec(new Vec3(6.5, 1.3, 6.0));
            vog.setPos(blastAt.x, blastAt.y, blastAt.z);
            h.getLevel().addFreshEntity(vog);
            vogRef.set(vog);
        });

        // VOG-25 explodes at 40t; verify it has NOT exploded at 35t (t=37), and HAS exploded by 48t (t=50).
        h.runAtTickTime(37, () -> {
            try {
                ThrownOrdnanceEntity vog = vogRef.get();
                Husk exposed = exposedRef.get();
                h.assertTrue(vog != null && vog.isAlive(), "VOG-25 exploded too early");
                h.assertTrue(exposed != null && exposed.getHealth() == exposedHpRef.get(),
                        "exposed husk damaged before VOG-25 fuse");
            } catch (Throwable t) {
                NeoForge.EVENT_BUS.unregister(noiseSub);
                NeoForge.EVENT_BUS.unregister(strikeSub);
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(50, () -> {
            try {
                ThrownOrdnanceEntity vog = vogRef.get();
                Husk exposed = exposedRef.get();
                Husk behindWall = behindRef.get();
                h.assertTrue(vog != null && !vog.isAlive(), "VOG-25 should have detonated by 48t");
                h.assertTrue(exposed != null && (exposed.isDeadOrDying() || exposed.getHealth() < exposedHpRef.get()),
                        "exposed husk unharmed by VOG-25");
                h.assertTrue(behindWall != null && behindWall.getHealth() == shelteredHpRef.get(),
                        "stone wall failed to shield husk behind cover");
                h.assertBlockState(new BlockPos(6, 1, 5), BlockState::isAir, () -> "glass pane should shatter");
                h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(6, 1, 9));
                h.assertBlockPresent(Blocks.STONE, new BlockPos(8, 1, 7));
                h.assertTrue(heardNoise.get(), "NoiseEvent missing for VOG-25");
                h.assertTrue(sawStrike.get(), "AreaStrikeEvent missing for VOG-25");
                h.succeed();
            } finally {
                NeoForge.EVENT_BUS.unregister(noiseSub);
                NeoForge.EVENT_BUS.unregister(strikeSub);
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 120)
    public static void rgnImpactSafetyAndDetonation(GameTestHelper h) {
        prepareArena(h);
        // Wall 1 block away (< 12 ticks travel): RGN must bounce safely and NOT explode at impact.
        for (int y = 1; y <= 3; y++) {
            for (int x = 3; x <= 7; x++) h.setBlock(x, y, 5, Blocks.STONE);
        }

        AtomicReference<ThrownOrdnanceEntity> closeRef = new AtomicReference<>();
        AtomicReference<ThrownOrdnanceEntity> armedRef = new AtomicReference<>();
        h.runAtTickTime(2, () -> {
            ThrownOrdnanceEntity closeRgn = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            closeRgn.setItem(Ordnance.RGN_GRENADE.toStack());
            closeRgn.setFuse(OrdnanceSpec.RGN.fuseTicks);
            Vec3 cPos = h.absoluteVec(new Vec3(5.5, 2.0, 3.8));
            closeRgn.setPos(cPos.x, cPos.y, cPos.z);
            closeRgn.setDeltaMovement(0.0, 0.0, 0.65);
            h.getLevel().addFreshEntity(closeRgn);
            closeRef.set(closeRgn);

            // Armed RGN dropped high so travel >= 12 ticks before impact: must explode immediately upon hitting stone.
            ThrownOrdnanceEntity armedRgn = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            armedRgn.setItem(Ordnance.RGN_GRENADE.toStack());
            armedRgn.setFuse(70);
            Vec3 aPos = h.absoluteVec(new Vec3(11.5, 6.2, 11.5));
            armedRgn.setPos(aPos.x, aPos.y, aPos.z);
            armedRgn.setDeltaMovement(0.0, 0.05, 0.0);
            h.getLevel().addFreshEntity(armedRgn);
            armedRef.set(armedRgn);
        });

        h.runAtTickTime(12, () -> {
            try {
                ThrownOrdnanceEntity closeRgn = closeRef.get();
                h.assertTrue(closeRgn != null && closeRgn.isAlive(), "close RGN must bounce before arming at 12 ticks");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });
        h.runAtTickTime(34, () -> {
            try {
                ThrownOrdnanceEntity closeRgn = closeRef.get();
                ThrownOrdnanceEntity armedRgn = armedRef.get();
                h.assertTrue(closeRgn != null && closeRgn.isAlive(), "close bounced RGN should wait for 70t backup fuse");
                h.assertTrue(armedRgn != null && !armedRgn.isAlive(),
                        "armed RGN should detonate on impact before 70t backup fuse ("
                                + (armedRgn == null ? "null" : "age=" + armedRgn.ageTicks()
                                + ", pos=" + armedRgn.position()
                                + ", vel=" + armedRgn.getDeltaMovement()
                                + ", ticking=" + h.getLevel().isPositionEntityTicking(armedRgn.blockPosition())) + ")");
                closeRgn.discard();
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 120)
    public static void molotovAndThermite(GameTestHelper h) {
        prepareArena(h);
        // Zone A (x=4,z=7): Molotov pool hurts husk & keeps oak planks intact.
        h.setBlock(4, 1, 5, Blocks.OAK_PLANKS);
        // Zone B (x=11,z=7): AN-M14 Thermite melts adjacent oak fence (#apoc:breakable) & hurts husk after 40t fuse, keeps stone.
        h.setBlock(11, 1, 6, Blocks.OAK_FENCE);
        h.setBlock(12, 1, 7, Blocks.STONE);

        Vec3 mPos = h.absoluteVec(new Vec3(4.5, 2.0, 7.5));
        AtomicReference<Husk> mollyRef = new AtomicReference<>();
        AtomicReference<Husk> thermVictimRef = new AtomicReference<>();
        AtomicReference<ThrownOrdnanceEntity> thermiteRef = new AtomicReference<>();
        AtomicReference<Float> mollyStartRef = new AtomicReference<>(0.0F);
        AtomicReference<Float> thermStartRef = new AtomicReference<>(0.0F);

        h.runAtTickTime(2, () -> {
            Husk mollyVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(4, 1, 7));
            mollyRef.set(mollyVictim);
            mollyStartRef.set(mollyVictim.getHealth());

            ThrownOrdnanceEntity molotov = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            molotov.setItem(Ordnance.MOLOTOV.toStack());
            molotov.setPos(mPos.x, mPos.y, mPos.z);
            molotov.setDeltaMovement(0.0, -0.5, 0.0);
            h.getLevel().addFreshEntity(molotov);

            Husk thermiteVictim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 8));
            thermVictimRef.set(thermiteVictim);
            thermStartRef.set(thermiteVictim.getHealth());

            ThrownOrdnanceEntity thermite = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), h.getLevel());
            thermite.setItem(Ordnance.AN_M14_THERMITE.toStack());
            thermite.setFuse(OrdnanceSpec.THERMITE.fuseTicks);
            Vec3 tPos = h.absoluteVec(new Vec3(11.5, 1.3, 7.5));
            thermite.setPos(tPos.x, tPos.y, tPos.z);
            h.getLevel().addFreshEntity(thermite);
            thermiteRef.set(thermite);
        });

        h.runAtTickTime(57, () -> {
            try {
                Husk mollyVictim = mollyRef.get();
                Husk thermiteVictim = thermVictimRef.get();
                ThrownOrdnanceEntity thermite = thermiteRef.get();
                h.assertTrue(!h.getLevel().getEntitiesOfClass(HazardZoneEntity.class,
                        AABB.ofSize(mPos, 10, 6, 10)).isEmpty(), "Molotov failed to create HazardZoneEntity");
                h.assertTrue(mollyVictim != null && mollyVictim.getHealth() < mollyStartRef.get(),
                        "Molotov zone did not burn husk");
                h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(4, 1, 5));

                h.assertTrue(thermite != null && thermite.isBurning(), "Thermite should be actively burning at 55t");
                h.assertTrue(thermiteVictim != null && thermiteVictim.getHealth() < thermStartRef.get(),
                        "Thermite did not burn husk");
                h.assertBlockState(new BlockPos(11, 1, 6), BlockState::isAir,
                        () -> "Thermite should melt #apoc:breakable oak fence");
                h.assertBlockPresent(Blocks.STONE, new BlockPos(12, 1, 7));
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 90)
    public static void c2BreachesWoodenDoorNotUnbreakable(GameTestHelper h) {
        prepareArena(h);
        // Wooden door at (5,1,6) facing south; husk behind at (5,1,4).
        h.setBlock(5, 1, 6, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(5, 2, 6, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        // Indestructible bedrock wall at (11,1,6) with husk behind at (11,1,5): C2 must NOT break or pierce it.
        for (int y = 1; y <= 3; y++) {
            for (int x = 10; x <= 12; x++) h.setBlock(x, y, 6, Blocks.BEDROCK);
        }

        AtomicReference<Husk> behindDoorRef = new AtomicReference<>();
        AtomicReference<Husk> behindBedrockRef = new AtomicReference<>();
        AtomicReference<Float> doorStartRef = new AtomicReference<>(0.0F);
        AtomicReference<Float> bedrockStartRef = new AtomicReference<>(0.0F);

        h.runAtTickTime(2, () -> {
            Husk behindDoor = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 4));
            Husk behindBedrock = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(11, 1, 5));
            behindDoorRef.set(behindDoor);
            behindBedrockRef.set(behindBedrock);
            doorStartRef.set(behindDoor.getHealth());
            bedrockStartRef.set(behindBedrock.getHealth());

            ServerPlayer p = player(h, 5.5, 1.0, 9.0, 180, 0);
            try {
                // Simulate player right-clicking the wooden door holding C2_CHARGE (must place C2 without toggling door open).
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.C2_CHARGE.get(), 2));
                BlockPos doorAbs = h.absolutePos(new BlockPos(5, 1, 6));
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(doorAbs).add(0, 0, 0.5), Direction.SOUTH, doorAbs, false);
                var interaction = p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                h.assertTrue(interaction.consumesAction(), "C2 placement against closed oak door failed");
                h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 6)).getValue(DoorBlock.OPEN),
                        "door should remain closed when sticking C2");
                h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).is(Ordnance.C2_CHARGE_BLOCK.get()),
                        "C2 block not placed on south face of door");

                // Stick second C2 onto bedrock face and arm both directly by right-clicking.
                BlockPos bedAbs = h.absolutePos(new BlockPos(11, 1, 6));
                BlockHitResult bedHit = new BlockHitResult(Vec3.atCenterOf(bedAbs).add(0, 0, 0.5), Direction.SOUTH, bedAbs, false);
                p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, bedHit);
                h.assertTrue(h.getBlockState(new BlockPos(11, 1, 7)).is(Ordnance.C2_CHARGE_BLOCK.get()),
                        "C2 block not placed on bedrock");

                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                BlockPos c2DoorAbs = h.absolutePos(new BlockPos(5, 1, 7));
                p.gameMode.useItemOn(p, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(c2DoorAbs), Direction.SOUTH, c2DoorAbs, false));
                BlockPos c2BedAbs = h.absolutePos(new BlockPos(11, 1, 7));
                p.gameMode.useItemOn(p, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(c2BedAbs), Direction.SOUTH, c2BedAbs, false));

                h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(C2ChargeBlock.ARMED), "C2 should be armed");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            } finally {
                leave(p);
            }
        });

        h.runAtTickTime(42, () -> {
            try {
                Husk behindDoor = behindDoorRef.get();
                Husk behindBedrock = behindBedrockRef.get();
                h.assertBlockState(new BlockPos(5, 1, 6), BlockState::isAir, () -> "lower oak door half should be breached");
                h.assertBlockState(new BlockPos(5, 2, 6), BlockState::isAir, () -> "upper oak door half should be breached");
                h.assertTrue(behindDoor != null && behindDoor.getHealth() < doorStartRef.get(),
                        "husk behind breached door should take breach damage");
                h.assertTrue(!behindDoor.getActiveEffects().isEmpty(),
                        "husk behind breached door should receive concussive stun");

                h.assertBlockPresent(Blocks.BEDROCK, new BlockPos(11, 1, 6));
                h.assertTrue(behindBedrock != null && behindBedrock.getHealth() == bedrockStartRef.get(),
                        "C2 must not damage husk behind unbroken bedrock wall");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 60)
    public static void c4AndM57DetonatorOwnership(GameTestHelper h) {
        prepareArena(h);
        h.setBlock(6, 1, 6, Blocks.OAK_FENCE);
        h.setBlock(7, 1, 6, Blocks.GLASS);
        h.setBlock(6, 1, 8, Blocks.STONE);

        h.runAtTickTime(2, () -> {
            ServerPlayer owner = player(h, 5.5, 1.0, 9.0, 180, 0);
            ServerPlayer stranger = player(h, 9.5, 1.0, 9.0, 180, 0);
            try {
                // Place C4 owned by `owner`, retrieve it with sneak-click, then re-place for remote M57 detonation.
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

                // Re-place the refunded C4 for detonation test.
                var rePlace = owner.gameMode.useItemOn(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(floorTarget).add(0, 0.5, 0), Direction.UP, floorTarget, false));
                h.assertTrue(rePlace.consumesAction(), "failed to re-place refunded C4");

                // Stranger fires M57 -> owner's C4 must stay unarmed.
                stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M57_DETONATOR.get()));
                stranger.gameMode.useItem(stranger, h.getLevel(), stranger.getMainHandItem(), InteractionHand.MAIN_HAND);
                h.assertTrue(!h.getBlockState(new BlockPos(6, 1, 7)).getValue(C4ChargeBlock.ARMED),
                        "stranger M57 armed someone else's C4");

                // Owner fires M57 -> arms C4 cleanly.
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.M57_DETONATOR.get()));
                owner.gameMode.useItem(owner, h.getLevel(), owner.getMainHandItem(), InteractionHand.MAIN_HAND);
                h.assertTrue(h.getBlockState(new BlockPos(6, 1, 7)).getValue(C4ChargeBlock.ARMED),
                        "owner M57 failed to arm C4");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            } finally {
                leave(owner);
                leave(stranger);
            }
        });

        h.runAtTickTime(14, () -> {
            try {
                h.assertBlockState(new BlockPos(6, 1, 6), BlockState::isAir, () -> "C4 should break #apoc:breakable oak fence");
                h.assertBlockState(new BlockPos(7, 1, 6), BlockState::isAir, () -> "C4 should shatter glass");
                h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 1, 8));
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 90)
    public static void claymoreDirectionalCone(GameTestHelper h) {
        prepareArena(h);
        // Place Claymore at (7,1,8) facing NORTH (-Z).
        h.setBlock(7, 1, 8, Ordnance.CLAYMORE_BLOCK.get().defaultBlockState().setValue(ClaymoreBlock.FACING, Direction.NORTH));

        AtomicReference<Husk> behindRef = new AtomicReference<>();
        AtomicReference<Float> behindHpRef = new AtomicReference<>(0.0F);
        AtomicReference<Husk> frontRef = new AtomicReference<>();
        h.runAtTickTime(2, () -> {
            Husk behind = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 10));
            behindRef.set(behind);
            behindHpRef.set(behind.getHealth());
        });

        // Spawn front target at 10t (t=12) while Claymore is still arming (30t): must NOT trigger before 30t!
        h.runAtTickTime(12, () -> {
            Husk earlyTarget = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 6));
            earlyTarget.addTag("claymore_front");
            frontRef.set(earlyTarget);
        });
        h.runAtTickTime(26, () -> {
            try {
                h.assertTrue(h.getBlockState(new BlockPos(7, 1, 8)).is(Ordnance.CLAYMORE_BLOCK.get()),
                        "Claymore triggered before 30t arming finished (or triggered from behind)");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            }
        });

        // After 30t arming completes, scan runs within 4 ticks and detonates forward cone.
        h.runAtTickTime(50, () -> {
            try {
                h.assertBlockState(new BlockPos(7, 1, 8), BlockState::isAir,
                        () -> "armed Claymore should have detonated on front husk");
                Husk front = frontRef.get();
                Husk behind = behindRef.get();
                h.assertTrue(front != null && (front.isDeadOrDying() || front.getHealth() < 10.0F),
                        "front husk should take lethal directional shrapnel");
                h.assertTrue(behind != null && behind.getHealth() == behindHpRef.get(),
                        "husk 2m behind Claymore should take zero blast damage");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 100)
    public static void tripwireConnectsAndActivatesThrowable(GameTestHelper h) {
        prepareArena(h);
        AtomicReference<Husk> nearRef = new AtomicReference<>();
        AtomicReference<Float> hpBeforeRef = new AtomicReference<>(0.0F);

        h.runAtTickTime(2, () -> {
            // Place a 3-block horizontal tripwire along X: (5,1,7), (6,1,7), (7,1,7).
            ServerPlayer placer = player(h, 6.5, 1.0, 9.0, 180, 0);
            try {
                placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.TRIPWIRE_TRAP.get(), 3));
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
                h.assertTrue(!west.getValue(TripwireTrapBlock.NEG) && west.getValue(TripwireTrapBlock.POS),
                        "west connection mismatch");
                h.assertTrue(mid.getValue(TripwireTrapBlock.NEG) && mid.getValue(TripwireTrapBlock.POS),
                        "middle connection mismatch");
                h.assertTrue(east.getValue(TripwireTrapBlock.NEG) && !east.getValue(TripwireTrapBlock.POS),
                        "east connection mismatch");

                // Mount VOG-25 on west end (5,1,7), then test sneak-unhook refund, then remount.
                placer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ordnance.VOG25_GRENADE.get()));
                BlockPos westAbs = h.absolutePos(new BlockPos(5, 1, 7));
                BlockHitResult westHit = new BlockHitResult(Vec3.atCenterOf(westAbs), Direction.UP, westAbs, false);
                placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
                h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED),
                        "west segment should be loaded");

                placer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                placer.setShiftKeyDown(true);
                placer.gameMode.useItemOn(placer, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, westHit);
                placer.setShiftKeyDown(false);
                h.assertTrue(!h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED),
                        "unhook should clear LOADED");
                h.assertTrue(placer.getInventory().countItem(Ordnance.VOG25_GRENADE.get()) == 1,
                        "unhook should refund VOG-25");

                placer.gameMode.useItemOn(placer, h.getLevel(), placer.getMainHandItem(), InteractionHand.MAIN_HAND, westHit);
                h.assertTrue(h.getBlockState(new BlockPos(5, 1, 7)).getValue(TripwireTrapBlock.LOADED), "remount failed");
            } catch (Throwable t) {
                releaseArena(h);
                throw t;
            } finally {
                leave(placer);
            }

            // Victim near west end where grenade sits; second husk walks onto east wire (7,1,7) after 15t grace expires.
            Husk nearGrenade = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(4, 1, 7));
            nearRef.set(nearGrenade);
            hpBeforeRef.set(nearGrenade.getHealth());
        });

        h.runAtTickTime(22, () -> h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 1, 7)));
        h.runAtTickTime(47, () -> {
            try {
                Husk nearGrenade = nearRef.get();
                h.assertBlockState(new BlockPos(5, 1, 7), BlockState::isAir, () -> "west wire block should clear when tripped");
                h.assertBlockState(new BlockPos(6, 1, 7), BlockState::isAir, () -> "middle wire block should clear when tripped");
                h.assertBlockState(new BlockPos(7, 1, 7), BlockState::isAir, () -> "east wire block should clear when tripped");
                h.assertTrue(nearGrenade != null && (nearGrenade.isDeadOrDying() || nearGrenade.getHealth() < hpBeforeRef.get()),
                        "mounted VOG-25 should activate in place and damage victim");
                h.succeed();
            } finally {
                releaseArena(h);
            }
        });
    }

    @GameTest(template = ARENA, batch = BATCH, timeoutTicks = 40)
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
