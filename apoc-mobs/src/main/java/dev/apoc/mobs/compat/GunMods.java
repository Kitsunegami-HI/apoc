package dev.apoc.mobs.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.compat.tacz.TaczGun;
import dev.apoc.mobs.compat.touhou_little_maid.MaidGunfire;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * The gun mods bandits have guns of, and the mods whose creatures their gunfire has to reach (Touhou Little Maid's maids).
 * Each one's classes are touched only if it is installed; if it turns out to be another version than this was built
 * against, with something missing, what needs it is left out, with a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

    private GunMods() {}

    public static void init() {
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            TaczGun.register();
        } catch (LinkageError e) {
            Firearms.unlinked(e);
        }
        if (!ModList.get().isLoaded("touhou_little_maid")) return;
        try {
            MaidGunfire.register();
        } catch (LinkageError e) {
            LOG.warn("Bandits do not know this version of Touhou Little Maid, and their gunfire leaves its maids unhurt: {}", e.toString());
        }
    }
}
