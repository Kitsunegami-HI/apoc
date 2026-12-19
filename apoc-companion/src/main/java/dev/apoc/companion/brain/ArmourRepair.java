package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.lib.service.GunWear;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A companion mending her own armour (design doc: companions, squad AI, 修护甲; the lead, 2026-12-19): a piece she wears
 * that wears as guns do (lib's {@code GunWear}: apoc-guns' armour, in any armour slot) and is low, below {@link #LOW} of a
 * new one, mended with something she has on her (in her hands, her rig or her backpack, {@link Carried}) that a player
 * mends it with and none of which would be lost on it (lib 1.34.0 {@code GunWear#planRepair}: it has room for all it
 * gives). One piece at a time, the worst first. Her squad's brain has her do it at a quiet moment ({@link SquadBrain}),
 * as a job weighing {@link #WEIGHT}; her body does it ({@code body.Mending}).
 */
public final class ArmourRepair {
    /** Below this share of a new one's, a piece is low (placeholder). */
    public static final double LOW = 0.5;
    /**
     * What the job weighs: less than any casualty or its cover (one held brought round, at the least, about 18.7), more
     * than her place, a point or a door (13 at most).
     */
    public static final double WEIGHT = 15;
    /** How long she takes over a repair that takes a player no time (ticks; placeholder). */
    public static final int TICKS = 60;
    /** Her clip as she mends (the spec's fourth batch, proposed; till it comes, another stands in). */
    public static final String CLIP = "act_repair";

    /** A piece to mend: its slot, the piece, what she mends it with (live, where it lies), and how that goes. */
    public record Plan(EquipmentSlot slot, ItemStack piece, ItemStack with, GunWear.Repair repair) {
        /** How long it takes her (ticks): a player's time for it, or {@link #TICKS} for one that takes a player none. */
        public int ticks() {
            return repair.ticks() > 0 ? repair.ticks() : TICKS;
        }
    }

    private ArmourRepair() {}

    /** The worst of her low pieces that she has something to mend with; null for none. */
    public static @Nullable Plan next(LivingEntity her) {
        GunWear wear = GunWear.get();
        Plan worst = null;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) continue;
            Plan p = of(her, slot);
            if (p != null && (worst == null || wear.left(p.piece()) < wear.left(worst.piece()))) worst = p;
        }
        return worst;
    }

    /**
     * Her piece in {@code slot}, if it is low and she has something to mend it with that would lose nothing on it: the
     * first such, her hands first. Null for none.
     */
    public static @Nullable Plan of(LivingEntity her, EquipmentSlot slot) {
        GunWear wear = GunWear.get();
        ItemStack piece = her.getItemBySlot(slot);
        if (piece.isEmpty() || !wear.wears(piece) || wear.left(piece) >= LOW) return null;
        for (ItemStack with : onHer(her)) {
            GunWear.Repair r = wear.planRepair(her, with, piece);
            if (r != null && r.gives() > 0 && r.gives() >= r.worth() - 1e-9) return new Plan(slot, piece, with, r);
        }
        return null;
    }

    /** Whether she still has anything that would mend {@code piece} were it worn out. */
    public static boolean any(LivingEntity her, ItemStack piece) {
        GunWear wear = GunWear.get();
        ItemStack worn = piece.copy();
        wear.wearTo(worn, 0);
        for (ItemStack with : onHer(her)) if (wear.planRepair(her, with, worn) != null) return true;
        return false;
    }

    /** What she has on her, live: in her hands, then in her rig's and backpack's slots. */
    private static List<ItemStack> onHer(LivingEntity her) {
        List<ItemStack> out = new ArrayList<>();
        for (InteractionHand hand : InteractionHand.values()) out.add(her.getItemInHand(hand));
        IItemHandler carried = Carried.of(her);
        for (int i = 0; i < carried.getSlots(); i++) out.add(carried.getStackInSlot(i));
        out.removeIf(ItemStack::isEmpty);
        return out;
    }
}
