package dev.apoc.trade.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.trade.research.CraftingGate;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What a crafting grid makes, worked out on the server, the crafting table's and the inventory's alike: nothing, of a
 * recipe the player has yet to unlock. It is where vanilla asks the same for {@code doLimitedCrafting}.
 */
@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    @Inject(method = "slotChangedCraftingGrid", at = @At("HEAD"))
    private static void apoc_trade$changed(AbstractContainerMenu menu, Level level, Player player, CraftingContainer grid, ResultContainer result,
                                           @Nullable RecipeHolder<CraftingRecipe> recipe, CallbackInfo ci) {
        if (player instanceof ServerPlayer p) CraftingGate.changed(p, menu);
    }

    @WrapOperation(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/ResultContainer;setRecipeUsed(Lnet/minecraft/world/level/Level;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/crafting/RecipeHolder;)Z"))
    private static boolean apoc_trade$locked(ResultContainer result, Level level, ServerPlayer player, RecipeHolder<?> recipe, Operation<Boolean> original,
                                             @Local(argsOnly = true) AbstractContainerMenu menu) {
        return CraftingGate.allows(player, menu, recipe.id()) && original.call(result, level, player, recipe);
    }
}
