package dev.apoc.gear.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Vanilla's working out of what a crafting grid makes, for the inventory screen's 2x2 grid: the same code as the
 * crafting table's and the vanilla inventory's, so whatever other mods do to it (apoc-trade's locked recipes) holds here.
 */
@Mixin(CraftingMenu.class)
public interface CraftingMenuAccess {
    @Invoker("slotChangedCraftingGrid")
    static void apoc_gear$changed(AbstractContainerMenu menu, Level level, Player player, CraftingContainer grid, ResultContainer result,
                                  @Nullable RecipeHolder<CraftingRecipe> recipe) {
        throw new AssertionError();
    }
}
