package dev.apoc.guns.mixin;

import com.tacz.guns.network.message.event.ServerMessageGunFinishReload;
import com.tacz.guns.network.message.event.ServerMessageGunFire;
import com.tacz.guns.network.message.event.ServerMessageGunFirePost;
import com.tacz.guns.network.message.event.ServerMessageGunFireSelect;
import com.tacz.guns.network.message.event.ServerMessageGunMelee;
import com.tacz.guns.network.message.event.ServerMessageGunReload;
import com.tacz.guns.network.message.event.ServerMessageGunShoot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What TaCZ tells those who see a gun used (fired, reloaded, swung, its fire mode changed) is the gun as it was then. TaCZ
 * hands the network the stack in the shooter's hand itself, which writes it out a moment later on a thread of its own, while
 * the server goes on changing it: this mod puts the rounds in it on it and takes them off. A component put on or taken off
 * between the network counting them and writing them out has the clients read the rest wrong, and leave the game.
 */
@Mixin(value = {ServerMessageGunFinishReload.class, ServerMessageGunFire.class, ServerMessageGunFirePost.class, ServerMessageGunFireSelect.class,
        ServerMessageGunMelee.class, ServerMessageGunReload.class, ServerMessageGunShoot.class}, remap = false)
abstract class GunMessageMixin {
    // Said again here: a mixin into several classes may not have a field that is remapped.
    @Shadow(remap = false)
    @Final
    @Mutable
    private ItemStack gunItemStack;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void apoc_guns$copy(int shooter, ItemStack gun, CallbackInfo ci) {
        gunItemStack = gun.copy();
    }
}
