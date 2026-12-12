package dev.apoc.ark.voyage;

import dev.apoc.ark.ArkConfig;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Where the ark has sailed to, kept with the world ({@code data/apoc_ark_voyage.dat} beside the overworld) and written
 * only by apoc-ark: the anchor it last moored at, and the voyage under way if there is one.
 *
 * <p>Both stand on the config they were made under ({@code [ark] surface} and {@code [ark] anchor}): the ark is where it
 * last moored only while those stay as they were. Changing either in the config puts the ark back where the config
 * says, and drops a voyage under way.
 */
public final class ArkVoyage extends SavedData {
    private static final String NAME = "apoc_ark_voyage";
    private static final Factory<ArkVoyage> FACTORY = new Factory<>(ArkVoyage::new, ArkVoyage::load, null);

    /** The config the rest stands on: the surface and {@code [ark] anchor} (empty for the world spawn). */
    public record Base(ResourceKey<Level> surface, Optional<ColumnPos> anchor) {
        public static Base of(ArkConfig.Ship ship) {
            return new Base(ship.surface(), ship.anchor());
        }
    }

    private @Nullable Base base;
    private @Nullable ColumnPos moored;
    private @Nullable VoyagePlan plan;

    public static ArkVoyage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Whether what is kept stands on {@code ship}'s config. */
    public boolean standsOn(ArkConfig.Ship ship) {
        return base != null && base.equals(Base.of(ship));
    }

    /** Where the ark last moored, under {@code ship}'s config; empty if it never sailed, or the config has changed since. */
    public Optional<ColumnPos> moored(ArkConfig.Ship ship) {
        return standsOn(ship) ? Optional.ofNullable(moored) : Optional.empty();
    }

    /** The voyage under way, under {@code ship}'s config. */
    public Optional<VoyagePlan> plan(ArkConfig.Ship ship) {
        return standsOn(ship) ? Optional.ofNullable(plan) : Optional.empty();
    }

    /** Whether anything is kept that the config no longer stands under: a voyage, or where it moored. */
    public boolean staleFor(ArkConfig.Ship ship) {
        return base != null && !standsOn(ship) && (plan != null || moored != null);
    }

    /** Sets off on {@code voyage}, under {@code ship}'s config, from wherever it is moored. */
    void start(ArkConfig.Ship ship, VoyagePlan voyage) {
        if (!standsOn(ship)) moored = null;
        base = Base.of(ship);
        plan = voyage;
        setDirty();
    }

    /** The voyage changes (it starts spiralling in). */
    void update(VoyagePlan voyage) {
        plan = voyage;
        setDirty();
    }

    /** The voyage is called off: it stays where it was. */
    void cancel() {
        plan = null;
        setDirty();
    }

    /** The voyage is over: moored at its end. */
    void moor(VoyagePlan voyage) {
        moored = new ColumnPos(voyage.toX(), voyage.toZ());
        plan = null;
        setDirty();
    }

    /** Forgets everything: the ark is where the config says again. */
    public void forget() {
        base = null;
        moored = null;
        plan = null;
        setDirty();
    }

    /** For the GameTests: the world's voyage data saved and read back in its place, as a restart does; what was read. */
    public static ArkVoyage reloadForTests(MinecraftServer server) {
        ArkVoyage loaded = load(get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        server.overworld().getDataStorage().set(NAME, loaded);
        return loaded;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (base == null) return tag;
        CompoundTag b = new CompoundTag();
        b.putString("surface", base.surface().location().toString());
        base.anchor().ifPresent(a -> b.putIntArray("anchor", new int[] {a.x(), a.z()}));
        tag.put("base", b);
        if (moored != null) tag.putIntArray("moored", new int[] {moored.x(), moored.z()});
        if (plan != null) tag.put("voyage", plan.save());
        return tag;
    }

    public static ArkVoyage load(CompoundTag tag, HolderLookup.Provider registries) {
        ArkVoyage voyage = new ArkVoyage();
        CompoundTag b = tag.getCompound("base");
        ResourceLocation surface = ResourceLocation.tryParse(b.getString("surface"));
        if (surface == null || b.getString("surface").isEmpty()) return voyage;
        int[] anchor = b.getIntArray("anchor");
        voyage.base = new Base(ResourceKey.create(Registries.DIMENSION, surface),
                anchor.length == 2 ? Optional.of(new ColumnPos(anchor[0], anchor[1])) : Optional.empty());
        int[] moored = tag.getIntArray("moored");
        if (moored.length == 2) voyage.moored = new ColumnPos(moored[0], moored[1]);
        if (tag.contains("voyage")) voyage.plan = VoyagePlan.load(tag.getCompound("voyage"));
        return voyage;
    }
}
