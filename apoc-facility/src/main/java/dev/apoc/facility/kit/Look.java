package dev.apoc.facility.kit;

import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * The one state property a block of the kit has besides its facing: the looks it comes in.
 *
 * @param property the property
 * @param usual    the look it has when it is put down
 * @param any      whether any look will do as well: then it goes by the place
 */
public record Look<T extends Comparable<T>>(Property<T> property, T usual, boolean any) {
    /** How a window, a shelf or a rack is. */
    public enum Condition implements StringRepresentable {
        WHOLE, BROKEN, BOARDED, EMPTY, STOCKED, LOADED;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How a roller shutter hangs. */
    public enum Shutter implements StringRepresentable {
        OPEN, HALF, CLOSED, BENT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a road sign says. */
    public enum RoadSign implements StringRepresentable {
        STOP, SPEED, NO_PARKING, CROSSING, ONE_WAY;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Whom a traffic light is for. */
    public enum Signal implements StringRepresentable {
        CAR, WALK;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How big a heap is. */
    public enum Size implements StringRepresentable {
        SMALL, MEDIUM, LARGE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final Look<Condition> WINDOW = condition(Condition.WHOLE, Condition.WHOLE, Condition.BROKEN, Condition.BOARDED);
    public static final Look<Condition> PANE = condition(Condition.WHOLE, Condition.WHOLE, Condition.BROKEN);
    public static final Look<Condition> SHELF = condition(Condition.STOCKED, Condition.EMPTY, Condition.STOCKED);
    public static final Look<Condition> RACK = condition(Condition.LOADED, Condition.EMPTY, Condition.LOADED);
    public static final Look<Shutter> SHUTTER = new Look<>(EnumProperty.create("state", Shutter.class), Shutter.CLOSED, false);
    public static final Look<RoadSign> ROAD_SIGN = new Look<>(EnumProperty.create("kind", RoadSign.class), RoadSign.STOP, false);
    public static final Look<Signal> SIGNAL = new Look<>(EnumProperty.create("kind", Signal.class), Signal.CAR, false);
    public static final Look<Size> SIZE = new Look<>(EnumProperty.create("size", Size.class), Size.MEDIUM, false);
    /** Ten stencils: digits, arrows and the like. */
    public static final Look<Integer> STENCIL = new Look<>(IntegerProperty.create("kind", 0, 9), 0, false);
    /** What is painted on the gable of a block of flats. */
    public static final Look<Integer> NUMBER = new Look<>(IntegerProperty.create("number", 1, 9), 1, false);
    /** Four of a kind that stand about. */
    public static final Look<Integer> VARIANT = new Look<>(IntegerProperty.create("variant", 0, 3), 0, true);

    /** The coats of a car, with a number plate each. */
    public static final Look<Integer> PAINT = new Look<>(IntegerProperty.create("paint", 0, 3), 0, true);
    /** What is stuck on a pole: nothing, a pawnshop's, a clinic's, a cram school's, what is left of a dentist's, the plate with the address. */
    public static final Look<Integer> SHEET = new Look<>(IntegerProperty.create("sheet", 0, 5), 0, false);
    /** Whether the foot of a pole is marked for cars. */
    public static final Look<Boolean> BAND = new Look<>(BooleanProperty.create("band"), false, false);
    /** One of three things a sign of a kind says. */
    public static final Look<Integer> TEXT = new Look<>(IntegerProperty.create("text", 0, 2), 0, false);

    private static Look<Condition> condition(Condition usual, Condition... all) {
        return new Look<>(EnumProperty.create("condition", Condition.class, all), usual, false);
    }

    /** {@code state} as it is put down. */
    BlockState usual(BlockState state) {
        return state.setValue(property, usual);
    }

    /** {@code state} as it is put down at {@code pos}. */
    @SuppressWarnings("unchecked")
    public BlockState at(BlockPos pos, BlockState state) {
        if (!any) return state;
        Object[] all = property.getPossibleValues().toArray();
        return state.setValue(property, (T) all[Math.floorMod(Mth.getSeed(pos), all.length)]);
    }

    // A block's state definition is made in Block's own constructor, before any field of ours is set: what property it is to
    // have is kept here for that while.
    private static final ThreadLocal<Property<?>> GIVEN = new ThreadLocal<>(), SECOND = new ThreadLocal<>();

    /** For a constructor's call to its super: {@code properties}, with {@code property} at hand until the next such call. */
    static BlockBehaviour.Properties give(@Nullable Property<?> property, BlockBehaviour.Properties properties) {
        return give(property, null, properties);
    }

    /** The same with two. */
    static BlockBehaviour.Properties give(@Nullable Property<?> property, @Nullable Property<?> second, BlockBehaviour.Properties properties) {
        GIVEN.set(property);
        SECOND.set(second);
        return properties;
    }

    /** The property of the block being made; null if it has none. */
    static @Nullable Property<?> given() {
        return GIVEN.get();
    }

    /** The second property of the block being made; null if it has none. */
    static @Nullable Property<?> second() {
        return SECOND.get();
    }
}
