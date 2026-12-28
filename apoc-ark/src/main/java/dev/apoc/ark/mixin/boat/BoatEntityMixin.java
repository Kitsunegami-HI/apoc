package dev.apoc.ark.mixin.boat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.Carrying;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moving on a boat one walks about on ({@link Carrying}): its boxes are in the way, and what comes to stand on it goes with it. */
@Mixin(Entity.class)
abstract class BoatEntityMixin implements Aboard.Holder {
    @Unique private Aboard apoc_ark$aboard;

    @Override
    public Aboard apoc_ark$aboard() {
        return apoc_ark$aboard;
    }

    @Override
    public void apoc_ark$aboard(Aboard aboard) {
        apoc_ark$aboard = aboard;
    }

    /** Round the call, not in it: Lithium has its own inside. */
    @WrapOperation(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 apoc_ark$hull(Entity self, Vec3 motion, Operation<Vec3> original) {
        Vec3 got = original.call(self, Carrying.collide(self, motion));
        Carrying.collided(self, got);
        return got;
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void apoc_ark$moved(MoverType type, Vec3 motion, CallbackInfo ci) {
        Carrying.moved((Entity) (Object) this);
    }

    /** Steps sound as on planks; under a deck there is air, or water. */
    @WrapOperation(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState apoc_ark$deck(Level level, BlockPos pos, Operation<BlockState> original) {
        return Carrying.treads((Entity) (Object) this) ? Blocks.SPRUCE_PLANKS.defaultBlockState() : original.call(level, pos);
    }
}
