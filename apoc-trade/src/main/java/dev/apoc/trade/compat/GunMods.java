package dev.apoc.trade.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.trade.compat.tacz.GunTableScreens;
import dev.apoc.trade.compat.tacz.GunTables;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * The gun mods whose benches {@link dev.apoc.trade.research.CraftingGate} holds. Each one's classes are touched only if
 * it is installed; if it turns out to be another version than apoc-trade was built against, with something missing, its
 * benches are left alone, with a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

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

    public static void unlinked(String mod, Throwable e) {
        LOG.error("apoc-trade does not know this version of {}: guns can be made at its benches, or it is not said why they cannot", mod, e);
    }
}
