package dev.apoc.companion.squad;

import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

/**
 * Beds a companion is ordered to lie down in (the lead, 2026-12-19; design doc: companions, squad AI, 躺上去): a surgery bed
 * (apoc-medical's, through the lib's {@code MedicalApi}: lib 1.32.0), where a surgery kit brings back a part at zero, or an
 * ordinary bed ({@code #minecraft:beds}), where she only lies. Which of his companions goes, when the order is to the
 * whole squad ({@link #choose}).
 */
public final class Beds {
    private Beds() {}

    private static final TagKey<Block> PODS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("apoc_medical", "recovery_pods"));
    private static final TagKey<Block> NEEDS_INFIRMARY = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("apoc_ark", "needs_infirmary"));
    private static final ResourceLocation INFIRMARY = ResourceLocation.fromNamespaceAndPath("apoc_ark", "infirmary");

    /** MedicalApi still validates the matching half, occupancy and the actual seat. */
    public static boolean pod(BlockState state) {
        return state.is(PODS);
    }

    /** Scan just the head of a pod and avoid resolving its other half in an unloaded chunk. */
    public static boolean loadedPodHead(Level level, BlockPos pos, BlockState state) {
        return state.hasProperty(BedBlock.PART) && state.hasProperty(BedBlock.FACING)
                && state.getValue(BedBlock.PART) == BedPart.HEAD
                && level.hasChunkAt(pos.relative(state.getValue(BedBlock.FACING).getOpposite()));
    }

    /** Ark's server-side mayInteract checks cabin ownership. Orders and the terminal bypass normal block use. */
    public static boolean operational(ServerPlayer owner, Bed bed) {
        var level = owner.serverLevel();
        var state = level.getBlockState(bed.head());
        if (pod(state) && (!level.mayInteract(owner, bed.head()) || !level.mayInteract(owner, bed.foot()))) return false;
        return !state.is(NEEDS_INFIRMARY) || !ArkQuery.get().aboard(level)
                || ArkQuery.get().moduleAvailable(owner.server, INFIRMARY);
    }

    /** The canopy starts 9/16 up the block above the pillow. Keep the lower half free on both sides. */
    public static boolean clear(Level level, BlockPos half, boolean pod) {
        BlockPos above = half.above();
        var shape = level.getBlockState(above).getCollisionShape(level, above);
        return shape.isEmpty() || pod && shape.min(Direction.Axis.Y) >= .5;
    }

    /**
     * A bed.
     *
     * @param head    its head block
     * @param toHead  from its foot to its head
     * @param surgery a surgery bed (else an ordinary one)
     * @param taken   whether somebody lies in it
     */
    public record Bed(BlockPos head, Direction toHead, boolean surgery, boolean taken) {
        /** Its foot block. */
        public BlockPos foot() {
            return head.relative(toHead.getOpposite());
        }

        /** How far {@code from} is from it, flat: from the nearer of its halves' middles. */
        public double reach(Vec3 from) {
            return Math.min(flat(from, Vec3.atBottomCenterOf(head)), flat(from, Vec3.atBottomCenterOf(foot())));
        }
    }

    /** The bed at {@code pos} (either half); null for none. Either side. */
    public static @Nullable Bed at(Level level, BlockPos pos) {
        MedicalApi.SurgeryBed surgery = MedicalApi.get().surgeryBed(level, pos);
        if (surgery != null) return new Bed(surgery.head(), surgery.facing(), true, surgery.taken());
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.BEDS) || !(state.getBlock() instanceof BedBlock)) return null;
        Direction facing = state.getValue(BedBlock.FACING);
        BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? pos : pos.relative(facing);
        BlockState there = level.getBlockState(head);
        if (!(there.getBlock() instanceof BedBlock)) return null;
        return new Bed(head.immutable(), facing, false, there.getValue(BedBlock.OCCUPIED));
    }

    /** Whether {@code pos} is a bed: a surgery bed or an ordinary one. Either side. */
    public static boolean is(Level level, BlockPos pos) {
        return MedicalApi.get().surgeryBed(level, pos) != null || level.getBlockState(pos).is(BlockTags.BEDS);
    }

    /**
     * How much {@code e} needs surgery (apoc-medical's word, lib 1.30.0 {@code MedicalApi#treatment}): a lethal wound
     * counts most, then each part at zero and each part short of some of its maximum (lib 1.38.0: surgery off a bed took
     * it, and a bed's gives it back); 0 for nothing a surgery kit on a bed would mend. Server side.
     */
    public static int need(LivingEntity e) {
        MedicalApi.Treatment t = MedicalApi.get().treatment(e).orElse(null);
        return t == null ? 0 : need(t.lethal(), t.disabled() + t.reduced());
    }

    /** How much one with a lethal wound or not, and {@code disabled} parts at zero, needs surgery: the wound first. */
    public static int need(boolean lethal, int disabled) {
        return (lethal ? LETHAL : 0) + disabled;
    }

    /** What a lethal wound counts for in {@link #need}: more than every part at zero. */
    static final int LETHAL = 10;

    /**
     * One who could go: who, how much she needs surgery ({@link #need}), and how far she is from the bed.
     */
    public record Candidate(UUID id, int need, double distance) {}

    /**
     * Who of {@code candidates} goes to lie down in a bed ordered for the whole squad: on a surgery bed, the one who needs
     * surgery most (the nearer of two who need it as much); none of them needing any, or an ordinary bed, the nearest.
     * Null for none.
     */
    public static @Nullable UUID choose(List<Candidate> candidates, boolean surgery) {
        Candidate best = null;
        for (Candidate c : candidates) {
            if (best == null) {
                best = c;
                continue;
            }
            int need = surgery ? c.need() : 0, bestNeed = surgery ? best.need() : 0;
            if (need > bestNeed || need == bestNeed && c.distance() < best.distance()) best = c;
        }
        return best == null ? null : best.id();
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }
}
