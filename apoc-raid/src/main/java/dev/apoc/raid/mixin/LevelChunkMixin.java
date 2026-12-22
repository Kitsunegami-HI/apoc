package dev.apoc.raid.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.raid.renewal.RenewedChunk;
import dev.apoc.raid.renewal.Renewals;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Has {@link Renewals} told of every change in a chunk with a building that is renewed, whatever makes it; in any other it costs the look at one field. */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin implements RenewedChunk {
    @Unique
    private boolean apoc_raid$renewed;

    @Override
    public boolean apoc_raid$renewed() {
        return apoc_raid$renewed;
    }

    @Override
    public void apoc_raid$setRenewed(boolean renewed) {
        apoc_raid$renewed = renewed;
    }

    /** Before anything is done: the block there still has its block entity. */
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void apoc_raid$changing(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
        if (apoc_raid$renewed) Renewals.changing((LevelChunk) (Object) this, pos, state);
    }

    /** The last of making the world (fences joined up, water let run), done as the chunk first ticks: that is how it was built. */
    @WrapMethod(method = "postProcessGeneration")
    private void apoc_raid$built(Operation<Void> original) {
        BuildingQuery.lasting(original::call);
    }
}
