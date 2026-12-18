package dev.apoc.companion.squad;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * What a ping or an order is about: a spot, and the block or entity there if it is about one.
 *
 * @param pos    where: the point the aim hit; a door's middle; an entity's feet when it was pinged
 * @param block  the block (a door: its lower half), or null
 * @param face   the face of the block the aim hit, so the side the player stood on; null with no block
 * @param entity the entity, or null
 */
public record Target(Vec3 pos, @Nullable BlockPos block, @Nullable Direction face, @Nullable UUID entity) {
    public static Target at(Vec3 pos) {
        return new Target(pos, null, null, null);
    }
}
