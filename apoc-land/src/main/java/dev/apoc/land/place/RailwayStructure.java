package dev.apoc.land.place;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import dev.apoc.land.ApocLand;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

/** A section of a railway. Its set asks at every chunk, and {@link Railway} says in which one begins. */
public final class RailwayStructure extends Structure {
    public static final MapCodec<RailwayStructure> CODEC = simpleCodec(RailwayStructure::new);
    /** Set down by command it is looked for so many chunks round. */
    private static final int BY_COMMAND = 4;

    public RailwayStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        Railway rails = Railway.of(c);
        Stream<ChunkPos> at = c.heightAccessor() instanceof ServerLevel ? ChunkPos.rangeClosed(c.chunkPos(), BY_COMMAND) : Stream.of(c.chunkPos());
        return at.flatMap(chunk -> rails.at(chunk).stream()).findFirst().map(section -> {
            StructurePiecesBuilder pieces = new StructurePiecesBuilder();
            RailPiece.of(rails, section).forEach(pieces::addPiece);
            int x = section.slot().start() + Railway.SECTION / 2;
            return new GenerationStub(new BlockPos(x, section.height(x) + 1, section.line()), Either.right(pieces));
        });
    }

    @Override
    public StructureType<?> type() {
        return ApocLand.RAILWAY.get();
    }
}
