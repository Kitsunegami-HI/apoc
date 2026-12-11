package dev.apoc.mobs.compat;

import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.compat.tacz.TaczGun;
import net.neoforged.fml.ModList;

/**
 * The gun mods bandits have guns of. Each one's classes are touched only if it is installed; if it turns out to be another
 * version than this was built against, with something missing, they cannot use its guns, with a line in the log.
 */
public final class GunMods {
    private GunMods() {}

    public static void init() {
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            TaczGun.register();
        } catch (LinkageError e) {
            Firearms.unlinked(e);
        }
    }
}
