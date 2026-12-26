package dev.apoc.guns.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.client.resource.pojo.display.SoundData;
import com.tacz.guns.client.sound.GunSoundInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import dev.apoc.guns.client.Reloads;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A gun's reload in one long sound: as fast as the player reloads. */
@Mixin(value = SoundPlayManager.class, remap = false)
abstract class SoundPlayManagerMixin {
    @WrapOperation(method = "playReloadSound", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/sound/SoundPlayManager;playClientSound(Lnet/minecraft/world/entity/Entity;Lcom/tacz/guns/client/resource/pojo/display/SoundData;FFI)Lcom/tacz/guns/client/sound/GunSoundInstance;"))
    private static GunSoundInstance apoc_guns$reload(Entity whose, SoundData sound, float volume, float pitch, int distance, Operation<GunSoundInstance> original) {
        return original.call(whose, sound, volume, Reloads.pitch(whose, pitch), distance);
    }
}
