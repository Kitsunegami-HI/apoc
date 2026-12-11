package dev.apoc.guns.wear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import dev.apoc.guns.ApocGuns;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * How many rounds guns fire before they are worn out: {@code data/<namespace>/apoc_guns/wear/<name>.json}.
 *
 * @param kinds by what kind of gun they are, as their gun packs say: {@code rifle}, {@code pistol}…
 * @param guns  those that are not as others of their kind
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public record Lasting(Map<String, Integer> kinds, Map<ResourceLocation, Integer> guns) {
    static final Codec<Lasting> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, ExtraCodecs.POSITIVE_INT).optionalFieldOf("kinds", Map.of()).forGetter(Lasting::kinds),
            Codec.unboundedMap(ResourceLocation.CODEC, ExtraCodecs.POSITIVE_INT).optionalFieldOf("guns", Map.of()).forGetter(Lasting::guns)
    ).apply(i, Lasting::new));

    static final CodecJsonLoader<Lasting> LOADER = new CodecJsonLoader<>("apoc_guns/wear", CODEC) {};
    /** Of a kind nobody says it of. */
    private static final int OTHERS = 2000;

    /** How many rounds {@code gun} fires, new, before it is worn out. */
    public static int of(ItemStack gun) {
        IGun item = IGun.getIGunOrNull(gun);
        if (item == null) return OTHERS;
        ResourceLocation id = item.getGunId(gun);
        return first(lasting -> lasting.guns.get(id))
                .or(() -> TimelessAPI.getCommonGunIndex(id).map(CommonGunIndex::getType).flatMap(kind -> first(lasting -> lasting.kinds.get(kind)))).orElse(OTHERS);
    }

    private static Optional<Integer> first(Function<Lasting, Integer> of) {
        return LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(entry -> of.apply(entry.getValue())).filter(n -> n != null).findFirst();
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }
}
