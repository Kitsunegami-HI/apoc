package dev.apoc.raid.director;

import dev.apoc.raid.RaidConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;

/**
 * Squads that come to a place for a reason of their own (bandits, to a supply crate), rather than for whoever is near: a
 * spawn pool's entry with those that come {@code with} it, as a spawn marker brings them. They are the director's, for its
 * caps and the spawn gate, and stay until somebody takes them away.
 */
public final class SpawnSquads {
    private SpawnSquads() {}

    /** Whether nothing the director brings may be at {@code at}: a no-spawn zone (the camp, a safehouse) or a safe zone. */
    public static boolean keptFree(ServerLevel level, BlockPos at) {
        return Director.forbidden(level, at, RaidConfig.director());
    }

    /** Whether {@code pool} has a squad to send into {@code level} at all: its mobs are installed, and mobs spawn. */
    public static boolean any(ServerLevel level, ResourceLocation pool) {
        return Director.mobsSpawn(level) && level.getServer().isSpawningMonsters() && !entries(pool).isEmpty();
    }

    private static List<SpawnPool.Entry> entries(ResourceLocation pool) {
        SpawnPool of = SpawnPools.LOADER.entries().get(pool);
        return of == null ? List.of() : of.entries().stream().filter(e -> e.type().isPresent()).toList();
    }

    /**
     * Brings one of {@code pool}'s squads to within {@code radius} blocks of {@code at}: its first member first. Empty if it
     * has none, or there is no room.
     */
    public static List<Mob> bring(ServerLevel level, BlockPos at, int radius, ResourceLocation pool, RandomSource random) {
        List<SpawnPool.Entry> entries = entries(pool);
        if (entries.isEmpty() || !Director.mobsSpawn(level)) return List.of();
        SpawnPool.Entry entry = Director.pickEntry(entries, random);
        List<Mob> squad = new ArrayList<>(one(level, at, radius, entry.type(), entry.nbt(), entry.role(), random));
        if (squad.isEmpty()) return squad;
        for (SpawnPool.Entry.Member member : entry.with()) {
            squad.addAll(one(level, at, radius, member.type(), member.nbt(), entry.role(), random));
        }
        squad.forEach(Mob::setPersistenceRequired);
        return squad;
    }

    private static List<Mob> one(ServerLevel level, BlockPos at, int radius, Optional<EntityType<?>> type, CompoundTag nbt,
                                 SpawnPool.Role role, RandomSource random) {
        if (type.isEmpty()) return List.of();
        for (int tries = 0; tries < SpawnMarkers.MEMBER_TRIES; tries++) {
            BlockPos spot = SpawnMarkers.spot(level, type.get(), at, radius, random, level.getWorldBorder()::isWithinBounds);
            if (spot == null) return List.of();
            List<Mob> came = Director.spawn(level, type.get(), nbt, spot, random, 1, MobSpawnType.NATURAL);
            for (Mob mob : came) DirectorIndex.setRole(mob, role);
            if (!came.isEmpty()) return came;
        }
        return List.of();
    }
}
