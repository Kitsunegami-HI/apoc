package dev.apoc.trade.merchant;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.trade.service.GunRepair;
import dev.apoc.trade.service.Insure;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.service.Service;
import dev.apoc.trade.service.Treat;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;

/**
 * Who a {@link Merchant} is: {@code data/<namespace>/apoc_trade/merchant/<path>.json}.
 *
 * <pre>{@code
 * {
 *   "name": "Cook Bessie",
 *   "skin": "apoc_trade:textures/entity/merchant/farm.png",
 *   "shelf": "apoc_trade:farm",
 *   "faction": "apoc_trade:farm",
 *   "buyback": "apoc_trade:farm",
 *   "services": ["repair", {"gun_repair": {"loss": 0.06, "price": 0.65}}],
 *   "greetings": ["Right off the stove.", "Grab something to eat."]
 * }
 * }</pre>
 *
 * {@code name} and {@code shelf} (a {@link dev.apoc.trade.shelf.Shelf}'s id) are required. {@code skin} is a picture in
 * the layout of a player's skin (wide arms). Trading with a merchant of a {@link dev.apoc.trade.trust.Faction} earns that
 * faction's trust. It buys what its {@link dev.apoc.trade.buyback.BuybackList} lists, and does the
 * {@link Service}s named, {@link Treat} ({@code "treat"}), {@link Insure} ({@code "insure"}) and {@link GunRepair}. {@code greetings} are text components;
 * using the merchant shows one.
 */
public record MerchantProfile(Component name, ResourceLocation skin, ResourceLocation shelf, Optional<ResourceLocation> faction,
                              Optional<ResourceLocation> buyback, List<MerchantService> services, List<Component> greetings) {
    static final ResourceLocation DEFAULT_SKIN = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");

    private static final Codec<MerchantService> OTHERS = Codec.either(Treat.CODEC, Insure.CODEC)
            .xmap(e -> e.map(t -> t, i -> i), s -> s instanceof Insure i ? Either.right(i) : Either.left((Treat) s));
    private static final Codec<MerchantService> NAMED = Codec.either(Service.CODEC, OTHERS)
            .xmap(e -> e.map(s -> s, t -> t), s -> s instanceof Service named ? Either.left(named) : Either.right(s));
    private static final Codec<MerchantService> SERVICE = Codec.either(NAMED, GunRepair.CODEC)
            .xmap(e -> e.map(s -> s, g -> g), s -> s instanceof GunRepair g ? Either.right(g) : Either.left(s));
    public static final Codec<MerchantProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            ComponentSerialization.CODEC.fieldOf("name").forGetter(MerchantProfile::name),
            ResourceLocation.CODEC.optionalFieldOf("skin", DEFAULT_SKIN).forGetter(MerchantProfile::skin),
            ResourceLocation.CODEC.fieldOf("shelf").forGetter(MerchantProfile::shelf),
            ResourceLocation.CODEC.optionalFieldOf("faction").forGetter(MerchantProfile::faction),
            ResourceLocation.CODEC.optionalFieldOf("buyback").forGetter(MerchantProfile::buyback),
            SERVICE.listOf().optionalFieldOf("services", List.of()).forGetter(MerchantProfile::services),
            ComponentSerialization.CODEC.listOf().optionalFieldOf("greetings", List.of()).forGetter(MerchantProfile::greetings)
    ).apply(i, MerchantProfile::new));

    public static final CodecJsonLoader<MerchantProfile> LOADER = new CodecJsonLoader<>("apoc_trade/merchant", CODEC) {};
}
