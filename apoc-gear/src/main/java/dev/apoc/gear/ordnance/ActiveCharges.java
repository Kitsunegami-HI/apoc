package dev.apoc.gear.ordnance;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * In-memory index of loaded remotely triggerable ordnance blocks ({@code c2_charge}, {@code c4_charge},
 * {@code claymore}) keyed by owner UUID so {@link M57DetonatorItem} resolves targets without scanning chunks.
 */
public final class ActiveCharges {
    private static final Map<UUID, Set<GlobalPos>> BY_OWNER = new HashMap<>();

    private ActiveCharges() {}

    public static void track(UUID owner, Level level, BlockPos pos) {
        if (level.isClientSide) return;
        BY_OWNER.computeIfAbsent(owner, k -> new HashSet<>()).add(GlobalPos.of(level.dimension(), pos.immutable()));
    }

    public static void untrack(UUID owner, Level level, BlockPos pos) {
        if (level.isClientSide) return;
        Set<GlobalPos> set = BY_OWNER.get(owner);
        if (set == null) return;
        set.remove(GlobalPos.of(level.dimension(), pos.immutable()));
        if (set.isEmpty()) BY_OWNER.remove(owner);
    }

    public static Set<BlockPos> inLevel(UUID owner, ResourceKey<Level> dimension) {
        Set<GlobalPos> set = BY_OWNER.get(owner);
        if (set == null || set.isEmpty()) return Collections.emptySet();
        Set<BlockPos> out = new HashSet<>();
        for (GlobalPos gp : set) {
            if (gp.dimension().equals(dimension)) out.add(gp.pos());
        }
        return out;
    }
}
