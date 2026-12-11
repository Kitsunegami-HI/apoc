package dev.apoc.trade.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.trade.compat.tacz.GunNames;
import dev.apoc.trade.compat.tacz.GunTableScreens;
import dev.apoc.trade.compat.tacz.GunTables;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * The gun mods whose benches {@link dev.apoc.trade.research.CraftingGate} holds and whose guns are sold. Each one's classes are touched only if
 * it is installed; if it turns out to be another version than apoc-trade was built against, with something missing, its
 * benches are left alone, with a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

    private static boolean namesOff;

    private GunMods() {}

    public static void init(boolean client) {
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            GunTables.init();
            if (client) GunTableScreens.init();
        } catch (LinkageError e) {
            unlinked("tacz", e);
        }
    }

    /** What {@code stack} is called: what it says, but for the gun mods' things that do not know on a server. */
    public static Component name(ItemStack stack) {
        if (!namesOff && ModList.get().isLoaded("tacz")) {
            try {
                return GunNames.of(stack).orElseGet(stack::getHoverName);
            } catch (LinkageError e) {
                namesOff = true;
                LOG.error("apoc-trade does not know this version of tacz, nor what its guns are called", e);
            }
        }
        return stack.getHoverName();
    }

    public static void unlinked(String mod, Throwable e) {
        LOG.error("apoc-trade does not know this version of {}: guns can be made at its benches, or it is not said why they cannot", mod, e);
    }
}
