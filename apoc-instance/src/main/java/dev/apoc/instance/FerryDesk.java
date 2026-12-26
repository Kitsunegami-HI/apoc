package dev.apoc.instance;

import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.lib.service.FerryDestinations;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Into instances by apoc-ark's ferry (lib {@link FerryDestinations}): its desk lists the kinds that have it as a way in
 * ({@link Entrance.Ferry}), and one chosen opens the screen all the ways in share ({@link Doors}).
 */
final class FerryDesk implements FerryDestinations {
    @Override
    public List<Destination> list(ServerPlayer player) {
        Instances instances = Instances.of(player.server);
        return InstanceKinds.ids().stream().sorted().flatMap(id -> InstanceKinds.of(id).stream()
                .filter(kind -> kind.entrances().stream().anyMatch(Entrance.Ferry.class::isInstance) && kind.setting().level(player.server) != null)
                .map(kind -> new Destination(id, kind.name(), detail(instances, player, id)))).toList();
    }

    /** What the desk says of {@code kind}: how many are in the squad's, or that it stands open. */
    private static Component detail(Instances instances, ServerPlayer player, ResourceLocation kind) {
        return instances.of(player, kind).<Component>map(instance -> {
            int inside = instances.inside(instance).size();
            return inside > 0 ? Component.translatable("apoc_instance.desk.inside", inside) : Component.translatable("apoc_instance.desk.open");
        }).orElse(Component.empty());
    }

    @Override
    public void chosen(ServerPlayer player, ResourceLocation id, Ferry ferry) {
        Doors.open(player, id, (instance, at) -> ferry.depart(player, new Trip(instance, at)));
    }

    /** Down to the marker {@code at} of {@code instance}. */
    private static final class Trip implements FerryDestinations.Trip {
        private final Instance instance;
        private final String at;
        /** Where each of those who go is put. */
        private final Map<UUID, BlockPos> places = new HashMap<>();

        Trip(Instance instance, String at) {
            this.instance = instance;
            this.at = at;
        }

        @Override
        public ResourceLocation id() {
            return instance.kindId();
        }

        @Override
        public Component name() {
            return instance.name();
        }

        @Override
        public Optional<Component> refusal(ServerPlayer player) {
            return Doors.refusal(player, instance, places.keySet());
        }

        /** Once it stands and its markers are known, which right after a restart they may not be yet. One that is over is not waited for: then everybody is told so. */
        @Override
        public boolean ready() {
            return instance.over() || instance.phase() == Phase.OPEN && instance.blueprint().isPresent();
        }

        @Override
        public Optional<Spot> spot(ServerPlayer player) {
            ServerLevel level = instance.setting().level(player.server);
            Blueprint building = instance.blueprint().orElse(null);
            Marker marker = building == null ? null : building.marker(at).orElse(null);
            if (level == null || marker == null || instance.phase() != Phase.OPEN) return Optional.empty();
            Set<BlockPos> taken = Places.stood(level.players(), player);
            places.forEach((who, place) -> {
                if (!who.equals(player.getUUID())) taken.add(place);
            });
            BlockPos place = Places.by(level, building.place(marker, instance.corner()), taken);
            places.put(player.getUUID(), place);
            return Optional.of(new Spot(GlobalPos.of(level.dimension(), place), marker.facing() == null ? player.getYRot() : marker.yaw()));
        }
    }
}
