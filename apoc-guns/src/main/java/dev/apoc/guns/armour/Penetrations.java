package dev.apoc.guns.armour;

import com.mojang.serialization.Codec;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.guns.round.RoundType;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * How well a bullet gets through armour, by its calibre: data, {@code data/<namespace>/apoc_guns/penetration/<name>.json},
 * {@code {"tacz:556x45": 35}}, in the same measure as a class of armour ({@link Armours#PER_CLASS} a class). A calibre
 * that is not in it has the server config's {@code defaultPenetration}. A special round changes it by its
 * {@code penetration} (armour-piercing more, hollow-point less).
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Penetrations {
    /** The value special rounds change, among a gun's. */
    public static final String KEY = "penetration";

    private static volatile Map<ResourceLocation, Double> now = Map.of();

    static final CodecJsonLoader<Map<ResourceLocation, Double>> LOADER = new CodecJsonLoader<>("apoc_guns/penetration", Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 1000))) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
            Map<ResourceLocation, Double> all = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> entry.getValue().forEach(all::putIfAbsent));
            now = Map.copyOf(all);
        }
    };

    private Penetrations() {}

    /** The penetration of a bullet of {@code ammo}, of {@code round} if it is a special one. */
    public static double of(ResourceLocation ammo, Optional<RoundType> round) {
        double base = now.getOrDefault(ammo, GunsConfig.defaultPenetration());
        return round.map(type -> type.change(KEY, ammo, base)).orElse(base);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
