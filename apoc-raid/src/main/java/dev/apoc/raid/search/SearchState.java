package dev.apoc.raid.search;

import dev.apoc.lib.service.Skills;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.squad.Squadmates;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What a searchable container holds and how far it has been searched (design doc: apoc-raid, noise and looting; decided
 * item 21). An empty slot shows as empty at once; one that holds something holds world loot or what a player put there:
 * <ul>
 * <li>world loot stays hidden until searched. Searching goes slot by slot in order, only while someone has the
 *     container open; each slot takes its {@link Quality}'s time, times the container's time scale, over the config's
 *     search speed. A searched slot is revealed to everyone, hoppers and comparators included;
 * <li>what a player put in shows at once to that player and their squad ({@link Squadmates}); anyone else searches it
 *     like world loot.
 * </ul>
 * Several searchers share one search: it moves one step per game tick however many have it open, and skips slots
 * every one of them can already see. A slot half searched when the last searcher leaves (or when a tick passes with
 * nobody searching) starts over; the search position is not saved either.
 *
 * <p>While no player has it open a follower of one may search it for him ({@link #claim}), one at a time; whoever opens it
 * then takes over where she is.
 */
public final class SearchState {
    /** At most six rows of nine. */
    public static final int MAX_SLOTS = 54;

    private NonNullList<ItemStack> items = NonNullList.create();
    private final BitSet revealed = new BitSet();
    private @Nullable UUID[] placedBy = new UUID[0];
    private float timeScale = 1;

    private int cursor = -1;
    private int progress;
    /** What a slot's time is multiplied by for those searching now: the best of them at it (lib 1.55.0 {@link Skills}). */
    private double pace = 1;
    /** What stands for a player's follower searching it in his stead (lib 1.57.0 {@code FieldSearch}); null for none. */
    private @Nullable Object worker;
    private long lastAdvance = Long.MIN_VALUE;
    private final Set<SearchMenu> open = Collections.newSetFromMap(new IdentityHashMap<>());

    public int size() {
        return items.size();
    }

    /** What really lies in the slot, whoever looks; callers that show it to someone check {@link #visibleTo} first. */
    public ItemStack item(int slot) {
        return items.get(slot);
    }

    public boolean revealed(int slot) {
        return revealed.get(slot);
    }

    /** Who put the slot's item in; null for world loot. */
    public @Nullable UUID placedBy(int slot) {
        return placedBy[slot];
    }

    public float timeScale() {
        return timeScale;
    }

    /** Replaces everything with world loot (empty stacks for empty slots), nothing revealed yet. */
    public void fill(List<ItemStack> contents, float timeScale) {
        if (contents.size() > MAX_SLOTS) throw new IllegalArgumentException(contents.size() + " slots, more than " + MAX_SLOTS);
        worker = null;
        items = NonNullList.withSize(contents.size(), ItemStack.EMPTY);
        for (int i = 0; i < contents.size(); i++) items.set(i, contents.get(i).copy());
        placedBy = new UUID[contents.size()];
        revealed.clear();
        this.timeScale = timeScale;
        resetSearch();
    }

    /** Everything in it is seen without a search. */
    public void reveal() {
        revealed.set(0, items.size());
    }

    /** Puts {@code stack} in a slot as {@code placer}'s: they and their squad see it without searching. */
    public void place(int slot, ItemStack stack, UUID placer) {
        items.set(slot, stack);
        placedBy[slot] = placer;
        revealed.clear(slot);
    }

    /** Sets the slot's stack, keeping where the slot's contents came from and whether it was searched. */
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
    }

    /** Empties every slot. */
    public void clear() {
        for (int i = 0; i < items.size(); i++) items.set(i, ItemStack.EMPTY);
    }

    public boolean isEmpty() {
        return items.stream().allMatch(ItemStack::isEmpty);
    }

    /** Whether {@code viewer} sees into the slot, as all do into an empty one; null asks for the world (hoppers, comparators, breaking). */
    public boolean visibleTo(int slot, @Nullable Player viewer) {
        if (revealed.get(slot) || items.get(slot).isEmpty()) return true;
        UUID placer = placedBy[slot];
        return placer != null && viewer instanceof ServerPlayer player && Squadmates.knows(player, placer);
    }

    /** Whether {@code viewer} sees into every slot: there is nothing left for them to search. */
    public boolean searchedFor(Player viewer) {
        for (int i = 0; i < items.size(); i++) if (!visibleTo(i, viewer)) return false;
        return true;
    }

    /** Ticks it takes to search the slot, those searching now. */
    public int ticksToReveal(int slot) {
        return Math.max(1, Math.round(Quality.of(items.get(slot)).ticks() * timeScale * (float) pace / (float) RaidConfig.searchSpeed()));
    }

    /**
     * One step of the search, at game time {@code now}; a second call in the same tick does nothing.
     *
     * @return whether a slot was revealed
     */
    public boolean advance(long now, Collection<? extends Player> searchers) {
        return advance(now, searchers, searchers);
    }

    /** The same for {@code searchers}, to whom what is found is to be seen, done by {@code by}: their own hands, or a follower's. */
    public boolean advance(long now, Collection<? extends Player> searchers, Collection<? extends LivingEntity> by) {
        if (now == lastAdvance) return false;
        // A tick without a step means nobody was searching: the slot under way starts over.
        if (now != lastAdvance + 1) resetSearch();
        lastAdvance = now;
        int next = nextToSearch(searchers);
        if (next < 0) {
            resetSearch();
            return false;
        }
        if (next != cursor) {
            cursor = next;
            progress = 0;
        }
        progress++;
        pace = by.stream().mapToDouble(p -> Skills.get().times(p, Skills.SEARCHING, Skills.SEARCH_TIME)).min().orElse(1);
        if (progress < ticksToReveal(cursor)) return false;
        revealed.set(cursor);
        // The last of what the world put in it found: that is one searched, for each of them.
        if (placedBy[cursor] == null && allFound()) by.forEach(p -> Skills.get().did(p, Skills.SEARCHING, 1));
        resetSearch();
        return true;
    }

    /** Whether nothing the world put in it is still hidden. */
    private boolean allFound() {
        for (int i = 0; i < items.size(); i++) if (!revealed.get(i) && placedBy[i] == null && !items.get(i).isEmpty()) return false;
        return true;
    }

    /** The slot being searched, or -1. */
    public int cursor() {
        return cursor;
    }

    /** How far the slot being searched is, 0-1. */
    public float progress() {
        return cursor < 0 ? 0 : Math.min(1, progress / (float) ticksToReveal(cursor));
    }

    /** The first slot some searcher cannot see into; -1 if there is none, or nobody searches. */
    private int nextToSearch(Collection<? extends Player> searchers) {
        for (int i = 0; i < items.size(); i++) {
            for (Player p : searchers) {
                if (!visibleTo(i, p)) return i;
            }
        }
        return -1;
    }

    private void resetSearch() {
        cursor = -1;
        progress = 0;
        pace = 1;
    }

    /** A follower known by {@code token} begins to search it. False if somebody is at it already. */
    public boolean claim(Object token) {
        if (!searchers().isEmpty() || worker != null) return false;
        worker = token;
        return true;
    }

    /** Whether it is still searched by {@code token}: not once a player has opened it, or it was filled anew. */
    public boolean owns(Object token) {
        return worker == token;
    }

    public void release(Object token) {
        if (worker != token) return;
        worker = null;
        if (open.isEmpty()) resetSearch();
    }

    void opened(SearchMenu menu) {
        worker = null; // The player takes over the same cursor.
        open.add(menu);
    }

    void closed(SearchMenu menu) {
        open.remove(menu);
        if (open.isEmpty()) resetSearch();
    }

    /** The players who have this open now. */
    public List<ServerPlayer> searchers() {
        // A menu closes through closed(); one whose player left the server without closing it is dropped here. A menu
        // not yet its player's open one is only being opened (vanilla sends its first changes before it is set).
        open.removeIf(m -> m.player().isRemoved());
        List<ServerPlayer> out = new ArrayList<>(open.size());
        for (SearchMenu m : open) {
            if (m.player().containerMenu == m) out.add(m.player());
        }
        return out;
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("size", items.size());
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putLongArray("revealed", revealed.toLongArray());
        ListTag placers = new ListTag();
        for (int i = 0; i < placedBy.length; i++) {
            if (placedBy[i] == null) continue;
            CompoundTag p = new CompoundTag();
            p.putInt("slot", i);
            p.put("player", NbtUtils.createUUID(placedBy[i]));
            placers.add(p);
        }
        tag.put("placed_by", placers);
        tag.putFloat("time_scale", timeScale);
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        worker = null;
        int size = Math.clamp(tag.getInt("size"), 0, MAX_SLOTS);
        items = NonNullList.withSize(size, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        revealed.clear();
        revealed.or(BitSet.valueOf(tag.getLongArray("revealed")));
        placedBy = new UUID[size];
        for (Tag t : tag.getList("placed_by", Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) t;
            int slot = p.getInt("slot");
            if (slot >= 0 && slot < size && p.contains("player")) placedBy[slot] = NbtUtils.loadUUID(p.get("player"));
        }
        timeScale = tag.contains("time_scale") ? tag.getFloat("time_scale") : 1;
        resetSearch();
    }
}
