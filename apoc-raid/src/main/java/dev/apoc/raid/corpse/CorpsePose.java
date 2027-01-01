package dev.apoc.raid.corpse;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a corpse's body lies (#37). Each pose takes a box of ground, its middle where the corpse is: so far each way along
 * the way the corpse faces, so far to each side, so high ({@link CorpseLie} looks for one that is free). Within it are the
 * {@link Piece}s a player aims at.
 */
public enum CorpsePose implements StringRepresentable {
    /** On its back, feet the way it faces. */
    BACK("back", 0.93, 0.45, 0.5, Piece.lying(0.96, 0.5, 0.5)),
    /** On its front, head the way it faces. */
    FRONT("front", 0.93, 0.45, 0.5, Piece.lying(0.96, 0.5, 0.5)),
    /** On its side, knees drawn up the way it faces. */
    CURLED("curled", 0.43, 0.48, 0.5, List.of(new Piece(-0.45, 0.45, 0.53, 0, 0.6))),
    /** Sitting with its back against a wall. */
    SITTING("sitting", 0.42, 0.45, 1.15, List.of(new Piece(-0.44, -0.05, 0.48, 0, 1.2), new Piece(-0.05, 0.45, 0.4, 0, 0.35))),
    /** Sitting on a stair, its legs down the next. */
    STAIRS("stairs", 0.3, 0.3, 1.15, List.of(new Piece(-0.25, 0.2, 0.48, 0, 1.2), new Piece(0.1, 0.7, 0.4, -0.5, 0.3)));

    /** The most pieces any of them is in. */
    public static final int MAX_PIECES = 4;
    public static final EnumCodec<CorpsePose> CODEC = StringRepresentable.fromEnum(CorpsePose::values);
    /** How far behind the middle a sitting body's back is. */
    static final double SITTING_BACK = 0.44;

    /**
     * A piece of a body.
     *
     * @param back   from how far along the way it faces
     * @param front  to how far
     * @param side   how far to each side
     * @param bottom from how far above the ground
     * @param top    to how far
     */
    public record Piece(double back, double front, double side, double bottom, double top) {
        /** Four from the head to the feet, short so that one that lies askew is not much wider than the body. */
        private static List<Piece> lying(double halfLength, double side, double height) {
            List<Piece> pieces = new ArrayList<>();
            for (int i = -2; i < 2; i++) pieces.add(new Piece(i * halfLength / 2, (i + 1) * halfLength / 2, side, 0, height));
            return List.copyOf(pieces);
        }

        /** The box around it, of a body at {@code at} that faces {@code yaw}. */
        public AABB box(Vec3 at, float yaw) {
            Vec3 along = along(yaw);
            Vec3 middle = at.add(along.scale((back + front) / 2));
            double length = (front - back) / 2;
            double x = Math.abs(along.x) * length + Math.abs(along.z) * side;
            double z = Math.abs(along.z) * length + Math.abs(along.x) * side;
            return new AABB(middle.x - x, at.y + bottom, middle.z - z, middle.x + x, at.y + top, middle.z + z);
        }
    }

    /** The space to leave free and the parts to aim at must fit the same body. */
    record Shape(double halfLength, double halfWidth, double height, List<Piece> pieces) {
        static Shape lying(double length, double width, double height) {
            return new Shape(length / 2, width / 2, height, Piece.lying(length / 2, width / 2, height));
        }
    }

    private final String name;
    final Shape shape;

    CorpsePose(String name, double halfLength, double halfWidth, double height, List<Piece> pieces) {
        this.name = name;
        shape = new Shape(halfLength, halfWidth, height, pieces);
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public List<Piece> pieces() {
        return shape.pieces();
    }

    /** The poses a corpse may lie in, in the order it takes the first it has room for: at random, but the same for the same corpse. */
    public static List<CorpsePose> wanted(UUID corpse) {
        return Util.toShuffledList(List.of(BACK, FRONT, CURLED, SITTING).stream(), RandomSource.create(corpse.getLeastSignificantBits()));
    }

    /** The way something at {@code yaw} faces. */
    static Vec3 along(float yaw) {
        return new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD));
    }
}
