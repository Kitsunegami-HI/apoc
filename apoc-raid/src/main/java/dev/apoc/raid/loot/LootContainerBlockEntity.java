package dev.apoc.raid.loot;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.Searchable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * A loot container (design doc: apoc-raid, noise and looting). It never ticks and nothing scans for it: its loot is
 * rolled when a player opens it, by its kind's loot table ({@link ContainerType}), against the region it stands in
 * (tier, miasma, depletion and surge through {@code apoc_raid:region} conditions; depletion also leaves items out), and
 * rolled again on the first opening after the region's epoch changed. Each roll adds to the region's depletion
 * ({@link RegionImpactEvent}) by the value of what it gave.
 *
 * <p>Things only come out. As a {@link Container}, for hoppers, comparators and anything else that reads containers,
 * it holds only what has been searched: the rest reads as empty, and nothing can be put in. It cannot be mined in
 * survival; an explosion breaks it, and each stack inside comes out only by a small chance; removed by an admin, it
 * drops only the searched items. The client learns its kind alone, never its contents.
 */
public class LootContainerBlockEntity extends BlockEntity implements Container, Searchable {
    private static final Logger LOG = LogUtils.getLogger();
    /** The cause of the depletion a roll adds. */
    public static final ResourceLocation DEPLETION_CAUSE = ApocRaid.id("loot_container");
    private static final Set<ResourceLocation> WARNED = new HashSet<>();

    private ResourceLocation type = ContainerTypes.DEFAULT;
    private boolean rolled;
    private long rolledEpoch;
    private final SearchState search = new SearchState();

    public LootContainerBlockEntity(BlockPos pos, BlockState state) {
        super(Loot.BLOCK_ENTITY.get(), pos, state);
    }

    public ResourceLocation type() {
        return type;
    }

    public void setType(ResourceLocation type) {
        this.type = type;
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Whether it has been rolled at all. */
    public boolean rolled() {
        return rolled;
    }

    @Override
    public SearchState search() {
        return search;
    }

    /** Rolls if it must, then opens it for {@code player}. */
    public void open(ServerPlayer player) {
        prepare(Regions.forLoot(player.serverLevel(), worldPosition), player);
        SearchMenu.open(player, this, ContainerType.name(type));
    }

    /**
     * Rolls the loot if it has never been rolled or was rolled in another epoch of {@code region}.
     *
     * @param opener who opens it, for luck and loot conditions on the player; may be null
     * @return whether it rolled
     */
    public boolean prepare(RegionQuery.Info region, @Nullable ServerPlayer opener) {
        if (rolled && rolledEpoch == region.epoch()) return false;
        return roll(region, opener);
    }

    /** Rolls; false (and empty, not counted as rolled, so the next opening tries again) when its kind is unknown. */
    private boolean roll(RegionQuery.Info region, @Nullable ServerPlayer opener) {
        if (!(level instanceof ServerLevel serverLevel)) return false;
        ContainerType kind = ContainerTypes.get(type).orElse(null);
        if (kind == null) {
            if (WARNED.add(type)) LOG.warn("Loot container at {} is of kind {}, which no data pack defines; it stays empty until one does", worldPosition, type);
            search.fill(List.of(), 1);
            rolled = false;
            searchChanged();
            return false;
        } else {
            search.fill(roll(serverLevel, worldPosition, kind, kind.rows(), region, opener, marks()), kind.searchTime());
        }
        rolled = true;
        rolledEpoch = region.epoch();
        searchChanged();
        return true;
    }

    /** What the container is marked with ({@link LootMarks}): the first of its blocks that is, its own first. */
    public LootMarks marks() {
        if (level == null || !(getBlockState().getBlock() instanceof SearchContainerBlock block)) return LootMarks.of(this);
        return LootMarks.first(level, block.blocksOf(level, worldPosition, getBlockState()));
    }

    /**
     * Whether {@code player} has nothing left to search in it: it was rolled in {@code region}'s epoch, and every slot is
     * one they see into. Opening it then would not roll it again.
     */
    public boolean searchedBy(Player player, RegionQuery.Info region) {
        return rolled && rolledEpoch == region.epoch() && search.searchedFor(player);
    }

    /** {@link #roll(ServerLevel, BlockPos, ContainerType, int, RegionQuery.Info, ServerPlayer, LootMarks)} unmarked. */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, ContainerType kind, int rows, RegionQuery.Info region,
                                       @Nullable ServerPlayer opener) {
        return roll(level, pos, kind, rows, region, opener, LootMarks.NONE);
    }

    /**
     * Rolls what a container of {@code kind}, of {@code rows} rows, marked {@code marks}, holds at {@code pos}: what its
     * budget buys ({@link LootByValue}) and its loot table, against {@code region}. Depletion leaves some of it out, and
     * what it gave adds to the region's depletion ({@link RegionImpactEvent}). Also for blocks of other mods made
     * searchable.
     */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, ContainerType kind, int rows, RegionQuery.Info region,
                                       @Nullable ServerPlayer opener, LootMarks marks) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(kind.lootTable());
        LootParams.Builder params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos));
        if (opener != null) params.withParameter(LootContextParams.THIS_ENTITY, opener).withLuck(opener.getLuck());
        SimpleContainer box = new SimpleContainer(rows * 9);
        long seed = level.getRandom().nextLong();
        RegionLootCondition.during(region, () -> {
            table.fill(box, params.create(LootContextParamSets.CHEST), seed);
            return null;
        });
        List<Integer> free = new ArrayList<>(IntStream.range(0, box.getContainerSize()).filter(slot -> box.getItem(slot).isEmpty()).boxed().toList());
        for (ItemStack bought : LootByValue.roll(level, pos, kind, region.tier(), marks, level.getRandom())) {
            if (!free.isEmpty()) box.setItem(free.remove(level.getRandom().nextInt(free.size())), bought);
        }
        float loss = region.depletion() / 100f * (float) RaidConfig.depletionLoss();
        List<ItemStack> contents = new ArrayList<>(box.getContainerSize());
        int value = 0;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (!stack.isEmpty() && level.getRandom().nextFloat() < loss) stack = ItemStack.EMPTY;
            if (!stack.isEmpty()) value += Quality.of(stack).value();
            contents.add(stack);
        }
        double depletion = value * RaidConfig.depletionPerValue();
        if (depletion > 0) RegionImpactEvent.post(level, RegionPos.of(pos), (float) depletion, 0, DEPLETION_CAUSE);
        return contents;
    }

    /** Blown up: each stack inside, searched or not, drops by {@code explosionDropChance}; the rest is gone. */
    void blowUp(RandomSource random) {
        double chance = RaidConfig.explosionDropChance();
        for (int i = 0; i < search.size(); i++) {
            ItemStack stack = search.item(i);
            if (!stack.isEmpty() && random.nextDouble() < chance) Block.popResource(level, worldPosition, stack.copy());
        }
        search.clear();
        searchChanged();
    }

    /**
     * What the client gets: the kind (for the name, and creative pick-block) and what the block entity keeps of its item
     * (its loot marks, so a creative pick-block with ctrl takes them along); never the contents.
     */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("type", type.toString());
        DataComponentMap.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), components()).result()
                .ifPresent(components -> tag.put("components", components));
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void searchChanged() {
        setChanged();
        if (level != null) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("type", type.toString());
        if (rolled) {
            tag.putLong("epoch", rolledEpoch);
            search.save(tag, registries);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ResourceLocation read = ResourceLocation.tryParse(tag.getString("type"));
        type = read == null ? ContainerTypes.DEFAULT : read;
        rolled = tag.contains("epoch");
        rolledEpoch = tag.getLong("epoch");
        // A crate's other blocks hold no loot: one made from a main block's data (a mirrored structure) forgets it.
        BlockState state = getBlockState();
        if (state.getBlock() instanceof LargeContainerBlock && state.getValue(LargeContainerBlock.PART) != 0) rolled = false;
        if (rolled) search.load(tag, registries);
        else search.fill(List.of(), 1);
    }

    // Container: the world's view, which holds only what has been searched.

    @Override
    public int getContainerSize() {
        return search.size();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < search.size(); i++) {
            if (!getItem(i).isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < search.size() && search.revealed(slot) ? search.item(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = getItem(slot);
        if (stack.isEmpty() || amount <= 0) return ItemStack.EMPTY;
        ItemStack taken = stack.split(amount);
        searchChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = getItem(slot);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        search.setItem(slot, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= search.size() || !search.revealed(slot)) return;
        search.setItem(slot, stack);
        searchChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return false;
    }

    @Override
    public boolean canTakeItem(Container target, int slot, ItemStack stack) {
        return slot >= 0 && slot < search.size() && search.revealed(slot);
    }

    @Override
    public void clearContent() {
        search.clear();
        searchChanged();
    }
}
