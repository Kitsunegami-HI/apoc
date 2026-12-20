package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.companion.GunKinds;
import dev.apoc.lib.service.GunWear;
import java.util.List;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/**
 * A companion's sidearm (design doc: companions, squad AI, 副武器; the lead, 2026-12-19): a second gun she carries, in her
 * off hand, her rig or her backpack, that she can fire now: not jammed, not worn out, a round in it or rounds for it among
 * what she carries ({@link Guns}). A pistol first, else any other gun but a launcher; her off hand first, then her rig, then
 * her backpack. Her primary is the gun in her main hand the rest of the time, the one her player gave her. When she draws
 * it and puts it away again is her body's ({@code body.Holster}, {@code body.Fight}); these are the rules.
 */
public final class Sidearms {
    /** Where she has none, and her off hand; the slots of what she carries ({@link Carried}) are 0 up. */
    public static final int NONE = Integer.MIN_VALUE, OFF_HAND = -1;
    /**
     * Things are urgent (placeholders): a known enemy within {@link #CLOSE} of her (blocks), one after her within
     * {@link #COMING}, or an enemy's hit on her within {@link #HIT} ticks (1.5 s).
     */
    public static final double CLOSE = 8, COMING = 12;
    public static final int HIT = 30;
    /** Nothing urgent this long (ticks, 3 s; placeholder): the threat has eased, and she takes her primary back. */
    public static final int EASED = 60;
    /** How long drawing or putting away a gun takes (ticks): her clips' lengths, a pistol's 0.52 s, a long gun's 0.74 s. */
    public static final int PISTOL_TICKS = 10, LONG_TICKS = 15;
    /** Her draw and holster clips, by the spec's kind of gun ({@code apoc:draw:pistol} and so on). */
    public static final String DRAW = "apoc:draw:", HOLSTER = "apoc:holster:";

    private Sidearms() {}

    /**
     * Whether things are urgent for her: the nearest known enemy {@code nearest} blocks off, the nearest after her
     * {@code nearestOnHer} off, an enemy's last hit on her {@code sinceHit} ticks ago.
     */
    public static boolean urgent(double nearest, double nearestOnHer, long sinceHit) {
        return nearest <= CLOSE || nearestOnHer <= COMING || sinceHit <= HIT;
    }

    /** Whether things are urgent for {@code her} now, with {@code known} the enemies her squad knows of (where last seen). */
    public static boolean urgent(dev.apoc.companion.CompanionEntity her, List<Blackboard.Known> known, long now) {
        double nearest = Double.POSITIVE_INFINITY, onHer = Double.POSITIVE_INFINITY;
        for (Blackboard.Known k : known) {
            double d = k.at().distanceTo(her.position());
            nearest = Math.min(nearest, d);
            if (k.who() instanceof Mob m && m.getTarget() == her) onHer = Math.min(onHer, d);
        }
        return urgent(nearest, onHer, now - her.hitAt());
    }

    /** What is at {@code slot} of hers: her off hand, or a slot of what she carries; nothing for {@link #NONE} or a slot gone. */
    public static ItemStack at(LivingEntity her, int slot) {
        if (slot == OFF_HAND) return her.getOffhandItem();
        IItemHandlerModifiable carried = Carried.of(her);
        return slot >= 0 && slot < carried.getSlots() ? carried.getStackInSlot(slot) : ItemStack.EMPTY;
    }

    /** Puts {@code stack} at {@code slot} of hers (written back to what she carries), in place of what is there. */
    public static void put(LivingEntity her, int slot, ItemStack stack) {
        if (slot == OFF_HAND) {
            her.setItemSlot(EquipmentSlot.OFFHAND, stack);
            return;
        }
        IItemHandlerModifiable carried = Carried.of(her);
        if (slot >= 0 && slot < carried.getSlots()) carried.setStackInSlot(slot, stack);
    }

    /** The slot of the sidearm she would draw now ({@link #OFF_HAND}, or one of what she carries); {@link #NONE} for none. */
    public static int find(Mob her) {
        int other = NONE;
        int slots = Carried.of(her).getSlots();
        for (int slot = OFF_HAND; slot < slots; slot++) {
            ItemStack s = at(her, slot);
            if (!usable(her, s)) continue;
            if (Weapons.of(s) == WeaponClass.PISTOL) return slot;
            if (other == NONE) other = slot;
        }
        return other;
    }

    /** Whether {@code gun} would do as her sidearm now: a gun, not a launcher, neither jammed nor worn out, with a round in it or for it. */
    public static boolean usable(Mob her, ItemStack gun) {
        if (Guns.firearm(gun) == null || Weapons.of(gun) == WeaponClass.LAUNCHER) return false;
        if (GunWear.get().jammed(gun) || Guns.wornOut(gun)) return false;
        return Guns.loaded(gun) || Guns.hasRounds(her, gun);
    }

    /** The spec's kind of {@code gun}, for her clips: TaCZ's by its type, else by its class ({@code pistol}, {@code mg}, {@code rpg}, {@code rifle}). */
    public static String kind(ItemStack gun) {
        String kind = GunKinds.of(gun);
        if (kind != null) return kind;
        return switch (Weapons.of(gun)) {
            case PISTOL -> "pistol";
            case MG -> "mg";
            case LAUNCHER -> "rpg";
            default -> "rifle";
        };
    }

    /** How long drawing or putting away {@code gun} takes (ticks). */
    public static int ticks(ItemStack gun) {
        return kind(gun).equals("pistol") ? PISTOL_TICKS : LONG_TICKS;
    }
}
