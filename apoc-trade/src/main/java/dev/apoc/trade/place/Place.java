package dev.apoc.trade.place;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * A kind of building commissions send people to, and what the rooms in it are called:
 * {@code data/<namespace>/apoc_trade/place/<path>.json}. Whoever writes a commission names the place and the spot, never
 * a coordinate.
 *
 * <pre>{@code
 * {
 *   "name": "Bunker",
 *   "structures": ["apoc_facility:bunker", "apoc_facility:bunker_desert"],
 *   "origin": [0, -2, 0],
 *   "spots": {
 *     "guard_booth": {"name": "Guard booth", "from": [8, 1, 8], "to": [11, 3, 13], "point": [9, 1, 10]}
 *   }
 * }
 * }</pre>
 *
 * What it is, any of:
 * <ul>
 *   <li>{@code structures}: the world's structures, by id or {@code #tag}: all versions of the building in one place;</li>
 *   <li>{@code moving}: those that change place ({@code MovingStructures}: anomalies, the shop), by id;</li>
 *   <li>{@code buildings}: a town's ({@code TownQuery}), by id, all that begin alike with a {@code *} at the end (a house
 *   faces four ways, each an id of its own).</li>
 * </ul>
 *
 * The {@code spots} are in the building's own frame, the one it is drawn in ({@code tools/structures}: x east, y up, z
 * south, before it is turned); they turn with it. {@code origin} is where in that frame the corner of its first piece is:
 * the lowest north-western block of the template it starts with. Only {@code structures} have spots: the floors of a
 * town's buildings are drawn by lot, and nobody tells which way a moving one was turned.
 *
 * <p>A place of apoc-land's comes in several drawings, and one of them may be the same house with east and west changed
 * over. {@code "mirrored": {"apoc_land:onsen_inn/1": 47}} names the template that is, and twice the line it was mirrored
 * about (the {@code ABOUT} of its script): what is at x in the others is at 47 - x in that one.
 */
public record Place(Component name, List<ExtraCodecs.TagOrElementLocation> structures, List<ResourceLocation> moving, List<String> buildings,
                    BlockPos origin, Map<String, Spot> spots, Map<ResourceLocation, Integer> mirrored) {
    /** The name, in a goal's {@code at}, of the whole building. */
    public static final String INSIDE = "inside";

    /**
     * A room or a corner of one.
     *
     * @param from  a corner of it, and {@code to} the one across, both in it
     * @param point the block in it where what there is to do is done; by default the middle of its floor
     */
    public record Spot(Component name, BlockPos from, BlockPos to, Optional<BlockPos> point) {
        public static final Codec<Spot> CODEC = RecordCodecBuilder.create(i -> i.group(
                ComponentSerialization.CODEC.fieldOf("name").forGetter(Spot::name),
                BlockPos.CODEC.fieldOf("from").forGetter(Spot::from),
                BlockPos.CODEC.fieldOf("to").forGetter(Spot::to),
                BlockPos.CODEC.optionalFieldOf("point").forGetter(Spot::point)
        ).apply(i, Spot::new));

        public BoundingBox box() {
            return BoundingBox.fromCorners(from, to);
        }

        public BlockPos middle() {
            BoundingBox box = box();
            return point.orElseGet(() -> new BlockPos((box.minX() + box.maxX()) / 2, box.minY(), (box.minZ() + box.maxZ()) / 2));
        }
    }

    public static final Codec<Place> CODEC = RecordCodecBuilder.<Place>create(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(Place::name),
            ExtraCodecs.TAG_OR_ELEMENT_ID.listOf().optionalFieldOf("structures", List.of()).forGetter(Place::structures),
            ResourceLocation.CODEC.listOf().optionalFieldOf("moving", List.of()).forGetter(Place::moving),
            Codec.STRING.listOf().optionalFieldOf("buildings", List.of()).forGetter(Place::buildings),
            BlockPos.CODEC.optionalFieldOf("origin", BlockPos.ZERO).forGetter(Place::origin),
            Codec.unboundedMap(Codec.STRING, Spot.CODEC).optionalFieldOf("spots", Map.of()).forGetter(Place::spots),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("mirrored", Map.of()).forGetter(Place::mirrored)
    ).apply(i, Place::new)).validate(Place::check);

    public static final CodecJsonLoader<Place> LOADER = new CodecJsonLoader<>("apoc_trade/place", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Place> entries) {
            Places.forget();
        }
    };

    private static DataResult<Place> check(Place p) {
        if (p.structures.isEmpty() && p.moving.isEmpty() && p.buildings.isEmpty()) {
            return DataResult.error(() -> "a place needs structures, moving or buildings");
        }
        if (p.spots.containsKey(INSIDE)) return DataResult.error(() -> "no spot can be called " + INSIDE + ": that is the whole of the place");
        for (Map.Entry<String, Spot> e : p.spots.entrySet()) {
            if (!e.getValue().box().isInside(e.getValue().middle())) return DataResult.error(() -> "the point of " + e.getKey() + " is not in it");
        }
        return DataResult.success(p);
    }

    public static Component name(ResourceLocation place) {
        return LOADER.get(place).map(Place::name).orElse(Component.literal(place.toString()));
    }

    /** Whether {@code structure} is one of its {@code structures}. */
    public boolean is(Holder<Structure> structure) {
        return structures.stream().anyMatch(s -> s.tag() ? structure.is(TagKey.create(Registries.STRUCTURE, s.id())) : structure.is(s.id()));
    }

    /** Whether the town's building {@code id} is one of its {@code buildings}. */
    public boolean isBuilding(ResourceLocation id) {
        return buildings.stream().anyMatch(b -> alike(b, id.toString()));
    }

    /** Whether {@code pattern}, an id or how ids begin with a {@code *} after it, is {@code id}. */
    public static boolean alike(String pattern, String id) {
        return pattern.endsWith("*") ? id.startsWith(pattern.substring(0, pattern.length() - 1)) : pattern.equals(id);
    }
}
