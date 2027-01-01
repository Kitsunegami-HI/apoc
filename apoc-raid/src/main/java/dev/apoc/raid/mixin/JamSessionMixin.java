package dev.apoc.raid.mixin;

import dev.apoc.raid.noise.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Starbloom Orchestra: some who play together without a podium, or a music box, tell those near by how far they are, every two seconds while they play. */
@Pseudo
@Mixin(targets = "dev.starbloom.orchestra.music.orchestra.JamSession", remap = false)
public abstract class JamSessionMixin {
    @Inject(method = "broadcast()V", at = @At("HEAD"), require = 0)
    private void apoc_raid$heard(CallbackInfo ci) {
        Music.jams(this);
    }
}
