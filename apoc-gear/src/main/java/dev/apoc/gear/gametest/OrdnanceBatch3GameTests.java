package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ordnance.BearTrapBlock;
import dev.apoc.gear.ordnance.BearTrapBlockEntity;
import dev.apoc.gear.ordnance.BouncingBettyBlock;
import dev.apoc.gear.ordnance.BouncingBettyBlockEntity;
import dev.apoc.gear.ordnance.CellphoneDetonatorItem;
import dev.apoc.gear.ordnance.DeployableShieldBlock;
import dev.apoc.gear.ordnance.DeployableShieldBlockEntity;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlock;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlockEntity;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.IedChargeBlock;
import dev.apoc.gear.ordnance.IedChargeBlockEntity;
import dev.apoc.gear.ordnance.LaserTripAlarmBlock;
import dev.apoc.gear.ordnance.LaserTripAlarmBlockEntity;
import dev.apoc.gear.ordnance.M57DetonatorItem;
import dev.apoc.gear.ordnance.MotionSensorBeaconBlockEntity;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.OrdnanceDamage;
import dev.apoc.gear.ordnance.OrdnanceSpec;
import dev.apoc.gear.ordnance.PressureMineBlock;
import dev.apoc.gear.ordnance.PressureMineBlockEntity;
import dev.apoc.gear.ordnance.ReconSensors;
import dev.apoc.gear.ordnance.SlamMineBlock;
import dev.apoc.gear.ordnance.SlamMineBlockEntity;
import dev.apoc.gear.ordnance.TacticalBinocularsItem;
import dev.apoc.gear.ordnance.TacticalShieldItem;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Explosion;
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

/** Deterministic GameTest suite for Batch 3 shields, deployable cover, explosive traps, WP grenade, and recon gadgets. */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class OrdnanceBatch3GameTests {
    private static final String ARENA = "gametest/arena";

    private OrdnanceBatch3GameTests() {}

    private static ServerPlayer player(GameTestHelper h, double x, double y, double z, float yaw) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "b3-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection conn = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(conn);
        server.getPlayerList().placeNewPlayer(conn, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        Vec3 abs = h.absoluteVec(new Vec3(x, y, z));
        player.teleportTo(h.getLevel(), abs.x, abs.y, abs.z, yaw, 0.0F);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        return player;
    }

    private static void remove(ServerPlayer p) {
        if (p.server.getPlayerList().getPlayer(p.getUUID()) == p) {
            p.server.getPlayerList().remove(p);
        }
    }

    @GameTest(template = ARENA, batch = "batch3_core")
    public static void grenadeSpecsAndBlastOrigin(GameTestHelper h) {
        h.assertTrue(OrdnanceSpec.RGN.maxDamage == 25.0F && OrdnanceSpec.RGN.radius == 6.0, "RGN tuning mismatch");
        h.assertTrue(OrdnanceSpec.RGD5.maxDamage == 25.0F && OrdnanceSpec.RGD5.radius == 6.5, "RGD5 tuning mismatch");
        h.assertTrue(OrdnanceSpec.VOG25.maxDamage == 26.0F && OrdnanceSpec.VOG25.radius == 6.2, "VOG25 tuning mismatch");
        h.assertTrue(OrdnanceSpec.M67.maxDamage == 28.0F && OrdnanceSpec.M67.radius == 8.5, "M67 tuning mismatch");
        h.assertTrue(OrdnanceSpec.F1.maxDamage == 34.0F && OrdnanceSpec.F1.radius == 10.0, "F1 tuning mismatch");

        Vec3 origin = h.absoluteVec(new Vec3(8.5, 1.28, 8.5));
        DamageSource src = OrdnanceDamage.directional(
                h.getLevel(), OrdnanceDamage.SHRAPNEL_BLAST, null, origin, new Vec3(0.0, 1.0, 0.0));
        h.assertTrue(src.getSourcePosition() != null && src.getSourcePosition().distanceTo(origin) < 0.001,
                "directional DamageSource must preserve exact in-air origin, got " + src.getSourcePosition());

        Husk victim = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 8));
        OrdnanceBlast.detonateShrapnel(h.getLevel(), OrdnanceBlast.OrdnanceOwner.NONE, origin,
                OrdnanceSpec.RGD5.radius, OrdnanceSpec.RGD5.maxDamage, OrdnanceSpec.RGD5.glassRadius,
                OrdnanceDamage.SHRAPNEL_BLAST, OrdnanceSpec.RGD5.noiseLoudness, OrdnanceSpec.RGD5.noiseKind);
        h.assertTrue(!victim.isAlive(), "point-blank 25-damage RGD-5 should kill a 20-HP Husk");
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "batch3_shields")
    public static void shieldsBlockAndInterceptAp(GameTestHelper h) {
        ResourceKey<DamageType> apKey = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGear.id("gametest/ap_round"));
        ServerPlayer holder = player(h, 6.5, 1.0, 6.5, 0.0F);
        holder.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Ordnance.BALLISTIC_SHIELD.get()));
        holder.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 8; i++) holder.doTick();
        h.assertTrue(holder.isBlocking(), "ballistic shield should be blocking after 8 ticks");

        Vec3 front = holder.position().add(0.0, 1.0, 3.0);
        float hpBeforeBlast = holder.getHealth();
        holder.hurt(OrdnanceDamage.directional(h.getLevel(), OrdnanceDamage.HIGH_EXPLOSIVE, null, front, new Vec3(0, 0, -1)), 10.0F);
        h.assertTrue(holder.getHealth() >= hpBeforeBlast - 0.1F,
                "raised ballistic shield should block frontal blast, hp=" + holder.getHealth());

        // Bypass-shield AP round from front (+Z): Vant-VM ballistic shield intercepts 85% (10 -> 1.5).
        holder.invulnerableTime = 0;
        float hpBeforeAp = holder.getHealth();
        DamageSource frontAp = new DamageSource(
                h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(apKey),
                null, null, front);
        holder.hurt(frontAp, 10.0F);
        float apLost = hpBeforeAp - holder.getHealth();
        h.assertTrue(Math.abs(apLost - 1.5F) < 0.2F,
                "ballistic shield should intercept 85% of frontal AP round (~1.5 dmg), lost=" + apLost);

        // Rear AP round (-Z): outside front 100-degree cone -> full 10 damage.
        holder.invulnerableTime = 0;
        holder.setHealth(20.0F);
        DamageSource rearAp = new DamageSource(
                h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(apKey),
                null, null, holder.position().add(0.0, 1.0, -3.0));
        holder.hurt(rearAp, 10.0F);
        h.assertTrue(Math.abs((20.0F - holder.getHealth()) - 10.0F) < 0.2F,
                "rear AP round should bypass frontal shield cone, hp=" + holder.getHealth());

        // Briefcase shield rapid raise (3 ticks >= 2): intercepts 50% of frontal AP round (10 -> 5.0).
        holder.stopUsingItem();
        holder.invulnerableTime = 0;
        holder.setHealth(20.0F);
        holder.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Ordnance.BRIEFCASE_SHIELD.get()));
        holder.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 3; i++) holder.doTick();
        holder.hurt(frontAp, 10.0F);
        float briefLost = 20.0F - holder.getHealth();
        h.assertTrue(Math.abs(briefLost - 5.0F) < 0.2F,
                "briefcase shield should intercept 50% of frontal AP round after 3 ticks (~5.0 dmg), lost=" + briefLost);

        h.assertTrue(Ordnance.RIOT_SHIELD.get().kind() == TacticalShieldItem.Kind.RIOT, "riot kind");
        remove(holder);
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "batch3_shields")
    public static void deployableShieldDurabilityAndPickup(GameTestHelper h) {
        BlockPos rel = new BlockPos(5, 1, 5);
        BlockPos abs = h.absolutePos(rel);
        h.setBlock(rel, Ordnance.DEPLOYABLE_SHIELD_BLOCK.get().defaultBlockState().setValue(DeployableShieldBlock.FACING, Direction.NORTH));
        DeployableShieldBlockEntity be = (DeployableShieldBlockEntity) h.getLevel().getBlockEntity(abs);
        h.assertTrue(be != null, "missing deployable shield BE");
        AreaStrikeEvent.post(h.getLevel(), Vec3.atCenterOf(abs).add(0, 0, -1), 5.0F, 28.0F, ApocGear.id("test"), null);
        h.assertTrue(be.damageTaken() == 35, "AreaStrikeEvent should add 35 wear, got " + be.damageTaken());

        ServerPlayer p = player(h, 5.5, 1.0, 6.2, 180.0F);
        p.setShiftKeyDown(true);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.SOUTH, abs, false);
        h.getLevel().getBlockState(abs).useWithoutItem(h.getLevel(), p, hit);
        h.assertTrue(h.getLevel().getBlockState(abs).isAir(), "shield should pack up on sneak right-click");
        ItemStack found = p.getInventory().items.stream().filter(s -> s.is(Ordnance.DEPLOYABLE_SHIELD.get())).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(!found.isEmpty() && found.getDamageValue() == 35,
                "packed deployable shield must preserve wear 35, got " + found.getDamageValue());
        remove(p);
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "batch3_traps", timeoutTicks = 120)
    public static void pressureMineAndBouncingBetty(GameTestHelper h) {
        BlockPos pmRel = new BlockPos(3, 1, 3);
        BlockPos bbRel = new BlockPos(11, 1, 11);
        h.setBlock(pmRel, Ordnance.PRESSURE_MINE_BLOCK.get().defaultBlockState());
        h.setBlock(bbRel, Ordnance.BOUNCING_BETTY_BLOCK.get().defaultBlockState());

        AtomicBoolean spawnedVictims = new AtomicBoolean();
        AtomicBoolean sawLeap = new AtomicBoolean();
        h.onEachTick(() -> {
            if (h.getTick() == 35 && !spawnedVictims.get()) {
                spawnedVictims.set(true);
                h.spawnWithNoFreeWill(EntityType.HUSK, pmRel);
                h.spawnWithNoFreeWill(EntityType.HUSK, bbRel.east());
            }
            if (h.getLevel().getBlockEntity(h.absolutePos(bbRel)) instanceof BouncingBettyBlockEntity bb && bb.isLeaping()) {
                sawLeap.set(true);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(pmRel)).isAir(), "pressure mine must detonate when stepped on");
            h.assertTrue(sawLeap.get(), "bouncing betty must enter leaping phase before detonating");
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(bbRel)).isAir(), "bouncing betty must finish leaping and detonate");
        });
    }

    @GameTest(template = ARENA, batch = "batch3_traps", timeoutTicks = 80)
    public static void doorBoobyTrapLoadUnloadAndTrigger(GameTestHelper h) {
        BlockPos doorLower = new BlockPos(8, 1, 8);
        BlockPos doorUpper = doorLower.above();
        h.setBlock(doorLower, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(doorUpper, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos trapRel = doorLower.north();
        BlockPos trapAbs = h.absolutePos(trapRel);
        h.setBlock(trapRel, Ordnance.DOOR_BOOBY_TRAP_BLOCK.get().defaultBlockState().setValue(DoorBoobyTrapBlock.FACING, Direction.NORTH));

        ServerPlayer p = player(h, 8.5, 1.0, 6.0, 0.0F);
        p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.M67_GRENADE.toStack());
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(trapAbs), Direction.NORTH, trapAbs, false);
        h.getLevel().getBlockState(trapAbs).useItemOn(p.getMainHandItem(), h.getLevel(), p, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(h.getLevel().getBlockState(trapAbs).getValue(DoorBoobyTrapBlock.LOADED), "trap should load M67");

        // Sneak unload returns grenade safely
        p.setShiftKeyDown(true);
        h.getLevel().getBlockState(trapAbs).useWithoutItem(h.getLevel(), p, hit);
        h.assertTrue(!h.getLevel().getBlockState(trapAbs).getValue(DoorBoobyTrapBlock.LOADED), "trap should unload");
        h.assertTrue(p.getInventory().countItem(Ordnance.M67_GRENADE.get()) == 1, "unloading should refund 1 M67");

        // Reload VOG-25 and open the door -> must spawn ThrownOrdnanceEntity!
        p.setShiftKeyDown(false);
        p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.VOG25_GRENADE.toStack());
        h.getLevel().getBlockState(trapAbs).useItemOn(p.getMainHandItem(), h.getLevel(), p, InteractionHand.MAIN_HAND, hit);
        BlockPos doorAbs = h.absolutePos(doorLower);
        h.getLevel().setBlock(doorAbs, h.getLevel().getBlockState(doorAbs).setValue(DoorBlock.OPEN, true), 3);

        h.runAfterDelay(3, () -> {
            var thrown = h.getLevel().getEntitiesOfClass(ThrownOrdnanceEntity.class, new net.minecraft.world.phys.AABB(trapAbs).inflate(2.0));
            h.assertTrue(!thrown.isEmpty(), "opening booby-trapped door must spawn live grenade");
            remove(p);
            h.succeed();
        });
    }

    @GameTest(template = ARENA, batch = "batch3_traps", timeoutTicks = 100)
    public static void slamMineIedAndCellphone(GameTestHelper h) {
        BlockPos wallRel = new BlockPos(4, 1, 8);
        BlockPos slamRel = new BlockPos(4, 1, 7);
        BlockPos slamRemoteRel = new BlockPos(12, 1, 12);
        BlockPos iedRel = new BlockPos(10, 1, 4);
        h.setBlock(wallRel, Blocks.STONE);
        h.setBlock(slamRel, Ordnance.SLAM_MINE_BLOCK.get().defaultBlockState().setValue(SlamMineBlock.FACING, Direction.NORTH));
        h.setBlock(slamRemoteRel, Ordnance.SLAM_MINE_BLOCK.get().defaultBlockState().setValue(SlamMineBlock.FACING, Direction.WEST));
        h.setBlock(iedRel, Ordnance.IED_CHARGE_BLOCK.get().defaultBlockState().setValue(IedChargeBlock.FACING, Direction.EAST));

        ServerPlayer p = player(h, 2.5, 1.0, 2.5, 0.0F);
        ((SlamMineBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(slamRemoteRel))).setOwner(OrdnanceBlast.OrdnanceOwner.of(p));
        ((IedChargeBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(iedRel))).setOwner(OrdnanceBlast.OrdnanceOwner.of(p));

        h.assertTrue(M57DetonatorItem.detonateOwned(h.getLevel(), p) == 1, "M57 should trigger the 1 owned SLAM mine");
        h.assertTrue(CellphoneDetonatorItem.dialOwned(h.getLevel(), p) == 1, "cellphone should dial the 1 owned IED");

        h.runAfterDelay(36, () -> {
            h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(4, 1, 5));
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(slamRemoteRel)).isAir(), "M57 SLAM should detonate");
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(iedRel)).isAir(), "dialed IED should detonate after ringtone");
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(slamRel)).isAir(), "IR-tripped SLAM should detonate");
            remove(p);
        });
    }

    @GameTest(template = ARENA, batch = "batch3_traps", timeoutTicks = 80)
    public static void bearTrapWireAndLaserAlarm(GameTestHelper h) {
        BlockPos trapRel = new BlockPos(5, 1, 5);
        BlockPos laserRel = new BlockPos(8, 2, 10);
        h.setBlock(trapRel, Ordnance.BEAR_TRAP_BLOCK.get().defaultBlockState());
        h.setBlock(laserRel, Ordnance.LASER_TRIP_ALARM_BLOCK.get().defaultBlockState().setValue(LaserTripAlarmBlock.FACING, Direction.NORTH));
        Husk victim = h.spawnWithNoFreeWill(EntityType.HUSK, trapRel);
        float startHp = victim.getHealth();

        AtomicBoolean heardAlarm = new AtomicBoolean();
        Consumer<NoiseEvent> listener = e -> {
            if (e.kind().equals(ApocGear.id("laser_trip_alarm"))) heardAlarm.set(true);
        };
        NeoForge.EVENT_BUS.addListener(listener);

        h.runAfterDelay(6, () -> {
            h.assertTrue(!h.getLevel().getBlockState(h.absolutePos(trapRel)).getValue(BearTrapBlock.ARMED),
                    "bear trap should snap shut");
            h.assertTrue(victim.getHealth() < startHp, "bear trap should hurt victim");
            BearTrapBlockEntity tbe = (BearTrapBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(trapRel));
            h.assertTrue(tbe != null && tbe.pinTicks() > 0, "bear trap should pin victim");

            // Trip laser alarm beam
            h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 8));
        });
        h.runAfterDelay(15, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            h.assertTrue(h.getLevel().getBlockState(h.absolutePos(laserRel)).getValue(LaserTripAlarmBlock.TRIGGERED),
                    "laser trip alarm should enter triggered state");
            h.assertTrue(heardAlarm.get(), "laser trip alarm must post NoiseEvent");
            h.succeed();
        });
    }

    @GameTest(template = ARENA, batch = "batch3_misc", timeoutTicks = 80)
    public static void wpGrenadeAndReconGadgets(GameTestHelper h) {
        Vec3 wpPos = h.absoluteVec(new Vec3(8.5, 1.4, 8.5));
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 1, 8));
        OrdnanceBlast.detonateWhitePhosphorus(h.getLevel(), OrdnanceBlast.OrdnanceOwner.NONE, wpPos, OrdnanceSpec.M15_WP);
        var zones = h.getLevel().getEntitiesOfClass(HazardZoneEntity.class, new net.minecraft.world.phys.AABB(wpPos, wpPos).inflate(3.0));
        h.assertTrue(!zones.isEmpty() && zones.getFirst().kind() == HazardZoneEntity.Kind.WHITE_PHOSPHORUS,
                "M15 WP should spawn WHITE_PHOSPHORUS hazard zone");
        h.assertTrue(husk.isOnFire(), "M15 WP burst should ignite nearby husk");
        zones.forEach(HazardZoneEntity::discard);

        ServerPlayer p = player(h, 4.5, 1.0, 4.5, 0.0F);
        ItemStack bino = Ordnance.TACTICAL_BINOCULARS.toStack();
        h.assertTrue(!TacticalBinocularsItem.isHighZoom(bino), "binoculars should default to 4X");
        p.setShiftKeyDown(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, bino);
        bino.use(h.getLevel(), p, InteractionHand.MAIN_HAND);
        h.assertTrue(TacticalBinocularsItem.isHighZoom(bino), "sneak-use should toggle binoculars to 8X");

        // Shot detector detection in chest rig
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.assertTrue(!ReconSensors.carriesShotDetector(p), "empty player must not carry shot detector");
        ItemStack rig = ApocGear.D3CRM_RIG.toStack();
        rig.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(Ordnance.SHOT_DETECTOR.toStack())));
        Gear.of(p).set(GearSlot.RIG, rig);
        h.assertTrue(ReconSensors.carriesShotDetector(p), "worn chest rig containing shot detector must activate detection");
        remove(p);
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "batch3_misc", timeoutTicks = 60)
    public static void concertinaWireAndMotionBeacon(GameTestHelper h) {
        // Concertina wire slows, damages moving entities, and clears cleanly under explosives.
        BlockPos wireRel = new BlockPos(4, 1, 4);
        BlockPos wireAbs = h.absolutePos(wireRel);
        h.setBlock(wireRel, Ordnance.CONCERTINA_WIRE_BLOCK.get().defaultBlockState());
        Husk walker = h.spawnWithNoFreeWill(EntityType.HUSK, wireRel);
        walker.tickCount = 12;
        walker.setDeltaMovement(0.25, 0.0, 0.0);
        float wireStart = walker.getHealth();
        h.getLevel().getBlockState(wireAbs).entityInside(h.getLevel(), wireAbs, walker);
        h.assertTrue(walker.getHealth() < wireStart, "moving inside concertina wire must inflict razor damage");
        walker.discard();
        OrdnanceBlast.breakBreakables(h.getLevel(), OrdnanceBlast.OrdnanceOwner.NONE, Vec3.atCenterOf(wireAbs), 2.0);
        h.assertTrue(h.getLevel().getBlockState(wireAbs).isAir(), "explosives must clear concertina wire");

        // Motion sensor beacon ignores sneaking player, detects moving non-sneaking husk.
        BlockPos beaconRel = new BlockPos(10, 1, 10);
        BlockPos beaconAbs = h.absolutePos(beaconRel);
        h.setBlock(beaconRel, Ordnance.MOTION_SENSOR_BEACON_BLOCK.get().defaultBlockState());
        MotionSensorBeaconBlockEntity be = (MotionSensorBeaconBlockEntity) h.getLevel().getBlockEntity(beaconAbs);
        h.assertTrue(be != null, "missing motion sensor beacon BE");

        ServerPlayer sneaker = player(h, 12.5, 1.0, 10.5, 0.0F);
        sneaker.setShiftKeyDown(true);
        sneaker.setDeltaMovement(0.2, 0.0, 0.0);
        be.armForTest();
        MotionSensorBeaconBlockEntity.serverTick(h.getLevel(), beaconAbs, h.getLevel().getBlockState(beaconAbs), be);
        h.assertTrue(be.lastContacts() == 0, "sneaking player must not trigger motion sensor beacon, got " + be.lastContacts());
        remove(sneaker);

        Husk mover = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(12, 1, 10));
        mover.setDeltaMovement(0.2, 0.0, 0.0);
        be.armForTest();
        MotionSensorBeaconBlockEntity.serverTick(h.getLevel(), beaconAbs, h.getLevel().getBlockState(beaconAbs), be);
        h.assertTrue(be.lastContacts() == 1, "walking non-sneaking target must trigger motion sensor beacon, got " + be.lastContacts());
        h.succeed();
    }

    /** An explosion that would blow the cover away only wears it: it must not drop one as well, as it does what it destroys. */
    @GameTest(template = ARENA, batch = "batch3_shields")
    public static void explosionWearsDeployableShieldAndDropsNone(GameTestHelper h) {
        BlockPos rel = new BlockPos(5, 1, 5);
        BlockPos abs = h.absolutePos(rel);
        h.setBlock(rel, Ordnance.DEPLOYABLE_SHIELD_BLOCK.get().defaultBlockState());
        Vec3 at = Vec3.atCenterOf(abs);
        new Explosion(h.getLevel(), null, at.x, at.y, at.z, 6.0F, false, Explosion.BlockInteraction.DESTROY, java.util.List.of(abs))
                .finalizeExplosion(false);
        h.assertTrue(h.getLevel().getBlockEntity(abs) instanceof DeployableShieldBlockEntity be && be.damageTaken() == 35,
                "the cover should stand, worn by 35");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(abs).inflate(3.0)).isEmpty(),
                "the cover still stands and dropped another");
        h.succeed();
    }

    /** TaCZ's bullets are in {@code #tacz:bullets} and not in {@code #minecraft:is_projectile}: the half of one that pierces is stopped too. */
    @GameTest(template = ARENA, batch = "batch3_shields")
    public static void ballisticShieldStopsGunfire(GameTestHelper h) {
        ServerPlayer holder = player(h, 6.5, 1.0, 6.5, 0.0F);
        holder.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Ordnance.BALLISTIC_SHIELD.get()));
        holder.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 8; i++) holder.doTick();
        holder.invulnerableTime = 0;
        float before = holder.getHealth();
        holder.hurt(new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, ApocGear.id("gametest/bullet"))),
                null, null, holder.position().add(0.0, 1.0, 3.0)), 10.0F);
        float lost = before - holder.getHealth();
        remove(holder);
        h.assertTrue(Math.abs(lost - 1.5F) < 0.2F, "the shield should take 85% of the piercing half of a bullet, 8.5 of 10; lost " + lost);
        h.succeed();
    }

    /** A player's walking shows on the server only as his known movement: block entities tick after him, before his next packets. */
    @GameTest(template = ARENA, batch = "batch3_misc")
    public static void motionBeaconFeelsPlayersWalk(GameTestHelper h) {
        BlockPos rel = new BlockPos(10, 1, 10);
        BlockPos abs = h.absolutePos(rel);
        h.setBlock(rel, Ordnance.MOTION_SENSOR_BEACON_BLOCK.get().defaultBlockState());
        MotionSensorBeaconBlockEntity be = (MotionSensorBeaconBlockEntity) h.getLevel().getBlockEntity(abs);
        ServerPlayer walker = player(h, 12.5, 1.0, 10.5, 0.0F);
        walker.setDeltaMovement(Vec3.ZERO);
        walker.setOldPosAndRot();
        walker.setKnownMovement(new Vec3(0.2, 0.0, 0.0));
        be.armForTest();
        MotionSensorBeaconBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
        int walking = be.lastContacts();
        walker.setKnownMovement(Vec3.ZERO);
        be.armForTest();
        MotionSensorBeaconBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
        int standing = be.lastContacts();
        remove(walker);
        h.assertTrue(walking == 1, "a player walking past should be felt, contacts " + walking);
        h.assertTrue(standing == 0, "a player standing still should not be, contacts " + standing);
        h.succeed();
    }

    /** Clients are told that the grenade is out of the bracket: an update with nothing in it would not be read. */
    @GameTest(template = ARENA, batch = "batch3_traps")
    public static void clientsSeeTheDoorTrapEmptied(GameTestHelper h) {
        BlockPos rel = new BlockPos(3, 1, 3);
        BlockPos abs = h.absolutePos(rel);
        h.setBlock(rel, Ordnance.DOOR_BOOBY_TRAP_BLOCK.get().defaultBlockState());
        DoorBoobyTrapBlockEntity be = (DoorBoobyTrapBlockEntity) h.getLevel().getBlockEntity(abs);
        DoorBoobyTrapBlockEntity seen = new DoorBoobyTrapBlockEntity(abs, be.getBlockState());
        be.setPayload(Ordnance.M67_GRENADE.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, false);
        seen.onDataPacket(null, be.getUpdatePacket(), h.getLevel().registryAccess());
        h.assertTrue(seen.payload().is(Ordnance.M67_GRENADE.get()), "clients should see the grenade in the bracket");
        be.clearPayload();
        seen.onDataPacket(null, be.getUpdatePacket(), h.getLevel().registryAccess());
        h.assertTrue(seen.payload().isEmpty(), "clients still see the grenade that was taken out");
        h.succeed();
    }

    /** White phosphorus burns whoever is in it: nobody throws it as smoke to hide behind ({@code #apoc_mobs:smokes}), only as a grenade. */
    @GameTest(template = ARENA, batch = "batch3_misc")
    public static void whitePhosphorusIsNoCover(GameTestHelper h) {
        ItemStack wp = Ordnance.M15_WP_GRENADE.toStack();
        h.assertTrue(wp.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "grenades"))), "it is a grenade");
        h.assertFalse(wp.is(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "smokes"))), "it is thrown as cover");
        h.succeed();
    }

    /** Who was taken elsewhere while the jaws held him is not pulled back to them. */
    @GameTest(template = ARENA, batch = "batch3_traps", timeoutTicks = 60)
    public static void bearTrapLetsGoOfWhoIsElsewhere(GameTestHelper h) {
        BlockPos rel = new BlockPos(4, 1, 4);
        h.setBlock(rel, Ordnance.BEAR_TRAP_BLOCK.get().defaultBlockState());
        Husk victim = h.spawnWithNoFreeWill(EntityType.HUSK, rel);
        Vec3 elsewhere = h.absoluteVec(new Vec3(12.5, 1.0, 12.5));
        h.runAfterDelay(6, () -> {
            h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(rel)) instanceof BearTrapBlockEntity be && be.pinTicks() > 0, "the trap should hold him");
            victim.teleportTo(elsewhere.x, elsewhere.y, elsewhere.z);
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(victim.position().distanceTo(elsewhere) < 1.0, "the trap pulled him back, he is at " + h.relativeVec(victim.position()));
            h.succeed();
        });
    }
}
