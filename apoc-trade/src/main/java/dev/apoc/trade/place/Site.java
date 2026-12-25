package dev.apoc.trade.place;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * One building where it stands: the very one a commission was taken on for. All there is to know to find its rooms, so
 * nothing is asked of the world again.
 *
 * @param what     its id: a structure's, a moving one's or a town building's
 * @param parts    the blocks its pieces take up, the one it starts with first; a town's or a moving one is one piece
 * @param corner   where the corner of its first piece came to be, and {@code turn} how far that was turned
 * @param template which drawing that piece is, where the world draws one of several by lot ({@link Place#mirrored})
 */
public record Site(ResourceKey<Level> dimension, Kind kind, ResourceLocation what, List<BoundingBox> parts, BlockPos corner, Rotation turn, Optional<ResourceLocation> template) {
    public enum Kind implements StringRepresentable {
        /** One of the world's structures. */
        STRUCTURE("structure"),
        /** One that changes place. */
        MOVING("moving"),
        /** A town's building. */
        BUILDING("building");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Site::dimension),
            Kind.CODEC.fieldOf("kind").forGetter(Site::kind),
            ResourceLocation.CODEC.fieldOf("what").forGetter(Site::what),
            BoundingBox.CODEC.listOf(1, Integer.MAX_VALUE).fieldOf("parts").forGetter(Site::parts),
            BlockPos.CODEC.fieldOf("corner").forGetter(Site::corner),
            Rotation.CODEC.optionalFieldOf("turn", Rotation.NONE).forGetter(Site::turn),
            ResourceLocation.CODEC.optionalFieldOf("template").forGetter(Site::template)
    ).apply(i, Site::new));

    /** One of a single piece that lies as it was drawn: a town's building, or one that changes place. */
    public static Site whole(ResourceKey<Level> dimension, Kind kind, ResourceLocation what, BoundingBox box) {
        return new Site(dimension, kind, what, List.of(box), new BlockPos(box.minX(), box.minY(), box.minZ()), Rotation.NONE, Optional.empty());
    }

    /** Where {@code drawn}, a block in the frame of {@code place}, is in the world. */
    public BlockPos at(Place place, BlockPos drawn) {
        Integer about = template.map(place.mirrored()::get).orElse(null);
        if (about != null) drawn = new BlockPos(about - drawn.getX(), drawn.getY(), drawn.getZ());
        return corner.offset(StructureTemplate.transform(drawn.subtract(place.origin()), Mirror.NONE, turn, BlockPos.ZERO));
    }

    /** The blocks of {@code spot}, one of {@code place}'s. */
    public BoundingBox box(Place place, Place.Spot spot) {
        return BoundingBox.fromCorners(at(place, spot.from()), at(place, spot.to()));
    }

    /** Whether {@code pos} is in the building: in one of its pieces, not merely between or over them; or anywhere over or under a town's. */
    public boolean contains(Level level, BlockPos pos) {
        return level.dimension().equals(dimension) && parts.stream().anyMatch(part -> part.isInside(pos));
    }

    /** The box round all of it. */
    public BoundingBox box() {
        return BoundingBox.encapsulatingBoxes(parts).orElseThrow();
    }

    /** Where it is said to be: the middle of the piece it starts with, for a bunker what stands above ground. */
    public BlockPos middle() {
        return parts.getFirst().getCenter();
    }
}
