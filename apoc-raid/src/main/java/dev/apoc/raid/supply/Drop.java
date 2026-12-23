package dev.apoc.raid.supply;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * One supply drop, from the moment it is on its way until the map is refreshed. What has become of it is kept here, not
 * by its crate, so it goes on while the crate's chunk is not loaded: whoever comes back finds things as they would be.
 */
public final class Drop {
    public enum Phase {
        /** Looking for a place to come down. */
        SEEKING,
        /** On its way: the plane is to be heard. */
        INBOUND,
        FALLING,
        LANDED
    }

    /** What falls due at a crate left alone. */
    public enum Due {
        NOTHING,
        /** A squad of bandits is by it. */
        GUARDS,
        /** They have emptied it. */
        EMPTIED
    }

    private final int id;
    private final SupplyCrate.Kind kind;
    private final ResourceKey<Level> dimension;
    private int round;
    /** Where it is meant to come down: the middle and how far from it, each way. */
    private final BlockPos centre;
    private final int reach;
    /** What is in it: a theme's id ({@link SupplyTheme}), or for the ark's a kit's ({@link SupplyKit}). */
    private final ResourceLocation theme;

    /** Somebody called for it: it comes, whatever the ground is like. */
    private boolean called;
    /** What the ark sends in it, as it was called for; until it is in the pod. */
    private final List<ItemStack> cargo = new ArrayList<>();
    final PodManifest manifest = new PodManifest();
    private Phase phase = Phase.SEEKING;
    /** Where it stands, or is to: the block over the ground. */
    private BlockPos pos;
    /** The active tick its phase is over at (in the air: at the latest). */
    private long until;
    /** The game time it landed at. */
    private long landedAt;
    private @Nullable UUID crate;
    /** The active tick since which nobody has been near. */
    private long aloneSince;
    private boolean opened;
    /** The infected its landing calls have yet to come: nobody was near. */
    private boolean waveOwed;
    /** A squad is by it: since it was due, whether or not it has been put there yet ({@link #guardsCame}). */
    private boolean guarded;
    private boolean guardsCame;
    /** Those of the squad still alive. */
    private final Set<UUID> guards = new LinkedHashSet<>();
    private @Nullable UUID leader;
    /** The squad has emptied it: since it was due, whether or not the crate has been yet ({@link #stripped}). */
    private boolean emptied;
    private boolean stripped;
    /** What the squad's leader has of it. */
    private final List<ItemStack> loot = new ArrayList<>();

    // ---- not saved

    /** While it seeks a place: the chunk looked at, and how many have been. */
    @Nullable ChunkPos looking;
    int looked;
    /** The smoke over it ({@link dev.apoc.fx.SmokeColumns}); 0 for none. */
    int smoke;

    Drop(int id, SupplyCrate.Kind kind, ResourceKey<Level> dimension, int round, BlockPos centre, int reach, ResourceLocation theme) {
        this.id = id;
        this.kind = kind;
        this.dimension = dimension;
        this.round = round;
        this.centre = centre;
        this.reach = reach;
        this.theme = theme;
        pos = centre;
    }

    public int id() {
        return id;
    }

    public SupplyCrate.Kind kind() {
        return kind;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public int round() {
        return round;
    }

    public BlockPos centre() {
        return centre;
    }

    public int reach() {
        return reach;
    }

    public ResourceLocation theme() {
        return theme;
    }

    /** Somebody called for it ({@link #call}). */
    public boolean called() {
        return called;
    }

    void call() {
        called = true;
    }

    /** What the ark sends in it ({@link SupplyKit#fill}); nothing once that is in the pod. */
    public List<ItemStack> cargo() {
        return cargo;
    }

    /** The map has been refreshed with it on its way: it is of the new round. */
    void carryInto(int round) {
        this.round = round;
    }

    public Phase phase() {
        return phase;
    }

    public BlockPos pos() {
        return pos;
    }

    public long until() {
        return until;
    }

    public long landedAt() {
        return landedAt;
    }

    public Optional<UUID> crate() {
        return Optional.ofNullable(crate);
    }

    public boolean opened() {
        return opened;
    }

    public boolean waveOwed() {
        return waveOwed;
    }

    public boolean guarded() {
        return guarded;
    }

    public boolean guardsCame() {
        return guardsCame;
    }

    public Set<UUID> guards() {
        return guards;
    }

    public boolean emptied() {
        return emptied;
    }

    public boolean stripped() {
        return stripped;
    }

    public List<ItemStack> loot() {
        return loot;
    }

    /** The smoke over it ({@link dev.apoc.fx.SmokeColumns}); 0 for none. */
    public int smoke() {
        return smoke;
    }

    /** Whether smoke rises from it: from its landing until it is opened, or emptied. */
    public boolean smokes() {
        return phase == Phase.LANDED && !opened && !emptied;
    }

    /** The game time its smoke is out at, whoever comes or not: for one of the survivors' never. */
    long smokesUntil(PodRules pods) {
        return kind == SupplyCrate.Kind.ARK ? landedAt + pods.smokeTicks() : Long.MAX_VALUE;
    }

    /** A place was found at {@code site}; it is over it at {@code at}. */
    void inbound(BlockPos site, long at) {
        phase = Phase.INBOUND;
        pos = site.immutable();
        until = at;
    }

    /** {@code crate} is in the air, and down by {@code at} at the latest. */
    void falling(UUID crate, long at) {
        phase = Phase.FALLING;
        this.crate = crate;
        until = at;
    }

    /** {@code crate} is on the ground at {@code at}, at active tick {@code now} and game time {@code gameTime}. */
    void landed(UUID crate, BlockPos at, long now, long gameTime) {
        phase = Phase.LANDED;
        this.crate = crate;
        pos = at.immutable();
        landedAt = gameTime;
        aloneSince = now;
        waveOwed = kind == SupplyCrate.Kind.SURVIVORS;
    }

    /** Somebody has opened it. If the squad was to have emptied it by then and has not, they came too late. */
    void open() {
        opened = true;
        if (!stripped) emptied = false;
    }

    void waveCame() {
        waveOwed = false;
    }

    /**
     * One look at a survivors' crate on the ground, at active tick {@code now}. Somebody near, it is not alone, and its
     * time alone starts over once they leave. Alone and never opened long enough it has a squad by it, and still longer
     * they have emptied it: but only if there are bandits to come, and not once all of them are dead.
     *
     * @param near    whether a player is near
     * @param bandits whether there are bandits to come
     */
    public Due look(long now, boolean near, boolean bandits, SupplyRules rules) {
        if (phase != Phase.LANDED || kind != SupplyCrate.Kind.SURVIVORS || opened || emptied) return Due.NOTHING;
        if (near) {
            aloneSince = now;
            return Due.NOTHING;
        }
        if (!bandits) return Due.NOTHING;
        long alone = now - aloneSince;
        if (!guarded && alone >= SupplyRules.ticks(rules.guardMinutes())) {
            guarded = true;
            waveOwed = false; // they have seen to the infected it drew
            return Due.GUARDS;
        }
        if (guarded && alone >= SupplyRules.ticks(rules.emptyMinutes()) && (!guardsCame || !guards.isEmpty())) {
            emptied = true;
            return Due.EMPTIED;
        }
        return Due.NOTHING;
    }

    /** The squad has been put there, its leader first; none if none could be: then nobody empties the crate. */
    void guardsCame(List<UUID> squad) {
        guardsCame = true;
        guards.addAll(squad);
        leader = squad.isEmpty() ? null : squad.getFirst();
        if (squad.isEmpty() && !stripped) emptied = false;
    }

    /** One of the squad is dead. */
    boolean guardDied(UUID guard) {
        return guards.remove(guard);
    }

    /** Whether whoever of the squad dies now has what they took: its leader, or anyone once that one is dead. */
    boolean leaderless() {
        return leader == null || !guards.contains(leader);
    }

    /** What the squad took is with its leader now. */
    void strip(List<ItemStack> taken) {
        stripped = true;
        loot.addAll(taken);
    }

    /** Makes it {@code ticks} of active time older, as far as being alone goes: for the GameTests and commands. */
    public void backdate(long ticks) {
        aloneSince -= ticks;
        until -= ticks;
    }

    /** There is no place for it to be found any more: for the GameTests. */
    public void searchedEverywhere() {
        looking = null;
        looked = DropSites.MOST;
    }

    // ---- saving

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("kind", kind.getSerializedName());
        tag.putString("dimension", dimension.location().toString());
        tag.putInt("round", round);
        tag.put("centre", NbtUtils.writeBlockPos(centre));
        tag.putInt("reach", reach);
        tag.putString("theme", theme.toString());
        tag.putBoolean("called", called);
        ListTag sent = new ListTag();
        for (ItemStack stack : cargo) if (!stack.isEmpty()) sent.add(stack.save(registries));
        tag.put("cargo", sent);
        if (kind == SupplyCrate.Kind.ARK) tag.put("manifest", manifest.save(registries));
        tag.putString("phase", phase.name().toLowerCase(Locale.ROOT));
        tag.put("pos", NbtUtils.writeBlockPos(pos));
        tag.putLong("until", until);
        tag.putLong("landed_at", landedAt);
        if (crate != null) tag.putUUID("crate", crate);
        tag.putLong("alone_since", aloneSince);
        tag.putBoolean("opened", opened);
        tag.putBoolean("wave_owed", waveOwed);
        tag.putBoolean("guarded", guarded);
        tag.putBoolean("guards_came", guardsCame);
        ListTag squad = new ListTag();
        for (UUID guard : guards) squad.add(NbtUtils.createUUID(guard));
        tag.put("guards", squad);
        if (leader != null) tag.putUUID("leader", leader);
        tag.putBoolean("emptied", emptied);
        tag.putBoolean("stripped", stripped);
        ListTag items = new ListTag();
        for (ItemStack stack : loot) if (!stack.isEmpty()) items.add(stack.save(registries));
        tag.put("loot", items);
        return tag;
    }

    /** As {@link #save} wrote it; empty if it cannot be told where or what it is. */
    static Optional<Drop> load(CompoundTag tag, HolderLookup.Provider registries) {
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension")), theme = ResourceLocation.tryParse(tag.getString("theme"));
        Optional<BlockPos> centre = NbtUtils.readBlockPos(tag, "centre"), pos = NbtUtils.readBlockPos(tag, "pos");
        SupplyCrate.Kind kind = SupplyCrate.Kind.CODEC.byName(tag.getString("kind"));
        Phase phase = null;
        for (Phase p : Phase.values()) if (p.name().toLowerCase(Locale.ROOT).equals(tag.getString("phase"))) phase = p;
        if (dimension == null || theme == null || centre.isEmpty() || pos.isEmpty() || kind == null || phase == null) return Optional.empty();
        Drop drop = new Drop(tag.getInt("id"), kind, ResourceKey.create(Registries.DIMENSION, dimension), tag.getInt("round"), centre.get(),
                tag.getInt("reach"), theme);
        drop.called = tag.getBoolean("called");
        if (kind == SupplyCrate.Kind.ARK) drop.manifest.load(tag.getCompound("manifest"), registries);
        for (Tag item : tag.getList("cargo", Tag.TAG_COMPOUND)) ItemStack.parse(registries, item).ifPresent(drop.cargo::add);
        drop.phase = phase;
        drop.pos = pos.get();
        drop.until = tag.getLong("until");
        drop.landedAt = tag.getLong("landed_at");
        drop.crate = tag.hasUUID("crate") ? tag.getUUID("crate") : null;
        drop.aloneSince = tag.getLong("alone_since");
        drop.opened = tag.getBoolean("opened");
        drop.waveOwed = tag.getBoolean("wave_owed");
        drop.guarded = tag.getBoolean("guarded");
        drop.guardsCame = tag.getBoolean("guards_came");
        for (Tag guard : tag.getList("guards", Tag.TAG_INT_ARRAY)) drop.guards.add(NbtUtils.loadUUID(guard));
        drop.leader = tag.hasUUID("leader") ? tag.getUUID("leader") : null;
        drop.emptied = tag.getBoolean("emptied");
        drop.stripped = tag.getBoolean("stripped");
        for (Tag item : tag.getList("loot", Tag.TAG_COMPOUND)) ItemStack.parse(registries, item).ifPresent(drop.loot::add);
        return Optional.of(drop);
    }
}
