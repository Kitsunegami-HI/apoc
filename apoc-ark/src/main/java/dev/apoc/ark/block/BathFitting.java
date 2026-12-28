package dev.apoc.ark.block;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Fixed fittings. The last cells are the panels of the four backdrops and the stone arch, in bath.py order. */
public final class BathFitting extends HorizontalDirectionalBlock {
    public static final int POOL = 0, HOT = 1, WC = 2, STOOL = 3, SAUNA = 4, BASIN = 5, MIRROR = 6,
            TOWELS = 7, SHELF = 8, LAMP = 9, SHOJI = 10, TUB = 11, FOOT = 12, TILE_RIM = 13,
            ROMAN = 14, BEVEL = 15, ROCK = 16, MOSS = 17, STONE = 18, LANTERN = 19, BAMBOO = 20,
            MIXER = 21, BUCKET = 22, SCREEN = 23, SHOWER = 24, RUNNING = 25, DRAIN = 26, HEATER = 27,
            SLATS = 28, CEDAR = 29, GREEN = 30, TILE = 31, STRIPE = 32, LINTEL = 33, COFFER = 34,
            MOSAIC = 35, MEANDER = 36, DROP = 37, BEAM = 38, BASE = 39, SHAFT = 40, CAPITAL = 41,
            FLAG = 42, TAIL = 43, BRAZIER = 44, FERN = 45, LIGHT = 46, FOUNTAIN = 47, TAP = 48,
            FRAME = 49, STEP = 50, CUBBY = 51, PIPE = 52, VALVE = 53, MAPLE = 54, REEDS = 63,
            SCENE = 64, ARCH = 208, FALL = 230, WET = 231, DECK = 232, CONSOLE = 233,
            OVAL = 234, OCTAGON = 254, STONE_BANK = 296, PORTICO = 320, GABLE = 342, GARDEN = 364, CANOPY = 416;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, CANOPY + 19);
    private static final MapCodec<BathFitting> CODEC = simpleCodec(BathFitting::new);

    BathFitting(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CELL, TILE).setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<BathFitting> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(CELL, FACING); }

    static int light(BlockState state) {
        return switch (state.getValue(CELL)) {
            case LAMP, LANTERN, BRAZIER, HEATER -> 13;
            case LIGHT -> 15;
            case SHOJI, MIRROR -> 7;
            default -> 0;
        };
    }

    public static boolean seat(BlockState state) {
        return state.is(ArkBlocks.BATH.get()) && state.getValue(CELL) <= SAUNA;
    }

    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos p, CollisionContext ctx) {
        int i = s.getValue(CELL);
        return i == SHOWER || i == RUNNING || i == DRAIN || i == WET || i == FALL ? Shapes.empty() : getShape(s, level, p, ctx);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos p, CollisionContext ctx) {
        int i = s.getValue(CELL);
        Direction front = s.getValue(FACING);
        if (i == FALL) return Shapes.empty();
        if (i == WET) return box(0, 0, 0, 16, 1, 16);
        if (i >= CANOPY) return CabinLiftBlock.wall(front, 9, 0, 16, 0);
        if (i >= GARDEN) return CabinLiftBlock.wall(front, 3, 0, 16, 0);
        if (i >= PORTICO) return CabinLiftBlock.wall(front, 7, 0, 16, 0);
        if (i >= STONE_BANK) {
            int height = (i - STONE_BANK) / 6;
            return box(0, 0, 0, 16, 8 + height * 3, 16);
        }
        if (i >= DECK) return Shapes.block();
        if (i >= ARCH) return CabinLiftBlock.wall(front, 6, 0, 16, 0);
        if (i >= SCENE) return CabinLiftBlock.wall(front, 3, 0, 16, 0);
        if (i >= MAPLE && i < REEDS) return CabinLiftBlock.wall(front, 9, 0, 16, 0);
        return switch (i) {
            case WC, STOOL, BUCKET -> box(2, 0, 2, 14, 9, 14);
            case SAUNA -> box(0, 0, 0, 16, 9, 16);
            case BASIN, HEATER, FERN, BRAZIER, TOWELS -> box(1, 0, 1, 15, 15, 15);
            case SCREEN, SLATS, MIRROR, FLAG, TAIL, PIPE, LINTEL -> CabinLiftBlock.wall(front, 3, 0, 16, 0);
            case LAMP, VALVE, SHELF, MIXER, REEDS, FRAME -> CabinLiftBlock.wall(front, 7, 0, 16, 0);
            case SHOWER, RUNNING, LIGHT -> box(1, 11, 1, 15, 16, 15);
            case BAMBOO, FOUNTAIN, TAP -> CabinLiftBlock.wall(front, 12, 0, 14, 1);
            case DRAIN -> box(0, 0, 0, 16, 1, 16);
            case STEP -> box(0, 0, 0, 16, 7, 16);
            case ROCK, STONE -> box(0, 0, 0, 16, 11, 16);
            case SHAFT, LANTERN -> box(2, 0, 2, 14, 16, 14);
            default -> Shapes.block();
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        int kind = s.getValue(CELL);
        if (seat(s)) {
            if (player instanceof ServerPlayer sp && !WatchSeat.sit(sp, kind <= HOT ? pos.above() : pos)) return InteractionResult.FAIL;
            if (!level.isClientSide && (kind <= HOT || kind == WC))
                level.playSound(null, pos, SoundEvents.PLAYER_SPLASH, SoundSource.BLOCKS, .35f, .95f);
        } else if (kind == VALVE || kind == SHOWER || kind == RUNNING) {
            if (!level.isClientSide) {
                if (!PlayerActionEvent.allowed(player, ApocArk.id("toggle_shower"))) return InteractionResult.FAIL;
                var head = kind == VALVE ? pos.above().relative(s.getValue(FACING)) : pos;
                var old = level.getBlockState(head);
                if (!old.is(this) || old.getValue(CELL) != SHOWER && old.getValue(CELL) != RUNNING) return InteractionResult.FAIL;
                boolean start = old.getValue(CELL) == SHOWER;
                var middle = level.getBlockState(head.below());
                var drain = level.getBlockState(head.below(2));
                if (!drain.is(this) || drain.getValue(CELL) != (start ? DRAIN : WET)
                        || (start ? !middle.isAir() : !middle.is(this) || middle.getValue(CELL) != FALL)) return InteractionResult.FAIL;
                level.setBlock(head, old.setValue(CELL, start ? RUNNING : SHOWER), UPDATE_CLIENTS);
                level.setBlock(head.below(), start ? old.setValue(CELL, FALL)
                        : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), UPDATE_CLIENTS);
                level.setBlock(head.below(2), drain.setValue(CELL, start ? WET : DRAIN).setValue(FACING, old.getValue(FACING)), UPDATE_CLIENTS);
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .5f, 1.2f);
            }
        } else return InteractionResult.PASS;
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
        int kind = s.getValue(CELL);
        double x = pos.getX() + .5, y = pos.getY(), z = pos.getZ() + .5;
        if (kind == HEATER || (kind >= STONE_BANK + 12 && kind < PORTICO && r.nextInt(18) == 0)) {
            level.addParticle(ParticleTypes.WHITE_SMOKE, x + r.nextDouble() - .5, y + 1, z + r.nextDouble() - .5, 0, .02, 0);
        } else if (kind == RUNNING) {
            for (int i = 0; i < 3; i++)
                level.addParticle(ParticleTypes.FALLING_WATER, x + r.nextDouble() * .6 - .3, y + .68, z + r.nextDouble() * .6 - .3, 0, -.35, 0);
            level.playLocalSound(x, y, z, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, .26f, 1.5f, false);
        } else if (kind == FOUNTAIN || kind == BAMBOO) {
            var face = s.getValue(FACING);
            level.addParticle(ParticleTypes.SPLASH, x + face.getStepX() * .69, y, z + face.getStepZ() * .69, 0, .02, 0);
        }
    }
}
