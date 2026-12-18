package dev.apoc.companion.brain;

import dev.apoc.companion.compat.tacz.TaczGuns;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * What class of weapon something in hand is ({@link WeaponClass}): a TaCZ gun by its type and its scope's power (the
 * scope put on it, else the one it is made with; {@link Scopes}), a crossbow as a rifle, anything else as none. Others
 * may tell their own items' class first ({@link #register}).
 */
public final class Weapons {
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");
    private static final List<Function<ItemStack, WeaponClass>> FIRST = new ArrayList<>();

    private Weapons() {}

    /** @param kind the class of a stack, or null if it says nothing of it; asked before the rest, in the order registered */
    public static void register(Function<ItemStack, WeaponClass> kind) {
        FIRST.add(kind);
    }

    public static WeaponClass of(ItemStack stack) {
        if (stack.isEmpty()) return WeaponClass.NONE;
        for (Function<ItemStack, WeaponClass> kind : FIRST) {
            WeaponClass c = kind.apply(stack);
            if (c != null) return c;
        }
        WeaponClass gun = TACZ ? tacz(stack) : null;
        if (gun != null) return gun;
        return stack.getItem() instanceof CrossbowItem ? WeaponClass.RIFLE : WeaponClass.NONE;
    }

    private static @Nullable WeaponClass tacz(ItemStack stack) {
        try {
            String type = TaczGuns.type(stack);
            return type == null ? null : WeaponClass.ofGun(type, Scopes.zoom(TaczGuns.scope(stack)));
        } catch (LinkageError e) {
            // Another TaCZ than this was built against: its guns are rifles.
            return stack.getItem().getClass().getName().startsWith("com.tacz.") ? WeaponClass.RIFLE : null;
        }
    }
}
