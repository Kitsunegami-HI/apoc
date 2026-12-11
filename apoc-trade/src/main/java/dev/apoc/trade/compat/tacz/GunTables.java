package dev.apoc.trade.compat.tacz;

import com.tacz.guns.inventory.GunSmithTableMenu;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.research.CraftingGate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

/**
 * Timeless and Classics Zero's benches (built against 1.2.0-hotfix2), all three of which open one menu: where guns are
 * had by blueprint, they make what {@link CraftingGate} allows. Loaded only when it is installed. It asks nobody before
 * it makes a thing, so as a player opens its menu they are given one of ours in its place, which does.
 */
public final class GunTables {
    private static boolean off;

    private GunTables() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(GunTables::onOpen);
    }

    private static void onOpen(PlayerContainerEvent.Open event) {
        if (off || !(event.getEntity() instanceof ServerPlayer player)) return;
        try {
            if (!(event.getContainer() instanceof GunSmithTableMenu menu) || menu != player.containerMenu) return;
            player.containerMenu = new Held(menu, player.getInventory());
            if (TradeConfig.rules().gunsByBlueprint()) TradePayloads.lockedRecipes(player, player.containerMenu, CraftingGate.locked(player));
        } catch (LinkageError e) {
            off = true;
            GunMods.unlinked("tacz", e);
        }
    }

    /** TaCZ's menu, but for what the player may not make. It has no slots, so there is nothing to keep in step with the client. */
    private static final class Held extends GunSmithTableMenu {
        Held(GunSmithTableMenu menu, Inventory inventory) {
            super(menu.containerId, inventory, menu.getBlockId());
        }

        @Override
        public void doCraft(ResourceLocation recipe, Player player) {
            if (TradeConfig.rules().gunsByBlueprint() && player instanceof ServerPlayer p && !CraftingGate.why(p, recipe).isEmpty()) return;
            super.doCraft(recipe, player);
        }
    }
}
