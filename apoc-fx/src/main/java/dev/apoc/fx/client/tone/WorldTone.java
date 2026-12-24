package dev.apoc.fx.client.tone;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.FxConfig;
import dev.apoc.fx.tone.Tone;
import dev.apoc.fx.tone.ToneRules;
import dev.apoc.fx.tone.ToneRules.BiomeColor;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
import org.slf4j.Logger;

/**
 * Draws vanilla's and other mods' blocks, and the land, water and sky, in the colours of ours: nothing of theirs is copied,
 * their textures are toned as the game loads them ({@link TonedSprites}, and {@link TonedTexture} for rain and snow) and their biomes' colours as they are asked for
 * (dev.apoc.fx.mixin.BiomeMixin). What is toned and how is in {@link ToneRules}, read again with every resource reload (F3+T), and so
 * is the setting {@link FxConfig#WORLD_TONE} that turns it off.
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WorldTone extends SimplePreparableReloadListener<ToneRules> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final FileToIdConverter FILES = FileToIdConverter.json("apoc_fx/tone");
    static final SpriteSourceType SPRITES = new SpriteSourceType(TonedSprites.CODEC);

    /** What the sky lets fall is in no atlas: {@code textures/environment/rain.png}. */
    private static final List<ResourceLocation> WEATHER = List.of(ResourceLocation.withDefaultNamespace("environment/rain"), ResourceLocation.withDefaultNamespace("environment/snow"));

    /** By {@link BiomeColor#ordinal()}; read by the threads that build chunks. */
    private static volatile Tone[] biome = tones(ToneRules.NONE);

    private WorldTone() {}

    @SubscribeEvent
    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new WorldTone());
    }

    @SubscribeEvent
    static void register(RegisterSpriteSourceTypesEvent event) {
        event.register(ApocFx.id("toned"), SPRITES);
    }

    /** The rules of all resource packs in the order of their names; none with the setting off. A file that does not parse is logged and left out. */
    static ToneRules read(ResourceManager resources) {
        if (!FxConfig.worldTone()) return ToneRules.NONE;
        List<ToneRules> files = new ArrayList<>();
        new TreeMap<>(FILES.listMatchingResources(resources)).forEach((file, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                ToneRules.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .resultOrPartial(error -> LOG.error("tone rules {}: {}", file, error)).ifPresent(files::add);
            } catch (Exception e) {
                LOG.error("tone rules {} cannot be read", file, e);
            }
        });
        return ToneRules.join(files);
    }

    @Override
    protected ToneRules prepare(ResourceManager resources, ProfilerFiller profiler) {
        return read(resources);
    }

    @Override
    protected void apply(ToneRules rules, ResourceManager resources, ProfilerFiller profiler) {
        biome = tones(rules);
        for (ResourceLocation id : WEATHER) {
            ResourceLocation file = id.withPath(path -> "textures/" + path + ".png");
            Minecraft.getInstance().getTextureManager().register(file, new TonedTexture(file, rules.sprite(id)));
        }
        LOG.info("apoc-fx: {} rules to tone textures, {} biome colours toned", rules.sprites().size(), rules.biome().size());
    }

    private static Tone[] tones(ToneRules rules) {
        Tone[] tones = new Tone[BiomeColor.values().length];
        for (BiomeColor c : BiomeColor.values()) tones[c.ordinal()] = rules.biome(c);
        return tones;
    }

    /** A colour a biome gives, {@code 0x??RRGGBB}, as it is to be seen. */
    public static int biome(BiomeColor what, int color) {
        Tone tone = biome[what.ordinal()];
        return tone == Tone.NONE ? color : tone.rgb(color);
    }
}
