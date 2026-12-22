package dev.apoc.raid.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.compat.guns.MagazineLoot;
import dev.apoc.raid.compat.superbwarfare.SuperbWarfareCompat;
import dev.apoc.raid.compat.tacz.TaczCompat;
import dev.apoc.raid.loot.GunLoot;
import dev.apoc.raid.loot.LootByValue;
import java.util.function.Consumer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * The gun mods raid hears ({@code dev.apoc.raid.noise.Gunshots}) and finds guns, and magazines, of ({@link GunLoot}). Each
 * one's classes are touched only if it is installed; if it turns out to be another version than raid was built against,
 * with something missing, raid leaves it alone, with a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

    private GunMods() {}

    public static void init() {
        load("tacz", () -> TaczCompat.init());
        load("superbwarfare", () -> SuperbWarfareCompat.init());
        load("apoc_guns", () -> loot("apoc_guns", new MagazineLoot()));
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

    /** Asks {@code loot} about the things found, until something of {@code mod}'s turns out to be missing. */
    public static void loot(String mod, GunLoot loot) {
        LootByValue.guns(new GunLoot() {
            private boolean off;

            @Override
            public boolean known(ItemStack stack) {
                try {
                    return off || loot.known(stack);
                } catch (LinkageError e) {
                    stop(e);
                    return true;
                }
            }

            @Override
            public void found(ItemStack stack, RandomSource random) {
                try {
                    if (!off) loot.found(stack, random);
                } catch (LinkageError e) {
                    stop(e);
                }
            }

            @Override
            public ItemStack round(ItemStack gun) {
                try {
                    return off ? ItemStack.EMPTY : loot.round(gun);
                } catch (LinkageError e) {
                    stop(e);
                    return ItemStack.EMPTY;
                }
            }

            @Override
            public ItemStack magazine(ItemStack gun, ItemStack round) {
                try {
                    return off ? ItemStack.EMPTY : loot.magazine(gun, round);
                } catch (LinkageError e) {
                    stop(e);
                    return ItemStack.EMPTY;
                }
            }

            @Override
            public int holds(ItemStack magazine) {
                try {
                    return off ? 0 : loot.holds(magazine);
                } catch (LinkageError e) {
                    stop(e);
                    return 0;
                }
            }

            private void stop(LinkageError e) {
                off = true;
                unlinked(mod, e);
            }
        });
    }

    private static void unlinked(String mod, LinkageError e) {
        LOG.warn("apoc-raid does not know this version of {}, and leaves it alone: {}", mod, e.toString());
    }
}
