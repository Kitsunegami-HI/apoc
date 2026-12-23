package dev.apoc.land.client;

import dev.apoc.land.ApocLand;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.BiomeAmbientSoundsHandler;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

/**
 * The wind over the land, which is its biome's ambient loop. The game plays that by the biome alone, and the biome goes on
 * down to bedrock; here it is as loud as there is sky to be seen, and in a cellar or a mine there is none. So are the drops
 * and the wood that are heard in it.
 */
@EventBusSubscriber(modid = ApocLand.MODID, value = Dist.CLIENT)
final class LandWind extends AbstractTickableSoundInstance {
    /** The most the volume moves in a tick: three seconds from silence to full. */
    private static final float STEP = 1 / 60f;
    private static final Map<ResourceLocation, LandWind> PLAYING = new HashMap<>();

    private final ResourceLocation id;

    private LandWind(SoundEvent sound) {
        super(sound, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.id = sound.getLocation();
        looping = true;
        delay = 0;
        relative = true;
        attenuation = Attenuation.NONE;
        volume = 0;
    }

    /** How much of the sky there is where one listens, 0 to 1. */
    private static float open(Minecraft mc) {
        return mc.level.getBrightness(LightLayer.SKY, BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition())) / 15f;
    }

    private static boolean ours(ResourceLocation sound) {
        return sound.getNamespace().equals(ApocLand.MODID);
    }

    @SubscribeEvent
    static void onPlay(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || !ours(sound.getLocation()) || sound instanceof LandWind) return;
        Minecraft mc = Minecraft.getInstance();
        if (sound instanceof BiomeAmbientSoundsHandler.LoopSoundInstance || mc.level == null || sound.getSource() == SoundSource.AMBIENT && mc.level.random.nextFloat() >= open(mc)) event.setSound(null);
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        // Not active: silent for long, no free channel, or the sound engine began anew.
        PLAYING.values().removeIf(w -> !mc.getSoundManager().isActive(w));
        mc.level.getBiome(mc.player.blockPosition()).value().getAmbientLoop().map(Holder::value).filter(s -> ours(s.getLocation())).ifPresent(s -> {
            if (PLAYING.containsKey(s.getLocation()) || open(mc) == 0) return;
            LandWind wind = new LandWind(s);
            PLAYING.put(s.getLocation(), wind);
            mc.getSoundManager().play(wind);
        });
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        boolean here = mc.level.getBiome(mc.player.blockPosition()).value().getAmbientLoop().filter(s -> s.value().getLocation().equals(id)).isPresent();
        float want = here ? open(mc) : 0;
        volume += Mth.clamp(want - volume, -STEP, STEP);
        if (want <= 0 && volume <= 0) stop();
    }

    /** It starts from silence; the sound engine would not start it otherwise. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    @SubscribeEvent
    static void onLogOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PLAYING.values().forEach(LandWind::stop);
        PLAYING.clear();
    }
}
