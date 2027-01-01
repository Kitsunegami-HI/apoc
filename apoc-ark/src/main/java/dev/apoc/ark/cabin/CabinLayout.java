package dev.apoc.ark.cabin;

import static dev.apoc.ark.block.Furniture.*;
import static net.minecraft.core.Direction.*;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.Furniture;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Orders are additive. Each free-standing object is also a normal item. A matching set with support
 * dependencies (such as a vase on a cupboard) is quoted as a unit but remains individually movable. */
public enum CabinLayout {
    HEARTH(8, false), GARDEN(10, false), LIBRARY(16, true), PALACE(22, true), NEST(8, false);

    public final boolean premium;
    private final int rate;

    CabinLayout(int rate, boolean premium) {
        this.rate = rate;
        this.premium = premium;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public record Quote(int total, int available, int price, int stamp, boolean known, boolean blueprint, boolean permit) {}

    private static final class Group extends LinkedHashMap<BlockPos, BlockState> {
        private final BlockPos centre;
        Group(BlockPos centre) { this.centre = centre; }

        /** Coordinates specify the north-west floor corner, whatever direction the object faces. */
        Group at(Furniture type, int x, int y, int z, Direction front) {
            return at(type, x, y, z, front, type.litByDefault());
        }

        Group at(Furniture type, int x, int y, int z, Direction front, boolean active) {
            int dx = 0, dz = 0;
            for (int i = 0; i < type.width * type.depth; i++) {
                var offset = type.offset(front, i);
                dx = Math.min(dx, offset.getX());
                dz = Math.min(dz, offset.getZ());
            }
            type.add(this, centre.offset(x - dx, y, z - dz), front, active);
            return this;
        }

        void structure(int x, int y, int z, BlockState state) {
            if (put(centre.offset(x, y, z), state) != null) throw new IllegalArgumentException("Overlapping gallery");
        }

        boolean fits(ServerLevel level) {
            for (BlockPos pos : keySet()) {
                if (!level.getBlockState(pos).isAir() || level.getBlockEntity(pos) != null) return false;
                if (!level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos), e -> !(e instanceof ItemEntity)).isEmpty()) return false;
            }
            return true;
        }
    }

    private static Group add(List<Group> groups, BlockPos c) {
        var group = new Group(c);
        groups.add(group);
        return group;
    }

    private static void starter(List<Group> g, BlockPos c) {
        add(g, c).at(BERTH, -3, 0, -3, SOUTH);
        add(g, c).at(WRITING_DESK, 1, 0, -3, SOUTH);
        add(g, c).at(DESK_STOOL, 1, 0, -2, NORTH);
        add(g, c).at(COAT_LOCKER, 3, 0, -3, SOUTH);
        add(g, c).at(IVY, 1, 2, -3, SOUTH);
        add(g, c).at(PENDANT, 0, 4, 0, SOUTH);
        add(g, c).at(SIDEBOARD, -3, 0, 0, EAST).at(FLOWER_VASE, -3, 1, 1, EAST).at(PLUSH_FOX, -3, 1, 0, EAST);
        add(g, c).at(WOVEN_RUG, -1, 0, 0, NORTH);
    }

    static void welcome(ServerLevel level, BlockPos c) {
        var groups = new ArrayList<Group>();
        starter(groups, c);
        for (var group : groups) if (group.fits(level)) place(level, group);
    }

    private static void place(ServerLevel level, Map<BlockPos, BlockState> blocks) {
        blocks.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }

    private void compact(List<Group> g, BlockPos c, int h) {
        if (this == NEST && h == 3) starter(g, c);
        else {
            add(g, c).at(BERTH, -h, 0, -h, SOUTH);
            add(g, c).at(WRITING_DESK, h - 2, 0, -h, SOUTH);
            add(g, c).at(DESK_STOOL, h - 2, 0, 1 - h, NORTH);
            add(g, c).at(COAT_LOCKER, h, 0, -h, SOUTH);
            add(g, c).at(IVY, h - 2, 2, -h, SOUTH);
            add(g, c).at(WOVEN_RUG, -1, 0, 0, NORTH);
        }
        switch (this) {
            case NEST -> add(g, c).at(VALVE_RADIO, h, 0, 1, WEST);
            case HEARTH -> {
                add(g, c).at(TILE_STOVE, -h, 0, 0, EAST);
                add(g, c).at(SETTEE, h, 0, 0, WEST);
            }
            case GARDEN -> {
                add(g, c).at(WINDOW_SEAT, h, 0, 0, WEST);
                add(g, c).at(IVY, h, 2, 0, WEST);
                add(g, c).at(FLOOR_CHAIR, -h + 1, 0, 0, EAST);
            }
            case LIBRARY -> {
                add(g, c).at(BOOK_WALL, -h, 0, 0, EAST);
                add(g, c).at(WING_CHAIR, h, 0, 0, WEST);
                add(g, c).at(ORRERY, h, 0, 2, WEST);
            }
            case PALACE -> {
                add(g, c).at(CITRUS, h - 1, 0, 0, WEST);
                add(g, c).at(FLOOR_LIGHT, -h, 0, 0, EAST);
            }
        }
    }

    private void hearth(List<Group> g, BlockPos c, int h) {
        add(g, c).at(BERTH, h - 2, 0, -h, SOUTH);
        add(g, c).at(SIDEBOARD, h - 2, 0, -h + 2, SOUTH).at(PLUSH_FOX, h - 2, 1, -h + 2, SOUTH)
                .at(FLOWER_VASE, h - 1, 1, -h + 2, SOUTH);
        add(g, c).at(TILE_STOVE, -h, 0, -2, EAST);
        add(g, c).at(CLOUD_WINDOW, -2, 1, -h, SOUTH, true);
        add(g, c).at(VALVE_RADIO, -2, 0, 1 - h, SOUTH);
        add(g, c).at(SETTEE, 0, 0, -1, SOUTH);
        add(g, c).at(SETTEE, 2, 0, 0, WEST);
        add(g, c).at(TEA_TABLE, -1, 0, 1, NORTH);
        add(g, c).at(FLOOR_LIGHT, 2, 0, 2, WEST);
        add(g, c).at(COAT_LOCKER, -h, 0, h, NORTH);
        add(g, c).at(IVY, -h, 3, -2, EAST);
        add(g, c).at(WALL_SCONCE, -3, 1, -h, SOUTH);
        add(g, c).at(WALL_SCONCE, 1, 1, -h, SOUTH);
        add(g, c).at(BOOK_WALL, -h, 0, 1, EAST);
        add(g, c).at(WRITING_DESK, h, 0, h - 1, WEST);
        add(g, c).at(DESK_STOOL, h - 1, 0, h, EAST);
    }

    private void garden(List<Group> g, BlockPos c, int h) {
        add(g, c).at(BERTH, -h, 0, -h, SOUTH);
        add(g, c).at(SHOJI, -h, 0, 3 - h, SOUTH);
        add(g, c).at(SHOJI, 3 - h, 0, -h, EAST);
        add(g, c).at(STAR_CHART, -1, 2, -h, SOUTH);
        add(g, c).at(SIDEBOARD, -1, 0, -h, SOUTH).at(FLOWER_VASE, -1, 1, -h, SOUTH).at(READING_LAMP, 0, 1, -h, SOUTH);
        add(g, c).at(CITRUS, h - 1, 0, -h, WEST);
        add(g, c).at(WINDOW_SEAT, h, 0, -2, WEST);
        add(g, c).at(CLOUD_WINDOW, h, 1, -2, WEST);
        add(g, c).at(IVY, h, 4, -2, WEST);
        add(g, c).at(FLOOR_LIGHT, h, 0, 1, WEST);
        var mat = add(g, c);
        for (int x = -3; x <= 2; x++) {
            for (int z = -1; z <= 2; z++) mat.at(TATAMI, x, 0, z, SOUTH);
            mat.structure(x, 0, 3, Blocks.OAK_SLAB.defaultBlockState());
        }
        mat.at(TEA_TABLE, -1, 1, 0, NORTH)
                .at(FLOOR_CHAIR, -2, 1, 0, EAST).at(FLOOR_CHAIR, 1, 1, 1, WEST)
                .at(READING_LAMP, -3, 1, 2, EAST).at(READING_LAMP, 2, 1, 2, WEST);
        add(g, c).at(WALL_SCONCE, -2, 2, -h, SOUTH);
        add(g, c).at(WALL_SCONCE, 2, 2, -h, SOUTH);
        add(g, c).at(IVY, h, 4, -4, WEST);
        add(g, c).at(WALL_SCONCE, h, 1, -3, WEST);
        add(g, c).at(IVY, -h, 2, 1, EAST);
        add(g, c).at(SIDEBOARD, h - 1, 0, 2, WEST).at(FLOWER_VASE, h - 1, 1, 2, WEST);
        add(g, c).at(WRITING_DESK, -h, 0, 1, EAST);
        add(g, c).at(DESK_STOOL, 1 - h, 0, 1, WEST);
        add(g, c).at(VALVE_RADIO, h - 2, 0, h, NORTH);
        add(g, c).at(FLOOR_LIGHT, -h, 0, h, NORTH);
    }

    /** One atomic structural group. A blocked staircase must never leave a furnished, unreachable loft. */
    private void gallery(List<Group> g, BlockPos c, int h) {
        Group loft = add(g, c);
        boolean palace = this == PALACE;
        int floor = h >= 12 ? 4 : 3;
        int edge = -h + (h >= 12 ? 5 : 4);
        int stairs = palace ? h - 2 : -h + 1;
        var plank = (palace ? Blocks.BIRCH_PLANKS : Blocks.DARK_OAK_PLANKS).defaultBlockState();
        var step = (palace ? Blocks.BIRCH_STAIRS : Blocks.DARK_OAK_STAIRS).defaultBlockState()
                .setValue(StairBlock.FACING, NORTH);
        var rail = (palace ? Blocks.BIRCH_FENCE : Blocks.DARK_OAK_FENCE).defaultBlockState();
        var pillar = (palace ? Blocks.SMOOTH_QUARTZ : Blocks.STRIPPED_DARK_OAK_LOG).defaultBlockState();
        for (int x = -h; x <= h; x++) {
            for (int z = -h; z < edge; z++) loft.structure(x, floor, z, plank);
            if (x % 4 == 0) loft.at(CREST_PANEL, x, floor, edge, SOUTH);
            else loft.structure(x, floor, edge, plank);
            if (x != stairs && x != stairs + 1) {
                loft.structure(x, floor + 1, edge, rail
                        .setValue(net.minecraft.world.level.block.FenceBlock.WEST, x != stairs + 2)
                        .setValue(net.minecraft.world.level.block.FenceBlock.EAST, x != stairs - 1));
            }
        }
        for (int dx = 0; dx < 2; dx++) for (int i = 0; i <= floor; i++)
            loft.structure(stairs + dx, i, edge + 1 + floor - i, step);
        for (int x : new int[]{-h, -h + 4, h - 4, h}) {
            for (int y = 0; y < floor; y++) loft.structure(x, y, edge, pillar);
        }
        for (int x : new int[]{4 - h, h - 4}) {
            loft.at(WALL_SCONCE, x, 1, edge + 1, SOUTH);
            loft.at(IVY, x, floor + 1, edge + 1, SOUTH);
        }
        for (int x = -h + 2; x < h; x += 4) loft.at(PENDANT, x, floor - 1, 2 - h, SOUTH);
        int y = floor + 1;
        loft.at(CLOUD_WINDOW, -1, y, -h, SOUTH, !palace)
                .at(TELESCOPE, 1, y, -h + 2, NORTH)
                .at(WING_CHAIR, -2, y, -h + 1, SOUTH)
                .at(READING_LAMP, 3, y + 1, -h, SOUTH)
                .at(SIDEBOARD, 3, y, -h, SOUTH);
        if (palace) loft.at(BERTH, -h + 1, y, -h, SOUTH).at(SHOJI, -h + 4, y, -h, EAST);
        else loft.at(BOOK_WALL, h - 1, y, -h, SOUTH);
        if (!palace) {
            for (int x = 1 - h; x <= -4; x += 2) loft.at(BOOK_WALL, x, y, -h, SOUTH);
            loft.at(FLOOR_LIGHT, -3, y, -h, SOUTH);
        } else {
            loft.at(SIDEBOARD, -h + 1, y, 2 - h, SOUTH).at(FLOWER_VASE, 1 - h, y + 1, 2 - h, SOUTH);
            loft.at(FLOOR_LIGHT, h, y, -h, SOUTH);
            if (h == 12) loft.at(CITRUS, 7, y, -h, SOUTH).at(BOOK_WALL, 10, y, -h, SOUTH);
        }
        loft.at(WALL_SCONCE, 2, y + 1, -h, SOUTH);
    }

    private void library(List<Group> g, BlockPos c, int h) {
        if (h >= 8) gallery(g, c, h);
        add(g, c).at(BERTH, h - 3, 0, -h, SOUTH);
        add(g, c).at(SHOJI, h - 4, 0, -h, EAST);
        for (int x = -h; x <= h - 6; x += 2) add(g, c).at(BOOK_WALL, x, 0, -h, SOUTH);
        for (int z = -h + 1; z <= -h + 2; z += 2) add(g, c).at(BOOK_WALL, -h, 0, z, EAST);
        add(g, c).at(ORRERY, -2, 0, 2 - h, SOUTH);
        add(g, c).at(WRITING_DESK, -1, 0, 2 - h, SOUTH);
        add(g, c).at(DESK_STOOL, 0, 0, 3 - h, NORTH);
        add(g, c).at(STAR_CHART, h, 2, -2, WEST);
        add(g, c).at(SETTEE, -1, 0, -1, SOUTH, true);
        add(g, c).at(SETTEE, 1, 0, -1, SOUTH, true);
        add(g, c).at(FLOOR_LIGHT, 3, 0, -1, WEST);
        add(g, c).at(TEA_TABLE, 0, 0, 1, NORTH, true);
        add(g, c).at(WING_CHAIR, -2, 0, 2, EAST);
        add(g, c).at(WING_CHAIR, 3, 0, 2, WEST);
        add(g, c).at(OTTOMAN, -1, 0, 2, NORTH);
        add(g, c).at(VALVE_RADIO, h, 0, -1, WEST);
        if (h < 8) add(g, c).at(CLOUD_WINDOW, -h, 1, -2, EAST, true);
        else {
            add(g, c).at(SIDEBOARD, -4, 0, 2, EAST).at(READING_LAMP, -4, 1, 2, EAST)
                    .at(FLOWER_VASE, -4, 1, 3, EAST);
            add(g, c).at(FLOOR_LIGHT, 4 - h, 0, 0, SOUTH);
            add(g, c).at(BOOK_WALL, -h, 0, 1, EAST);
            add(g, c).at(BOOK_WALL, h, 0, 1, WEST);
            add(g, c).at(IVY, h, 3, 1, WEST);
            int ceiling = h == 12 ? 9 : 7;
            var light = add(g, c).at(PENDANT, 0, 5, 1, SOUTH);
            for (int y = 6; y <= ceiling; y++) light.structure(0, y, 1, Blocks.CHAIN.defaultBlockState());
        }
    }

    private void palace(List<Group> g, BlockPos c, int h) {
        if (h >= 8) gallery(g, c, h);
        else add(g, c).at(BERTH, h - 3, 0, -h, SOUTH);
        add(g, c).at(PANTRY, -h + 1, 0, -h, SOUTH);
        add(g, c).at(BREAKFAST, -h + 1, 0, 2 - h, SOUTH);
        for (int x : new int[]{1 - h, 2 - h}) add(g, c).at(DESK_STOOL, x, 0, 3 - h, NORTH);
        add(g, c).at(CLOUD_WINDOW, -1, 0, -h, SOUTH);
        add(g, c).at(CLOUD_WINDOW, h, 1, 0, WEST);
        add(g, c).at(WINDOW_SEAT, h, 0, 0, WEST);
        add(g, c).at(OLIVE_TREE, -1, 0, -2, SOUTH);
        add(g, c).at(WINDOW_SEAT, -1, 0, 1, SOUTH);
        add(g, c).at(WINDOW_SEAT, -2, 0, -2, WEST);
        add(g, c).at(WINDOW_SEAT, 2, 0, -2, EAST);
        add(g, c).at(CITRUS, -h, 0, 0, EAST);
        if (h >= 8) {
            add(g, c).at(BOOK_WALL, h - 2, 0, -h, SOUTH);
            add(g, c).at(SIDEBOARD, 4, 0, -h, SOUTH).at(FLOWER_VASE, 4, 1, -h, SOUTH)
                    .at(READING_LAMP, 5, 1, -h, SOUTH);
            add(g, c).at(WALL_SCONCE, 2, 1, -h, SOUTH);
            add(g, c).at(WALL_SCONCE, -2, 1, -h, SOUTH);
            add(g, c).at(SETTEE, 3, 0, 3, SOUTH, true);
            add(g, c).at(SETTEE, 5, 0, 3, SOUTH, true);
            add(g, c).at(TEA_TABLE, 4, 0, 4, SOUTH, true);
            add(g, c).at(WING_CHAIR, 6, 0, 5, WEST);
            add(g, c).at(FLOOR_LIGHT, 3, 0, 5, EAST);
            add(g, c).at(WINDOW_SEAT, -1, 0, -3, NORTH);
            if (h == 12) {
                add(g, c).at(BREAKFAST, -9, 0, -10, SOUTH);
                add(g, c).at(DESK_STOOL, -9, 0, -9, NORTH);
                add(g, c).at(DESK_STOOL, -8, 0, -9, NORTH);
                add(g, c).at(SIDEBOARD, -7, 0, -12, SOUTH).at(TEA_SET, -7, 1, -12, SOUTH)
                        .at(FLOWER_VASE, -6, 1, -12, SOUTH);
                add(g, c).at(IVY, -7, 2, -12, SOUTH);
                add(g, c).at(BOOK_WALL, 8, 0, -12, SOUTH);
                add(g, c).at(WRITING_DESK, 6, 0, -10, SOUTH);
                add(g, c).at(DESK_STOOL, 7, 0, -9, NORTH);
                add(g, c).at(FLOOR_LIGHT, 8, 0, -9, NORTH);
                add(g, c).at(CITRUS, 8, 0, 1, WEST);
                add(g, c).at(WOVEN_RUG, 4, 0, 6, SOUTH);
                add(g, c).at(SIDEBOARD, -6, 0, -4, EAST).at(READING_LAMP, -6, 1, -4, EAST)
                        .at(TEA_SET, -6, 1, -3, EAST);
                add(g, c).at(CLOUD_WINDOW, -h, 1, -4, EAST);
                add(g, c).at(WINDOW_SEAT, -h, 0, -4, EAST);
                add(g, c).at(IVY, -h, 4, -4, EAST);
                for (int x : new int[]{-h, h}) {
                    var face = x < 0 ? EAST : WEST;
                    add(g, c).at(WALL_SCONCE, x, 1, 4, face);
                    add(g, c).at(IVY, x, 4, 5, face);
                }
            }
        }
    }

    private List<Group> groups(CabinState.Cabin cabin) {
        BlockPos c = cabin.plot().centre();
        int h = cabin.tier().half();
        List<Group> g = new ArrayList<>();
        if (h == 3 || this == NEST) compact(g, c, h);
        else if (this == HEARTH) hearth(g, c, h);
        else if (h == 4) compact(g, c, h);
        else if (this == GARDEN) garden(g, c, h);
        else if (this == LIBRARY) library(g, c, h);
        else palace(g, c, h);
        if (h >= 6) {
            add(g, c).at(COAT_LOCKER, -3, 0, h, NORTH);
            add(g, c).at(SIDEBOARD, 2, 0, h, NORTH).at(PLUSH_FOX, 2, 1, h, NORTH).at(READING_LAMP, 3, 1, h, NORTH);
            if (this != NEST) add(g, c).at(WOVEN_RUG, -1, 0, h - 2, NORTH);
        }
        if (h >= 8) {
            add(g, c).at(BOOK_WALL, -h, 0, h - 3, EAST);
            add(g, c).at(TILE_STOVE, h, 0, h - 3, WEST);
            if (this != LIBRARY && this != PALACE)
                add(g, c).at(CITRUS, -h + 1, 0, h - 3, NORTH);
        }
        if (h == 12) {
            for (int side : new int[]{-1, 1}) {
                add(g, c).at(CLOUD_WINDOW, side * h, 1, 5, side < 0 ? EAST : WEST);
                add(g, c).at(WINDOW_SEAT, side * h, 0, 5, side < 0 ? EAST : WEST);
                add(g, c).at(FLOOR_LIGHT, side * h, 0, 8, NORTH);
            }
            add(g, c).at(TEA_TABLE, -8, 0, 4, SOUTH);
            add(g, c).at(FLOOR_CHAIR, -9, 0, 4, EAST);
            add(g, c).at(FLOOR_CHAIR, -6, 0, 5, WEST);
            add(g, c).at(WOVEN_RUG, -9, 0, 6, NORTH);
        }
        return g;
    }

    private record Plan(Quote quote, Map<BlockPos, BlockState> placements) {}

    private static int slot(ServerPlayer player, Item item) {
        var bag = player.getInventory().items;
        for (int i = 0; i < bag.size(); i++) if (bag.get(i).is(item)) return i;
        return -1;
    }

    private Plan plan(ServerPlayer player, CabinState.Cabin cabin) {
        List<Group> groups = groups(cabin);
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        int count = 0;
        int stamp = 31 * cabin.tier().number() + ordinal();
        for (Group group : groups) {
            boolean fits = group.keySet().stream().noneMatch(blocks::containsKey) && group.fits(player.serverLevel());
            stamp = stamp * 31 + (fits ? 1 : 0);
            if (!fits) continue;
            blocks.putAll(group);
            count++;
        }
        boolean has = premium && slot(player, ArkItems.BLUEPRINTS.get(this).get()) >= 0;
        return new Plan(new Quote(groups.size(), count, blocks.size() * rate, stamp, cabin.knows(this), has,
                slot(player, ArkItems.CABIN_PERMIT.get()) >= 0), blocks);
    }

    public Quote preview(ServerPlayer player, CabinState.Cabin cabin) {
        return plan(player, cabin).quote;
    }

    private static Optional<Component> refuse(String key) {
        return Optional.of(Component.translatable("apoc_ark.cabin." + key));
    }

    public static Optional<Component> order(ServerPlayer player, CabinPayloads.CabinAction action) {
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElse(null);
        if (cabin == null || !Cabins.in(player, cabin) || !action.lift().equals(cabin.plot().lift(cabin.tier()))) return refuse("decorate_home");
        CabinLayout layout = null;
        for (CabinLayout type : values()) if (type.id().equals(action.name())) layout = type;
        if (layout == null || PlayerActionEvent.check(player, ApocArk.id("furnish_cabin")).isCanceled()) return refuse("cannot_now");
        Plan plan = layout.plan(player, cabin);
        if (action.tier() != plan.quote.stamp) return refuse("quote_changed");
        int slot = -1;
        switch (action.act()) {
            case LEARN -> {
                if (!plan.quote.blueprint || plan.quote.known) return refuse("pattern_needed");
                slot = slot(player, ArkItems.BLUEPRINTS.get(layout).get());
            }
            case PERMIT -> {
                if (plan.placements.isEmpty() || !plan.quote.permit) return refuse("need_permit");
                slot = slot(player, ArkItems.CABIN_PERMIT.get());
            }
            case FURNISH -> {
                if (plan.placements.isEmpty() || !plan.quote.known) return refuse("occupied");
                // Without apoc-trade there is no money: furnishing is free, as growing the cabin and deliveries are.
                if (Cabins.wallet().isPresent() && !Cabins.wallet().orElseThrow().withdraw(player.getUUID(), plan.quote.price, ApocArk.id("furnish_cabin"))) {
                    return refuse("cannot_pay");
                }
            }
            default -> { return refuse("cannot_now"); }
        }
        if (slot >= 0) {
            player.getInventory().removeItem(slot, 1);
            player.getInventory().setChanged();
        }
        if (action.act() == CabinPayloads.Act.LEARN) state.learn(cabin, layout);
        else place(player.serverLevel(), plan.placements);
        return Optional.empty();
    }
}
