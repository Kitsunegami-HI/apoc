package dev.apoc.ark.cabin;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/** The four rows of the decorator. Persistent names are independent of the menu order. */
public enum CabinDesign {
    SKY(0, false), WINDOWS(0, false), SEALED(0, false),
    LINEN(1, false), SAGE(1, true), TWILIGHT(1, true),
    IVORY(2, false), MAPLE(2, true), STARS(2, true),
    PARLOUR(3, false), SENTO(3, true), ONSEN(3, true), THERMAE(3, true);

    public boolean bath() { return group == 3; }

    public final int group;
    public final boolean pattern;

    CabinDesign(int group, boolean pattern) {
        this.group = group;
        this.pattern = pattern;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public int bit() {
        return 1 << ordinal();
    }

    public static Optional<CabinDesign> find(String id) {
        for (CabinDesign design : values()) if (design.id().equals(id)) return Optional.of(design);
        return Optional.empty();
    }

    private int slot(Inventory bag) {
        if (pattern) {
            for (int i = 0; i < bag.items.size(); i++) {
                if (bag.items.get(i).is(ArkItems.PATTERNS.get(this).get())) return i;
            }
        }
        return -1;
    }

    public static int carried(ServerPlayer owner) {
        int bits = 0;
        for (CabinDesign design : values()) if (design.slot(owner.getInventory()) >= 0) bits |= design.bit();
        return bits;
    }

    /** Only the cabin owner standing in their own lift may spend a pattern. Subsequent switches are free. */
    public static Optional<Component> apply(ServerPlayer owner, String id) {
        CabinState state = CabinState.get(owner.server);
        CabinState.Cabin cabin = state.of(owner.getUUID()).orElse(null);
        CabinDesign next = find(id).orElse(null);
        if (cabin == null || !Cabins.in(owner, cabin) || next == null || PlayerActionEvent.check(owner, ApocArk.id("decorate_cabin")).isCanceled()) {
            return Optional.of(Component.translatable("apoc_ark.cabin.decorate_home"));
        }
        if (cabin.selected(next)) return Optional.empty();
        int slot = cabin.unlocked(next) ? -1 : next.slot(owner.getInventory());
        if (!cabin.unlocked(next) && slot < 0) return Optional.of(Component.translatable("apoc_ark.cabin.pattern_needed"));
        if (next.bath()) {
            var failure = BathDeck.install(owner.serverLevel(), cabin.plot(), next);
            if (failure.isPresent()) return failure;
        }
        if (slot >= 0) {
            owner.getInventory().removeItem(slot, 1);
            owner.getInventory().setChanged();
        }
        state.choose(cabin, next);
        if (!next.bath()) CabinRoom.restyle(owner.serverLevel(), cabin);
        return Optional.empty();
    }
}
