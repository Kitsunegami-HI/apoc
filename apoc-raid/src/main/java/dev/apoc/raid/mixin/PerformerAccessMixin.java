package dev.apoc.raid.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.apoc.raid.noise.Music;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Starbloom Orchestra: what it gives others to have their people play, a companion at the piano. True: the note was played. */
@Pseudo
@Mixin(targets = "dev.starbloom.orchestra.music.PerformerAccess", remap = false)
public abstract class PerformerAccessMixin {
    @ModifyReturnValue(method = "strike", at = @At("RETURN"), require = 0)
    private static boolean apoc_raid$heard(boolean struck, @Local(argsOnly = true) Mob musician) {
        if (struck) Music.played(musician);
        return struck;
    }
}
