package dev.apoc.trade.point;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The trade points operators placed with {@code /apoc_trade}: a block position (in a dimension) bound to what opens when
 * a player uses that block. Kept with the world ({@code data/apoc_trade_points.dat} beside the overworld). The binding
 * belongs to the position, not to the block: whatever block stands there opens it, and an empty position opens nothing.
 */
public final class TradePoints extends SavedData {
    private static final String NAME = "apoc_trade_points";
    private static final Factory<TradePoints> FACTORY = new Factory<>(TradePoints::new, TradePoints::load, null);

    public enum Kind implements StringRepresentable {
        /** Buys what players bring for scrap prices; {@link Point#id()} names a recycler profile. */
        RECYCLER("recycler"),
        /** Sells a shelf's offers; {@link Point#id()} names the shelf. */
        SHELF("shelf");

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        static Optional<Kind> byName(String name) {
            for (Kind k : values()) {
                if (k.name.equals(name)) return Optional.of(k);
            }
            return Optional.empty();
        }
    }

    /** What a position opens: a kind of point and the data entry it uses. */
    public record Point(Kind kind, ResourceLocation id) {}

    private final Map<GlobalPos, Point> points = new LinkedHashMap<>();

    public static TradePoints get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Optional<Point> at(GlobalPos pos) {
        return Optional.ofNullable(points.get(pos));
    }

    /** @return what was bound there before, if anything */
    public Optional<Point> set(GlobalPos pos, Point point) {
        Point was = points.put(pos, point);
        setDirty();
        return Optional.ofNullable(was);
    }

    /** @return what was bound there, if anything */
    public Optional<Point> remove(GlobalPos pos) {
        Point was = points.remove(pos);
        if (was != null) setDirty();
        return Optional.ofNullable(was);
    }

    public Map<GlobalPos, Point> all() {
        return Collections.unmodifiableMap(points);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        points.forEach((pos, point) -> {
            CompoundTag t = new CompoundTag();
            t.putString("dimension", pos.dimension().location().toString());
            t.putInt("x", pos.pos().getX());
            t.putInt("y", pos.pos().getY());
            t.putInt("z", pos.pos().getZ());
            t.putString("kind", point.kind().getSerializedName());
            t.putString("id", point.id().toString());
            list.add(t);
        });
        tag.put("points", list);
        return tag;
    }

    public static TradePoints load(CompoundTag tag, HolderLookup.Provider registries) {
        TradePoints data = new TradePoints();
        for (Tag e : tag.getList("points", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) e;
            ResourceLocation dimension = ResourceLocation.tryParse(t.getString("dimension"));
            ResourceLocation id = ResourceLocation.tryParse(t.getString("id"));
            Optional<Kind> kind = Kind.byName(t.getString("kind"));
            // An entry this version cannot read (edited by hand, or a kind from a newer apoc-trade) is skipped, not fatal.
            if (dimension == null || id == null || kind.isEmpty()) continue;
            GlobalPos pos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension),
                    new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z")));
            data.points.put(pos, new Point(kind.get(), id));
        }
        return data;
    }
}
