package dev.apoc.raid.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.compat.superbwarfare.SuperbWarfareCompat;
import dev.apoc.raid.compat.tacz.TaczCompat;
import java.util.function.Consumer;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * The gun mods raid hears ({@code dev.apoc.raid.noise.Gunshots}). Each one's classes are touched only if it is installed;
 * if it turns out to be another version than raid was built against, with something missing, raid stops hearing it, with
 * a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

    private GunMods() {}

    public static void init() {
        load("tacz", () -> TaczCompat.init());
        load("superbwarfare", () -> SuperbWarfareCompat.init());
    }

    /** Lambdas, not method references: those would load the class whether or not the mod is there. */
    private static void load(String mod, Runnable init) {
        if (!ModList.get().isLoaded(mod)) return;
        try {
            init.run();
        } catch (LinkageError e) {
            unlinked(mod, e);
        }
    }

    /** Listens for {@code type}, until something of {@code mod}'s turns out to be missing. */
    public static <T extends Event> void listen(String mod, Class<T> type, Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(type, new Consumer<T>() {
            private boolean off;

            @Override
            public void accept(T event) {
                if (off) return;
                try {
                    listener.accept(event);
                } catch (LinkageError e) {
                    off = true;
                    unlinked(mod, e);
                }
            }
        });
    }

    private static void unlinked(String mod, LinkageError e) {
        LOG.warn("apoc-raid does not know this version of {}, and does not hear its shots: {}", mod, e.toString());
    }
}
