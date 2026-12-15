package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.weapon.BallTurretBlock;
import dev.apoc.facility.weapon.EmplacementBlockEntity;
import dev.apoc.facility.weapon.EmplacementKind;
import dev.apoc.facility.weapon.EmplacementSeat;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.GunSeat;
import dev.apoc.facility.weapon.MachineGun;
import dev.apoc.facility.weapon.MachineGunBlockEntity;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.FixedWeaponQuery;
import dev.apoc.lib.service.FixedWeaponQuery.Kind;
import dev.apoc.lib.service.FixedWeaponQuery.Weapon;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fixed weapons manned by mobs, through the lib's {@link FixedWeaponQuery}: a husk mans, aims, fires and leaves; the
 * rounds are the weapon's one store, the hits are the husk's, and where it aims a mortar or a grenade launcher the round
 * comes down. Weapons stand facing north; husks do nothing of their own but where said otherwise.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class GunnerGameTests {
    private static final String RANGE = "gametest/empty_48";
    private static final BlockPos GUN = new BlockPos(24, 0, 40);
    /** Where whoever mans {@link #GUN} stands: the block behind it. */
    private static final Vec3 STAND = new Vec3(24.5, 0, 41.5);

    private GunnerGameTests() {}

    /**
     * A husk mans a heavy machine gun, is said to, and looks where it aims it. Held, its trigger fires eight a second
     * from the gun's own rounds, each round the husk's; and the husk is heard.
     */
    @GameTest(template = RANGE, batch = "gunner-fire")
    public static void aMobMansAndFiresTheGun(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        IronGolem golem = golem(h, new Vec3(24.5, 0, 34.5));
        Husk gunner = husk(h, STAND);
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(GUN)), "the husk did not man it");
        Weapon manned = query.manning(gunner);
        h.assertTrue(manned != null && manned.pos().equals(h.absolutePos(GUN)) && manned.kind() == Kind.MACHINE_GUN && manned.manned(),
                "it is said to man " + manned);
        h.assertTrue(gunner.position().distanceTo(h.absoluteVec(STAND)) < 0.01, "it stands at " + h.relativeVec(gunner.position()));
        load(h, 100);
        Vec3 target = golem.getBoundingBox().getCenter();
        h.assertTrue(query.aim(gunner, target), "it cannot aim at what stands before it");
        Vec3 to = target.subtract(h.absoluteVec(Vec3.atLowerCornerOf(GUN).add(MachineGun.PIVOT)));
        float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG), pitch = (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
        h.assertTrue(near(gunner.getYHeadRot(), yaw) && near(gunner.getYRot(), yaw) && near(gunner.getXRot(), pitch),
                "it looks at " + gunner.getYHeadRot() + "/" + gunner.getXRot() + ", not " + yaw + "/" + pitch);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> hear = e -> {
            if (e.source() == gunner) noises.add(e);
        };
        NeoForge.EVENT_BUS.addListener(hear);
        h.runAtTickTime(1, () -> query.trigger(gunner, true));
        h.runAtTickTime(7, () -> {
            int fired = 100 - gun(h).ammo();
            float lost = golem.getMaxHealth() - golem.getHealth();
            DamageSource source = golem.getLastDamageSource();
            if (fired < 2 || Math.abs(lost - 16 * fired) > 0.01 || source == null || source.getEntity() != gunner || golem.getKillCredit() != gunner) {
                NeoForge.EVENT_BUS.unregister(hear);
                h.fail(fired + " rounds took " + lost + " off it, by " + (source == null ? null : source.getEntity()));
            }
        });
        h.runAtTickTime(41, () -> {
            try {
                int fired = 100 - gun(h).ammo();
                h.assertTrue(fired >= 15 && fired <= 17, "in two seconds it fired " + fired);
                h.assertTrue(((GunSeat) gunner.getVehicle()).ammo() == gun(h).ammo(), "its seat tells of other rounds");
                h.assertTrue(noises.size() == 2 && noises.getFirst().kind().equals(FixedWeapons.NOISE), "it made " + noises.size() + " noises");
            } finally {
                NeoForge.EVENT_BUS.unregister(hear);
            }
            h.succeed();
        });
    }

    /** Out of rounds, the trigger lets go: rounds put back are not fired until it is held again. */
    @GameTest(template = RANGE, batch = "gunner-dry")
    public static void aMobRunsDry(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        IronGolem golem = golem(h, new Vec3(24.5, 0, 34.5));
        Husk gunner = husk(h, STAND);
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(GUN)), "the husk did not man it");
        load(h, 3);
        query.aim(gunner, golem.getBoundingBox().getCenter());
        query.trigger(gunner, true);
        h.runAtTickTime(15, () -> {
            h.assertTrue(gun(h).ammo() == 0, "it has " + gun(h).ammo() + " of 3 left");
            h.assertFalse(((GunSeat) gunner.getVehicle()).held(), "empty, its trigger is still held");
            load(h, 5);
        });
        h.runAtTickTime(30, () -> {
            h.assertTrue(gun(h).ammo() == 5, "let go, it fired " + (5 - gun(h).ammo()) + " of the rounds put back");
            h.succeed();
        });
    }

    /**
     * Past its arc, too steep or too far it cannot be pointed to hit, and points as near as it can; within, it can. A husk
     * left to itself keeps its eyes where it aims.
     */
    @GameTest(template = RANGE, batch = "gunner-arc")
    public static void itPointsNoFurtherThanItTurns(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        Husk gunner = husk(h, STAND);
        gunner.setNoAi(false);
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(GUN)), "the husk did not man it");
        Vec3 pivot = h.absoluteVec(Vec3.atLowerCornerOf(GUN).add(MachineGun.PIVOT));
        // North is 180: east of it is 270, and the arc is 70 either side.
        h.assertFalse(query.aim(gunner, pivot.add(10, 0, 0)), "it aims east, 90 degrees round");
        h.assertTrue(near(gunner.getYHeadRot(), 250), "past its arc it points " + gunner.getYHeadRot() + ", not at the edge, 250");
        h.assertFalse(query.aim(gunner, pivot.add(0, 20, -5)), "it aims 76 degrees up");
        h.assertTrue(near(gunner.getXRot(), -45), "too steep it points " + gunner.getXRot() + " up, not 45");
        h.assertFalse(query.aim(gunner, pivot.add(0, 0, -100)), "it aims 100 blocks off");
        Vec3 within = pivot.add(8, -2, -20);
        h.assertTrue(query.aim(gunner, within), "it cannot aim within its arc");
        float yaw = gunner.getYHeadRot(), pitch = gunner.getXRot();
        h.assertTrue(near(yaw, (float) (Mth.atan2(-8, -20) * Mth.RAD_TO_DEG)), "within its arc it points " + yaw);
        h.runAtTickTime(10, () -> {
            h.assertTrue(gunner.isPassenger() && near(gunner.getYHeadRot(), yaw) && near(gunner.getYRot(), yaw) && near(gunner.getXRot(), pitch),
                    "left to itself it looks at " + gunner.getYHeadRot() + "/" + gunner.getXRot() + ", not " + yaw + "/" + pitch);
            h.succeed();
        });
    }

    /**
     * Not manned when someone does, when too far from where its gunner stands, from in front, nor when broken; a player
     * through it only if they may ({@link PlayerActionEvent}).
     */
    @GameTest(template = RANGE, batch = "gunner-refused")
    public static void itMayBeRefused(GameTestHelper h) {
        FixedWeaponQuery query = FixedWeaponQuery.get();
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        Husk first = husk(h, STAND), second = husk(h, STAND);
        h.assertTrue(query.man(first, h.absolutePos(GUN)), "the first husk did not man it");
        h.assertFalse(query.man(second, h.absolutePos(GUN)), "two man it");
        h.assertFalse(second.isPassenger(), "the second rides something");

        BlockPos other = new BlockPos(32, 0, 40);
        place(h, other, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        Husk far = husk(h, new Vec3(32.5, 0, 44));
        h.assertFalse(query.man(far, h.absolutePos(other)), "it is manned from 2.5 blocks off where its gunner stands");
        Husk before = husk(h, new Vec3(32.1, 0, 39.9));
        h.assertFalse(query.man(before, h.absolutePos(other)), "it is manned from in front");
        far.moveTo(h.absoluteVec(new Vec3(32.5, 0, 43.3)));
        h.assertTrue(query.man(far, h.absolutePos(other)), "it is not manned from 1.8 blocks off");

        BlockPos broken = new BlockPos(16, 0, 40);
        place(h, broken, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), true);
        Husk atBroken = husk(h, new Vec3(16.5, 0, 41.5));
        h.assertFalse(query.man(atBroken, h.absolutePos(broken)), "a broken one is manned");
        h.assertTrue(query.at(h.getLevel(), h.absolutePos(broken)) == null, "a broken one is told of");

        BlockPos launcher = new BlockPos(8, 0, 40);
        place(h, launcher, MilitaryBlocks.GRENADE_LAUNCHER.get(), false);
        @SuppressWarnings("removal")
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.moveTo(h.absoluteVec(new Vec3(8.5, 0, 41.5)));
        Consumer<PlayerActionEvent> refuse = e -> {
            if (e.player() == player && e.action().equals(FixedWeapons.ACTION)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            h.assertFalse(query.man(player, h.absolutePos(launcher)), "refused, a player mans it");
            NeoForge.EVENT_BUS.unregister(refuse);
            h.assertTrue(query.man(player, h.absolutePos(launcher)) && player.getVehicle() instanceof EmplacementSeat, "a player may not man it");
            h.assertFalse(query.aim(player, h.absoluteVec(new Vec3(8.5, 0, 20))), "a player is pointed by it");
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
            player.stopRiding();
            player.server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * Near are the working heavy machine guns and emplacements whose blocks are within the radius, each as it stands; not
     * a broken one, nor a ball turret. Manned, it is said to be.
     */
    @GameTest(template = RANGE, batch = "gunner-near")
    public static void nearAreTheWorkingWeapons(GameTestHelper h) {
        BlockPos mg = new BlockPos(8, 0, 40), launcher = new BlockPos(16, 0, 40), mortar = new BlockPos(24, 0, 40),
                rifle = new BlockPos(32, 0, 40), broken = new BlockPos(40, 0, 40), beyond = new BlockPos(24, 0, 8);
        place(h, mg, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        place(h, launcher, MilitaryBlocks.GRENADE_LAUNCHER.get(), false);
        place(h, mortar, MilitaryBlocks.MORTAR.get(), false);
        place(h, rifle, MilitaryBlocks.RECOILLESS_RIFLE.get(), false);
        place(h, broken, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), true);
        place(h, beyond, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        BlockPos turret = h.absolutePos(new BlockPos(24, 1, 30));
        h.getLevel().setBlock(turret, MilitaryBlocks.ARK_AA_TURRET.get().defaultBlockState().setValue(BallTurretBlock.FACING, Direction.NORTH), 3);
        BallTurretBlock.placeParts(h.getLevel(), turret, Direction.NORTH, false);

        FixedWeaponQuery query = FixedWeaponQuery.get();
        Vec3 around = h.absoluteVec(new Vec3(24.5, 0, 40.5));
        List<Weapon> all = query.near(h.getLevel(), around, 18), found = mine(h, all);
        h.assertTrue(found.size() == 4, "near are " + all.stream().map(w -> relative(h, w.pos())).toList());
        Weapon gun = find(h, found, mg), grenades = find(h, found, launcher), shells = find(h, found, mortar), rounds = find(h, found, rifle);
        Vec3 north = new Vec3(0, 0, -1);

        h.assertTrue(gun.kind() == Kind.MACHINE_GUN && same(gun.stand(), h.absoluteVec(new Vec3(8.5, 0, 41.5)))
                && same(gun.sights(), h.absoluteVec(Vec3.atLowerCornerOf(mg).add(MachineGun.PIVOT))) && same(gun.facing(), north)
                && gun.arc() == 70 && gun.up() == 45 && gun.down() == 25 && gun.minRange() == 0 && gun.maxRange() == 97.5
                && gun.ammo() >= 60 && gun.ammo() <= 200 && !gun.manned(), "the machine gun is " + gun);
        h.assertTrue(gun.covers(gun.sights().add(10, 0, -40)) && !gun.covers(gun.sights().add(0, 0, 10)), "it covers what it does not");

        h.assertTrue(grenades.kind() == Kind.GRENADE_LAUNCHER && !grenades.kind().indirect && grenades.arc() == 55
                && grenades.up() == 35 && grenades.down() == 20 && Math.abs(grenades.minRange() - (8 + 19.0 / 16)) < 1e-6
                && grenades.maxRange() > 60 && grenades.maxRange() < 90 && grenades.ammo() >= 16 && grenades.ammo() <= 36,
                "the grenade launcher is " + grenades);
        h.assertTrue(shells.kind() == Kind.MORTAR && shells.kind().indirect && shells.arc() == 45
                && shells.minRange() > 10 && shells.minRange() < 15 && shells.maxRange() > 60 && shells.maxRange() < 80
                && shells.ammo() >= 6 && shells.ammo() <= 14, "the mortar is " + shells);
        // Beside its breech, out of its backblast.
        h.assertTrue(rounds.kind() == Kind.RECOILLESS_RIFLE && same(rounds.stand(), h.absoluteVec(new Vec3(32.5 - 0.55, 0, 40.5 + 0.85)))
                && rounds.up() == 25 && rounds.down() == 15 && rounds.minRange() == 0 && rounds.maxRange() > 200,
                "the recoilless rifle is " + rounds);
        h.assertTrue(same(shells.sights(), h.absoluteVec(Vec3.atLowerCornerOf(mortar).add(EmplacementKind.MORTAR.pivot()))),
                "the mortar is aimed from " + shells.sights());

        Husk gunner = husk(h, new Vec3(8.5, 0, 41.5));
        h.assertTrue(query.man(gunner, h.absolutePos(mg)), "the husk did not man it");
        Weapon now = query.at(h.getLevel(), h.absolutePos(mg));
        h.assertTrue(now != null && now.manned() && now.ammo() == gun.ammo(), "manned it is " + now);
        h.assertFalse(find(h, mine(h, query.near(h.getLevel(), around, 18)), launcher).manned(), "the others are manned");
        h.succeed();
    }

    /** Left, it is off and stands where it manned it; the seat goes, and the weapon is free. */
    @GameTest(template = RANGE, batch = "gunner-leave")
    public static void aMobLeaves(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        Husk gunner = husk(h, STAND);
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(GUN)), "the husk did not man it");
        GunSeat seat = (GunSeat) gunner.getVehicle();
        query.leave(gunner);
        h.assertFalse(gunner.isPassenger(), "left, it is still on it");
        h.assertTrue(gunner.position().distanceTo(h.absoluteVec(STAND)) < 0.01, "left, it is at " + h.relativeVec(gunner.position()));
        h.assertTrue(query.manning(gunner) == null, "left, it is said to man it");
        h.runAtTickTime(3, () -> {
            h.assertTrue(gun(h).seat() == null && seat.isRemoved(), "its seat is left");
            Weapon weapon = query.at(h.getLevel(), h.absolutePos(GUN));
            h.assertTrue(weapon != null && !weapon.manned(), "left, it is " + weapon);
            h.succeed();
        });
    }

    /** It breaks, or its gunner dies: the gunner is off, standing where it was, and does not fire on. */
    @GameTest(template = RANGE, batch = "gunner-break")
    public static void whenItBreaksOrTheGunnerDies(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        BlockPos launcher = new BlockPos(16, 0, 40);
        place(h, launcher, MilitaryBlocks.GRENADE_LAUNCHER.get(), false);
        Husk gunner = husk(h, STAND), dead = husk(h, new Vec3(16.5, 0, 41.5));
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(GUN)) && query.man(dead, h.absolutePos(launcher)), "the husks did not man them");
        load(h, 50);
        query.trigger(gunner, true);
        h.runAtTickTime(3, () -> {
            place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), true);
            dead.kill();
        });
        h.runAtTickTime(6, () -> {
            int left = gun(h).ammo();
            h.assertFalse(gunner.isPassenger(), "it mans a broken gun");
            h.assertTrue(gunner.position().distanceTo(h.absoluteVec(STAND)) < 0.01, "off it, it is at " + h.relativeVec(gunner.position()));
            h.assertTrue(left < 50, "it never fired");
            h.assertTrue(((EmplacementBlockEntity) h.getBlockEntity(launcher)).seat() == null && !dead.isPassenger(), "the dead man it");
            h.runAtTickTime(16, () -> {
                h.assertTrue(gun(h).ammo() == left, "broken, it fired on");
                h.succeed();
            });
        });
    }

    /** One that mans a gun is saved in its seat's place as its chunk is, standing where it was: not lost with the seat. */
    @GameTest(template = RANGE, batch = "gunner-save")
    public static void aGunnerIsSavedInItsSeatsPlace(GameTestHelper h) {
        place(h, GUN, MilitaryBlocks.HEAVY_MACHINE_GUN.get(), false);
        Husk gunner = husk(h, STAND);
        h.assertTrue(FixedWeaponQuery.get().man(gunner, h.absolutePos(GUN)), "the husk did not man it");
        CompoundTag saved = new CompoundTag();
        h.assertTrue(gunner.getVehicle().save(saved), "nothing is saved for it");
        ListTag pos = saved.getList("Pos", Tag.TAG_DOUBLE);
        Vec3 at = new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
        h.assertTrue(saved.getString("id").equals("minecraft:husk") && saved.getUUID("UUID").equals(gunner.getUUID()) && !saved.contains("Passengers"),
                "saved in its place is " + saved.getString("id"));
        h.assertTrue(at.distanceTo(h.absoluteVec(STAND)) < 0.01, "saved standing at " + h.relativeVec(at));
        h.succeed();
    }

    /**
     * A mortar's shell comes down within two blocks of where it was aimed, high over; nearer than its least range or past
     * its most it cannot be aimed. Its tube is drawn as aimed, by how its gunner looks.
     */
    @GameTest(template = RANGE, batch = "gunner-mortar", skyAccess = true, timeoutTicks = 200)
    public static void aMortarLandsWhereItIsAimed(GameTestHelper h) {
        BlockPos mortar = new BlockPos(24, 0, 42);
        place(h, mortar, MilitaryBlocks.MORTAR.get(), false);
        Husk gunner = husk(h, new Vec3(24.5, 0, 43.5));
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(mortar)), "the husk did not man it");
        loadEmplacement(h, mortar, 3);
        Vec3 target = h.absoluteVec(new Vec3(29.5, 0, 12.5));
        h.assertTrue(query.aim(gunner, target), "it cannot aim 30 blocks off");
        EmplacementBlockEntity be = h.getBlockEntity(mortar);
        h.assertTrue(be.pitch() < -45 && be.pitch() > -85, "its tube is at " + be.pitch());
        h.assertTrue(near(EmplacementSeat.aimPitch(EmplacementKind.MORTAR, gunner.getXRot()), be.pitch()) && near(be.yaw(), gunner.getYHeadRot()),
                "its gunner looks as would point it to " + EmplacementSeat.aimPitch(EmplacementKind.MORTAR, gunner.getXRot()) + ", not " + be.pitch());
        List<Vec3> blasts = new ArrayList<>();
        Consumer<NoiseEvent> hear = e -> {
            if (e.source() == gunner && e.kind().equals(FixedWeapons.ORDNANCE_NOISE)) blasts.add(e.pos());
        };
        NeoForge.EVENT_BUS.addListener(hear);
        h.runAtTickTime(1, () -> query.trigger(gunner, true));
        h.runAtTickTime(3, () -> query.trigger(gunner, false));
        h.runAtTickTime(150, () -> {
            try {
                h.assertTrue(blasts.size() == 1, blasts.size() + " shells came down");
                h.assertTrue(blasts.getFirst().distanceTo(target) < 2, "it came down " + blasts.getFirst().distanceTo(target) + " off, at "
                        + h.relativeVec(blasts.getFirst()));
                h.assertTrue(be.ammo() == 2, "it has " + be.ammo() + " of 3 left");
                Vec3 pivot = h.absoluteVec(Vec3.atLowerCornerOf(mortar).add(EmplacementKind.MORTAR.pivot()));
                h.assertFalse(query.aim(gunner, pivot.add(0, -0.25, -5)), "it aims 5 blocks off");
                h.assertTrue(near(be.pitch(), -85), "too near it points " + be.pitch() + ", not its steepest");
                h.assertFalse(query.aim(gunner, pivot.add(0, -0.25, -150)), "it aims 150 blocks off");
            } finally {
                NeoForge.EVENT_BUS.unregister(hear);
            }
            h.succeed();
        });
    }

    /** A grenade launcher aimed at a husk 20 blocks off is pointed above it, for the drop, and hits it; the blast is the gunner's. */
    @GameTest(template = RANGE, batch = "gunner-grenade", timeoutTicks = 100)
    public static void aGrenadeHitsWhatItIsAimedAt(GameTestHelper h) {
        BlockPos launcher = new BlockPos(24, 0, 42);
        place(h, launcher, MilitaryBlocks.GRENADE_LAUNCHER.get(), false);
        Husk gunner = husk(h, new Vec3(24.5, 0, 43.5)), target = husk(h, new Vec3(26.5, 0, 22.8));
        FixedWeaponQuery query = FixedWeaponQuery.get();
        h.assertTrue(query.man(gunner, h.absolutePos(launcher)), "the husk did not man it");
        loadEmplacement(h, launcher, 5);
        Vec3 aimed = target.getBoundingBox().getCenter();
        h.assertTrue(query.aim(gunner, aimed), "it cannot aim at a husk 20 blocks off");
        EmplacementBlockEntity be = h.getBlockEntity(launcher);
        Vec3 to = aimed.subtract(h.absoluteVec(Vec3.atLowerCornerOf(launcher).add(EmplacementKind.GRENADE_LAUNCHER.pivot())));
        float straight = (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
        h.assertTrue(be.pitch() < straight - 1, "it is pointed at " + be.pitch() + ", not above the husk at " + straight);
        h.assertTrue(near(gunner.getXRot(), be.pitch()) && near(gunner.getYHeadRot(), be.yaw()), "its gunner looks elsewhere");
        List<Vec3> blasts = new ArrayList<>();
        Consumer<NoiseEvent> hear = e -> {
            if (e.source() == gunner && e.kind().equals(FixedWeapons.ORDNANCE_NOISE)) blasts.add(e.pos());
        };
        NeoForge.EVENT_BUS.addListener(hear);
        h.runAtTickTime(1, () -> query.trigger(gunner, true));
        h.runAtTickTime(2, () -> query.trigger(gunner, false));
        h.runAtTickTime(40, () -> {
            try {
                h.assertTrue(blasts.size() == 1, blasts.size() + " grenades went off");
                h.assertTrue(blasts.getFirst().distanceTo(aimed) < 1.5, "it went off " + blasts.getFirst().distanceTo(aimed) + " off, at "
                        + h.relativeVec(blasts.getFirst()));
                DamageSource source = target.getLastDamageSource();
                h.assertTrue(target.getHealth() < target.getMaxHealth() && source != null && source.getEntity() == gunner,
                        "the husk aimed at lost " + (target.getMaxHealth() - target.getHealth()) + ", by " + (source == null ? null : source.getEntity()));
                h.assertTrue(be.ammo() == 4, "it has " + be.ammo() + " of 5 left");
            } finally {
                NeoForge.EVENT_BUS.unregister(hear);
            }
            h.succeed();
        });
    }

    // --- helpers

    private static void place(GameTestHelper h, BlockPos at, Block block, boolean broken) {
        h.setBlock(at, block.defaultBlockState().setValue(FixedWeaponBlock.FACING, Direction.NORTH).setValue(FixedWeaponBlock.BROKEN, broken));
    }

    private static MachineGunBlockEntity gun(GameTestHelper h) {
        return h.getBlockEntity(GUN);
    }

    /** So many rounds in the gun at {@link #GUN}, as rolled in the region's epoch, which is 0 with no regions here. */
    private static void load(GameTestHelper h, int rounds) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ammo", rounds);
        gun(h).loadWithComponents(tag, h.getLevel().registryAccess());
    }

    private static void loadEmplacement(GameTestHelper h, BlockPos at, int rounds) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ammo", rounds);
        tag.putLong("epoch", 0L);
        EmplacementBlockEntity be = h.getBlockEntity(at);
        be.loadWithComponents(tag, h.getLevel().registryAccess());
    }

    /** A husk that does nothing of its own, facing north. */
    private static Husk husk(GameTestHelper h, Vec3 at) {
        Husk husk = h.spawn(EntityType.HUSK, at);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        husk.setYRot(180);
        husk.setYHeadRot(180);
        return husk;
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.setNoAi(true);
        return golem;
    }

    /**
     * Those of {@code weapons} on this test's own ground: the tests beside it have weapons too. (Its bounds begin a block
     * above where the weapons stand.)
     */
    private static List<Weapon> mine(GameTestHelper h, List<Weapon> weapons) {
        return weapons.stream().filter(w -> {
            BlockPos at = relative(h, w.pos());
            return at.getX() >= 0 && at.getX() < 48 && at.getZ() >= 0 && at.getZ() < 48 && at.getY() >= -1 && at.getY() < 32;
        }).toList();
    }

    /** Where {@code at} is in the test: {@link GameTestHelper#relativePos} turns it round for a test that is not turned. */
    private static BlockPos relative(GameTestHelper h, BlockPos at) {
        return at.subtract(h.absolutePos(BlockPos.ZERO));
    }

    private static Weapon find(GameTestHelper h, List<Weapon> weapons, BlockPos at) {
        BlockPos pos = h.absolutePos(at);
        Weapon weapon = weapons.stream().filter(w -> w.pos().equals(pos)).findFirst().orElse(null);
        if (weapon == null) h.fail("the weapon at " + at + " is not near");
        return weapon;
    }

    private static boolean near(float a, float b) {
        return Math.abs(Mth.wrapDegrees(a - b)) < 0.01F;
    }

    private static boolean same(Vec3 a, Vec3 b) {
        return a.distanceTo(b) < 1.0e-4;
    }
}
