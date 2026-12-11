package dev.apoc.trade.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.trade.research.CraftingGate;
import java.util.Optional;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A crafter makes nothing that has to be unlocked. */
@Mixin(CrafterBlock.class)
abstract class CrafterBlockMixin {
    @ModifyReturnValue(method = "getPotentialResults", at = @At("RETURN"))
    private static Optional<RecipeHolder<CraftingRecipe>> apoc_trade$locked(Optional<RecipeHolder<CraftingRecipe>> found, @Local(argsOnly = true) Level level) {
        return found.filter(recipe -> level.getServer() == null || CraftingGate.crafterMakes(recipe, level.getServer()));
    }
}
