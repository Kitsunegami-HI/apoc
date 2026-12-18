package dev.apoc.companion.brain;

import dev.apoc.companion.compat.tacz.TaczGuns;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpyglassItem;
import net.minecraft.world.item.TridentItem;
import net.neoforged.fml.ModList;

/**
 * Whether a player aims now, as the server knows it: down the sights of a TaCZ gun, or drawing a bow, a crossbow, a
 * trident or a spyglass. Anyone in his line of fire then moves out at once (the squad AI plan, 五). He has a line of fire
 * at all only with something to shoot in hand ({@link #armed}).
 */
public final class Aiming {
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");

    private Aiming() {}

    /** Whether {@code player} has something to shoot with in hand (a gun, a crossbow, a bow, a trident): he has a line of fire. */
    public static boolean armed(Player player) {
        ItemStack held = player.getMainHandItem();
        return Weapons.of(held) != WeaponClass.NONE || held.getItem() instanceof BowItem || held.getItem() instanceof TridentItem;
    }

    public static boolean aiming(Player player) {
        if (TACZ) {
            try {
                if (TaczGuns.aiming(player)) return true;
            } catch (LinkageError e) {
                // Another TaCZ than this was built against: its aiming goes unseen.
            }
        }
        if (!player.isUsingItem()) return false;
        ItemStack using = player.getUseItem();
        return using.getItem() instanceof BowItem || using.getItem() instanceof CrossbowItem || using.getItem() instanceof TridentItem
                || using.getItem() instanceof SpyglassItem;
    }
}
