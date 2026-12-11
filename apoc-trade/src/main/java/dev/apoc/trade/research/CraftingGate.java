package dev.apoc.trade.research;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.trust.Trust;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * Recipes that are some {@link Unlock}'s: in a crafting grid they give nothing to a player without it, who is told why
 * on the result's slot; a crafter, which is nobody's, never makes them. With several unlocks for a recipe any will do.
 * Where guns are had by blueprint (config {@code [crafting] gunsByBlueprint}), a gun whose recipe is no unlock's cannot
 * be made at all.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class CraftingGate {
    /** The menus that show a recipe as locked. */
    private static final Set<AbstractContainerMenu> LOCKED = Collections.newSetFromMap(new WeakHashMap<>());

    /** What counts as a gun. */
    private static final TagKey<Item> GUNS = TagKey.create(Registries.ITEM, ApocTrade.id("guns"));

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

    /** The recipes nobody can make, for clients not to show. */
    @SubscribeEvent
    static void onSync(OnDatapackSyncEvent event) {
        MinecraftServer server = event.getPlayerList().getServer();
        List<ResourceLocation> banned = banned(server);
        event.getRelevantPlayers().forEach(player -> TradePayloads.hidden(player, banned));
    }

    /** The recipes nobody can make: they make guns, and no unlock has them. */
    public static List<ResourceLocation> banned(MinecraftServer server) {
        if (!TradeConfig.rules().gunsByBlueprint()) return List.of();
        return server.getRecipeManager().getRecipes().stream().filter(r -> banned(r, server)).map(RecipeHolder::id).toList();
    }

    private static boolean banned(RecipeHolder<?> recipe, MinecraftServer server) {
        return TradeConfig.rules().gunsByBlueprint() && recipe.value().getResultItem(server.registryAccess()).is(GUNS) && !gates(recipe.id());
    }

    /** Whether {@code player} may craft {@code recipe} in {@code menu}; tells them if not. */
    public static boolean allows(ServerPlayer player, AbstractContainerMenu menu, ResourceLocation recipe) {
        List<Component> why = why(player, recipe);
        if (why.isEmpty()) return true;
        LOCKED.add(menu);
        TradePayloads.locked(player, menu, why);
        return false;
    }

    /** Whether a crafter may make {@code recipe}. */
    public static boolean crafterMakes(RecipeHolder<?> recipe, MinecraftServer server) {
        return !gates(recipe.id()) && !banned(recipe, server);
    }

    /** Whether some unlock has {@code recipe}. */
    private static boolean gates(ResourceLocation recipe) {
        return Unlock.LOADER.entries().values().stream().anyMatch(u -> u.recipes().contains(recipe));
    }

    /** All the unlocks' recipes that {@code player} may not craft, each with the reason. */
    public static Map<ResourceLocation, List<Component>> locked(ServerPlayer player) {
        Map<ResourceLocation, List<Component>> locked = new HashMap<>();
        for (Unlock u : Unlock.LOADER.entries().values()) {
            for (ResourceLocation recipe : u.recipes()) {
                List<Component> why = why(player, recipe);
                if (!why.isEmpty()) locked.put(recipe, why);
            }
        }
        return locked;
    }

    /** Why {@code player} may not craft {@code recipe}; empty if they may. */
    public static List<Component> why(ServerPlayer player, ResourceLocation recipe) {
        if (player.server.getRecipeManager().byKey(recipe).filter(r -> banned(r, player.server)).isPresent()) {
            return List.of(Component.translatable("apoc_trade.unlock.no_guns"));
        }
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
