package dev.apoc.instance.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Trams;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** apoc-ark's trams as the GameTests need them, when that is not there: they come at once, and whoever is told to be in one is. */
final class StandInTrams implements Trams {
    static final List<One> ALL = new ArrayList<>();
    /** Whether they are these. */
    static boolean here;

    private StandInTrams() {}

    @SuppressWarnings("removal") // Bus.MOD: a mod-bus event
    @EventBusSubscriber(modid = ApocInstance.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Mod {
        @SubscribeEvent
        static void onConstruct(FMLConstructModEvent event) {
            here = !ModList.get().isLoaded("apoc_ark");
            if (here) ApocServices.provide(Trams.KEY, new StandInTrams(), ApocInstance.MODID);
        }
    }

    @EventBusSubscriber(modid = ApocInstance.MODID)
    static final class Ticks {
        @SubscribeEvent
        static void onTick(ServerTickEvent.Post event) {
            for (One one : List.copyOf(ALL)) one.tick();
        }
    }

    @Override
    public Optional<Tram> send(ServerLevel level, Track track, Trip trip) {
        return Optional.of(new One(level, track, trip));
    }

    /** One that stands from the moment it is sent for. */
    static final class One implements Tram {
        final Entity entity;
        final Track track;
        final Trip trip;
        final List<ServerPlayer> riders = new ArrayList<>();
        int stood;
        boolean left;

        One(ServerLevel level, Track track, Trip trip) {
            entity = new ArmorStand(EntityType.ARMOR_STAND, level);
            entity.setPos(Vec3.atBottomCenterOf(track.stop()));
            this.track = track;
            this.trip = trip;
            ALL.add(this);
        }

        private void tick() {
            if (!left) {
                stood++;
                left = trip.goes(this);
                if (!left || !riders.isEmpty()) return;
            } else if (!riders.isEmpty()) {
                Onward onward = trip.onward(this).orElse(null);
                if (onward == null) return;
                One next = new One(onward.level(), onward.track(), onward.trip());
                Vec3 at = Vec3.atBottomCenterOf(onward.track().stop()).add(0, 1, 0);
                for (ServerPlayer rider : riders) {
                    rider.teleportTo(onward.level(), at.x, at.y, at.z, 0, 0);
                    onward.trip().brought(rider, next);
                    next.riders.add(rider);
                }
                riders.clear();
            }
            ALL.remove(this);
            trip.over(this);
        }

        @Override
        public Entity entity() {
            return entity;
        }

        @Override
        public Track track() {
            return track;
        }

        @Override
        public List<ServerPlayer> riders() {
            return List.copyOf(riders);
        }

        @Override
        public int stood() {
            return stood;
        }

        @Override
        public boolean open() {
            return !left;
        }

        @Override
        public boolean left() {
            return left;
        }
    }
}
