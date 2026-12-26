package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.GunSeat;
import dev.apoc.facility.weapon.MachineGun;
import dev.apoc.facility.weapon.MachineGunBlockEntity;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The heavy machine gun: manning it, what it does to what it hits and what stops it, and its ammunition. One stands at
 * {@link #GUN}, pointing north; iron golems are shot at, as they take a few.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class MachineGunGameTests {
    private static final String RANGE = "gametest/empty_48";
    private static final BlockPos GUN = new BlockPos(24, 0, 40);

    private MachineGunGameTests() {}

    /** Used, it is manned: whoever does stands behind it. One at a time; sneaking off it, they are where they stood. */
    @GameTest(template = RANGE)
    public static void itIsMannedByOne(GameTestHelper h) {
        place(h, false);
        ServerPlayer a = player(h), b = player(h);
        try {
            use(h, a);
            h.assertTrue(a.getVehicle() instanceof GunSeat, "using it did not man it");
            Vec3 behind = h.absoluteVec(new Vec3(24.5, 0, 41.5));
            h.assertTrue(a.position().distanceTo(behind) < 0.01, "the gunner stands at " + h.relativeVec(a.position()));
            use(h, b);
            h.assertFalse(b.isPassenger(), "two man it at once");
            a.stopRiding();
            h.assertTrue(a.position().distanceTo(behind) < 0.01, "off it, they are at " + h.relativeVec(a.position()));
            use(h, b);
            h.assertTrue(b.getVehicle() instanceof GunSeat, "with nobody at it, it cannot be manned");
        } catch (RuntimeException e) {
            leave(a, b);
            throw e;
        }
        // It breaks: nobody can be at it.
        place(h, true);
        h.runAfterDelay(2, () -> {
            try {
                h.assertFalse(b.isPassenger(), "they man a broken one");
                use(h, b);
                h.assertFalse(b.isPassenger(), "a broken one can be manned");
            } finally {
                leave(a, b);
            }
            h.succeed();
        });
    }

    /** Dead, they are off it, and it stops. */
    @GameTest(template = RANGE, batch = "gun-dead")
    public static void theDeadDoNotManIt(GameTestHelper h) {
        place(h, false);
        ServerPlayer gunner = gunner(h, golem(h, 34), 100);
        seat(gunner).pull(gunner, true);
        h.runAfterDelay(5, () -> gunner.setHealth(0));
        h.runAfterDelay(7, () -> {
            int left = gun(h).ammo();
            try {
                h.assertTrue(left < 100 && !gunner.isPassenger(), "dead, they still man it");
            } finally {
                leave(gunner);
            }
            h.runAfterDelay(10, () -> {
                h.assertTrue(gun(h).ammo() == left, "with its gunner dead it fires on");
                h.succeed();
            });
        });
    }

    /** It is not manned from in front, nor when a rule refuses it ({@link PlayerActionEvent}), nor with no room to stand behind it. */
    @GameTest(template = RANGE, batch = "gun-refused")
    public static void itMayBeRefused(GameTestHelper h) {
        place(h, false);
        ServerPlayer player = player(h);
        Consumer<PlayerActionEvent> refuse = e -> {
            if (e.player() == player && e.action().equals(FixedWeapons.ACTION)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            use(h, player);
            h.assertFalse(player.isPassenger(), "refused, they man it");
            NeoForge.EVENT_BUS.unregister(refuse);
            Vec3 before = h.absoluteVec(new Vec3(25.5, 0, 38.5)), behind = player.position();
            player.moveTo(before);
            use(h, player);
            h.assertFalse(player.isPassenger(), "they man it from in front");
            player.moveTo(behind);
            h.setBlock(GUN.south(), Blocks.STONE);
            use(h, player);
            h.assertFalse(player.isPassenger(), "they stand in a wall behind it");
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
            leave(player);
        }
        h.succeed();
    }

    /** Held, the trigger fires it eight times a second, each round 16 damage whatever came just before; it is heard once a second. */
    @GameTest(template = RANGE, batch = "gun-rate")
    public static void itFiresEightASecond(GameTestHelper h) {
        place(h, false);
        IronGolem golem = golem(h, 34);
        ServerPlayer gunner = gunner(h, golem, 100);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> hear = e -> {
            if (e.source() == gunner) noises.add(e);
        };
        NeoForge.EVENT_BUS.addListener(hear);
        h.runAfterDelay(1, () -> seat(gunner).pull(gunner, true));
        h.runAfterDelay(6, () -> {
            int fired = 100 - gun(h).ammo();
            float lost = golem.getMaxHealth() - golem.getHealth();
            if (fired < 2 || Math.abs(lost - 16 * fired) > 0.01) {
                NeoForge.EVENT_BUS.unregister(hear);
                leave(gunner);
                h.fail(fired + " rounds took " + lost + " off it");
            }
        });
        h.runAfterDelay(41, () -> {
            try {
                int fired = 100 - gun(h).ammo();
                h.assertTrue(fired >= 15 && fired <= 17, "in two seconds it fired " + fired);
                h.assertTrue(seat(gunner).ammo() == gun(h).ammo(), "the gunner is told of " + seat(gunner).ammo() + " rounds");
                h.assertTrue(noises.size() == 2 && noises.getFirst().loudness() == 64, "it made " + noises.size() + " noises");
            } finally {
                NeoForge.EVENT_BUS.unregister(hear);
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** Let go it stops; and with nothing left it does not fire, nor is it loaded again by being manned anew. */
    @GameTest(template = RANGE, batch = "gun-empty")
    public static void itRunsOut(GameTestHelper h) {
        place(h, false);
        IronGolem golem = golem(h, 34);
        ServerPlayer gunner = gunner(h, golem, 3);
        seat(gunner).pull(gunner, true);
        h.runAfterDelay(2, () -> seat(gunner).pull(gunner, false));
        h.runAfterDelay(12, () -> {
            int left = gun(h).ammo();
            if (left != 2) {
                leave(gunner);
                h.fail("the trigger let go, it has " + left + " rounds of 3 left");
            }
            seat(gunner).pull(gunner, true);
        });
        h.runAfterDelay(40, () -> {
            try {
                h.assertTrue(gun(h).ammo() == 0, "it has " + gun(h).ammo() + " rounds left");
                h.assertTrue(Math.abs(golem.getMaxHealth() - golem.getHealth() - 48) < 0.01, "three rounds left it " + golem.getHealth());
                gunner.stopRiding();
                use(h, gunner);
                h.assertTrue(gun(h).ammo() == 0, "manned anew it has " + gun(h).ammo());
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** A round is the gunner's, a piercing projectile; it goes through one and strikes the next, less, and no third. */
    @GameTest(template = RANGE, batch = "gun-pierce")
    public static void itGoesThroughOne(GameTestHelper h) {
        place(h, false);
        IronGolem first = golem(h, 34), second = golem(h, 31), third = golem(h, 28);
        ServerPlayer gunner = gunner(h, first, 1);
        seat(gunner).pull(gunner, true);
        h.runAfterDelay(3, () -> {
            try {
                h.assertTrue(lost(first) == 16, "the first lost " + lost(first));
                h.assertTrue(Math.abs(lost(second) - 11.2) < 0.01, "the second lost " + lost(second));
                h.assertTrue(lost(third) == 0, "the third lost " + lost(third));
                DamageSource source = first.getLastDamageSource();
                h.assertTrue(source != null && source.getEntity() == gunner && source.is(DamageTypeTags.IS_PROJECTILE)
                        && source.is(ApocTags.DamageTypes.PIERCING), "the round was " + source);
                h.assertTrue(Severing.of(source) == 3, "against a limb it is worth " + Severing.of(source));
                h.assertTrue(first.getKillCredit() == gunner, "it is not the gunner's");
                // What struck lies on the way in, for mods that look where on the body it did.
                Vec3 at = source.getDirectEntity().position(), on = source.getDirectEntity().getDeltaMovement();
                h.assertTrue(first.getBoundingBox().clip(at, at.add(on)).isPresent(), "the round's line misses what it struck");
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** It shoots over its own sandbags however far down, but not through a wall; glass breaks and does not stop it. */
    @GameTest(template = RANGE, batch = "gun-walls")
    public static void whatStopsIt(GameTestHelper h) {
        place(h, false);
        for (int x = 23; x <= 25; x++) h.setBlock(new BlockPos(x, 0, 39), MilitaryBlocks.SANDBAG.get().defaultBlockState().setValue(SandbagBlock.LAYERS, 2));
        IronGolem golem = golem(h, 35);
        ServerPlayer gunner = gunner(h, golem, 10);
        aim(gunner, golem.position().add(0, 0.3, 0));
        h.startSequence()
                .thenExecute(() -> seat(gunner).pull(gunner, true))
                .thenExecuteAfter(2, () -> {
                    seat(gunner).pull(gunner, false);
                    check(h, gunner, lost(golem) == 16, "over its sandbags it took " + lost(golem));
                    for (int y = 0; y < 3; y++) for (int x = 23; x <= 25; x++) h.setBlock(new BlockPos(x, y, 37), Blocks.GLASS);
                })
                .thenIdle(5)
                .thenExecute(() -> seat(gunner).pull(gunner, true))
                .thenExecuteAfter(2, () -> {
                    seat(gunner).pull(gunner, false);
                    check(h, gunner, lost(golem) == 32, "through glass it took " + (lost(golem) - 16));
                    int broken = 0;
                    for (int y = 0; y < 3; y++) for (int x = 23; x <= 25; x++) if (h.getBlockState(new BlockPos(x, y, 37)).isAir()) broken++;
                    check(h, gunner, broken == 1, broken + " panes broke");
                    for (int y = 0; y < 3; y++) for (int x = 23; x <= 25; x++) h.setBlock(new BlockPos(x, y, 37), Blocks.STONE);
                })
                .thenIdle(5)
                .thenExecute(() -> seat(gunner).pull(gunner, true))
                .thenExecuteAfter(2, () -> {
                    check(h, gunner, gun(h).ammo() == 7, "it has " + gun(h).ammo() + " rounds left of 10, three fired");
                    check(h, gunner, lost(golem) == 32, "through a wall it took " + (lost(golem) - 32));
                    leave(gunner);
                })
                .thenSucceed();
    }

    /** The seat kept out of the world (by a mod), nobody is left riding it. */
    @GameTest(template = RANGE, batch = "gun-no-seat")
    public static void withoutASeatNobodyRides(GameTestHelper h) {
        place(h, false);
        ServerPlayer player = player(h);
        Consumer<EntityJoinLevelEvent> refuse = e -> {
            if (e.getEntity() instanceof GunSeat) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            use(h, player);
            h.assertFalse(player.isPassenger(), "they ride what is not there");
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
            leave(player);
        }
        h.succeed();
    }

    /** One placed before guns had block entities has one once its chunk loads. */
    @GameTest(template = RANGE)
    public static void anOldOneIsDrawn(GameTestHelper h) {
        place(h, false);
        BlockPos at = h.absolutePos(GUN);
        LevelChunk chunk = h.getLevel().getChunkAt(at);
        chunk.removeBlockEntity(at);
        h.assertTrue(chunk.getBlockEntity(at, LevelChunk.EntityCreationType.CHECK) == null, "it still has one");
        NeoForge.EVENT_BUS.post(new ChunkEvent.Load(chunk, false));
        h.assertTrue(chunk.getBlockEntity(at, LevelChunk.EntityCreationType.CHECK) instanceof MachineGunBlockEntity, "it has none");
        h.succeed();
    }

    /** A block its barrel is in stops its rounds, though the muzzle is out beyond its edge. */
    @GameTest(template = RANGE, batch = "gun-barrel")
    public static void whatItsBarrelIsInStopsIt(GameTestHelper h) {
        place(h, false);
        // Up just far enough for the muzzle to clear the block before it.
        double pivot = MachineGun.PIVOT.y, top = Math.floor(pivot) + 1, rise = Math.tan(Math.asin((top - pivot + 0.02) / MachineGun.BARREL));
        h.setBlock(GUN.north().above((int) top - 1), Blocks.STONE);
        double at = pivot + rise * 5.3;
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(24.5, at - 1.3, 34.5));
        golem.setNoAi(true);
        golem.setNoGravity(true);
        ServerPlayer gunner = gunner(h, golem, 5);
        aim(gunner, h.absoluteVec(new Vec3(24.5, at, 35.2)));
        seat(gunner).pull(gunner, true);
        h.runAfterDelay(4, () -> {
            try {
                Vec3 eye = gunner.getEyePosition();
                h.assertTrue(golem.getBoundingBox().clip(eye, eye.add(gunner.getLookAngle().scale(10))).isPresent(), "it is not in their sights");
                h.assertTrue(gun(h).ammo() < 5 && lost(golem) == 0, "past the stone the barrel is in, it lost " + lost(golem));
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** At its furthest round, what is in the gunner's sights but further round from the gun itself it cannot hit. */
    @GameTest(template = RANGE, batch = "gun-beside")
    public static void whatIsTooFarRoundItMisses(GameTestHelper h) {
        place(h, false);
        IronGolem beside = h.spawn(EntityType.IRON_GOLEM, new Vec3(28.3, 0, 40.1));
        beside.setNoAi(true);
        ServerPlayer gunner = gunner(h, beside, 5);
        gunner.setYRot(180 + 70);
        gunner.setXRot(5);
        seat(gunner).pull(gunner, true);
        h.runAfterDelay(4, () -> {
            try {
                Vec3 eye = gunner.getEyePosition();
                h.assertTrue(beside.getBoundingBox().clip(eye, eye.add(gunner.getLookAngle().scale(10))).isPresent(), "it is not in their sights");
                h.assertTrue(gun(h).ammo() < 5 && lost(beside) == 0, "84 degrees round, it lost " + lost(beside));
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /** It turns 70 degrees to either side, 45 up and 25 down, and fires no further round than that. */
    @GameTest(template = RANGE, batch = "gun-arc")
    public static void itTurnsOnlySoFar(GameTestHelper h) {
        place(h, false);
        IronGolem beside = h.spawn(EntityType.IRON_GOLEM, new Vec3(34.5, 0, 42.5));
        beside.setNoAi(true);
        ServerPlayer gunner = gunner(h, beside, 5);
        GunSeat seat = seat(gunner);
        seat.pull(gunner, true);
        h.runAfterDelay(4, () -> {
            try {
                // North is 180: east of it is below 180, seen from above.
                h.assertTrue(near(seat.arcYaw(150), 150) && near(seat.arcYaw(180 + 69), 180 + 69), "it does not turn within its arc");
                h.assertTrue(near(seat.arcYaw(180 + 90), 180 + 70) && near(seat.arcYaw(180 - 120), 180 - 70) && near(seat.arcYaw(-90), -110),
                        "it turns past its arc: " + seat.arcYaw(270) + ", " + seat.arcYaw(60) + ", " + seat.arcYaw(-90));
                h.assertTrue(GunSeat.arcPitch(60) == 25 && GunSeat.arcPitch(-80) == -45 && GunSeat.arcPitch(10) == 10, "it tilts too far");
                h.assertTrue(gun(h).ammo() < 5 && lost(beside) == 0, "it shot what stands behind its arc");
            } finally {
                leave(gunner);
            }
            h.succeed();
        });
    }

    /**
     * It is found with 60 to 200 rounds, rolled as it is first manned and again after a surge (a new epoch, told where its
     * building's time is); saved with it.
     */
    @GameTest(template = RANGE, batch = "gun-ammo")
    public static void itsAmmunitionIsRolled(GameTestHelper h) {
        place(h, false);
        ServerPlayer gunner = player(h);
        Set<Integer> found = new HashSet<>();
        StandInBuilding.at(h.absolutePos(GUN));
        try {
            for (long epoch = 0; epoch < 12; epoch++) {
                long now = epoch;
                MachineGunBlockEntity.setRegionsForTests(StandInBuilding.regions(() -> now, () -> 0));
                use(h, gunner);
                int ammo = gun(h).ammo();
                h.assertTrue(ammo >= 60 && ammo <= 200, "it was found with " + ammo);
                found.add(ammo);
                gunner.stopRiding();
                use(h, gunner);
                h.assertTrue(gun(h).ammo() == ammo, "manned anew it has " + gun(h).ammo() + ", not " + ammo);
                gunner.stopRiding();
            }
            h.assertTrue(found.size() > 3, "every surge left it with the same: " + found);
            int ammo = gun(h).ammo();
            CompoundTag saved = gun(h).saveWithoutMetadata(h.getLevel().registryAccess());
            load(h, 1);
            gun(h).loadWithComponents(saved, h.getLevel().registryAccess());
            h.assertTrue(gun(h).ammo() == ammo, "loaded it has " + gun(h).ammo() + ", not " + ammo);
            use(h, gunner);
            h.assertTrue(gun(h).ammo() == ammo, "loaded and manned it rolled again");
        } finally {
            MachineGunBlockEntity.setRegionsForTests(null);
            StandInBuilding.at(null);
            leave(gunner);
        }
        h.succeed();
    }

    // --- helpers

    private static void place(GameTestHelper h, boolean broken) {
        h.setBlock(GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get().defaultBlockState().setValue(FixedWeaponBlock.FACING, Direction.NORTH)
                .setValue(FixedWeaponBlock.BROKEN, broken));
    }

    private static MachineGunBlockEntity gun(GameTestHelper h) {
        return h.getBlockEntity(GUN);
    }

    private static GunSeat seat(ServerPlayer gunner) {
        return (GunSeat) gunner.getVehicle();
    }

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(26.5, 0, 42.5));
        player.moveTo(at.x, at.y, at.z, 180, 0);
        return player;
    }

    /** A player manning the gun, with so many rounds in it and {@code target} in their sights. */
    private static ServerPlayer gunner(GameTestHelper h, IronGolem target, int rounds) {
        ServerPlayer player = player(h);
        use(h, player);
        load(h, rounds);
        aim(player, target.getBoundingBox().getCenter());
        return player;
    }

    private static void aim(ServerPlayer gunner, Vec3 at) {
        gunner.lookAt(EntityAnchorArgument.Anchor.EYES, at);
    }

    /** So many rounds in it, as rolled in the region's epoch, which is 0 with no regions here. */
    private static void load(GameTestHelper h, int rounds) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ammo", rounds);
        gun(h).loadWithComponents(tag, h.getLevel().registryAccess());
    }

    private static void use(GameTestHelper h, ServerPlayer player) {
        BlockPos at = h.absolutePos(GUN);
        h.getLevel().getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
    }

    /** A still golem before the gun. */
    private static IronGolem golem(GameTestHelper h, int z) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(24.5, 0, z + 0.5));
        golem.setNoAi(true);
        return golem;
    }

    private static float lost(IronGolem golem) {
        return golem.getMaxHealth() - golem.getHealth();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3;
    }

    private static void check(GameTestHelper h, ServerPlayer gunner, boolean ok, String otherwise) {
        if (ok) return;
        leave(gunner);
        h.fail(otherwise);
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer p : players) p.server.getPlayerList().remove(p);
    }
}
