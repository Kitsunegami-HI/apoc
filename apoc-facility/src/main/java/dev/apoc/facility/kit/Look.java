package dev.apoc.facility.kit;

import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.SandbagBlock;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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

    /** Called in the game what it is called here, in small letters. */
    private interface Named extends StringRepresentable {
        String name();

        @Override
        default String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a rock is overgrown with. */
    public enum Cover implements Named {
        GREY, MOSSY
    }

    /** The paint of a shrine's gate. */
    public enum Gate implements Named {
        RED, FADED
    }

    /** The stone figures by the way: how each is dressed, or what became of it. */
    public enum Figure implements Named {
        BIB, CAP, HEADLESS, MOSS, NEW_BIB, FIELD_GOD, RIVER_STONE
    }

    /** How far it still is to the shrine. */
    public enum Cho implements Named {
        THREE, TWO, ONE
    }

    /** What a great tree is. */
    public enum Giant implements Named {
        CEDAR, ROPED, DEAD, BURNT
    }

    /**
     * What a great tree is that fell, and how it ends where no other lies against it: broken at both ends, but for the one that
     * was a god's, which is sawn off at its front, wide as at its foot; under moss again, sawn off at both ends, or at its front alone.
     */
    public enum Log implements Named {
        MOSSY, ROPED, GREY, BURNT, SAWN, BUTT
    }

    /** How a root runs through its block: from its front to its back, to its right, to both, or no further than its middle. */
    public enum RootRun implements Named {
        STRAIGHT, BEND, FORK, TIP
    }

    /** What people set down and did not come back for. */
    public enum Thing implements Named {
        SANDALS, TRAINERS, SMALL_TRAINERS, WORK_BOOTS, INDOOR_SHOES, SATCHEL, TRAVEL_BAG, RUCKSACK, BEDDING, UMBRELLA, SUN_HAT, YELLOW_CAP, FLASK, PAPER_CUP,
        BOWL, LUNCH_BOX, SEWING_BOX, DOLL, PHOTOGRAPH, GLOVE, BLANKET, NOTEBOOK, LANTERN
    }

    /** What is set down before a stone. */
    public enum Offering implements Named {
        CUP, FLOWERS, TANGERINES, CUCUMBER, LUNCH
    }

    /** What became of a family's stone. One of them somebody has washed. */
    public enum Grave implements Named {
        WORN, LEANING, BROKEN, TABLETS, WASHED
    }

    /** A post of wood that stands for a stone until there is one; the last nobody has written on yet. */
    public enum GravePost implements Named {
        TALL, SHORT, BLANK
    }

    /** Whether the lid behind a porthole's glass is hooked up or screwed down over it. */
    public enum Lid implements Named {
        OPEN, SHUT
    }

    /** Graphic industrial safety sign symbols (no readable text). */
    public enum SafetySign implements Named {
        TOXIC_GAS, HIGH_VOLTAGE, OVERHEAD_CRANE, HARD_HAT, FLAMMABLE, CORROSIVE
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
    /** One of four things a sign of a kind says. */
    public static final Look<Integer> TEXT4 = new Look<>(IntegerProperty.create("text", 0, 3), 0, false);
    /** One of three things a sign of a kind says. */
    public static final Look<Integer> TEXT = new Look<>(IntegerProperty.create("text", 0, 2), 0, false);

    // In the open country (WildBlocks).
    /** Two of a kind. */
    public static final Look<Integer> VARIANT2 = new Look<>(IntegerProperty.create("variant", 0, 1), 0, true);
    /** Three of a kind. */
    public static final Look<Integer> VARIANT3 = new Look<>(IntegerProperty.create("variant", 0, 2), 0, true);
    // Of works and substations (InteriorBlocks): what is laid in rows is put down whole and straight.
    /** A belt that runs on, or turns: from its front to its right. */
    public static final Look<Integer> BEND = new Look<>(IntegerProperty.create("variant", 0, 1), 0, false);
    /** Insulators, all three whole or the middle one burst. */
    public static final Look<Integer> BURST = new Look<>(IntegerProperty.create("variant", 0, 1), 0, false);
    /** A trench in the floor: closed, pried open, a corner from its front to its right, a tee with its branch to the front. */
    public static final Look<Integer> TRENCH = new Look<>(IntegerProperty.create("variant", 0, 3), 0, false);

    public static final Look<Cover> COVER = kind("make", Cover.GREY);
    public static final Look<Gate> GATE = kind("make", Gate.RED);
    public static final Look<Figure> FIGURE = kind("figure", Figure.BIB);
    public static final Look<Cho> CHO = kind("says", Cho.THREE);
    public static final Look<Giant> GIANT = kind("kind", Giant.CEDAR);
    /** The ends of a great tree: no rope goes round these. */
    public static final Look<Giant> GIANT_END = new Look<>(EnumProperty.create("kind", Giant.class, Giant.CEDAR, Giant.DEAD, Giant.BURNT), Giant.CEDAR, false);
    public static final Look<Log> LOG = kind("kind", Log.MOSSY);
    public static final Look<RootRun> ROOT_RUN = kind("run", RootRun.STRAIGHT);
    public static final Look<Thing> THING = kind("thing", Thing.SANDALS);
    public static final Look<Offering> OFFERING = kind("kind", Offering.CUP);
    public static final Look<Grave> GRAVE = kind("kind", Grave.WORN);
    public static final Look<GravePost> GRAVE_POST = kind("kind", GravePost.TALL);
    public static final Look<SafetySign> SAFETY_SIGN = kind("symbol", SafetySign.TOXIC_GAS);
    public static final Look<PowerState> MACHINE_STATE = new Look<>(PowerState.STATE, PowerState.OFF, false);
    public static final Look<Lid> LID = kind("lid", Lid.OPEN);
    /** The lamps of the last tram's stops: dark, until they are told to shine. */
    public static final Look<Boolean> LIT = new Look<>(BlockStateProperties.LIT, false, false);
    /** Which stop its board says it is. */
    public static final Look<Integer> STOP = new Look<>(IntegerProperty.create("variant", 0, 6), 0, false);
    /** How many blocks of wire lie between it and the last mast. */
    public static final Look<Integer> SPAN = new Look<>(IntegerProperty.create("at", 0, 15), 0, false);
    /** Whether it lies on the ground, or on the water under it. */
    public static final Look<Boolean> FLOATS = new Look<>(BooleanProperty.create("floats"), false, false);
    /** How high sacks are stacked: as {@code sandbag}, up to three to a block. */
    public static final Look<Integer> SACKS = new Look<>(SandbagBlock.LAYERS, 3, false);

    /** One of all those there are of a sort, {@code usual} when it is put down. */
    private static <T extends Enum<T> & StringRepresentable> Look<T> kind(String property, T usual) {
        return new Look<>(EnumProperty.create(property, usual.getDeclaringClass()), usual, false);
    }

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
