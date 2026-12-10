package dev.apoc.trade.research;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * Recipes that are some {@link Unlock}'s: in a crafting grid they give nothing to a player without it, who is told why
 * on the result's slot; a crafter, which is nobody's, never makes them. With several unlocks for a recipe any will do.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class CraftingGate {
    /** The menus that show a recipe as locked. */
    private static final Set<AbstractContainerMenu> LOCKED = Collections.newSetFromMap(new WeakHashMap<>());

    private CraftingGate() {}

    /** The crafting grid of {@code menu} changed: if it showed a locked recipe, that is gone. */
    public static void changed(ServerPlayer player, AbstractContainerMenu menu) {
        if (LOCKED.remove(menu)) TradePayloads.locked(player, menu, List.of());
    }

    /** Closing a menu empties its grid without another word. */
    @SubscribeEvent
    static void closed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) changed(player, event.getContainer());
    }

    /** Whether {@code player} may craft {@code recipe} in {@code menu}; tells them if not. */
    public static boolean allows(ServerPlayer player, AbstractContainerMenu menu, ResourceLocation recipe) {
        List<Component> why = why(player, recipe);
        if (why.isEmpty()) return true;
        LOCKED.add(menu);
        TradePayloads.locked(player, menu, why);
        return false;
    }

    /** Whether some unlock has {@code recipe}. */
    public static boolean gates(ResourceLocation recipe) {
        return Unlock.LOADER.entries().values().stream().anyMatch(u -> u.recipes().contains(recipe));
    }

    /** Why {@code player} may not craft {@code recipe}; empty if they may. */
    public static List<Component> why(ServerPlayer player, ResourceLocation recipe) {
        List<Component> why = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Unlock> e : Unlock.LOADER.entries().entrySet()) {
            Unlock u = e.getValue();
            if (!u.recipes().contains(recipe)) continue;
            if (Unlocks.has(player, e.getKey())) return List.of();
            if (!why.isEmpty()) continue;
            why.add(Component.translatable("apoc_trade.unlock.locked", u.title()));
            if (u.pieces() > 1) why.add(Component.translatable("apoc_trade.unlock.pieces_have", Unlocks.pieces(player, e.getKey()), u.pieces()));
            u.research().ifPresent(r -> why.add(Component.translatable("apoc_trade.unlock.researched_by", Trust.name(r.faction()))));
        }
        return why;
    }
}
