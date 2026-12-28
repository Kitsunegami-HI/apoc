package dev.apoc.mobs.client.gametest;

import static dev.apoc.mobs.client.gametest.SunkenScenes.boat;
import static dev.apoc.mobs.client.gametest.SunkenScenes.look;
import static dev.apoc.mobs.client.gametest.SunkenScenes.measure;
import static dev.apoc.mobs.client.gametest.SunkenScenes.noise;
import static dev.apoc.mobs.client.gametest.SunkenScenes.onServer;
import static dev.apoc.mobs.client.gametest.SunkenScenes.swims;

import com.mojang.logging.LogUtils;
import dev.apoc.mobs.client.gametest.SunkenScenes.Scene;
import dev.apoc.mobs.entity.Anchor;
import dev.apoc.mobs.entity.Hauler;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the floater, the lurer and the hauler among {@link SunkenScenes}' own, whose names begin
 * so. With apoc-facility's jar in {@code run/mods} there is a real buoy beside the lurer.
 */
final class LurkerScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final long NOON = 6000, NIGHT = 18000;

    private LurkerScenes() {}

    /**
     * @param floor on the bed, in the middle of it all
     * @param top   the water's top over it
     */
    static void add(Deque<Scene> scenes, Vec3 floor, Vec3 top) {
        Minecraft mc = Minecraft.getInstance();
        for (long time : new long[] {NIGHT, NOON}) {
            scenes.add(new Scene("lurer_near" + (time == NOON ? "_day" : "_night"), top.add(-3, 0.7, -4.5), time, p -> lurer(p.serverLevel(), top), t -> look(mc, -34, 8), 80, 80));
        }
        int[] film = IntStream.rangeClosed(0, 30).map(i -> 38 + 2 * i).toArray();
        scenes.add(new Scene("lurer_call", top.add(-3.4, -2.5, -3.4), 13000, p -> lurer(p.serverLevel(), top), t -> {
            look(mc, -45, -6);
            if (t == 40) noise(mc, top.add(2, 0, -6));
        }, 110, film));
        // A life jacket, from 30 blocks and close by; and going off.
        scenes.add(new Scene("floater_30", top.add(0, 1.2, -30), NOON, p -> spawn(p.serverLevel(), InfectedTypes.FLOATER.get(), top, 60), t -> {
            look(mc, 0, 0);
            mc.options.fov().set(t < 65 ? 70 : 30);
        }, 110, 60, 110));
        scenes.add(new Scene("floater_night", top.add(0, 1.2, -12), NIGHT, p -> spawn(p.serverLevel(), InfectedTypes.FLOATER.get(), top, 60), t -> {
            look(mc, 0, 4);
            mc.options.fov().set(40);
        }, 80, 80));
        scenes.add(new Scene("floater_near", top.add(-2.2, 1.1, -2.2), NOON, p -> spawn(p.serverLevel(), InfectedTypes.FLOATER.get(), top, 60), t -> look(mc, -45, 26), 80, 80));
        scenes.add(new Scene("floater_under", top.add(-2.4, -1.9, -2.4), NOON, p -> spawn(p.serverLevel(), InfectedTypes.FLOATER.get(), top, 60), t -> look(mc, -45, -12), 80, 80));
        scenes.add(new Scene("floater_blast", top.add(-4.5, 1.6, -4.5), NOON, p -> {
            spawn(p.serverLevel(), InfectedTypes.FLOATER.get(), top, 60);
            Boat boat = boat(p.serverLevel(), top.add(3.4, 0, 0), 90);
            EntityType.VILLAGER.spawn(p.serverLevel(), boat.blockPosition().above(), net.minecraft.world.entity.MobSpawnType.COMMAND).startRiding(boat, true);
        }, t -> {
            look(mc, -45, 12);
            if (t >= 30) onServer(mc, p -> p.serverLevel().getEntitiesOfClass(Boat.class, new AABB(top, top).inflate(6)).forEach(b -> b.setDeltaMovement(-0.12, 0, 0)));
        }, 90, IntStream.rangeClosed(0, 27).map(i -> 36 + 2 * i).toArray()));
        // On the bed: standing, walking with his anchor behind him; his helmet, whole and broken.
        scenes.add(new Scene("hauler_walk", floor.add(-1.5, 3.3, -5), NOON, p -> {
            Infected b = spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor).add(-3.5, 0, 0), 270);
            b.follow(floor.add(14, 0, 0));
        }, t -> look(mc, -4, 10), 90, 40, 60, 80));
        for (boolean whole : new boolean[] {true, false}) {
            scenes.add(new Scene("hauler_glass_" + (whole ? "whole" : "broken"), floor.add(-0.9, 3.1, -2.1), NOON, p -> {
                Infected b = spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor), 180);
                b.setNoAi(true);
                if (!whole) onServerStrike(b);
            }, t -> look(mc, -24, 0), 60, 60));
        }
        // The throw at a boat over him, from beside.
        scenes.add(new Scene("hauler_throw", floor.add(-9.5, 6.4, 0), NOON, p -> {
            spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor), 180);
            Boat boat = boat(p.serverLevel(), top.add(0, 0, 0), 180);
            EntityType.VILLAGER.spawn(p.serverLevel(), boat.blockPosition().above(), net.minecraft.world.entity.MobSpawnType.COMMAND).startRiding(boat, true);
        }, t -> {
            look(mc, -90, 0);
            if (t >= 10) onServer(mc, p -> p.serverLevel().getEntitiesOfClass(Boat.class, new AABB(top, top).inflate(16)).forEach(b -> b.setDeltaMovement(0, b.getDeltaMovement().y, t / 20 % 2 == 0 ? -0.06 : 0.06)));
        }, 130, IntStream.rangeClosed(0, 40).map(i -> 12 + 2 * i).toArray()));
        // Rowed by somebody at the oars, over him and on, till she is at the end of it; then the chain is struck through.
        scenes.add(new Scene("hauler_boat", top.add(0, 0, -10), NOON, p -> {
            p.setGameMode(GameType.SURVIVAL);
            spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor), 180);
            p.startRiding(boat(p.serverLevel(), top.add(0, 0, -10), 0), true);
        }, t -> {
            look(mc, 40, 30);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.keyUp.setDown(true);
            measure(mc, t, 20);
            if (t % 20 == 0) report(mc);
            if (t == 220) onServer(mc, p -> anchors(p).forEach(a -> a.getParts()[2].hurt(p.damageSources().playerAttack(p), 10)));
        }, 300, 40, 80, 120, 160, 200, 260));
        // Somebody who swims over him: he tries to swim up all the while.
        scenes.add(new Scene("hauler_person", top.add(0, -1.2, -4), NOON, p -> {
            swims(p);
            spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor), 180);
        }, t -> {
            look(mc, t < 60 ? 0 : 30, t < 60 ? 0 : 20);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.keyUp.setDown(t < 45);
            mc.options.keyJump.setDown(true);
            measure(mc, t, 10);
            if (t % 20 == 0) report(mc);
        }, 200, 40, 60, 80, 100, 120, 140, 160));
        scenes.add(new Scene("hauler_eyes", top.add(0, -1.2, -4), NOON, p -> {
            swims(p);
            spawn(p.serverLevel(), InfectedTypes.HAULER.get(), mound(p, floor), 180);
        }, t -> {
            look(mc, 0, t < 50 ? 30 : 62);
            mc.options.keyUp.setDown(t < 45);
        }, 130, 40, 60, 70, 80, 90, 110, 130));
        // Beside a buoy, from 30 and from 60 blocks, as one sees it and through a glass; and from close by.
        for (int far : new int[] {30, 60}) {
            for (long time : new long[] {NIGHT, NOON}) {
                scenes.add(new Scene("lurer_" + far + (time == NOON ? "_day" : "_night"), top.add(0, 1.2, -far), time, p -> {
                    p.removeAllEffects();
                    buoy(p.serverLevel(), top.add(-3, 0, 0));
                    lurer(p.serverLevel(), top.add(3, 0, 0));
                }, t -> {
                    look(mc, 0, 0);
                    mc.options.fov().set(t < 65 ? 70 : 30);
                }, 110, 60, 110));
            }
        }
    }

    private static List<Anchor> anchors(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(Anchor.class, p.getBoundingBox().inflate(32));
    }

    private static void report(Minecraft mc) {
        onServer(mc, p -> p.serverLevel().getEntitiesOfClass(Hauler.class, p.getBoundingBox().inflate(32)).forEach(b -> {
            Entity what = p.getVehicle() != null ? p.getVehicle() : p;
            LOG.info("Sunken scenes: his anchor is {}, {} hooked, {} {} blocks from him", b.anchor(), b.out() == null || b.out().hooked() == null ? "nobody" : b.out().hooked().getType().toShortString(),
                    what.getType().toShortString(), String.format(java.util.Locale.ROOT, "%.2f", what.position().distanceTo(b.chest())));
        }));
    }

    private static void onServerStrike(Infected b) {
        var state = dev.apoc.mobs.anatomy.AnatomyState.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, net.minecraft.Util.make(new net.minecraft.nbt.CompoundTag(), tag -> tag.putFloat("cover", 12))).getOrThrow();
        b.setData(dev.apoc.mobs.anatomy.Anatomies.STATE, state);
        b.anatomyChanged(dev.apoc.mobs.anatomy.Anatomies.of(b.getType()), state, null);
    }

    private static Infected lurer(ServerLevel level, Vec3 top) {
        return spawn(level, InfectedTypes.LURER.get(), top, 200);
    }

    /** One at the top, or for the hauler where it is told, looking {@code yaw}. */
    private static Infected spawn(ServerLevel level, EntityType<Infected> type, Vec3 at, float yaw) {
        Infected one = type.create(level);
        one.moveTo(at.x, type == InfectedTypes.HAULER.get() ? at.y : at.y - 0.5, at.z, yaw, 0);
        one.setYBodyRot(yaw);
        one.setYHeadRot(yaw);
        one.setPersistenceRequired();
        if (type != InfectedTypes.HAULER.get()) one.fallDormant();
        level.addFreshEntity(one);
        return one;
    }

    /** A heap of sand on the bed under him, three blocks high, nothing growing round about it; and light enough to see him by. */
    private static Vec3 mound(ServerPlayer p, Vec3 floor) {
        ServerLevel level = p.serverLevel();
        BlockPos bed = BlockPos.containing(floor);
        for (BlockPos at : BlockPos.betweenClosed(bed.offset(-12, -3, -12), bed.offset(12, 11, 12))) {
            boolean heap = at.distToCenterSqr(bed.getX() + 0.5, at.getY() + 0.5, bed.getZ() + 0.5) < Mth.square(8 - (at.getY() - bed.getY())) && at.getY() < bed.getY() + 3;
            if (heap) level.setBlock(at, Blocks.SAND.defaultBlockState(), 2);
            else if (at.getY() >= bed.getY() && !level.getBlockState(at).is(Blocks.WATER)) level.setBlock(at, Blocks.WATER.defaultBlockState(), 2);
        }
        p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 100000, 0, false, false));
        return floor.add(0, 3, 0);
    }

    /** apoc-facility's, on its float, if that is there. */
    private static void buoy(ServerLevel level, Vec3 top) {
        BlockPos at = BlockPos.containing(top.x, 62, top.z);
        if (!(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_facility", "nav_buoy")) instanceof BlockItem buoy)) {
            LOG.warn("Sunken scenes: no buoy without apoc-facility");
            return;
        }
        var tank = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("apoc_facility", "tank_shell"));
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setBlockAndUpdate(at.offset(x, 0, z), tank == Blocks.AIR ? Blocks.ORANGE_CONCRETE.defaultBlockState() : tank.defaultBlockState());
        if (level.getBlockState(at.above()).isAir()) buoy.place(new DirectionalPlaceContext(level, at.above(), Direction.NORTH, new ItemStack(buoy), Direction.UP));
        LOG.info("Sunken scenes: over the float there is {}", level.getBlockState(at.above()));
    }
}
