package dev.apoc.companion.brain;

import com.mojang.serialization.Codec;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * How far each gun-mod scope magnifies, as data ({@code data/<namespace>/apoc_companion/scopes/<path>.json}: {@code
 * {"zoom": {"tacz:scope_98k": 4.25, ...}}}, every file's table merged): TaCZ keeps a scope's power with its looks, on the
 * client, so a server cannot ask TaCZ. The pack's file is TaCZ's default gun pack's scopes and sights, each at its
 * highest power. A scope not in the data magnifies nothing.
 */
public final class Scopes {
    private static final Codec<Map<ResourceLocation, Float>> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, Codec.floatRange(1, 1000)).fieldOf("zoom").codec();
    private static Map<ResourceLocation, Float> zooms = Map.of();

    public static final CodecJsonLoader<Map<ResourceLocation, Float>> LOADER = new CodecJsonLoader<>("apoc_companion/scopes", CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Float>> entries) {
            Map<ResourceLocation, Float> all = new HashMap<>();
            entries.values().forEach(all::putAll);
            zooms = Map.copyOf(all);
        }
    };

    private Scopes() {}

    /** How many times the scope {@code attachment} magnifies at most; 1 for none, or one not in the data. */
    public static float zoom(@Nullable ResourceLocation attachment) {
        return attachment == null ? 1 : zooms.getOrDefault(attachment, 1F);
    }
}
