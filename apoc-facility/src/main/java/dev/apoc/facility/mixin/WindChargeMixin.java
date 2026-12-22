package dev.apoc.facility.mixin;

import dev.apoc.lib.service.DoorJams;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A gust does nothing to a jammed trapdoor or fence gate, and makes no sound of it either; what blows blocks up still does. */
@Mixin({TrapDoorBlock.class, FenceGateBlock.class})
abstract class WindChargeMixin {
    @Inject(method = "onExplosionHit", at = @At("HEAD"), cancellable = true)
    private void apoc_facility$jammed(BlockState state, Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops, CallbackInfo ci) {
        if (explosion.canTriggerBlocks() && DoorJams.jammed(level, pos)) ci.cancel();
    }
}
