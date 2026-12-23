package dev.apoc.fx.client.tone;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.fx.tone.Tone;
import dev.apoc.fx.tone.ToneRules;
import java.util.Map;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * An atlas's source of sprites, as vanilla's {@code directory} and with its two fields, but only of those the
 * {@link ToneRules} change, and toned: put after vanilla's source, they take the place of the untouched ones. In
 * {@code assets/minecraft/atlases/*.json}, type {@code apoc_fx:toned}.
 */
public record TonedSprites(String source, String prefix) implements SpriteSource {
    static final MapCodec<TonedSprites> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.fieldOf("source").forGetter(TonedSprites::source),
            Codec.STRING.fieldOf("prefix").forGetter(TonedSprites::prefix)).apply(i, TonedSprites::new));

    @Override
    public void run(ResourceManager resources, Output output) {
        ToneRules rules = WorldTone.read(resources);
        if (rules.sprites().isEmpty()) return;
        FileToIdConverter files = new FileToIdConverter("textures/" + source, ".png");
        Map<ResourceLocation, Resource> found = files.listMatchingResources(resources);
        found.forEach((file, resource) -> {
            ResourceLocation id = files.fileToId(file).withPrefix(prefix);
            Tone tone = rules.sprite(id);
            if (tone.isNone() || isMaterialMap(file, found)) return;
            output.add(id, loader -> loader.loadSprite(id, resource, (name, size, image, metadata) -> {
                tone(image, tone);
                return new SpriteContents(name, size, image, metadata);
            }));
        });
    }

    /** A resource pack's normal or specular map beside its texture ({@code stone_n.png}): no colours in it, and Iris keeps them out of the atlas. */
    private static boolean isMaterialMap(ResourceLocation file, Map<ResourceLocation, Resource> found) {
        String path = file.getPath();
        if (!path.endsWith("_n.png") && !path.endsWith("_s.png")) return false;
        return found.containsKey(file.withPath(path.substring(0, path.length() - "_n.png".length()) + ".png"));
    }

    private static void tone(NativeImage image, Tone tone) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) image.setPixelRGBA(x, y, tone.abgr(image.getPixelRGBA(x, y)));
        }
    }

    @Override
    public SpriteSourceType type() {
        return WorldTone.SPRITES;
    }
}
