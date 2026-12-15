package dev.apoc.facility.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.weapon.EmplacementBlockEntity;
import dev.apoc.facility.weapon.EmplacementKind;
import dev.apoc.facility.weapon.EmplacementSeat;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.OrdnanceProjectile;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.tag.ApocTags;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Modern ground ordnance emplacements: surge-rolled ammo & legacy BE migration, grenade launcher arming distance,
 * mortar high-angle ballistic arc & sight estimation, and recoilless rifle direct armor-piercing hit + rear Venturi backblast.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class GroundWeaponsGameTests {
    private static final String RANGE = "gametest/empty_48";
    private static final BlockPos GUN = new BlockPos(24, 0, 42);

    private GroundWeaponsGameTests() {}

    /** Broken/refused checks, surge-rolled ammo persistence, and legacy mortar BE materialization on chunk load. */
    @GameTest(template = RANGE, batch = "ground-ammo")
    public static void surgeAmmoAndLegacyChunkLoad(GameTestHelper h) {
        place(h, MilitaryBlocks.MORTAR.get(), true);
        ServerPlayer player = player(h);
        try {
            use(h, player);
            h.assertFalse(player.isPassenger(), "broken ordnance emplacement must not be manned");

            place(h, MilitaryBlocks.MORTAR.get(), false);
            BlockPos absGun = h.absolutePos(GUN);
            LevelChunk chunk = h.getLevel().getChunkAt(absGun);
            chunk.removeBlockEntity(absGun);
            h.assertTrue(chunk.getBlockEntity(absGun, LevelChunk.EntityCreationType.CHECK) == null, "expected BE removed");
            NeoForge.EVENT_BUS.post(new ChunkEvent.Load(chunk, false));
            h.assertTrue(chunk.getBlockEntity(absGun, LevelChunk.EntityCreationType.CHECK) instanceof EmplacementBlockEntity,
                    "legacy mortar should recreate EmplacementBlockEntity on chunk load");

            Consumer<PlayerActionEvent> refuse = e -> {
                if (e.player() == player && e.action().equals(FixedWeapons.ACTION)) e.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(refuse);
            try {
                use(h, player);
                h.assertFalse(player.isPassenger(), "canceled PlayerActionEvent should block manning");
            } finally {
                NeoForge.EVENT_BUS.unregister(refuse);
            }

            Set<Integer> rolled = new HashSet<>();
            for (long epoch = 1; epoch <= 10; epoch++) {
                long e = epoch;
                EmplacementBlockEntity.setRegionsForTests(
                        (lvl, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, e));
                use(h, player);
                h.assertTrue(player.getVehicle() instanceof EmplacementSeat, "expected player on EmplacementSeat");
                EmplacementBlockEntity be = h.getBlockEntity(GUN);
                int ammo = be.ammo();
                h.assertTrue(ammo >= FacilityConfig.mortarAmmoMin() && ammo <= FacilityConfig.mortarAmmoMax(),
                        "mortar ammo out of bounds: " + ammo);
                rolled.add(ammo);
                player.stopRiding();
            }
            h.assertTrue(rolled.size() >= 2, "ammo should vary across surges: " + rolled);
        } finally {
            EmplacementBlockEntity.setRegionsForTests(null);
            leave(player);
        }
        h.succeed();
    }

    /** Grenades under minimum arming distance deal only blunt kinetic dud damage; past arming distance they explode without breaking blocks. */
    @GameTest(template = RANGE, batch = "ground-grenade")
    public static void grenadeArmingDistanceSeparatesDudFromBlast(GameTestHelper h) {
        place(h, MilitaryBlocks.GRENADE_LAUNCHER.get(), false);
        // Close targets at ~3.5 blocks (< 8.0m arming distance)
        IronGolem closeTarget = golem(h, 24.5, 0, 38.5);
        IronGolem closeBystander = golem(h, 26.8, 0, 38.5);

        ServerPlayer gunner = player(h);
        use(h, gunner);
        loadAmmo(h, 10);
        gunner.lookAt(EntityAnchorArgument.Anchor.EYES, closeTarget.getBoundingBox().getCenter());

        EmplacementSeat seat = (EmplacementSeat) gunner.getVehicle();
        h.startSequence()
                .thenExecute(() -> seat.pull(gunner, true))
                .thenExecuteAfter(4, () -> {
                    seat.pull(gunner, false);
                    float tLost = lost(closeTarget);
                    float bLost = lost(closeBystander);
                    check(h, gunner, Math.abs(tLost - FacilityConfig.grenadeLauncherDirectDudDamage()) < 0.2F,
                            "close dud hit should deal blunt impact (~9), got " + tLost);
                    check(h, gunner, bLost == 0.0F, "unarmed dud must NOT splash bystander, lost=" + bLost);
                    DamageSource dud = closeTarget.getLastDamageSource();
                    check(h, gunner, dud != null && dud.is(ApocTags.DamageTypes.BLUNT) && !dud.is(ApocTags.DamageTypes.PIERCING),
                            "dud hit should be blunt, not piercing: " + (dud == null ? null : dud.typeHolder().getRegisteredName()));
                    closeTarget.discard();
                    closeBystander.discard();
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    // Far target at 16.5 blocks (>= 8.0m arming distance) + bystander, with floor stone under them
                    h.setBlock(new BlockPos(24, -1, 26), Blocks.STONE);
                    IronGolem farTarget = golem(h, 24.5, 0, 26.0);
                    IronGolem farBystander = golem(h, 26.5, 0, 26.0);
                    gunner.lookAt(EntityAnchorArgument.Anchor.EYES, farTarget.getBoundingBox().getCenter().add(0, 1.3, 0));
                    seat.pull(gunner, true);
                    h.runAfterDelay(22, () -> {
                        try {
                            seat.pull(gunner, false);
                            h.assertTrue(lost(farTarget) > FacilityConfig.grenadeLauncherDirectDudDamage(),
                                    "armed grenade should detonate for blast damage, lost=" + lost(farTarget));
                            h.assertTrue(lost(farBystander) > 0.0F,
                                    "armed grenade blast should hit bystander, lost=" + lost(farBystander));
                            h.assertBlockPresent(Blocks.STONE, new BlockPos(24, -1, 26));
                        } finally {
                            leave(gunner);
                        }
                        h.succeed();
                    });
                });
    }

    /** Mortar clamps elevation [45, 85], monotonic range table, and lands high-angle blast onto distant target. */
    @GameTest(template = RANGE, batch = "ground-mortar", skyAccess = true, timeoutTicks = 120)
    public static void mortarRangeTableAndIndirectBlast(GameTestHelper h) {
        int farRange = OrdnanceProjectile.estimateFlatMeters(-45.0F);
        int midRange = OrdnanceProjectile.estimateFlatMeters(-65.0F);
        int nearRange = OrdnanceProjectile.estimateFlatMeters(-85.0F);
        h.assertTrue(farRange > midRange && midRange > nearRange && farRange >= 60 && nearRange <= 16,
                "invalid mortar range curve: 45=" + farRange + " 65=" + midRange + " 85=" + nearRange);

        // Place mortar aiming north toward a target at ~15m (~27 blocks north from z=42 -> z=15? At -83 deg pitch, ~16m -> z=26)
        place(h, MilitaryBlocks.MORTAR.get(), false);
        IronGolem target = golem(h, 24.5, 0, 26.5);
        IronGolem nearby = golem(h, 28.0, 0, 26.5);
        ServerPlayer gunner = player(h);
        gunner.setXRot(35.0F);
        use(h, gunner);
        h.assertTrue(near(gunner.getXRot(), 0.0F),
                "manning mortar should lift downward-looking view to horizon, got " + gunner.getXRot());
        loadAmmo(h, 4);

        // Forward view clamps to [-30, +15] while barrel elevation maps linearly to [45°, 85°]
        h.assertTrue(near(EmplacementSeat.clampPitch(EmplacementKind.MORTAR, 45.0F), 15.0F), "mortar forward view down clamp");
        h.assertTrue(near(EmplacementSeat.clampPitch(EmplacementKind.MORTAR, -60.0F), -30.0F), "mortar forward view up clamp");
        h.assertTrue(near(EmplacementSeat.aimPitch(EmplacementKind.MORTAR, 15.0F), -85.0F), "mortar steep max elevation");
        h.assertTrue(near(EmplacementSeat.aimPitch(EmplacementKind.MORTAR, -30.0F), -45.0F), "mortar far min elevation");

        // Looking forward at +12.75° maps to -83° tube pitch (~16m north) -> lands near z = 42 - 16 = 26!
        gunner.setYRot(180.0F);
        gunner.setXRot(12.75F);
        EmplacementSeat seat = (EmplacementSeat) gunner.getVehicle();
        seat.pull(gunner, true);
        h.runAfterDelay(2, () -> seat.pull(gunner, false));
        h.runAfterDelay(90, () -> {
            try {
                EmplacementBlockEntity be = h.getBlockEntity(GUN);
                int liveShells = h.getEntities(FixedWeapons.MORTAR_SHELL.get()).size();
                h.assertTrue(lost(target) > 10.0F && lost(nearby) > 0.0F,
                        "mortar high-angle shell missed distant targets: tLost=" + lost(target)
                                + " nLost=" + lost(nearby) + " ammo=" + be.ammo()
                                + " liveShells=" + liveShells + " passenger=" + gunner.isPassenger());
                DamageSource src = target.getLastDamageSource();
                h.assertTrue(src != null && src.is(DamageTypeTags.IS_EXPLOSION), "mortar damage should be explosion");
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** Recoilless rifle deals piercing direct + splash damage forward, ignites rear cone, and reflects off rear wall onto gunner. */
    @GameTest(template = RANGE, batch = "ground-recoilless", timeoutTicks = 140)
    public static void recoillessHitAndVenturiBackblast(GameTestHelper h) {
        place(h, MilitaryBlocks.RECOILLESS_RIFLE.get(), false);
        IronGolem forwardTarget = golem(h, 24.5, 0, 26.5);
        IronGolem rearVictim = golem(h, 24.5, 0, 45.0); // 2.5 blocks behind breech facing south (+Z)

        ServerPlayer gunner = player(h);
        use(h, gunner);
        loadAmmo(h, 4);
        gunner.lookAt(EntityAnchorArgument.Anchor.EYES, forwardTarget.getBoundingBox().getCenter());
        float initialGunnerHealth = gunner.getHealth();

        EmplacementSeat seat = (EmplacementSeat) gunner.getVehicle();
        seat.pull(gunner, true);
        h.runAfterDelay(2, () -> seat.pull(gunner, false));

        h.runAfterDelay(10, () -> {
            check(h, gunner, lost(forwardTarget) >= FacilityConfig.recoillessDirectDamage() - 0.5F,
                    "recoilless direct piercing hit missed: lost=" + lost(forwardTarget));
            DamageSource fwdSrc = forwardTarget.getLastDamageSource();
            check(h, gunner, fwdSrc != null && fwdSrc.is(ApocTags.DamageTypes.PIERCING),
                    "recoilless forward direct hit should be piercing");

            check(h, gunner, lost(rearVictim) >= FacilityConfig.recoillessBackblastDamage() - 0.5F,
                    "rear Venturi backblast failed to hit victim behind breech: lost=" + lost(rearVictim));
            check(h, gunner, rearVictim.getRemainingFireTicks() > 0, "backblast should ignite victim");
            check(h, gunner, gunner.getHealth() == initialGunnerHealth,
                    "side-offset gunner should be clear of open-air backblast");

            // Now block rear breech within 1.5 blocks with a solid stone wall and wait for 0.35 rds/s reload (~58 ticks) before firing!
            h.setBlock(new BlockPos(24, 1, 44), Blocks.STONE);
            h.runAfterDelay(55, () -> seat.pull(gunner, true));
            h.runAfterDelay(62, () -> {
                try {
                    seat.pull(gunner, false);
                    h.assertTrue(gunner.getHealth() < initialGunnerHealth,
                            "solid wall behind breech should reflect backblast onto gunner");
                } finally {
                    leave(gunner);
                }
                h.succeed();
            });
        });
    }

    private static void place(GameTestHelper h, net.minecraft.world.level.block.Block block, boolean broken) {
        h.setBlock(GUN, block.defaultBlockState()
                .setValue(FixedWeaponBlock.FACING, Direction.NORTH)
                .setValue(FixedWeaponBlock.BROKEN, broken));
    }

    private static ServerPlayer player(GameTestHelper h) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(
                h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        for (int i = 0; i < 60; i++) {
            player.tick();
        }
        Vec3 at = h.absoluteVec(new Vec3(26.0, 0.0, 44.0));
        player.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        return player;
    }

    private static void use(GameTestHelper h, ServerPlayer player) {
        BlockPos abs = h.absolutePos(GUN);
        BlockState state = h.getLevel().getBlockState(abs);
        state.useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(abs), Direction.SOUTH, abs, false));
    }

    private static void loadAmmo(GameTestHelper h, int rounds) {
        EmplacementBlockEntity be = h.getBlockEntity(GUN);
        CompoundTag tag = new CompoundTag();
        tag.putInt("ammo", rounds);
        tag.putLong("epoch", 0L);
        be.loadWithComponents(tag, h.getLevel().registryAccess());
    }

    private static IronGolem golem(GameTestHelper h, double x, double y, double z) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(x, y, z));
        golem.setNoAi(true);
        return golem;
    }

    private static float lost(IronGolem golem) {
        return golem.getMaxHealth() - golem.getHealth();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3F;
    }

    private static void check(GameTestHelper h, ServerPlayer gunner, boolean ok, String msg) {
        if (ok) return;
        leave(gunner);
        h.fail(msg);
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            p.stopRiding();
            p.server.getPlayerList().remove(p);
        }
    }
}
