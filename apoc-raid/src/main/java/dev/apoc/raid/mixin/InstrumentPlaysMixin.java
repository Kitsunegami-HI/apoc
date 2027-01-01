package dev.apoc.raid.mixin;

import dev.apoc.raid.noise.Music;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Starbloom Orchestra: an instrument with a roll in it, or a whole orchestra before its podium, tells those near by how it stands: as it begins, and every five seconds. */
@Pseudo
@Mixin(targets = {"dev.starbloom.orchestra.music.InstrumentBlockEntity", "dev.starbloom.orchestra.music.orchestra.PodiumBlockEntity"}, remap = false)
public abstract class InstrumentPlaysMixin {
    @Inject(method = "broadcast()V", at = @At("HEAD"), require = 0)
    private void apoc_raid$heard(CallbackInfo ci) {
        Music.plays((BlockEntity) (Object) this);
    }
}
