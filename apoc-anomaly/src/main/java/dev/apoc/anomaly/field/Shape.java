package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What an anomaly takes up, from where it is ({@link AnomalyEntity#position}).
 *
 * @param radius of a ball or a column; of a box, not used
 * @param height of a column: how high it stands on the point it is at
 */
public record Shape(Form form, float radius, float height) {
    public enum Form implements StringRepresentable {
        /** A ball round the point. */
        BALL("ball"),
        /** Upright, its foot at the point. */
        COLUMN("column"),
        /** The blocks its marker names ({@link Placement#area}): a stretch of corridor, a room. */
        AREA("area");

        public static final Codec<Form> CODEC = StringRepresentable.fromEnum(Form::values);
        private final String name;

        Form(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<Shape> CODEC = RecordCodecBuilder.create(i -> i.group(
            Form.CODEC.fieldOf("form").forGetter(Shape::form),
            Codec.floatRange(0.1f, 32).optionalFieldOf("radius", 1f).forGetter(Shape::radius),
            Codec.floatRange(0.1f, 64).optionalFieldOf("height", 1f).forGetter(Shape::height)
    ).apply(i, Shape::new));

    /** As it is at {@code at}; {@code area} is what the marker says, for {@link Form#AREA}. */
    public AABB bounds(Vec3 at, AABB area) {
        return switch (form) {
            case BALL -> new AABB(at.x - radius, at.y - radius, at.z - radius, at.x + radius, at.y + radius, at.z + radius);
            case COLUMN -> new AABB(at.x - radius, at.y, at.z - radius, at.x + radius, at.y + height, at.z + radius);
            case AREA -> area;
        };
    }

    /** How far {@code p} is outside it: 0 in it. */
    public double outside(Vec3 at, AABB area, Vec3 p) {
        return switch (form) {
            case BALL -> Math.max(0, p.distanceTo(at) - radius);
            case COLUMN -> {
                double flat = Math.max(0, Math.sqrt((p.x - at.x) * (p.x - at.x) + (p.z - at.z) * (p.z - at.z)) - radius);
                double up = Math.max(0, Math.max(at.y - p.y, p.y - at.y - height));
                yield Math.sqrt(flat * flat + up * up);
            }
            case AREA -> Math.sqrt(area.distanceToSqr(p));
        };
    }

    /** Whether any of {@code box} is in it. */
    public boolean touches(Vec3 at, AABB area, AABB box) {
        if (form == Form.AREA) return area.intersects(box);
        Vec3 nearest = new Vec3(Mth.clamp(at.x, box.minX, box.maxX), Mth.clamp(at.y, box.minY, box.maxY), Mth.clamp(at.z, box.minZ, box.maxZ));
        if (form == Form.BALL) return nearest.distanceToSqr(at) <= radius * radius;
        double x = nearest.x - at.x, z = nearest.z - at.z;
        return x * x + z * z <= radius * radius && box.maxY > at.y && box.minY < at.y + height;
    }

    /** Its middle. */
    public Vec3 middle(Vec3 at, AABB area) {
        return switch (form) {
            case BALL -> at;
            case COLUMN -> at.add(0, height / 2, 0);
            case AREA -> area.getCenter();
        };
    }

    Shape with(float otherRadius, float otherHeight) {
        return new Shape(form, otherRadius > 0 ? otherRadius : radius, otherHeight > 0 ? otherHeight : height);
    }
}
