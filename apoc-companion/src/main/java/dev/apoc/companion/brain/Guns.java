package dev.apoc.companion.brain;

import dev.apoc.companion.Carried;
import dev.apoc.companion.compat.tacz.TaczGuns;
import dev.apoc.lib.service.GunWear;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * A companion's guns as things, wherever they lie (design doc: companions, squad AI, 副武器): what is in one, whether she
 * carries rounds for it, whether it is worn out (lib {@code GunWear}: nothing left; it does not fire, apoc-guns' rule for
 * hired companions since #494) and whether the one in her hand is full. TaCZ's guns by TaCZ ({@link TaczGuns}, only
 * touched with TaCZ there); a crossbow by its charge; others may tell what is in theirs first ({@link #register}: the
 * GameTests' stand-in). How the gun in her hand is worked is apoc-mobs' {@link Firearm}'s.
 */
public final class Guns {
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");
    private static final List<Function<ItemStack, Integer>> ROUNDS = new ArrayList<>();

    private Guns() {}

    /** @param rounds how many rounds are in a gun of theirs, or null if it is none of theirs; asked before the rest */
    public static void register(Function<ItemStack, Integer> rounds) {
        ROUNDS.add(rounds);
    }

    /** How {@code stack} is worked as a gun; null for no gun (or one of a gun mod's version mobs cannot work). */
    public static @Nullable Firearm firearm(ItemStack stack) {
        if (stack.isEmpty()) return null;
        try {
            return Firearms.of(stack);
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            return null;
        }
    }

    /** Whether {@code gun} wears and has nothing left (lib {@code GunWear}): it does not fire. */
    public static boolean wornOut(ItemStack gun) {
        GunWear wear = GunWear.get();
        return !gun.isEmpty() && wear.wears(gun) && wear.left(gun) <= 0;
    }

    /** Rounds in {@code gun}, a chambered one counted; -1 for one that cannot be told. */
    static int rounds(ItemStack gun) {
        for (Function<ItemStack, Integer> rounds : ROUNDS) {
            Integer n = rounds.apply(gun);
            if (n != null) return n;
        }
        if (TACZ) {
            try {
                int n = TaczGuns.loaded(gun);
                if (n >= 0) return n;
            } catch (LinkageError e) {
                return -1;
            }
        }
        return gun.getItem() instanceof CrossbowItem ? CrossbowItem.isCharged(gun) ? 1 : 0 : -1;
    }

    /** Whether there is a round in {@code gun}, wherever it lies. */
    public static boolean loaded(ItemStack gun) {
        return rounds(gun) > 0;
    }

    /**
     * Whether {@code her} carries a round for {@code gun} (in her rig or her backpack, {@link Carried}), wherever the gun
     * lies. A TaCZ gun's as TaCZ finds them; another's as its way of working finds them in what she carries (a crossbow's
     * arrows), which asks nothing of the gun itself.
     */
    public static boolean hasRounds(Mob her, ItemStack gun) {
        if (TACZ) {
            try {
                if (TaczGuns.type(gun) != null) return TaczGuns.hasRounds(gun, Carried.of(her));
            } catch (LinkageError e) {
                return false;
            }
        }
        Firearm f = firearm(gun);
        return f != null && f.hasRounds(her, Carried.of(her));
    }

    /** Whether the gun in {@code her} hand is empty and she has rounds for it: she is to load it before anything that can wait. */
    public static boolean dry(Mob her) {
        ItemStack gun = her.getMainHandItem();
        Firearm f = firearm(gun);
        return f != null && !f.loaded(her) && hasRounds(her, gun);
    }

    /**
     * Whether the gun in {@code her} hand is as full as a reload makes it: its full load in it (a chambered round counted),
     * a crossbow charged. True for no gun.
     */
    public static boolean full(Mob her) {
        ItemStack gun = her.getMainHandItem();
        Firearm f = firearm(gun);
        if (f == null) return true;
        int n = rounds(gun);
        if (n < 0) return f.loaded(her);
        return n >= (gun.getItem() instanceof CrossbowItem ? 1 : f.magazineRounds(her));
    }
}
