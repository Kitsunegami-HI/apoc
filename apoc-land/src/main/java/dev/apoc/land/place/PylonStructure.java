package dev.apoc.land.place;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Patches;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

/**
 * One mast of a power line and its ropes: those to the next, and what hangs torn on either side. Its set asks at every
 * chunk, and {@link PowerLines} says which one has a mast.
 */
public final class PylonStructure extends Structure {
    public static final MapCodec<PylonStructure> CODEC = simpleCodec(PylonStructure::new);
    /** Set down by command it is looked for so many chunks round. */
    private static final int BY_COMMAND = 4;
    /** How far round a mast the land is made to meet it, and round one that fell: no further than the chunks that it is in. */
    private static final int BANK = 4, BANK_FALLEN = 3;
    /** How long a torn rope hangs, in blocks, and how much more it may; how many are gone altogether, and how many of those to a broken mast have come down to the ground whole. */
    private static final int HANGS = 4, MORE = 5;
    private static final float GONE = 0.2f, DROPPED = 0.4f;

    /** Where a rope is held: so far to the right of the middle, so high over the foot of the head. */
    record Arm(int aside, int up) {}

    /** The two lower arms, the two upper ones, and the peak. */
    static final List<Arm> ARMS = List.of(new Arm(-4, 0), new Arm(4, 0), new Arm(-3, 2), new Arm(3, 2), new Arm(0, 5));

    public PylonStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        PowerLines lines = PowerLines.of(c);
        Stream<ChunkPos> at = c.heightAccessor() instanceof ServerLevel ? ChunkPos.rangeClosed(c.chunkPos(), BY_COMMAND) : Stream.of(c.chunkPos());
        return at.flatMap(chunk -> lines.at(chunk).stream()).findFirst().map(mast -> {
            StructurePiecesBuilder pieces = new StructurePiecesBuilder();
            build(lines, mast, c.seed(), pieces);
            return new GenerationStub(mast.foot(), Either.right(pieces));
        });
    }

    private static void build(PowerLines lines, PowerLines.Mast mast, long seed, StructurePiecesBuilder pieces) {
        Direction way = mast.way(), facing = way.getOpposite();
        if (mast.state() == PowerLines.State.FALLEN) {
            pieces.addPiece(MastPart.fallen(mast.foot(), mast.lean().getOpposite(), mast.wet() ? 0 : BANK_FALLEN));
            return;
        }
        List<String> up = new ArrayList<>(List.of("pylon_base"));
        for (int i = 0; i < mast.bodies(); i++) up.add("pylon_body");
        if (mast.state() == PowerLines.State.WHOLE) up.add("pylon_head");
        pieces.addPiece(MastPart.standing(mast.foot(), facing, up, mast.wet() ? 0 : BANK));
        if (mast.state() != PowerLines.State.WHOLE) return;
        Optional<PowerLines.Mast> next = lines.next(mast);
        boolean held = lines.held(mast);
        for (int i = 0; i < ARMS.size(); i++) {
            Arm arm = ARMS.get(i);
            BlockPos at = mast.foot().relative(facing.getClockWise(), arm.aside).atY(mast.head() + arm.up);
            // In the clamps of the arms there is a piece already, over the peak there is none.
            if (arm.aside == 0) pieces.addPiece(new Rope(at, way, new int[2], 0));
            next.ifPresent(to -> Rope.hung(at.relative(way), way, PowerLines.cells(mast, to), to.head() - mast.head(), PowerLines.sag(mast, to)).forEach(pieces::addPiece));
            for (Direction side : new Direction[] {way, facing}) {
                if (side == way ? next.isPresent() : held) continue;
                long dice = Patches.dice(seed ^ at.asLong(), i, 107, side.get2DDataValue());
                boolean broken = lines.mast(mast.slot().on(side == way ? 1 : -1)).filter(m -> m.state() != PowerLines.State.WHOLE).isPresent();
                int[] dropped = broken && Patches.roll(dice, 2) < DROPPED ? lines.dropped(mast, at, side) : null;
                if (dropped != null) Rope.along(at.relative(side), side, dropped).forEach(pieces::addPiece);
                // From the peak it has to come down clear of the head.
                else if (Patches.roll(dice, 3) >= GONE) pieces.addPiece(Rope.torn(at.relative(side), side, arm.aside == 0 ? 3 : (int) (Patches.roll(dice, 0) * 4), Rope.EIGHTHS * HANGS + (int) (Patches.roll(dice, 1) * Rope.EIGHTHS * MORE)));
            }
        }
    }

    @Override
    public StructureType<?> type() {
        return ApocLand.PYLON.get();
    }
}
