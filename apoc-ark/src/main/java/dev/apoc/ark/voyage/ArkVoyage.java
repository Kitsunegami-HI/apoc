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
 * only by apoc-ark: the anchor it last moored at and when, the voyage under way if there is one and the fuel it burns as
 * it sets off, the vote on the next one if one is running, and the fuel in the ark's tank.
 *
 * <p>All but the tank stand on the config they were made under ({@code [ark] surface} and {@code [ark] anchor}): the
 * ark is where it last moored only while those stay as they were. Changing either in the config puts the ark back where
 * the config says, and drops a voyage under way and a vote. The fuel stays in the tank.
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
    /** The tick it last moored, or -1 if it never has (or the config has changed since). */
    private long mooredAt = -1;
    private @Nullable VoyagePlan plan;
    /** What the voyage under way burns as it sets off; 0 once paid, or for an operator's order. */
    private int fuelDue;
    private @Nullable VoyageVote vote;
    /** The number of the last vote proposed. */
    private int votes;
    /** The fuel in the tank. */
    private int fuel;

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

    /** The tick it last moored, under {@code ship}'s config; -1 if it never sailed, or the config has changed since. */
    public long mooredAt(ArkConfig.Ship ship) {
        return standsOn(ship) && moored != null ? mooredAt : -1;
    }

    /** What the voyage under way burns as it sets off: 0 once it has, and for an operator's order. */
    public int fuelDue() {
        return plan == null ? 0 : fuelDue;
    }

    /** The vote running on the next voyage, if any. */
    public Optional<VoyageVote> vote() {
        return Optional.ofNullable(vote);
    }

    /** A vote starts, changes (a ballot) or is over (null). */
    void vote(@Nullable VoyageVote next) {
        vote = next;
        setDirty();
    }

    /** The number the next vote proposed gets. */
    int nextVoteNumber() {
        setDirty();
        return ++votes;
    }

    /** For the GameTests and the scenes: {@code vote} runs, as if proposed; null ends it, uncounted. */
    public void voteForTests(@Nullable VoyageVote next) {
        vote(next);
    }

    /** The fuel in the ark's tank. */
    public int fuel() {
        return fuel;
    }

    /** Puts {@code amount} more in the tank (as much as fits in a number); what it holds now. */
    public int addFuel(int amount) {
        fuel = (int) Math.min(Integer.MAX_VALUE, (long) fuel + Math.max(0, amount));
        setDirty();
        return fuel;
    }

    /** Sets what the tank holds: for an operator, and the GameTests. */
    public void setFuel(int amount) {
        fuel = Math.max(0, amount);
        setDirty();
    }

    /** The voyage under way sets off: it burns what it is due from the tank (all there is, if that is less). What it burnt. */
    int payFuel() {
        int paid = Math.min(fuel, fuelDue());
        fuel -= paid;
        fuelDue = 0;
        setDirty();
        return paid;
    }

    /** Whether anything is kept that the config no longer stands under: a voyage, or where it moored. */
    public boolean staleFor(ArkConfig.Ship ship) {
        return base != null && !standsOn(ship) && (plan != null || moored != null);
    }

    /**
     * Sets off on {@code voyage}, under {@code ship}'s config, from wherever it is moored; it burns {@code fuel} from the
     * tank as it sets off.
     */
    void start(ArkConfig.Ship ship, VoyagePlan voyage, int fuel) {
        if (!standsOn(ship)) {
            moored = null;
            mooredAt = -1;
        }
        base = Base.of(ship);
        plan = voyage;
        fuelDue = Math.max(0, fuel);
        setDirty();
    }

    /** The voyage changes (it starts spiralling in). */
    void update(VoyagePlan voyage) {
        plan = voyage;
        setDirty();
    }

    /** The voyage is called off: it stays where it was, and burns nothing. */
    void cancel() {
        plan = null;
        fuelDue = 0;
        setDirty();
    }

    /** The voyage is over: moored at its end, at tick {@code now}. */
    void moor(VoyagePlan voyage, long now) {
        moored = new ColumnPos(voyage.toX(), voyage.toZ());
        mooredAt = now;
        plan = null;
        fuelDue = 0;
        setDirty();
    }

    /** Forgets everything but the fuel in the tank: the ark is where the config says again. */
    public void forget() {
        base = null;
        moored = null;
        mooredAt = -1;
        plan = null;
        fuelDue = 0;
        vote = null;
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
        tag.putInt("fuel", fuel);
        tag.putInt("votes", votes);
        if (vote != null) tag.put("vote", vote.save());
        if (base == null) return tag;
        CompoundTag b = new CompoundTag();
        b.putString("surface", base.surface().location().toString());
        base.anchor().ifPresent(a -> b.putIntArray("anchor", new int[] {a.x(), a.z()}));
        tag.put("base", b);
        if (moored != null) {
            tag.putIntArray("moored", new int[] {moored.x(), moored.z()});
            tag.putLong("moored_at", mooredAt);
        }
        if (plan != null) {
            tag.put("voyage", plan.save());
            tag.putInt("fuel_due", fuelDue);
        }
        return tag;
    }

    public static ArkVoyage load(CompoundTag tag, HolderLookup.Provider registries) {
        ArkVoyage voyage = new ArkVoyage();
        voyage.fuel = Math.max(0, tag.getInt("fuel"));
        voyage.votes = tag.getInt("votes");
        if (tag.contains("vote")) voyage.vote = VoyageVote.load(tag.getCompound("vote"));
        CompoundTag b = tag.getCompound("base");
        ResourceLocation surface = ResourceLocation.tryParse(b.getString("surface"));
        if (surface == null || b.getString("surface").isEmpty()) return voyage;
        int[] anchor = b.getIntArray("anchor");
        voyage.base = new Base(ResourceKey.create(Registries.DIMENSION, surface),
                anchor.length == 2 ? Optional.of(new ColumnPos(anchor[0], anchor[1])) : Optional.empty());
        int[] moored = tag.getIntArray("moored");
        if (moored.length == 2) {
            voyage.moored = new ColumnPos(moored[0], moored[1]);
            // Moored before the stay was kept (#345's worlds): as if long ago.
            voyage.mooredAt = tag.contains("moored_at") ? tag.getLong("moored_at") : -1;
        }
        if (tag.contains("voyage")) {
            voyage.plan = VoyagePlan.load(tag.getCompound("voyage"));
            voyage.fuelDue = Math.max(0, tag.getInt("fuel_due"));
        }
        return voyage;
    }
}
