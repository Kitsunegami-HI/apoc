package dev.apoc.ark.cabin;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.compat.tacz.WorkshopGuns;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;

/** Fixed stations. Cell order is the same as workshop.py: x, then z, then y. */
public final class WorkshopUnit extends Block {
    private static final MapCodec<WorkshopUnit> CODEC = simpleCodec(WorkshopUnit::new);
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 62);
    private static final ResourceLocation[] PRESSES = {
            ResourceLocation.parse("apoc_guns:wooden_reloading_bench"),
            ResourceLocation.parse("apoc_guns:steel_reloading_bench"),
            ResourceLocation.parse("apoc_guns:arcane_reloading_bench")
    };
    private static final VoxelShape NORTH = box(0, 0, 0, 16, 16, 14), EAST = box(2, 0, 0, 16, 16, 16);
    private static final VoxelShape BELT = box(0, 0, 1, 16, 7, 16);

    enum Station {
        PRESS(0, 8, 15, Direction.SOUTH, 1),
        ASSEMBLY(6, 12, 15, Direction.SOUTH, 1),
        REPAIR(12, 14, 20, Direction.WEST, 1),
        AMMO(18, 8, 24, Direction.NORTH, 2),
        SUPPLY(30, 12, 24, Direction.NORTH, 2);

        final int first, x, z, depth;
        final Direction face;

        Station(int first, int x, int z, Direction face, int depth) {
            this.first = first;
            this.x = x;
            this.z = z;
            this.face = face;
            this.depth = depth;
        }

        BlockPos at(CabinPlot plot, int i) {
            return plot.centre().offset(x, i / (3 * depth), z)
                    .relative(face.getClockWise(), i % 3 - 1).relative(face.getOpposite(), i / 3 % depth);
        }

        BlockState state(int i) {
            if (depth == 2 && i == 1) return ArkBlocks.WORKSHOP_DRIVE.get().defaultBlockState()
                    .setValue(WorkshopDrive.AMMO, this == AMMO);
            return ArkBlocks.WORKSHOP.get().defaultBlockState().setValue(CELL, first + i);
        }

        boolean present(ServerLevel level, CabinPlot plot) {
            for (int i = 0; i < depth * 6; i++) {
                BlockPos p = at(plot, i);
                if (!level.hasChunkAt(p) || level.getBlockState(p) != state(i)) return false;
            }
            return true;
        }

        /** No partial retrofits, no clearing an owner's work. Check again on the next entry. */
        boolean install(ServerLevel level, CabinPlot plot) {
            for (int i = 0; i < depth * 6; i++) {
                BlockState old = level.getBlockState(at(plot, i));
                if (this == PRESS && i == 1 && pressTier(old.getBlock()) >= 0 && framed(level, plot)) continue;
                if (depth == 2 && i == 1 && old.is(ArkBlocks.WORKSHOP.get()) && old.getValue(CELL) == first + i) continue;
                if (!old.isAir() && old != state(i)) return false;
            }
            for (int i = 0; i < depth * 6; i++) {
                BlockPos p = at(plot, i);
                BlockState wanted = state(i);
                if (this == PRESS && i == 1 && BuiltInRegistries.BLOCK.containsKey(PRESSES[0])) {
                    if (pressTier(level.getBlockState(p).getBlock()) >= 0) continue;
                    wanted = facing(BuiltInRegistries.BLOCK.get(PRESSES[0]));
                }
                if (level.getBlockState(p) != wanted) level.setBlock(p, wanted, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            }
            return true;
        }

        BlockPos sign(CabinPlot plot, int part) {
            return at(plot, 3 * (depth - 1) + part).above(2);
        }

        void label(ServerLevel level, CabinPlot plot) {
            int firstSign = 42 + 3 * ordinal();
            for (int i = 0; i < 3; i++) {
                var old = level.getBlockState(sign(plot, i));
                if (!old.isAir() && !old.is(ArkBlocks.WORKSHOP.get())) return;
            }
            for (int i = 0; i < 3; i++) fit(level, sign(plot, i), firstSign + i);
        }

        void run(ServerLevel level, CabinState.Cabin room, Production line, ServerPlayer owner, boolean advance) {
            var base = at(room.plot(), 1);
            if (!level.hasChunkAt(base) || !(level.getBlockEntity(base) instanceof WorkshopDrive.Motor motor)) return;
            int motion = line.motion(owner);
            if (motion != 0 && !present(level, room.plot())) motion = 0;
            if (motion != 0 && advance) {
                for (int i = 0; i < line.slots(); i++) if ((motion & 1 << i) != 0) line.job(i).advance(owner);
                CabinState.get(owner.server).setDirty();
                motion = line.motion(owner);
            }
            motor.drive(motion);
            var lamp = sign(room.plot(), 2);
            if (!level.hasChunkAt(lamp)) return;
            var old = level.getBlockState(lamp);
            if (!old.is(ArkBlocks.WORKSHOP.get())) return;
            int cell = motion == 0 ? (line.full() ? 58 : 59) : line.hasStock() ? 57 : 44 + 3 * ordinal();
            if (old.getValue(CELL) != cell)
                level.setBlock(lamp, old.setValue(CELL, cell), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    public WorkshopUnit(Properties properties) {
        super(properties);
    }

    @Override protected MapCodec<WorkshopUnit> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(CELL); }

    public static int light(BlockState s) {
        return switch (s.getValue(CELL)) {
            case 4, 10, 16, 28, 40 -> 11;
            default -> s.getValue(CELL) >= 42 ? 7 : 0;
        };
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos p, CollisionContext context) {
        int cell = s.getValue(CELL);
        if (cell >= 42) {
            if (cell < 48 || cell == 60) return box(0, 0, 0, 16, 16, cell == 60 ? 12 : 7);
            if (cell < 51 || cell == 62) return box(cell == 62 ? 4 : 9, 0, 0, 16, 16, 16);
            return box(0, 0, cell == 61 ? 4 : 9, 16, 16, 16);
        }
        if (cell < 18 && cell % 6 >= 3) return cell < 12 ? NORTH : EAST;
        if (cell >= 18 && (cell - 18) % 12 / 3 == 2) return BELT;
        return super.getShape(s, level, p, context);
    }

    static void install(ServerLevel level, CabinPlot plot) {
        for (Station station : Station.values()) if (station.install(level, plot)) station.label(level, plot);
        column(level, plot.centre().offset(10, 0, 15), 60);
        column(level, plot.centre().offset(10, 0, 25), 61);
        for (int z : new int[]{17, 23}) column(level, plot.centre().offset(14, 0, z), 62);
    }

    private static void column(ServerLevel level, BlockPos foot, int cell) {
        for (int i = 0; i < 5; i++) {
            var s = level.getBlockState(foot.above(i));
            if (!s.isAir() && !s.is(ArkBlocks.WORKSHOP.get())) return;
        }
        for (int i = 0; i < 5; i++) fit(level, foot.above(i), cell);
    }

    private static void fit(ServerLevel level, BlockPos p, int cell) {
        if (level.isEmptyBlock(p))
            level.setBlock(p, ArkBlocks.WORKSHOP.get().defaultBlockState().setValue(CELL, cell), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    private static int pressTier(Block block) {
        var id = BuiltInRegistries.BLOCK.getKey(block);
        for (int i = 0; i < PRESSES.length; i++) if (PRESSES[i].equals(id)) return i;
        return -1;
    }

    private static BlockState facing(Block block) {
        BlockState s = block.defaultBlockState();
        return s.hasProperty(HorizontalDirectionalBlock.FACING) ? s.setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH) : s;
    }

    private static boolean framed(Level level, CabinPlot plot) {
        return level.getBlockState(Station.PRESS.at(plot, 4)) == Station.PRESS.state(4);
    }

    static boolean fixed(Level level, CabinPlot plot, BlockPos p) {
        return equipment(level.getBlockState(p))
                || p.equals(Station.PRESS.at(plot, 1)) && framed(level, plot) && pressTier(level.getBlockState(p).getBlock()) >= 0;
    }

    /** Never request a ticket here. Only the owner's online time can run a line. */
    static void tick(MinecraftServer server) {
        ServerLevel level = Cabins.level(server);
        if (level == null) return;
        CabinState state = CabinState.get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var room = state.of(player.getUUID()).orElse(null);
            if (room == null) continue;
            Station.AMMO.run(level, room, room.ammunition, player, true);
            Station.SUPPLY.run(level, room, room.supplies, player, true);
        }
    }

    private static boolean equipment(BlockState state) {
        return state.is(ArkBlocks.WORKSHOP.get()) || state.is(ArkBlocks.WORKSHOP_DRIVE.get());
    }

    static boolean valid(Player player, BlockPos pos, CabinState.Cabin room) {
        return player.isAlive() && !player.isSpectator() && player.getUUID().equals(room.owner())
                && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64
                && Cabins.plotAt(player.level(), pos).orElse(null) == room
                && equipment(player.level().getBlockState(pos));
    }

    static boolean permitted(Player player) {
        return PlayerActionEvent.allowed(player, ApocArk.id("workshop"));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return useCell(state.getValue(CELL), level, pos, player);
    }

    static InteractionResult useCell(int cell, Level level, BlockPos pos, Player player) {
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        var room = Cabins.plotAt(level, pos).orElse(null);
        if (room == null || !valid(sp, pos, room) || !permitted(sp)) return InteractionResult.FAIL;
        for (Station s : Station.values()) {
            int i = cell - s.first;
            if (cell >= 42) {
                if (cell >= 60 || !(s.sign(room.plot(), 0).equals(pos) || s.sign(room.plot(), 1).equals(pos)
                        || s.sign(room.plot(), 2).equals(pos))) continue;
                if (s != Station.PRESS && !s.present(sp.serverLevel(), room.plot())) return InteractionResult.FAIL;
            } else if (i < 0 || i >= s.depth * 6 || !s.at(room.plot(), i).equals(pos)) continue;
            switch (s) {
                case AMMO, SUPPLY, REPAIR -> WorkshopMenu.open(sp, pos, room, s);
                case ASSEMBLY -> {
                    if (ModList.get().isLoaded("tacz") && !sp.isShiftKeyDown()) WorkshopGuns.open(sp);
                    else craft(sp, pos, room);
                }
                case PRESS -> press(sp, pos, room);
            }
            return InteractionResult.CONSUME;
        }
        return InteractionResult.FAIL;
    }

    private static void press(ServerPlayer player, BlockPos frame, CabinState.Cabin room) {
        var level = player.serverLevel();
        BlockPos core = Station.PRESS.at(room.plot(), 1);
        BlockState s = level.getBlockState(core);
        int tier = pressTier(s.getBlock());
        if (tier < 0) {
            craft(player, frame, room);
            return;
        }
        var held = player.getMainHandItem();
        if (held.getItem() instanceof BlockItem item && pressTier(item.getBlock()) > tier) {
            if (level.setBlockAndUpdate(core, facing(item.getBlock()))) held.consume(1, player);
            return;
        }
        s.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(core), Direction.SOUTH, core, false));
    }

    private static void craft(ServerPlayer player, BlockPos pos, CabinState.Cabin room) {
        var access = ContainerLevelAccess.create(player.level(), pos);
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new CraftingMenu(id, inv, access) {
            @Override public boolean stillValid(Player user) { return valid(user, pos, room); }
        }, Component.translatable("container.crafting")));
    }

    static void anvil(ServerPlayer player, BlockPos pos, CabinState.Cabin room) {
        var access = ContainerLevelAccess.create(player.level(), pos);
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new AnvilMenu(id, inv, access) {
            @Override public boolean stillValid(Player user) { return valid(user, pos, room); }
        }, Component.translatable("container.repair")));
    }
}
