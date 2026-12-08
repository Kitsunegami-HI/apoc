package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A point a camera stands at or looks at: fixed in the world, or carried by an entity (so a shot can follow a boss).
 * Resolved on the client each frame; an entity that is gone resolves to nothing, and the shot keeps its last position.
 *
 * @param kind     what the point hangs on
 * @param offset   for {@link Kind#WORLD} the position; otherwise an offset in the entity's own frame
 *                 (x to its left, y up, z ahead), turned with its body
 * @param entityId the entity's network id, for the other kinds
 */
public record CameraPoint(Kind kind, Vec3 offset, int entityId) {
    public static final StreamCodec<ByteBuf, CameraPoint> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.kind.ordinal());
                buf.writeDouble(p.offset.x);
                buf.writeDouble(p.offset.y);
                buf.writeDouble(p.offset.z);
                buf.writeInt(p.entityId);
            },
            buf -> new CameraPoint(Kind.values()[buf.readByte()], new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readInt()));

    public enum Kind {
        /** A fixed position in the world. */
        WORLD,
        /** The entity's feet plus an offset in its frame. */
        ENTITY,
        /** The entity's eyes plus an offset in its frame. */
        EYES
    }

    public static CameraPoint world(Vec3 pos) {
        return new CameraPoint(Kind.WORLD, pos, -1);
    }

    /** On {@code entity}, {@code local} from its feet in its own frame: {@code (0, 3, -7)} is above and behind it. */
    public static CameraPoint on(Entity entity, Vec3 local) {
        return new CameraPoint(Kind.ENTITY, local, entity.getId());
    }

    public static CameraPoint eyes(Entity entity) {
        return new CameraPoint(Kind.EYES, Vec3.ZERO, entity.getId());
    }

    /** Where the point is this frame, or null if its entity is not there. */
    public @Nullable Vec3 resolve(Level level, float partialTick) {
        if (kind == Kind.WORLD) return offset;
        Entity e = level.getEntity(entityId);
        if (e == null || e.isRemoved()) return null;
        Vec3 base = kind == Kind.EYES ? e.getEyePosition(partialTick) : e.getPosition(partialTick);
        float yaw = e instanceof LivingEntity le ? Mth.rotLerp(partialTick, le.yBodyRotO, le.yBodyRot) : e.getViewYRot(partialTick);
        return base.add(offset.yRot(-yaw * Mth.DEG_TO_RAD));
    }
}
