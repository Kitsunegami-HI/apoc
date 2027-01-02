package dev.apoc.land.place;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.phys.Vec3;

/**
 * One place in the wild: what it is built of, what ground it wants, where one comes to it. {@code data/<namespace>/apoc_land/place/},
 * written by {@code tools/land/places.py}. Where each of them stands {@link Plan} says.
 *
 * <p>Its own frame, in which all of it is told: x to the east, z to the south, north uphill or away from the way in, and y 0 the
 * ground; it is turned as a whole.
 *
 * @param weights in which land it is drawn, out of ten; what the kinds of one land leave of the ten stays empty
 * @param trees   whether crowns keep off its parts, or go over them
 * @param views   what one is to see of it from where: no stem and no crown stands in between
 * @param quiet   no fixed building near it
 * @param kin     a larger place in whose neighbourhood it is not
 * @param rooms   where indoors the light is another: only for who stands there
 */
public record Place(Size size, Map<HolderSet<Biome>, Integer> weights, Site site, List<Part> parts, Trees trees, List<Lead> lead, List<Herald> heralds, List<Track> tracks,
                    List<View> views, boolean quiet, Optional<ResourceLocation> kin, List<Rope> ropes, Optional<Air> air, List<Heard> heard, List<Room> rooms) {
    public static final ResourceKey<Registry<Place>> KEY = ResourceKey.createRegistryKey(ApocLand.id("place"));
    /** How long it may be along x or z, its leads too: with the land made to meet it that is all the chunks round its first see of it. */
    public static final int LONGEST = 216;

    /**
     * One cell of so many blocks has one place at most, by {@code chance}, and that stays {@code margin} blocks inside it. Asked only downwards: a small one asks for the larger. A long one wants some
     * hundred blocks of even land in a row, which are rare: it goes before the middle ones, by dice of its own, so that it takes nobody's turn. Of the kinds a cell draws it tries {@code tries}, one after
     * the other, until one finds its ground.
     */
    public enum Size implements StringRepresentable {
        SMALL(128, 0.25f, 8, Integer.MAX_VALUE), MIDDLE(256, 0.55f, 16, Integer.MAX_VALUE), LONG(256, 1, 16, 2), LARGE(512, 0.5f, 24, Integer.MAX_VALUE);

        static final Codec<Size> CODEC = StringRepresentable.fromEnum(Size::values);
        public final int cell, margin, tries;
        public final float chance;

        Size(int cell, float chance, int margin, int tries) {
            this.cell = cell;
            this.chance = chance;
            this.margin = margin;
            this.tries = tries;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether this one goes first, and the {@code other} gives way. */
        boolean before(Size other) {
            return ordinal() > other.ordinal();
        }

        /** What its dice go by: no two sizes roll alike. */
        long own() {
            return this == LONG ? cell + 1 : cell;
        }
    }

    public enum Kind implements StringRepresentable {
        LEVEL, SLOPE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What ground it wants ({@link Sites}).
     *
     * @param slope  {@code level}: the most difference under all of it, or under a part on its own ground
     * @param spread how far apart in height its parts may stand
     * @param rise   {@code slope}: by how much the back row is higher than the front, from and to
     * @param side   how uneven a row may be
     * @param dig    how far off the land its rim may be: no further than its bank reaches
     * @param water  how much of it is wet; none if it says nothing
     * @param high   the highest such ground there is, not the best
     * @param town   only where there is town land no further off than so many blocks: at the edge of one
     */
    public record Site(Kind type, int slope, int spread, List<Integer> rise, int side, int dig, Optional<Water> water, boolean high, Optional<Open> open, Optional<Integer> town) {
        static final Codec<Site> CODEC = RecordCodecBuilder.<Site>create(i -> i.group(
                StringRepresentable.fromEnum(Kind::values).fieldOf("type").forGetter(Site::type),
                Codec.intRange(0, 32).optionalFieldOf("slope", 0).forGetter(Site::slope),
                Codec.intRange(0, 64).optionalFieldOf("spread", 24).forGetter(Site::spread),
                Codec.INT.listOf(2, 2).optionalFieldOf("rise", List.of(0, 0)).forGetter(Site::rise),
                Codec.intRange(0, 32).optionalFieldOf("side", 0).forGetter(Site::side),
                Codec.intRange(0, Rims.BANK).optionalFieldOf("dig", 0).forGetter(Site::dig),
                Water.CODEC.optionalFieldOf("water").forGetter(Site::water),
                Codec.BOOL.optionalFieldOf("high", false).forGetter(Site::high),
                Open.CODEC.optionalFieldOf("open").forGetter(Site::open),
                Codec.intRange(Plan.TOWN + 1, 256).optionalFieldOf("town").forGetter(Site::town)
        ).apply(i, Site::new)).validate(s -> s.type == Kind.LEVEL && s.slope == 0 || s.type == Kind.SLOPE && (s.side == 0 || s.dig == 0 || s.rise.getFirst() > s.rise.getLast() || s.rise.getLast() <= 0)
                ? DataResult.error(() -> s.type.getSerializedName() + " says no " + (s.type == Kind.LEVEL ? "slope" : "rise, side or dig")) : DataResult.success(s));
    }

    /** That share of it is wet, no deeper than {@code deep} blocks; and the water stays. */
    public record Water(float least, float most, int deep) {
        static final Codec<Water> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 1).optionalFieldOf("least", 0f).forGetter(Water::least),
                Codec.floatRange(0, 1).fieldOf("most").forGetter(Water::most),
                Codec.intRange(1, 32).optionalFieldOf("deep", 3).forGetter(Water::deep)
        ).apply(i, Water::new));
    }

    /**
     * From {@code from} to {@code to} blocks straight out of that side, any if it names none, the land lies {@code below} blocks lower than its y 0, for the most part.
     *
     * @param wet in place of that: there is water, before its middle as before either end
     */
    public record Open(Optional<Direction> side, int from, int to, int below, boolean wet) {
        private static final Codec<Optional<Direction>> SIDE = Codec.STRING.comapFlatMap(s -> s.equals("any") ? DataResult.success(Optional.empty())
                : Optional.ofNullable(Direction.byName(s)).map(d -> DataResult.success(Optional.of(d))).orElse(DataResult.error(() -> "no side: " + s)), s -> s.map(Direction::getName).orElse("any"));
        static final Codec<Open> CODEC = RecordCodecBuilder.create(i -> i.group(
                SIDE.fieldOf("side").forGetter(Open::side),
                Codec.intRange(1, 256).fieldOf("from").forGetter(Open::from),
                Codec.intRange(1, 256).fieldOf("to").forGetter(Open::to),
                Codec.INT.optionalFieldOf("below", 0).forGetter(Open::below),
                Codec.BOOL.optionalFieldOf("wet", false).forGetter(Open::wet)
        ).apply(i, Open::new));
    }

    /** At what height a part stands: that of the place, that of its own ground, the water's, or that of the lowest ground there, for what lies in a hollow. */
    public enum Seat implements StringRepresentable {
        ONE, OWN, WATER, LOW;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One building of it.
     *
     * @param templates one of them is drawn; all are as wide and deep
     * @param at        where its north-western corner is
     * @param ground    how many layers of the template lie at or under y 0
     * @param walls     sides at which the land is left as it is cut: the template's own wall holds it
     * @param sunk      by so much it lies deeper, from and to, by dice
     * @param mast      in place of templates
     * @param optional  left out where its ground will not do, or somebody else's is
     */
    public record Part(List<Template> templates, BlockPos at, Seat seat, int ground, List<Direction> walls, List<Integer> sunk, Optional<Mast> mast, boolean optional) {
        static final Codec<Part> CODEC = RecordCodecBuilder.<Part>create(i -> i.group(
                Template.CODEC.listOf().optionalFieldOf("templates", List.of()).forGetter(Part::templates),
                BlockPos.CODEC.optionalFieldOf("at", BlockPos.ZERO).forGetter(Part::at),
                StringRepresentable.fromEnum(Seat::values).optionalFieldOf("seat", Seat.ONE).forGetter(Part::seat),
                Codec.intRange(0, 64).optionalFieldOf("ground", 1).forGetter(Part::ground),
                Direction.CODEC.listOf().optionalFieldOf("walls", List.of()).forGetter(Part::walls),
                Codec.intRange(0, 16).listOf(2, 2).optionalFieldOf("sunk", List.of(0, 0)).forGetter(Part::sunk),
                Mast.CODEC.optionalFieldOf("mast").forGetter(Part::mast),
                Codec.BOOL.optionalFieldOf("optional", false).forGetter(Part::optional)
        ).apply(i, Part::new)).validate(p -> p.templates.isEmpty() == p.mast.isEmpty() ? DataResult.error(() -> "a part is of templates or a mast")
                : p.templates.stream().anyMatch(t -> t.rim.wide() != p.wide() || t.rim.deep() != p.deep()) ? DataResult.error(() -> "templates of one part are not alike in outline: " + p.templates.getFirst().id) : DataResult.success(p));

        /** From west to east; a mast has no outline here. */
        public int wide() {
            return templates.isEmpty() ? 0 : templates.getFirst().rim.wide();
        }

        /** From north to south. */
        public int deep() {
            return templates.isEmpty() ? 0 : templates.getFirst().rim.deep();
        }
    }

    /** One drawing of a part, with the processors that go with it alone: they name cells of it. */
    public record Template(ResourceLocation id, int weight, Optional<Holder<StructureProcessorList>> processors, Rim rim) {
        static final Codec<Template> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(Template::id),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("weight", 1).forGetter(Template::weight),
                StructureProcessorType.LIST_CODEC.optionalFieldOf("processors").forGetter(Template::processors),
                Rim.CODEC.fieldOf("rim").forGetter(Template::rim)
        ).apply(i, Template::new));
    }

    /**
     * How high over y 0 one walks at each outermost column of a template: the land outside is made to meet that. North and
     * south from west to east, east and west from north to south; {@code null} in the file, {@link #NONE} here, where the
     * template leaves the land as it is.
     */
    public record Rim(int[] north, int[] east, int[] south, int[] west) {
        public static final int NONE = Integer.MIN_VALUE;
        private static final Codec<int[]> ROW = Codec.of(Encoder.error("a place is only read"), Codec.PASSTHROUGH.listOf().flatMap(l -> {
            int[] row = new int[l.size()];
            for (int i = 0; i < row.length; i++) {
                Dynamic<?> d = l.get(i);
                Optional<Number> number = d.asNumber().result();
                if (number.isEmpty() && !d.getValue().equals(d.getOps().empty())) return DataResult.error(() -> "no height: " + d);
                row[i] = number.map(Number::intValue).orElse(NONE);
            }
            return DataResult.success(row);
        }));
        static final Codec<Rim> CODEC = RecordCodecBuilder.<Rim>create(i -> i.group(
                ROW.fieldOf("north").forGetter(Rim::north),
                ROW.fieldOf("east").forGetter(Rim::east),
                ROW.fieldOf("south").forGetter(Rim::south),
                ROW.fieldOf("west").forGetter(Rim::west)
        ).apply(i, Rim::new)).validate(r -> r.north.length == 0 || r.west.length == 0 || r.north.length != r.south.length || r.west.length != r.east.length
                ? DataResult.error(() -> "a rim that does not close: " + r.north.length + ", " + r.east.length + ", " + r.south.length + ", " + r.west.length) : DataResult.success(r));

        /** One of a level template: 0 all round. */
        public static Rim level(int wide, int deep) {
            return new Rim(new int[wide], new int[deep], new int[wide], new int[deep]);
        }

        public int wide() {
            return north.length;
        }

        public int deep() {
            return west.length;
        }

        public int[] row(Direction side) {
            return switch (side) {
                case NORTH -> north;
                case EAST -> east;
                case SOUTH -> south;
                case WEST -> west;
                default -> throw new IllegalArgumentException("no side: " + side);
            };
        }
    }

    /** A mast of so many bodies and a head: as many as bring the head nearest to a line from {@code line[0]} over y 0 that falls by {@code line[1]} a block. */
    public record Mast(ResourceLocation body, ResourceLocation head, List<Integer> high, List<Float> line) {
        static final Codec<Mast> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("body").forGetter(Mast::body),
                ResourceLocation.CODEC.fieldOf("head").forGetter(Mast::head),
                Codec.intRange(1, 16).listOf(2, 2).fieldOf("high").forGetter(Mast::high),
                Codec.FLOAT.listOf(2, 2).fieldOf("line").forGetter(Mast::line)
        ).apply(i, Mast::new));
    }

    public enum Trees implements StringRepresentable {
        OFF, UNDER;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A way that brings one to its front door ({@code place/Track}).
     *
     * @param way      what it is of, {@code data/<namespace>/apoc_land/way/}
     * @param from     x and z of its first column, at the edge of a part
     * @param side     which way it leaves
     * @param straight so far straight on
     * @param turn     then along the slope, that way first
     * @param length   how long it is to be, from and to ({@code long} in the file)
     * @param beside   what stands beside it now and then
     */
    public record Lead(ResourceLocation way, List<Integer> from, Direction side, int straight, Optional<Direction> turn, List<Integer> length, Optional<ResourceLocation> beside) {
        static final Codec<Lead> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("way").forGetter(Lead::way),
                Codec.INT.listOf(2, 2).fieldOf("from").forGetter(Lead::from),
                Direction.CODEC.fieldOf("side").forGetter(Lead::side),
                Codec.intRange(0, 64).optionalFieldOf("straight", 4).forGetter(Lead::straight),
                Direction.CODEC.optionalFieldOf("turn").forGetter(Lead::turn),
                Codec.intRange(0, 96).listOf(2, 2).optionalFieldOf("long", List.of(32, 64)).forGetter(Lead::length),
                ResourceLocation.CODEC.optionalFieldOf("beside").forGetter(Lead::beside)
        ).apply(i, Lead::new));
    }

    /** A trodden way between two of its parts: each end a part, x and z. */
    public record Track(ResourceLocation way, List<Integer> from, List<Integer> to) {
        static final Codec<Track> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("way").forGetter(Track::way),
                Codec.INT.listOf(3, 3).fieldOf("from").forGetter(Track::from),
                Codec.INT.listOf(3, 3).fieldOf("to").forGetter(Track::to)
        ).apply(i, Track::new));
    }

    /** One small thing some way off that says there is something: a template, on that side of the place, so far from it, from and to. */
    public record Herald(ResourceLocation piece, Direction side, List<Integer> off, int ground) {
        static final Codec<Herald> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("piece").forGetter(Herald::piece),
                Direction.CODEC.fieldOf("side").forGetter(Herald::side),
                Codec.intRange(1, 64).listOf(2, 2).optionalFieldOf("off", List.of(24, 40)).forGetter(Herald::off),
                Codec.intRange(0, 16).optionalFieldOf("ground", 1).forGetter(Herald::ground)
        ).apply(i, Herald::new));
    }

    /** From where to where one looks at it, and how wide what one is to see there is. */
    public record View(Vec3 from, Vec3 to, float wide) {
        static final Codec<View> CODEC = RecordCodecBuilder.create(i -> i.group(
                Vec3.CODEC.fieldOf("from").forGetter(View::from),
                Vec3.CODEC.fieldOf("to").forGetter(View::to),
                Codec.FLOAT.fieldOf("wide").forGetter(View::wide)
        ).apply(i, View::new));
    }

    /** What hangs from one point to another, each a part, x, y and z; torn if there is no other. In the file {@code [from, to, sag]}. */
    public record Rope(List<Integer> from, Optional<List<Integer>> to, int sag) {
        private static final Codec<List<Integer>> POINT = Codec.INT.listOf(4, 4);
        static final Codec<Rope> CODEC = Codec.of(Encoder.error("a place is only read"), Codec.PASSTHROUGH.listOf(3, 3).flatMap(l -> {
            boolean torn = l.get(1).getValue().equals(l.get(1).getOps().empty());
            return POINT.parse(l.get(0)).flatMap(from -> (torn ? DataResult.success(Optional.<List<Integer>>empty()) : POINT.parse(l.get(1)).map(Optional::of))
                    .flatMap(to -> Codec.intRange(0, 64).parse(l.get(2)).map(sag -> new Rope(from, to, sag))));
        }));
    }

    /** An air of its own: whole to {@code full} blocks from it, gone at {@code none}. */
    public record Air(ResourceLocation atmosphere, int full, int none) {
        static final Codec<Air> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("atmosphere").forGetter(Air::atmosphere),
                Codec.intRange(0, 256).fieldOf("full").forGetter(Air::full),
                Codec.intRange(1, 256).fieldOf("none").forGetter(Air::none)
        ).apply(i, Air::new));
    }

    /** What is heard there: every so many ticks, from and to, or at an hour of the day; so far. */
    public record Heard(ResourceLocation sound, BlockPos at, List<Integer> every, Optional<Integer> hour, int far) {
        static final Codec<Heard> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("sound").forGetter(Heard::sound),
                BlockPos.CODEC.fieldOf("at").forGetter(Heard::at),
                ExtraCodecs.POSITIVE_INT.listOf().optionalFieldOf("every", List.of()).forGetter(Heard::every),
                Codec.intRange(0, 23).optionalFieldOf("hour").forGetter(Heard::hour),
                Codec.intRange(1, 256).fieldOf("far").forGetter(Heard::far)
        ).apply(i, Heard::new));
    }

    /** A box of its own frame, both ends in it, and the atmosphere for whoever stands within ({@link dev.apoc.land.look.LandAir}). */
    public record Room(ResourceLocation atmosphere, BlockPos from, BlockPos to) {
        static final Codec<Room> CODEC = RecordCodecBuilder.<Room>create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("atmosphere").forGetter(Room::atmosphere),
                BlockPos.CODEC.fieldOf("from").forGetter(Room::from),
                BlockPos.CODEC.fieldOf("to").forGetter(Room::to)
        ).apply(i, Room::new)).validate(r -> r.from.getX() <= r.to.getX() && r.from.getY() <= r.to.getY() && r.from.getZ() <= r.to.getZ() ? DataResult.success(r)
                : DataResult.error(() -> "a room from " + r.from.toShortString() + " to " + r.to.toShortString() + " has nothing in it"));

        /** Where it is in the world, the ground of its place being at {@code y}. */
        public BoundingBox box(Frame frame, int y) {
            return frame.box(from.getX(), from.getZ(), to.getX() - from.getX() + 1, to.getZ() - from.getZ() + 1, y + from.getY(), y + to.getY());
        }
    }

    public static final Codec<Place> CODEC = RecordCodecBuilder.<Place>create(i -> i.group(
            Size.CODEC.fieldOf("size").forGetter(Place::size),
            Codec.unboundedMap(RegistryCodecs.homogeneousList(Registries.BIOME), Codec.intRange(1, 10)).fieldOf("weights").forGetter(Place::weights),
            Site.CODEC.fieldOf("site").forGetter(Place::site),
            ExtraCodecs.nonEmptyList(Part.CODEC.listOf()).fieldOf("parts").forGetter(Place::parts),
            StringRepresentable.fromEnum(Trees::values).optionalFieldOf("trees", Trees.OFF).forGetter(Place::trees),
            Lead.CODEC.listOf().optionalFieldOf("lead", List.of()).forGetter(Place::lead),
            Herald.CODEC.listOf().optionalFieldOf("heralds", List.of()).forGetter(Place::heralds),
            Track.CODEC.listOf().optionalFieldOf("tracks", List.of()).forGetter(Place::tracks),
            View.CODEC.listOf().optionalFieldOf("views", List.of()).forGetter(Place::views),
            Codec.BOOL.optionalFieldOf("quiet", false).forGetter(Place::quiet),
            ResourceLocation.CODEC.optionalFieldOf("kin").forGetter(Place::kin),
            Rope.CODEC.listOf().optionalFieldOf("ropes", List.of()).forGetter(Place::ropes),
            Air.CODEC.optionalFieldOf("air").forGetter(Place::air),
            Heard.CODEC.listOf().optionalFieldOf("heard", List.of()).forGetter(Place::heard),
            Room.CODEC.listOf().optionalFieldOf("rooms", List.of()).forGetter(Place::rooms)
    ).apply(i, Place::new)).validate(p -> {
        if (p.wide() > LONGEST || p.deep() > LONGEST || Math.max(p.wide(), p.deep()) > p.size.cell - 2 * p.size.margin) return DataResult.error(() -> "too large for " + p.size.getSerializedName() + ": " + p.wide() + " by " + p.deep());
        return p.parts.stream().anyMatch(part -> part.at.getX() < 0 || part.at.getZ() < 0) ? DataResult.error(() -> "a part lies west or north of the frame") : DataResult.success(p);
    });

    /** From the west of its frame to the east of its last part. */
    public int wide() {
        return most(p -> p.at.getX() + p.wide());
    }

    public int deep() {
        return most(p -> p.at.getZ() + p.deep());
    }

    private int most(ToIntFunction<Part> of) {
        return parts.stream().mapToInt(of).max().orElseThrow();
    }

    /** Out of ten, how often it is drawn where the land is of {@code biome}. */
    public int weight(Holder<Biome> biome) {
        return weights.entrySet().stream().filter(e -> e.getKey().contains(biome)).mapToInt(Map.Entry::getValue).findFirst().orElse(0);
    }
}
