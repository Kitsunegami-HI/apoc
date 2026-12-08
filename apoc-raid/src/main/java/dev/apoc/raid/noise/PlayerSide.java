package dev.apoc.raid.noise;

import dev.apoc.lib.attach.SpawnOrigin;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * Who is on the players' side, for noise (design doc: noise and looting): players, and what they own or set off: their
 * projectiles and lit TNT, pets, familiars and maids. Monsters, and whatever monsters own or shoot, are not; nor are
 * fake players (mods' machines that act as a player, such as quarries), which would draw the director to empty places.
 */
public final class PlayerSide {
    /** How far a chain of owners is followed (an arrow from a skeleton a familiar summoned...). */
    private static final int MAX_DEPTH = 8;

    private PlayerSide() {}

    public static boolean is(@Nullable Entity entity) {
        return is(entity, 0);
    }

    private static boolean is(@Nullable Entity entity, int depth) {
        if (entity == null || depth > MAX_DEPTH || entity instanceof FakePlayer) return false;
        if (entity instanceof Player player) return !player.isSpectator();
        // Pets and maids: an owner, even one who is offline right now.
        if (entity instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
            Entity owner = owned.getOwner();
            return owner == null || is(owner, depth + 1);
        }
        // Familiars and the like, marked as the player's when they came in (apoc-raid's spawn gate, or their own mod).
        if (SpawnOrigin.marked(entity) && SpawnOrigin.get(entity).kind() == SpawnOrigin.Kind.PLAYER) return true;
        // Projectiles, primed TNT, vexes and fangs: whoever is behind them.
        if (entity instanceof TraceableEntity traced) return is(traced.getOwner(), depth + 1);
        return false;
    }
}
