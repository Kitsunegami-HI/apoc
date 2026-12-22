package dev.apoc.facility.military;

import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.BuildingRenewedEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Zero-tick-overhead connected-component power propagation and blast deformation handler for
 * {@link CeilingRailBlock} and {@link RailMotorBlock}.
 */
public final class CeilingRailNetwork {
    /** Upper bound on a single connected component BFS (far above any bunker's rail network). */
    public static final int MAX_NODES = 1024;
    /** Minimum {@link AreaStrikeEvent#power()} required to deform steel rails/motors (ignores flashbang/smoke/stinger). */
    public static final float MIN_STRIKE_POWER = 12.0F;

    private CeilingRailNetwork() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CeilingRailNetwork::onExplosionDetonate);
        NeoForge.EVENT_BUS.addListener(CeilingRailNetwork::onRenewed);
        NeoForge.EVENT_BUS.addListener(CeilingRailNetwork::onAreaStrike);
    }

    /** Re-evaluates powered state for every intact rail component touching {@code origin}. */
    public static void refreshAround(ServerLevel level, BlockPos origin) {
        refreshAround(level, List.of(origin));
    }

    /** Re-evaluates powered state for every intact rail component touching any position in {@code origins}. */
    public static void refreshAround(ServerLevel level, Collection<BlockPos> origins) {
        Set<BlockPos> seeds = new LinkedHashSet<>();
        for (BlockPos origin : origins) {
            BlockState s = level.getBlockState(origin);
            if (s.is(MilitaryBlocks.CEILING_RAIL.get())) {
                if (s.getValue(CeilingRailBlock.BROKEN)) {
                    if (s.getValue(CeilingRailBlock.POWERED)) {
                        level.setBlock(origin, s.setValue(CeilingRailBlock.POWERED, false),
                                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                } else {
                    seeds.add(origin.immutable());
                }
            }
            for (BlockPos nb : CeilingRailBlock.connectedNeighborPositions(level, origin)) {
                BlockState ns = level.getBlockState(nb);
                if (ns.is(MilitaryBlocks.CEILING_RAIL.get()) && !ns.getValue(CeilingRailBlock.BROKEN)) {
                    seeds.add(nb.immutable());
                }
            }
        }
        if (seeds.isEmpty()) return;

        Set<BlockPos> globalVisited = new HashSet<>();
        for (BlockPos seed : seeds) {
            if (!globalVisited.add(seed)) continue;
            List<BlockPos> component = new ArrayList<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            queue.add(seed);
            boolean powered = false;

            while (!queue.isEmpty() && component.size() < MAX_NODES) {
                BlockPos curr = queue.poll();
                BlockState currState = level.getBlockState(curr);
                if (!currState.is(MilitaryBlocks.CEILING_RAIL.get()) || currState.getValue(CeilingRailBlock.BROKEN)) {
                    continue;
                }
                component.add(curr);
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos next = CeilingRailBlock.findNeighborNode(level, curr, dir);
                    if (next == null) continue;
                    BlockState nextState = level.getBlockState(next);
                    if (nextState.is(MilitaryBlocks.RAIL_MOTOR.get())) {
                        if (!nextState.getValue(RailMotorBlock.BROKEN) && nextState.getValue(RailMotorBlock.POWERED)) {
                            powered = true;
                        }
                    } else if (nextState.is(MilitaryBlocks.CEILING_RAIL.get()) && !nextState.getValue(CeilingRailBlock.BROKEN)) {
                        // Require symmetric linkage so one-way obstructions cannot conduct power.
                        BlockPos back = CeilingRailBlock.findNeighborNode(level, next, dir.getOpposite());
                        if (curr.equals(back) && globalVisited.add(next.immutable())) {
                            queue.add(next.immutable());
                        }
                    }
                }
            }

            for (BlockPos p : component) {
                BlockState s = level.getBlockState(p);
                if (s.is(MilitaryBlocks.CEILING_RAIL.get()) && s.getValue(CeilingRailBlock.POWERED) != powered) {
                    level.setBlock(p, s.setValue(CeilingRailBlock.POWERED, powered),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    /**
     * Applies blast deformation to unobstructed {@link CeilingRailBlock} and {@link RailMotorBlock} instances within
     * {@code radius} of {@code center}, leaving the blocks in place as {@code broken=true, powered=false}.
     */
    public static void applyBlast(ServerLevel level, Vec3 center, float radius, @Nullable Entity attacker) {
        if (radius <= 0.0F) return;
        ServerPlayer player = attacker instanceof ServerPlayer sp ? sp : null;
        Set<BlockPos> toBreak = new LinkedHashSet<>();
        collectExposedBlastTargets(level, center, radius, player, toBreak);
        if (!toBreak.isEmpty()) {
            breakAllFromBlast(level, toBreak);
        }
    }

    private static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity source = event.getExplosion().getIndirectSourceEntity();
        ServerPlayer player = source instanceof ServerPlayer sp ? sp : null;
        Set<BlockPos> toBreak = new LinkedHashSet<>();

        // Always shield ceiling_rail and rail_motor from being deleted into air craters by vanilla/C2/C4 explosions.
        Iterator<BlockPos> it = event.getAffectedBlocks().iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            BlockState state = level.getBlockState(pos);
            if (CeilingRailBlock.isRailOrMotor(state)) {
                it.remove();
                if (player == null || level.mayInteract(player, pos)) {
                    toBreak.add(pos.immutable());
                }
            }
        }

        float scanRadius = Math.min(event.getExplosion().radius() * 1.25F, 4.5F);
        if (scanRadius > 0.0F) {
            collectExposedBlastTargets(level, event.getExplosion().center(), scanRadius, player, toBreak);
        }
        if (!toBreak.isEmpty()) {
            breakAllFromBlast(level, toBreak);
        }
    }

    /** Its building is as it was built: motors run and rails are whole, and which of them have power goes by what of the network is back. */
    private static void onRenewed(BuildingRenewedEvent event) {
        List<BlockPos> rails = event.places().stream().filter(pos -> CeilingRailBlock.isRailOrMotor(event.level().getBlockState(pos))).toList();
        if (!rails.isEmpty()) refreshAround(event.level(), rails);
    }

    private static void onAreaStrike(AreaStrikeEvent event) {
        if (event.power() < MIN_STRIKE_POWER || event.radius() <= 0.0F) return;
        float scanRadius = Math.min(event.radius(), 4.2F);
        applyBlast(event.level(), event.center(), scanRadius, event.cause());
    }

    private static void collectExposedBlastTargets(
            ServerLevel level, Vec3 center, float radius, @Nullable ServerPlayer player, Set<BlockPos> out) {
        int r = Mth.ceil(radius);
        double rSq = (double) radius * radius;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            BlockState state = level.getBlockState(pos);
            if (!CeilingRailBlock.isRailOrMotor(state)) continue;
            Vec3 targetCenter = Vec3.atCenterOf(pos);
            if (targetCenter.distanceToSqr(center) > rSq) continue;
            if (player != null && !level.mayInteract(player, pos)) continue;
            BlockHitResult clip = level.clip(new ClipContext(
                    center, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            if (clip.getType() == HitResult.Type.MISS || clip.getBlockPos().equals(pos)) {
                out.add(pos.immutable());
            }
        }
    }

    private static void breakAllFromBlast(ServerLevel level, Set<BlockPos> targets) {
        List<BlockPos> brokenAny = new ArrayList<>();
        BlockPos firstRail = null;
        BlockPos firstMotor = null;
        for (BlockPos pos : targets) {
            BlockState state = level.getBlockState(pos);
            if (state.is(MilitaryBlocks.CEILING_RAIL.get()) && !state.getValue(CeilingRailBlock.BROKEN)) {
                level.setBlock(pos, state
                                .setValue(CeilingRailBlock.BROKEN, true)
                                .setValue(CeilingRailBlock.POWERED, false),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                brokenAny.add(pos);
                if (firstRail == null) firstRail = pos;
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5,
                        10, 0.35, 0.15, 0.35, 0.12);
            } else if (state.is(MilitaryBlocks.RAIL_MOTOR.get()) && !state.getValue(RailMotorBlock.BROKEN)) {
                level.setBlock(pos, state
                                .setValue(RailMotorBlock.BROKEN, true)
                                .setValue(RailMotorBlock.POWERED, false),
                        Block.UPDATE_ALL);
                brokenAny.add(pos);
                if (firstMotor == null) firstMotor = pos;
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5,
                        14, 0.3, 0.25, 0.3, 0.12);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                        6, 0.2, 0.2, 0.2, 0.03);
            }
        }
        if (firstRail != null) {
            level.playSound(null, firstRail, MilitaryBlocks.CEILING_RAIL_BREAK.get(), SoundSource.BLOCKS, 1.1F, 0.9F);
        }
        if (firstMotor != null) {
            level.playSound(null, firstMotor, MilitaryBlocks.RAIL_MOTOR_BREAK.get(), SoundSource.BLOCKS, 1.15F, 0.95F);
        }
        if (!brokenAny.isEmpty()) {
            refreshAround(level, brokenAny);
        }
    }
}
