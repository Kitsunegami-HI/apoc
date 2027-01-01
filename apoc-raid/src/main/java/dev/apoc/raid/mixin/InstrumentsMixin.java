package dev.apoc.raid.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.raid.noise.Music;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Starbloom Orchestra: the notes a player plays reach the server, on a block and on what is in the hand. Without that mod, or with one that has it otherwise, nothing is told. */
@Pseudo
@Mixin(targets = "dev.starbloom.orchestra.music.Instruments", remap = false)
public abstract class InstrumentsMixin {
    /** Whether so many notes more are let through: if so they are played on to those near by. */
    @ModifyExpressionValue(method = {"live", "held"}, at = @At(value = "INVOKE",
            target = "Ldev/starbloom/orchestra/music/Instruments;take(Lnet/minecraft/server/level/ServerPlayer;IJ)Z"), require = 0)
    private static boolean apoc_raid$heard(boolean taken, @Local ServerPlayer player) {
        if (taken) Music.played(player);
        return taken;
    }
}
