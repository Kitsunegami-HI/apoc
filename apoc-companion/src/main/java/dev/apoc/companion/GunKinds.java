package dev.apoc.companion;

import dev.apoc.companion.compat.tacz.TaczGuns;
import javax.annotation.Nullable;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * The kind of gun in her hand, as the companion spec sorts them (section 6): {@code pistol}, {@code rifle} (rifles,
 * submachine guns, shotguns, sniper and marksman rifles), {@code mg}, {@code rpg} (rocket and grenade launchers). TaCZ's
 * guns by their type; a crossbow is held as a rifle; anything else is no gun.
 */
public final class GunKinds {
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");

    private GunKinds() {}

    public static @Nullable String of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (TACZ) {
            try {
                String kind = TaczGuns.kind(stack);
                if (kind != null) return kind;
            } catch (LinkageError e) {
                // Another TaCZ than this was built against: its guns are held as rifles, below.
                return stack.getItem().getClass().getName().startsWith("com.tacz.") ? "rifle" : null;
            }
        }
        return stack.getItem() instanceof CrossbowItem ? "rifle" : null;
    }

    /** Whether the gun is worked by hand between rounds (bolt, pump): after each round she works it. */
    public static boolean manual(ItemStack stack) {
        if (!TACZ) return false;
        try {
            return TaczGuns.manual(stack);
        } catch (LinkageError e) {
            return false;
        }
    }

    /** The spec's kind of a TaCZ gun type ({@code pistol}, {@code smg}, {@code rifle}, {@code shotgun}, {@code sniper}, {@code dmr}, {@code mg}, {@code rpg}). */
    public static String kindOf(String type) {
        return switch (type) {
            case "pistol" -> "pistol";
            case "mg" -> "mg";
            case "rpg" -> "rpg";
            default -> "rifle";
        };
    }
}
