package dev.apoc.land.place;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Patches;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * A place of the wild as a structure of the world, so that all who know structures know it. Its set asks at every chunk, and
 * {@link Plan} says at which one it starts: that in the middle of it.
 */
public final class PlaceStructure extends Structure {
    public static final MapCodec<PlaceStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            ResourceLocation.CODEC.fieldOf("place").forGetter(PlaceStructure::place)
    ).apply(i, PlaceStructure::new));
    /** Set down by command it is looked for so many chunks round. */
    private static final int BY_COMMAND = 4;

    private final ResourceLocation place;

    public PlaceStructure(StructureSettings settings, ResourceLocation place) {
        super(settings);
        this.place = place;
    }

    public ResourceLocation place() {
        return place;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        Plan plan = Plan.of(c);
        List<ChunkPos> at = c.heightAccessor() instanceof ServerLevel ? ChunkPos.rangeClosed(c.chunkPos(), BY_COMMAND).toList() : List.of(c.chunkPos());
        return at.stream().flatMap(chunk -> plan.at(chunk).stream()).filter(p -> p.id().equals(place)).findFirst().map(p -> {
            StructurePiecesBuilder pieces = new StructurePiecesBuilder();
            build(p, pieces, c.structureTemplateManager());
            BlockPos middle = p.box().getCenter().atY(p.site().y());
            return new GenerationStub(middle, Either.right(pieces));
        });
    }

    private static void build(Plan.Placed placed, StructurePiecesBuilder pieces, StructureTemplateManager templates) {
        Frame frame = placed.site().frame();
        int[] drawn = placed.drawn();
        for (int i = 0; i < drawn.length; i++) {
            Place.Part part = placed.place().parts().get(i);
            int seat = placed.site().seats()[i];
            // Masts are not built yet.
            if (seat == Sites.OUT || part.templates().isEmpty()) continue;
            Place.Template its = part.templates().get(drawn[i]);
            int sunk = part.sunk().getFirst() + (int) (Patches.roll(Patches.dice(placed.dice(), i, 83, 0), 0) * (part.sunk().getLast() - part.sunk().getFirst() + 1));
            int ground = seat + part.at().getY() - sunk, highest = Arrays.stream(Direction.values()).filter(d -> d.getAxis().isHorizontal()).flatMapToInt(d -> Arrays.stream(its.rim().row(d))).filter(y -> y != Place.Rim.NONE).max().orElse(0);
            BoundingBox box = frame.box(part.at().getX(), part.at().getZ(), part.wide(), part.deep(), 0, 0);
            pieces.addPiece(new TemplatePart(templates, its.id(), its.processors(), frame.turn(), new BlockPos(box.minX(), ground - part.ground() + 1, box.minZ()), ground + Math.max(0, highest), sunk > 0, placed.box().getCenter()));
        }
        for (Plan.Beside herald : placed.heralds()) pieces.addPiece(new TemplatePart(templates, herald.herald().piece(), Optional.empty(), herald.turn(), herald.corner(), herald.corner().getY() + herald.herald().ground() - 1, false, placed.box().getCenter()));
        Track.pieces(placed).forEach(pieces::addPiece);
    }

    /** The chunks that see it are those the land made to meet it reaches. */
    @Override
    public BoundingBox adjustBoundingBox(BoundingBox box) {
        return box.inflatedBy(Rims.BANK);
    }

    /** Once all of it that lies in the chunk is there; also where only the land round it does. */
    @Override
    public void afterPlace(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, PiecesContainer pieces) {
        BoundingBox box = pieces.calculateBoundingBox();
        Plan.of(level.getLevel()).near(box, 0).stream().filter(p -> p.id().equals(place) && Plan.across(p.box(), box)).findFirst().ifPresent(p -> Shaping.shape(level, p, chunk));
    }

    @Override
    public StructureType<?> type() {
        return ApocLand.PLACE.get();
    }
}
