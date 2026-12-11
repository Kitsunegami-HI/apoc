package dev.apoc.guns.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.client.gameplay.LocalPlayerUnload;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;

/** A gun is unloaded: one with nothing but an empty magazine in it too, of that. */
@Mixin(value = LocalPlayerUnload.class, remap = false)
abstract class LocalPlayerUnloadMixin {
    @WrapMethod(method = "unloadAmmo")
    private void apoc_guns$unload(Operation<Void> original) {
        if (Tacz.known() && Magazines.emptyIn(Minecraft.getInstance().player.getMainHandItem())) PacketDistributor.sendToServer(new Magazines.TakeOut());
        else original.call();
    }
}
