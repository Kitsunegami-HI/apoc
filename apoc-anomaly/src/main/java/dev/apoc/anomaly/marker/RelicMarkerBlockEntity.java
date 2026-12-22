package dev.apoc.anomaly.marker;

import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.relic.LyingRelic;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Brings a relic of a building, hanging in the air over it ({@link LyingRelic}) until someone takes it; another may be
 * there after the map has refreshed. Its data, all optional:
 * <ul>
 * <li>{@code loot}: the loot table drawn from, {@value #RELICS} without it; the first thing it gives is what there is;
 * <li>{@code chance}: that there is one at all, 1 without it.
 * </ul>
 * {@code epoch} and {@code there} are its own.
 */
public class RelicMarkerBlockEntity extends MarkerBlockEntity {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String RELICS = "apoc_anomaly:relics";

    private ResourceLocation loot = ResourceLocation.parse(RELICS);
    private float chance = 1;
    private ItemStack there = ItemStack.EMPTY;
    private @Nullable LyingRelic one;

    public RelicMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(Markers.RELIC_ENTITY.get(), pos, state);
    }

    /** What hangs there, if it is there. */
    public @Nullable LyingRelic one() {
        return one == null || one.isRemoved() ? null : one;
    }

    /** Someone has it. */
    public void taken() {
        there = ItemStack.EMPTY;
        one = null;
        setChanged();
    }

    @Override
    protected void redraw(ServerLevel level) {
        if (one != null) one.leave();
        one = null;
        there = ItemStack.EMPTY;
        if (level.getRandom().nextFloat() >= chance) return;
        LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, loot));
        if (table == LootTable.EMPTY) LOG.warn("The relic marker at {} draws from {}, which there is none of", worldPosition, loot);
        List<ItemStack> drawn = table.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition)).create(LootContextParamSets.CHEST));
        there = drawn.stream().filter(s -> !s.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
    }

    @Override
    protected void keep(ServerLevel level) {
        if (there.isEmpty() || one != null && !one.isRemoved()) return;
        one = LyingRelic.of(level, Vec3.atBottomCenterOf(worldPosition).add(0, 0.35, 0), there.copy(), this);
        level.addFreshEntity(one);
    }

    /** As {@link AnomalyMarkerBlockEntity#setRemoved}. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (one != null) one.leave();
        one = null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!loot.toString().equals(RELICS)) tag.putString("loot", loot.toString());
        if (chance != 1) tag.putFloat("chance", chance);
        if (!there.isEmpty()) tag.put("there", there.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ResourceLocation from = tag.contains("loot", Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString("loot")) : null;
        loot = from == null ? ApocAnomaly.id("relics") : from;
        chance = tag.contains("chance", Tag.TAG_ANY_NUMERIC) ? tag.getFloat("chance") : 1;
        there = tag.contains("there") ? ItemStack.parseOptional(registries, tag.getCompound("there")) : ItemStack.EMPTY;
    }
}
