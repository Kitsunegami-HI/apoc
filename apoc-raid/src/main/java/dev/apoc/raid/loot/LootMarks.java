package dev.apoc.raid.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.raid.RaidConfig;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * What whoever put a container there marked it with (design doc, raid: the marks), the data component
 * {@code apoc_raid:loot}: on the container's item, carried into the block placed with it (vanilla keeps an item's
 * components in the block entity), and so in the block entity's NBT as {@code components: {"apoc_raid:loot": {...}}},
 * which structure templates, saves and {@code /clone} keep.
 *
 * @param base its budget's base, 10-50 ({@link #LEAST}-{@link #MOST}, clamped as it is read); absent: the config's
 *             {@code lootBudget}
 * @param lock the lock it is behind, for its budget and prizes; absent: whatever apoc-facility's {@link LockQuery} says
 */
public record LootMarks(Optional<Integer> base, Optional<Lock> lock) {
    /** The least and most a base may be. */
    public static final int LEAST = 10, MOST = 50;
    /** No marks: the base from the config, the lock from the place. */
    public static final LootMarks NONE = new LootMarks(Optional.empty(), Optional.empty());

    /**
     * A lock as marked: one category ({@code apoc_facility:bunker_core}), or none at all ({@code "none"}) where the
     * place has one.
     */
    public record Lock(Optional<ResourceLocation> category) {
        public static final String NONE_NAME = "none";
        public static final Lock NONE = new Lock(Optional.empty());

        public static final Codec<Lock> CODEC = Codec.STRING.comapFlatMap(Lock::parse, Lock::toString);

        public static DataResult<Lock> parse(String name) {
            if (name.equals(NONE_NAME)) return DataResult.success(NONE);
            return ResourceLocation.read(name).map(id -> new Lock(Optional.of(id)));
        }

        public static Lock of(ResourceLocation category) {
            return new Lock(Optional.of(category));
        }

        /** The categories it stands for: its own, or none. */
        public Set<ResourceLocation> categories() {
            return category.map(Set::of).orElse(Set.of());
        }

        @Override
        public String toString() {
            return category.map(ResourceLocation::toString).orElse(NONE_NAME);
        }
    }

    public static final Codec<LootMarks> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("base").forGetter(LootMarks::base),
            Lock.CODEC.optionalFieldOf("lock").forGetter(LootMarks::lock)
    ).apply(i, LootMarks::new));

    public static final StreamCodec<ByteBuf, LootMarks> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), LootMarks::base,
            ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8.map(s -> Lock.parse(s).result().orElse(Lock.NONE), Lock::toString)), LootMarks::lock,
            LootMarks::new);

    public LootMarks {
        base = base.map(LootMarks::clamp);
    }

    public static int clamp(int base) {
        return Math.clamp(base, LEAST, MOST);
    }

    public boolean isEmpty() {
        return base.isEmpty() && lock.isEmpty();
    }

    /** The budget's base: as marked, or the config's {@code lootBudget}. */
    public double budgetBase() {
        return base.map(b -> (double) b).orElseGet(RaidConfig::lootBudget);
    }

    /** The categories of the locks round {@code pos}: as marked, or as apoc-facility says. */
    public Set<ResourceLocation> locks(ServerLevel level, BlockPos pos) {
        return lock.map(Lock::categories).orElseGet(() -> LootByValue.lockQuery().locksRound(level, pos));
    }

    /**
     * The marks as builders read them ({@code apoc_raid.loot_marks}): the base, or the config's said to be the default;
     * the lock, or the best of those round {@code pos} said to be found by itself.
     */
    public Component describe(ServerLevel level, BlockPos pos) {
        Component shownBase = base.isPresent() ? Component.literal(String.valueOf(base.get()))
                : Component.translatable("apoc_raid.loot_marks.default", number(RaidConfig.lootBudget()));
        Component shownLock = lock.isPresent() ? lockName(lock.get().category())
                : Component.translatable("apoc_raid.loot_marks.auto", lockName(LootValues.best(LootByValue.lockQuery().locksRound(level, pos))));
        return Component.translatable("apoc_raid.loot_marks", shownBase, shownLock);
    }

    /** A lock category's name ({@code apoc_raid.lock.<namespace>.<path>}, else its id); “无” for none. */
    public static Component lockName(Optional<ResourceLocation> category) {
        return category.map(id -> (Component) Component.translatableWithFallback("apoc_raid.lock." + id.getNamespace() + "." + id.getPath().replace('/', '.'),
                id.toString())).orElseGet(() -> Component.translatable("apoc_raid.loot_marks.none"));
    }

    /** {@code value} as people write it: no decimals for a whole number, else up to two. */
    public static String number(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9) return String.valueOf((long) value);
        return new java.math.BigDecimal(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** What {@code entity} is marked with; none for no block entity. */
    public static LootMarks of(@Nullable BlockEntity entity) {
        if (entity == null) return NONE;
        LootMarks marks = entity.components().get(Loot.MARKS.get());
        return marks == null ? NONE : marks;
    }

    /** The marks of the first of the block entities at {@code blocks} that has any; none if none has. */
    public static LootMarks first(BlockGetter level, List<BlockPos> blocks) {
        for (BlockPos pos : blocks) {
            LootMarks marks = of(level.getBlockEntity(pos));
            if (!marks.isEmpty()) return marks;
        }
        return NONE;
    }

    /** Marks {@code entity} with {@code marks}, or takes its marks off for none; the rest of what it keeps stays. */
    public static void set(BlockEntity entity, LootMarks marks) {
        DataComponentMap rest = entity.components().filter(type -> type != Loot.MARKS.get());
        entity.setComponents(marks.isEmpty() ? rest : DataComponentMap.builder().addAll(rest).set(Loot.MARKS.get(), marks).build());
        entity.setChanged();
        if (entity.getLevel() != null && !entity.getLevel().isClientSide) {
            entity.getLevel().sendBlockUpdated(entity.getBlockPos(), entity.getBlockState(), entity.getBlockState(), 3);
        }
    }
}
