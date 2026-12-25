package dev.apoc.fx.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.shader.ShaderBlocks;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Iris, whose public API has nothing for this. Without it there is no such class, and with one that names blocks another way nothing is
 * told ({@code require = 0}): our plants then stand still, as they did.
 */
@Pseudo
@Mixin(value = BlockMaterialMapping.class, remap = false)
public abstract class BlockMaterialMappingMixin {
    /** Made anew for each shader pack that is loaded, out of the blocks its {@code block.properties} lists. */
    @ModifyReturnValue(method = "createBlockStateIdMap", at = @At("RETURN"), require = 0)
    private static Object2IntMap<BlockState> apoc_fx$ours(Object2IntMap<BlockState> numbers) {
        LogUtils.getLogger().info("apoc-fx: the shader pack takes {} states of our blocks as vanilla's", ShaderBlocks.read(Minecraft.getInstance().getResourceManager()).number(numbers));
        return numbers;
    }
}
