package dev.apoc.mobs.ai;

import dev.apoc.lib.attach.SpawnOrigin;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * Who is on the players' side, for what the infected hear: players, and what they own or set off (their projectiles and
 * lit TNT, pets, familiars, maids). The same rule as apoc-raid's noise and the lib's {@code NoiseEvent} contract, kept
 * here because mods share rules through the lib, not each other's classes. Monsters and what they own or shoot are not;
 * nor are fake players (machines acting as one), nor a sound with no one behind it.
 */
public final class PlayerSide {
    /** How far a chain of owners is followed. */
    private static final int MAX_DEPTH = 8;

    private PlayerSide() {}

    public static boolean is(@Nullable Entity entity) {
        return is(entity, 0);
    }

    private static boolean is(@Nullable Entity entity, int depth) {
        if (entity == null || depth > MAX_DEPTH || entity instanceof FakePlayer) return false;
        if (entity instanceof Player player) return !player.isSpectator();
        if (entity instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
            Entity owner = owned.getOwner();
            return owner == null || is(owner, depth + 1);
        }
        if (SpawnOrigin.marked(entity) && SpawnOrigin.get(entity).kind() == SpawnOrigin.Kind.PLAYER) return true;
        if (entity instanceof TraceableEntity traced) return is(traced.getOwner(), depth + 1);
        return false;
    }
}
