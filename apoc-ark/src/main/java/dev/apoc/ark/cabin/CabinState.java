package dev.apoc.ark.cabin;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Who has which cabin: by player, the plot on the grid (fixed once given), the tier, the guest list, and when the cabin
 * was last kept loaded. Kept with the world ({@code data/apoc_ark_cabins.dat} beside the overworld) and written only by
 * apoc-ark. Guests change while the owner is online, but a cabin is looked up for others too (visitors, its plot), so it
 * is world data by UUID rather than an attachment of the owner's (design doc, "data ownership").
 */
public final class CabinState extends SavedData {
    private static final String NAME = "apoc_ark_cabins";
    private static final Factory<CabinState> FACTORY = new Factory<>(CabinState::new, CabinState::load, null);

    /** One player's cabin. */
    public static final class Cabin {
        public final Production ammunition = new Production(true);
        public final Production supplies = new Production(false);
        private final UUID owner;
        private String name;
        private final CabinPlot plot;
        private CabinTier tier;
        private final EnumSet<CabinLayout> layouts = EnumSet.noneOf(CabinLayout.class);

        public boolean knows(CabinLayout layout) {
            return !layout.premium || layouts.contains(layout);
        }

        private final EnumSet<CabinDesign> chosen = EnumSet.of(CabinDesign.SKY, CabinDesign.LINEN, CabinDesign.IVORY, CabinDesign.PARLOUR);
        private final EnumSet<CabinDesign> patterns = EnumSet.noneOf(CabinDesign.class);

        public CabinDesign bath() {
            return chosen.stream().filter(d -> d.bath()).findFirst().orElse(CabinDesign.PARLOUR);
        }

        public boolean selected(CabinDesign design) {
            return chosen.contains(design);
        }

        public boolean unlocked(CabinDesign design) {
            return !design.pattern || patterns.contains(design);
        }

        private void choose(CabinDesign design) {
            if (design.pattern) patterns.add(design);
            chosen.removeIf(d -> d.group == design.group);
            chosen.add(design);
        }
        /** Who the owner lets in, by id, with the name they had when added. */
        private final Map<UUID, String> guests = new LinkedHashMap<>();
        /** The game time the cabin was last kept loaded (its owner went offline); {@link #NEVER} before that ever happened. */
        private long lastSeen = NEVER;

        Cabin(UUID owner, String name, CabinPlot plot, CabinTier tier) {
            this.owner = owner;
            this.name = name;
            this.plot = plot;
            this.tier = tier;
        }

        public UUID owner() {
            return owner;
        }

        /** The owner's name, as they last used a lift. */
        public String name() {
            return name;
        }

        public CabinPlot plot() {
            return plot;
        }

        public CabinTier tier() {
            return tier;
        }

        public Map<UUID, String> guests() {
            return Collections.unmodifiableMap(guests);
        }

        public long lastSeen() {
            return lastSeen;
        }
    }

    /** {@link Cabin#lastSeen} before its owner has ever gone offline with it. */
    public static final long NEVER = Long.MIN_VALUE;
    /** The longest a guest list gets. */
    public static final int MAX_GUESTS = 64;

    private final Map<UUID, Cabin> cabins = new LinkedHashMap<>();
    private final Map<Integer, Cabin> byPlot = new HashMap<>();
    /** The plot the next cabin is given: plots are never given twice. */
    private int next;

    public static CabinState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code player}'s cabin, if they have been given one. */
    public Optional<Cabin> of(UUID player) {
        return Optional.ofNullable(cabins.get(player));
    }

    /** The cabin on {@code plot}, if it has been given. */
    public Optional<Cabin> on(CabinPlot plot) {
        return Optional.ofNullable(byPlot.get(plot.index()));
    }

    public Collection<Cabin> all() {
        return Collections.unmodifiableCollection(cabins.values());
    }

    /** The plot the next cabin is given. */
    public int nextPlot() {
        int n = next;
        while (byPlot.containsKey(n)) n++;
        return n;
    }

    /** Gives {@code player} the next free plot with a T1 cabin, or returns the one they have. */
    public Cabin give(UUID player, String name) {
        Cabin had = cabins.get(player);
        if (had != null) return had;
        while (byPlot.containsKey(next)) next++;
        Cabin cabin = new Cabin(player, name, new CabinPlot(next++), CabinTier.T1);
        cabins.put(player, cabin);
        byPlot.put(cabin.plot.index(), cabin);
        setDirty();
        return cabin;
    }

    /** Notes the name {@code cabin}'s owner goes by now. */
    public void rename(Cabin cabin, String name) {
        if (!cabin.name.equals(name)) {
            cabin.name = name;
            setDirty();
        }
    }

    void learn(Cabin cabin, CabinLayout layout) {
        cabin.layouts.add(layout);
        setDirty();
    }

    void choose(Cabin cabin, CabinDesign design) {
        cabin.choose(design);
        setDirty();
    }

    public void setTier(Cabin cabin, CabinTier tier) {
        cabin.tier = tier;
        setDirty();
    }

    /** Lets {@code guest} in; false if they were in already, are the owner, or the list is full ({@value #MAX_GUESTS}). */
    public boolean addGuest(Cabin cabin, UUID guest, String name) {
        if (guest.equals(cabin.owner) || cabin.guests.containsKey(guest) || cabin.guests.size() >= MAX_GUESTS) return false;
        cabin.guests.put(guest, name);
        setDirty();
        return true;
    }

    public boolean removeGuest(Cabin cabin, UUID guest) {
        if (cabin.guests.remove(guest) == null) return false;
        setDirty();
        return true;
    }

    /** Notes that {@code cabin} was kept loaded until game time {@code time}; {@link #NEVER} once nothing is owed. */
    public void seen(Cabin cabin, long time) {
        cabin.lastSeen = time;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Cabin cabin : cabins.values()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("owner", cabin.owner);
            c.putString("name", cabin.name);
            c.putInt("plot", cabin.plot.index());
            c.putInt("tier", cabin.tier.number());
            c.put("ammunition", cabin.ammunition.save());
            c.put("supplies", cabin.supplies.save());
            for (CabinLayout layout : cabin.layouts) c.putBoolean("layout_" + layout.id(), true);
            for (CabinDesign design : cabin.chosen) c.putString("style_" + design.group, design.id());
            for (CabinDesign design : cabin.patterns) c.putBoolean("pattern_" + design.id(), true);
            if (cabin.lastSeen != NEVER) c.putLong("last_seen", cabin.lastSeen);
            ListTag guests = new ListTag();
            cabin.guests.forEach((id, name) -> {
                CompoundTag g = new CompoundTag();
                g.putUUID("id", id);
                g.putString("name", name);
                guests.add(g);
            });
            c.put("guests", guests);
            list.add(c);
        }
        tag.put("cabins", list);
        tag.putInt("next", next);
        return tag;
    }

    public static CabinState load(CompoundTag tag, HolderLookup.Provider registries) {
        CabinState state = new CabinState();
        ListTag list = tag.getList("cabins", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            if (!c.hasUUID("owner")) continue;
            Cabin cabin = new Cabin(c.getUUID("owner"), c.getString("name"), new CabinPlot(Math.max(0, c.getInt("plot"))),
                    CabinTier.of(c.getInt("tier")).orElse(CabinTier.T1));
            cabin.ammunition.load(c.getCompound("ammunition"));
            cabin.supplies.load(c.getCompound("supplies"));
            for (CabinLayout layout : CabinLayout.values()) {
                if (layout.premium && c.getBoolean("layout_" + layout.id())) cabin.layouts.add(layout);
            }
            for (CabinDesign design : CabinDesign.values()) {
                if (design.pattern && c.getBoolean("pattern_" + design.id())) cabin.patterns.add(design);
                if (design.id().equals(c.getString("style_" + design.group))) cabin.choose(design);
            }
            cabin.lastSeen = c.contains("last_seen") ? c.getLong("last_seen") : NEVER;
            ListTag guests = c.getList("guests", Tag.TAG_COMPOUND);
            for (int j = 0; j < guests.size(); j++) {
                CompoundTag g = guests.getCompound(j);
                if (g.hasUUID("id")) cabin.guests.put(g.getUUID("id"), g.getString("name"));
            }
            // A plot is one player's: should a file name it twice, the first keeps it.
            if (state.byPlot.containsKey(cabin.plot.index()) || state.cabins.containsKey(cabin.owner)) continue;
            state.cabins.put(cabin.owner, cabin);
            state.byPlot.put(cabin.plot.index(), cabin);
        }
        state.next = Math.max(tag.getInt("next"), 0);
        return state;
    }

    /** For the GameTests: this world's cabins written out and read back in, as a restart would. */
    public CabinState reloaded(HolderLookup.Provider registries) {
        return load(save(new CompoundTag(), registries), registries);
    }
}
