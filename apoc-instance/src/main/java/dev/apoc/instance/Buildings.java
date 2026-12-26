package dev.apoc.instance;

import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.service.BuildingQuery;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * An instance as a building to the other mods (lib {@link BuildingQuery}): its kind's id is what it is, so that a data pack can
 * say what is found there, and its kind's {@code tier} how good that is. From the moment it closes there is none any more,
 * and what goes by the time of the place (apoc-raid) knows that it is over.
 */
final class Buildings implements BuildingQuery {
    @Override
    public Optional<Building> at(ServerLevel level, BlockPos pos) {
        return instance(level, pos).map(i -> new Building(i.kindId(), i.corner().getWorldPosition(), i.id(), false));
    }

    @Override
    public OptionalInt tierAt(ServerLevel level, BlockPos pos) {
        return instance(level, pos).flatMap(Instance::kind).map(kind -> OptionalInt.of(kind.tier())).orElseGet(OptionalInt::empty);
    }

    private static Optional<Instance> instance(ServerLevel level, BlockPos pos) {
        if (Setting.of(level).isEmpty() || !Instances.running(level.getServer())) return Optional.empty();
        return Instances.of(level.getServer()).at(level, pos).filter(i -> i.phase().compareTo(Phase.CLOSING) < 0 && i.stands(pos));
    }
}
