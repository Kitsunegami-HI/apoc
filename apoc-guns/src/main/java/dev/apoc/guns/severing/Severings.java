package dev.apoc.guns.severing;

import com.mojang.serialization.Codec;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Ballistics;
import dev.apoc.guns.round.RoundType;
import dev.apoc.guns.tacz.GunEvents;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * How well a bullet takes a limb off for the damage it does, by its calibre (lib 1.54.0's {@link Severing}): data,
 * {@code data/<namespace>/apoc_guns/severing/<name>.json}, {@code {"tacz:50ae": 1.2}}, as a share of a sword's. A calibre
 * that is not in it takes nothing off, as nothing does that is no blow by hand and nobody has spoken for (the lead,
 * 2026-12-26). A special round changes it by its {@code severing} (a slug more,
 * armour-piercing less). Each pellet of a shot is worth this: whoever books the hits adds them up.
 *
 * <p>Only the bullet itself is a shot: not the blast of an explosive one, nor the blow of one that armour stopped
 * ({@link Ballistics#BLUNT}), which takes nothing off.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Severings implements Severing.Shot {
    /** The value special rounds change, among a gun's. */
    public static final String KEY = "severing";

    private static volatile Map<ResourceLocation, Double> now = Map.of();

    static final CodecJsonLoader<Map<ResourceLocation, Double>> LOADER = new CodecJsonLoader<>("apoc_guns/severing", Codec.unboundedMap(ResourceLocation.CODEC, Codec.doubleRange(0, 1000))) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Double>> entries) {
            Map<ResourceLocation, Double> all = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> entry.getValue().forEach(all::putIfAbsent));
            now = Map.copyOf(all);
        }
    };

    @Override
    public OptionalDouble of(DamageSource source) {
        return source.is(Ballistics.BULLETS) && source.getDirectEntity() instanceof EntityKineticBullet bullet
                ? OptionalDouble.of(of(bullet.getAmmoId(), GunEvents.round(bullet))) : OptionalDouble.empty();
    }

    /** What a bullet of {@code ammo} is worth, of {@code round} if it is a special one; 0 if the data has nothing of {@code ammo}. */
    public static double of(ResourceLocation ammo, Optional<RoundType> round) {
        double base = now.getOrDefault(ammo, 0.0);
        return round.map(type -> type.change(KEY, ammo, base)).orElse(base);
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
