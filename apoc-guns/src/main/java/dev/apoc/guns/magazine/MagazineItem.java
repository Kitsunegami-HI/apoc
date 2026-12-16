package dev.apoc.guns.magazine;

import com.tacz.guns.api.item.IAmmo;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A magazine, with rounds in it ({@link ApocGuns#LOADED}). They go in and out of it in an inventory as things do of a
 * bundle: ammunition clicked on it goes in, the last on top; and what is on top comes out to a right click, all alike ones.
 */
public final class MagazineItem extends Item {
    public MagazineItem() {
        super(new Properties().stacksTo(1));
    }

    public static ItemStack of(Magazine magazine, Rounds rounds) {
        ItemStack stack = new ItemStack(ApocGuns.MAGAZINE.get());
        stack.set(ApocGuns.WHICH, magazine);
        fill(stack, rounds);
        return stack;
    }

    /** Which magazine it is; null if it is not said, or it is none. */
    public static Magazine which(ItemStack stack) {
        return stack.getItem() instanceof MagazineItem ? stack.get(ApocGuns.WHICH) : null;
    }

    public static Rounds in(ItemStack stack) {
        return stack.getOrDefault(ApocGuns.LOADED, Rounds.NONE);
    }

    public static int holds(ItemStack stack) {
        Magazine which = which(stack);
        return which == null ? 0 : Magazines.capacities().holds(which);
    }

    private static void fill(ItemStack stack, Rounds rounds) {
        if (rounds.size() == 0) stack.remove(ApocGuns.LOADED);
        else stack.set(ApocGuns.LOADED, rounds);
    }

    /** Puts as much of {@code ammo} as there is room for into {@code magazine}; returns how many rounds went in. */
    private static int load(ItemStack magazine, ItemStack ammo, int most) {
        Magazine which = which(magazine);
        if (which == null || !(ammo.getItem() instanceof IAmmo type) || !type.getAmmoId(ammo).equals(which.family().ammo())) return 0;
        Rounds in = in(magazine);
        int more = Math.min(most, holds(magazine) - in.size());
        if (more <= 0) return 0;
        fill(magazine, Rounds.of(Round.of(ammo), more).then(in));
        return more;
    }

    /** Takes what is on top out of {@code magazine}: alike ones, as many as stack. Empty if there are none. */
    private static ItemStack unload(ItemStack magazine) {
        Magazine which = which(magazine);
        Rounds in = in(magazine);
        if (which == null || in.runs().isEmpty()) return ItemStack.EMPTY;
        ItemStack out = Loads.ammunition(which.family().ammo(), in.runs().getFirst().round(), 1);
        out.setCount(Math.min(in.runs().getFirst().count(), out.getMaxStackSize()));
        fill(magazine, in.after(out.getCount()));
        return out;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack magazine, ItemStack on, Slot slot, ClickAction action, Player player, SlotAccess cursor) {
        if (!slot.allowModification(player)) return false;
        if (on.isEmpty()) {
            if (action != ClickAction.SECONDARY) return false;
            ItemStack out = unload(magazine);
            if (out.isEmpty()) return false;
            cursor.set(out);
            sound(player, false);
            return true;
        }
        int loaded = load(magazine, on, on.getCount());
        if (loaded == 0) return false;
        on.shrink(loaded);
        sound(player, true);
        return true;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack magazine, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY) return false;
        ItemStack on = slot.getItem();
        if (on.isEmpty()) {
            Rounds was = in(magazine);
            ItemStack out = unload(magazine);
            if (out.isEmpty()) return false;
            int count = out.getCount(), left = slot.safeInsert(out).getCount();
            if (left == count) {
                fill(magazine, was);
                return false;
            }
            fill(magazine, was.after(count - left));
            sound(player, false);
            return true;
        }
        Rounds was = in(magazine);
        int wanted = load(magazine, on, on.getCount());
        if (wanted == 0) return false;
        Round round = Round.of(on);
        int taken = slot.safeTake(on.getCount(), wanted, player).getCount();
        fill(magazine, Rounds.of(round, taken).then(was));
        if (taken > 0) sound(player, true);
        return true;
    }

    private static void sound(Player player, boolean in) {
        player.playSound(in ? SoundEvents.BUNDLE_INSERT : SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 0.8F + player.level().getRandom().nextFloat() * 0.4F);
    }

    /** One of ammunition that is folded into a calibre is the calibre's ({@link Calibres#magazine}), as it is read or copied. */
    @Override
    public void verifyComponentsAfterLoad(ItemStack stack) {
        if (Tacz.known()) Calibres.magazine(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        Magazine which = which(stack);
        if (which == null) return super.getName(stack);
        return Component.translatable("item.apoc_guns.magazine." + which.size().getSerializedName(), which.family().kindName(), Loads.name(which.family().ammo()));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return in(stack).size() > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.min(13, 1 + 12 * in(stack).size() / Math.max(1, holds(stack)));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xE0B050;
    }
}
