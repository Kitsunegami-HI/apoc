package dev.apoc.trade.client;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.net.TradePayloads;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;

/**
 * Recipes nobody can make ({@link dev.apoc.trade.research.CraftingGate#banned}): the client forgets them, so that no
 * bench and no recipe viewer shows them. The server tells which before it sends the recipes.
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class HiddenRecipes {
    private static Set<ResourceLocation> hidden = Set.of();

    private HiddenRecipes() {}

    public static void receive(TradePayloads.Hidden p) {
        hidden = Set.copyOf(p.recipes());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onRecipes(RecipesUpdatedEvent event) {
        if (hidden.isEmpty()) return;
        RecipeManager recipes = event.getRecipeManager();
        recipes.replaceRecipes(recipes.getRecipes().stream().filter(r -> !hidden.contains(r.id())).toList());
    }

    @SubscribeEvent
    static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        hidden = Set.of();
    }
}
