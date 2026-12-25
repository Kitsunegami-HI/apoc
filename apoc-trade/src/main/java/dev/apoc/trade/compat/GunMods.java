package dev.apoc.trade.compat;

import com.mojang.logging.LogUtils;
import dev.apoc.trade.commission.GunSpec;
import dev.apoc.trade.compat.tacz.GunBuilds;
import dev.apoc.trade.compat.tacz.GunNames;
import dev.apoc.trade.compat.tacz.GunTableScreens;
import dev.apoc.trade.compat.tacz.GunTables;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/**
 * The gun mods whose benches {@link dev.apoc.trade.research.CraftingGate} holds, whose guns are sold and wanted by commissions. Each one's classes are touched only if
 * it is installed; if it turns out to be another version than apoc-trade was built against, with something missing, its
 * benches are left alone, with a line in the log.
 */
public final class GunMods {
    private static final Logger LOG = LogUtils.getLogger();

    private static boolean namesOff, buildsOff;
    /** Stands in for the gun mods, in GameTests. */
    @Nullable
    private static Function<ItemStack, Optional<GunSpec.Build>> standIn;
    /** Who was last hit by a gun when (the game's time), and whether it was in the head. */
    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();

    private record Hit(long at, boolean head) {}

    private GunMods() {}

    public static void init(boolean client) {
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            GunTables.init();
            GunBuilds.init();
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

    /** What {@code stack} is made up of, if it is a gun one of them knows. */
    public static Optional<GunSpec.Build> build(ItemStack stack) {
        if (standIn != null) return standIn.apply(stack);
        return ask(() -> GunBuilds.of(stack));
    }

    /** What the gun {@code id} is called; its id if nobody knows it. */
    public static Component gunName(ResourceLocation id) {
        return ask(() -> GunBuilds.gunName(id)).orElseGet(() -> Component.literal(id.toString()));
    }

    /** What the attachment {@code id} is called; its id if nobody knows it. */
    public static Component attachmentName(ResourceLocation id) {
        return ask(() -> GunBuilds.attachmentName(id)).orElseGet(() -> Component.literal(id.toString()));
    }

    private static <T> Optional<T> ask(Supplier<Optional<T>> gunMod) {
        if (buildsOff || !ModList.get().isLoaded("tacz")) return Optional.empty();
        try {
            return gunMod.get();
        } catch (LinkageError e) {
            buildsOff = true;
            LOG.error("apoc-trade does not know this version of tacz: no gun will do for a commission", e);
            return Optional.empty();
        }
    }

    /** {@code victim} is being hit by a bullet, in the head or not. */
    public static void hit(LivingEntity victim, boolean head) {
        HITS.put(victim, new Hit(victim.level().getGameTime(), head));
    }

    /** Whether {@code victim}, dying now, was hit in the head by a gun. */
    public static boolean headshot(LivingEntity victim) {
        Hit hit = HITS.get(victim);
        return hit != null && hit.head && hit.at == victim.level().getGameTime();
    }

    /** For GameTests, which have no gun mod: {@code guns} tells what a stack is until called again with null. */
    public static void standIn(@Nullable Function<ItemStack, Optional<GunSpec.Build>> guns) {
        standIn = guns;
    }

    public static void unlinked(String mod, Throwable e) {
        LOG.error("apoc-trade does not know this version of {}: guns can be made at its benches, or it is not said why they cannot", mod, e);
    }
}
