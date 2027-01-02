package dev.apoc.instance.mixin.client;

import dev.apoc.instance.client.DreamSky;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LevelTimeAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** In the dream it is as late as its station has it ({@link DreamSky}), whatever the time of the world. */
@Mixin(ClientLevel.class)
abstract class ClientLevelHourMixin implements LevelTimeAccess {
    @ModifyVariable(method = "setDayTime", at = @At("HEAD"), argsOnly = true)
    private long apoc_instance$hour(long time) {
        ClientLevel self = (ClientLevel) (Object) this;
        return DreamSky.over(self) ? DreamSky.standing() : time;
    }

    /** Its dimension has one time for all of them. */
    @Override
    public float getTimeOfDay(float partialTick) {
        ClientLevel self = (ClientLevel) (Object) this;
        return DreamSky.over(self) ? DreamSky.sun() : dimensionType().timeOfDay(dayTime());
    }
}
