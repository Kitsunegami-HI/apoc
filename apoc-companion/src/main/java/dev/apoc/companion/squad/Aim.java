package dev.apoc.companion.squad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * What a client's crosshair was on, as it sends it: the server checks it ({@link Squads#resolve}) and reads for itself
 * what is there.
 *
 * @param what   nothing, a block or an entity
 * @param at     the point hit (unused for nothing)
 * @param block  the block hit (a block only)
 * @param face   its face hit (a block only)
 * @param entity the entity's network id (an entity only; -1 otherwise)
 * @param look   which way the player looked, for an aim at nothing
 */
public record Aim(Seen.What what, Vec3 at, BlockPos block, Direction face, int entity, Vec3 look) {
    public static final StreamCodec<FriendlyByteBuf, Aim> STREAM_CODEC = StreamCodec.of((buf, aim) -> {
        buf.writeEnum(aim.what());
        buf.writeVec3(aim.at());
        buf.writeBlockPos(aim.block());
        buf.writeEnum(aim.face());
        buf.writeVarInt(aim.entity());
        buf.writeVec3(aim.look());
    }, buf -> new Aim(buf.readEnum(Seen.What.class), buf.readVec3(), buf.readBlockPos(), buf.readEnum(Direction.class), buf.readVarInt(), buf.readVec3()));

    public static Aim nothing(Vec3 look) {
        return new Aim(Seen.What.NOTHING, Vec3.ZERO, BlockPos.ZERO, Direction.UP, -1, look);
    }

    public static Aim block(Vec3 at, BlockPos block, Direction face, Vec3 look) {
        return new Aim(Seen.What.BLOCK, at, block.immutable(), face, -1, look);
    }

    public static Aim entity(int id, Vec3 at, Vec3 look) {
        return new Aim(Seen.What.ENTITY, at, BlockPos.containing(at), Direction.UP, id, look);
    }
}
