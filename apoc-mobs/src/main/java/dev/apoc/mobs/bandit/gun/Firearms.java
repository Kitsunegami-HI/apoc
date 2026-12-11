package dev.apoc.mobs.bandit.gun;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/** The kinds of gun bandits can work: vanilla's crossbow, and those of gun mods ({@code dev.apoc.mobs.compat}). */
public final class Firearms {
    private static final Logger LOG = LogUtils.getLogger();
    private static final List<Function<ItemStack, Firearm>> KINDS = new ArrayList<>();

    static {
        register(Crossbow::of);
    }

    private Firearms() {}

    /** @param kind how to work a stack, or null if it is none of this kind's */
    public static void register(Function<ItemStack, Firearm> kind) {
        KINDS.add(kind);
    }

    /** How to work {@code stack}; null if it is no gun. */
    public static @Nullable Firearm of(ItemStack stack) {
        for (Function<ItemStack, Firearm> kind : KINDS) {
            Firearm gun = kind.apply(stack);
            if (gun != null) return gun;
        }
        return null;
    }

    /** A gun mod turned out to be another version than this was built against, with something missing. */
    public static void unlinked(LinkageError e) {
        LOG.warn("Bandits do not know this version of a gun mod, and cannot use its guns: {}", e.toString());
    }
}
