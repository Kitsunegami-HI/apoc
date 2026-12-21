package dev.apoc.meme.client;

import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.Gunner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

@EventBusSubscriber(modid = ApocMeme.MODID, value = Dist.CLIENT)
public final class GunnerMusic extends AbstractTickableSoundInstance {
    private final Gunner gunner;

    private GunnerMusic(Gunner gunner) {
        super(ApocMeme.TRACK.get(), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.gunner = gunner;
        looping = true;
        volume = .85f;
        tick();
    }

    @SubscribeEvent
    static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide && event.getEntity() instanceof Gunner g)
            Minecraft.getInstance().getSoundManager().play(new GunnerMusic(g));
    }

    @Override public void tick() {
        if (gunner.isRemoved() || gunner.level() != Minecraft.getInstance().level || gunner.age() >= Gunner.LIFETIME) {
            stop();
            return;
        }
        x = gunner.getX();
        y = gunner.getY() + 1;
        z = gunner.getZ();
    }
}
