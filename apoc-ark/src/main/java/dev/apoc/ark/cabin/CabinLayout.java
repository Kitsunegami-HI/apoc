package dev.apoc.ark.cabin;

import dev.apoc.ark.ApocArk;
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
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

/** A furnishing order adds complete groups. Never remove or claim ownership of a block already in the room. */
public enum CabinLayout {
    HEARTH(8, false, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_STAIRS, Blocks.RED_CARPET, Blocks.RED_BED, Blocks.POTTED_POPPY),
    GARDEN(10, false, Blocks.BIRCH_PLANKS, Blocks.BIRCH_STAIRS, Blocks.LIME_CARPET, Blocks.GREEN_BED, Blocks.POTTED_AZURE_BLUET),
    LIBRARY(16, true, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_STAIRS, Blocks.CYAN_CARPET, Blocks.CYAN_BED, Blocks.POTTED_BLUE_ORCHID),
    PALACE(22, true, Blocks.SMOOTH_QUARTZ, Blocks.QUARTZ_STAIRS, Blocks.PURPLE_CARPET, Blocks.PURPLE_BED, Blocks.POTTED_ALLIUM);

    public final boolean premium;
    private final int rate;
    private final Block wood, chair, carpet, bed, plant;

    CabinLayout(int rate, boolean premium, Block wood, Block chair, Block carpet, Block bed, Block plant) {
        this.rate = rate;
        this.premium = premium;
        this.wood = wood;
        this.chair = chair;
        this.carpet = carpet;
        this.bed = bed;
        this.plant = plant;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The only information about the client's preview needed to reject a stale order is the tier and group set. */
    public record Quote(int total, int available, int price, int stamp, boolean known, boolean blueprint, boolean permit) {}

    private static final class Group extends LinkedHashMap<BlockPos, BlockState> {
        Group block(BlockPos p, Block b) {
            put(p, b.defaultBlockState());
            return this;
        }

        Group seat(BlockPos p, Block stairs, Direction back) {
            put(p, stairs.defaultBlockState().setValue(StairBlock.FACING, back));
            return this;
        }

        boolean fits(ServerLevel level) {
            for (BlockPos pos : keySet()) {
                if (!level.getBlockState(pos).isAir() || level.getBlockEntity(pos) != null) return false;
                if (!level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos), e -> !(e instanceof ItemEntity)).isEmpty()) return false;
            }
            return true;
        }
    }

    private Group bedside(BlockPos head) {
        Group g = new Group();
        BlockState state = bed.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        g.put(head, state.setValue(BedBlock.PART, BedPart.HEAD));
        g.put(head.south(), state.setValue(BedBlock.PART, BedPart.FOOT));
        return g;
    }

    private Group cabinet(BlockPos p) {
        Group g = new Group().block(p, wood);
        switch (this) {
            case HEARTH -> g.block(p, Blocks.BARREL).block(p.above(), Blocks.LANTERN);
            case GARDEN -> g.put(p.above(), Blocks.AZALEA_LEAVES.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
            case LIBRARY -> g.block(p, Blocks.BOOKSHELF).block(p.above(), Blocks.BOOKSHELF).block(p.above(2), Blocks.LANTERN);
            case PALACE -> g.block(p.above(), Blocks.QUARTZ_PILLAR).block(p.above(2), Blocks.SEA_LANTERN)
                    .block(p.above(3), Blocks.CHISELED_QUARTZ_BLOCK);
        }
        return g;
    }

    private Group desk(BlockPos p) {
        Group g = new Group().block(p, wood).block(p.above(), plant);
        if (this == LIBRARY) g.block(p, Blocks.BOOKSHELF);
        if (this == HEARTH) g.block(p, Blocks.CRAFTING_TABLE);
        return g;
    }

    /** A small themed feature fits on the short west wall, even in the starter cabin. */
    private Group nook(BlockPos p) {
        Group g = new Group();
        switch (this) {
            case HEARTH -> {
                g.put(p, Blocks.FURNACE.defaultBlockState().setValue(
                        net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.EAST));
                g.block(p.above(), Blocks.BRICKS).block(p.above(2), Blocks.LANTERN);
            }
            case GARDEN -> g.block(p, Blocks.STRIPPED_BIRCH_LOG).block(p.above(), Blocks.POTTED_PINK_TULIP);
            case LIBRARY -> g.block(p, Blocks.BOOKSHELF).block(p.above(), Blocks.BOOKSHELF)
                    .block(p.above(2), Blocks.BOOKSHELF).block(p.above(3), Blocks.POTTED_FERN);
            case PALACE -> g.block(p, Blocks.QUARTZ_PILLAR).block(p.above(), Blocks.CHISELED_QUARTZ_BLOCK)
                    .block(p.above(2), Blocks.SEA_LANTERN).block(p.above(3), Blocks.QUARTZ_SLAB);
        }
        return g;
    }

    /** A freestanding feature at the end of the main aisle. Keep the whole span or skip it, including its supports. */
    private Group feature(BlockPos p) {
        Group g = new Group();
        for (int side : new int[]{-1, 1}) {
            BlockPos end = p.offset(side * 2, 0, 0), inner = p.offset(side, 0, 0);
            switch (this) {
                case HEARTH -> {
                    g.block(end, Blocks.BARREL).block(end.above(), Blocks.LANTERN)
                            .block(inner, Blocks.BRICKS).block(inner.above(), Blocks.BRICK_SLAB);
                }
                case GARDEN -> {
                    g.block(end, wood).block(end.above(), Blocks.BIRCH_FENCE).block(end.above(2), Blocks.BIRCH_FENCE);
                    g.put(end.above(3), Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
                    g.block(inner.above(3), Blocks.BIRCH_SLAB);
                    g.seat(inner, chair, side == 1 ? Direction.EAST : Direction.WEST);
                }
                case LIBRARY -> {
                    for (int i = 0; i < 3; i++) g.block(end.above(i), Blocks.BOOKSHELF);
                    g.block(end.above(3), Blocks.DARK_OAK_SLAB).block(inner, Blocks.BOOKSHELF)
                            .block(inner.above(), Blocks.BOOKSHELF).block(inner.above(2), Blocks.LANTERN);
                }
                case PALACE -> {
                    g.block(end, Blocks.CHISELED_QUARTZ_BLOCK).block(end.above(), Blocks.QUARTZ_PILLAR)
                            .block(end.above(2), Blocks.QUARTZ_PILLAR).block(end.above(3), Blocks.SEA_LANTERN)
                            .block(end.above(4), Blocks.CHISELED_QUARTZ_BLOCK).block(inner.above(4), wood)
                            .block(inner.above(3), Blocks.QUARTZ_SLAB);
                }
            }
        }
        switch (this) {
            case HEARTH -> {
                g.put(p, Blocks.FURNACE.defaultBlockState().setValue(
                        net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH));
                g.block(p.above(), Blocks.BRICKS).block(p.above(2), Blocks.BRICK_WALL).block(p.above(3), Blocks.LANTERN);
            }
            case GARDEN -> g.block(p, wood).block(p.above(), plant).block(p.above(3), Blocks.BIRCH_SLAB);
            case LIBRARY -> g.block(p, Blocks.LECTERN);
            case PALACE -> g.block(p.above(4), Blocks.SEA_LANTERN).block(p.above(5), Blocks.QUARTZ_SLAB);
        }
        return g;
    }

    private Group rug(BlockPos p, int width, int depth) {
        Group g = new Group();
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
            boolean corner = (x == 0 || x == width - 1) && (z == 0 || z == depth - 1);
            boolean border = width >= 5 && depth >= 4 && (x == 0 || x == width - 1 || z == 0 || z == depth - 1);
            boolean trim = border || (width + depth > 4 && corner);
            g.block(p.offset(x, 0, z), trim ? (this == PALACE ? Blocks.YELLOW_CARPET : Blocks.WHITE_CARPET) : carpet);
        }
        return g;
    }

    /** Anchor the sleeping area north, reading bench east and work areas south, keeping the lift aisle clear. */
    private List<Group> groups(CabinState.Cabin cabin) {
        BlockPos c = cabin.plot().centre();
        int h = cabin.tier().half();
        List<Group> groups = new ArrayList<>();
        groups.add(nook(c.offset(-h, 0, -1)));
        if (h >= 6) groups.add(feature(c.offset(0, 0, -h + 4)));
        groups.add(bedside(c.offset(h, 0, -h)));
        groups.add(desk(c.offset(h - 1, 0, -h)));
        groups.add(cabinet(c.offset(-h, 0, -h)));
        groups.add(desk(c.offset(-h + 1, 0, -h)));
        groups.add(new Group().seat(c.offset(h, 0, 0), chair, Direction.EAST)
                .seat(c.offset(h, 0, 1), chair, Direction.EAST));
        groups.add(cabinet(c.offset(h, 0, 2)));
        groups.add(desk(c.offset(-h, 0, h)));
        groups.add(new Group().seat(c.offset(-h + 1, 0, h), chair, Direction.SOUTH));
        groups.add(cabinet(c.offset(h, 0, h)));
        groups.add(new Group().block(c.offset(h - 1, 0, h), wood).block(c.offset(h - 1, 1, h), Blocks.LANTERN));
        groups.add(rug(c.offset(-h + 1, 0, 0), h - 1, 2));
        // Long walls gain matching bays, then central seating islands at T4 and T5.
        if (h >= 4) {
            groups.add(cabinet(c.offset(-h, 0, h - 1)));
            groups.add(new Group().block(c.offset(-h, 0, 0), Blocks.BARREL).block(c.offset(-h, 1, 0), Blocks.LANTERN));
            groups.add(rug(c.offset(1, 0, 2), h - 1, h - 2));
        }
        if (h >= 6) {
            for (int x = -h + 3; x <= h - 3; x += 3) {
                groups.add(cabinet(c.offset(x, 0, -h)));
                groups.add(desk(c.offset(x + 1, 0, -h)));
            }
            for (int side : new int[]{-1, 1}) {
                groups.add(cabinet(c.offset(side * h, 0, -h + 3)));
                groups.add(desk(c.offset(side * h, 0, h - 3)));
                groups.add(rug(c.offset(side < 0 ? -h + 1 : 1, 0, -h + 2), h - 1, 2));
            }
        }
        if (h >= 8) {
            for (int z = -h + 5; z <= h - 3; z += 5) {
                if (z == 0 || z == 1) continue;
                groups.add(new Group().seat(c.offset(-h + 2, 0, z), chair, Direction.WEST)
                        .block(c.offset(-h + 3, 0, z), wood).block(c.offset(-h + 3, 1, z), plant)
                        .seat(c.offset(-h + 4, 0, z), chair, Direction.EAST));
            }
        }
        if (h >= 6) {
            // A pair of south-wall alcoves with a desk and a different display for each layout.
            for (int side : new int[]{-1, 1}) {
                for (int n = 2; n < h - 1; n += 3) {
                    BlockPos p = c.offset(side * n, 0, h);
                    Group bay = cabinet(p);
                    BlockPos shelf = p.offset(side, 0, 0);
                    bay.block(shelf, wood).block(shelf.above(), plant);
                    if (this == LIBRARY) bay.block(shelf.above(2), Blocks.BOOKSHELF);
                    if (this == PALACE) bay.block(shelf.above(3), Blocks.QUARTZ_SLAB);
                    if (this == GARDEN) bay.put(p.above(2), Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
                    groups.add(bay);
                }
            }
        }
        if (h >= 8) {
            for (int x = 2; x <= h - 3; x += 4) {
                Group table = new Group().seat(c.offset(x, 0, -2), chair, Direction.NORTH)
                        .seat(c.offset(x, 0, 0), chair, Direction.SOUTH);
                BlockPos top = c.offset(x, 0, -1);
                table.block(top, wood).block(top.above(), this == HEARTH ? Blocks.LANTERN : plant);
                table.block(top.east(), wood).block(top.east().above(), Blocks.LANTERN);
                groups.add(table);
            }
        }
        return groups;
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
        else plan.placements.forEach((pos, block) -> player.serverLevel().setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        return Optional.empty();
    }
}
