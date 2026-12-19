package dev.apoc.trade.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Treatment, {@code "treat"} among a merchant's services (design doc: trade, 治疗; the lead, 2026-12-19): the wounds to the
 * body mended at once, for money: in the infirmary or at the nun's. Aboard the ark ({@code ArkQuery.aboard}, lib
 * 1.30.0) the nun is the infirmary's, so while apoc-ark says the infirmary is not working
 * ({@code ArkQuery.moduleAvailable(apoc_ark:infirmary)}) she refuses, and says why; a nun on the surface (a camp's)
 * treats whatever state it is in, and without apoc-ark nobody is aboard. What is mended, and what is not (illnesses and what is inside the body,
 * which need medicine), is apoc-medical's, through the lib's {@code MedicalApi.treatment} and {@code treat} (lib
 * 1.30.0); without apoc-medical nobody has wounds and the service is not offered.
 *
 * <p>The rows are the player and each of his companions ({@code CompanionQuery}) within {@link #RANGE} blocks of the
 * merchant (of the player where there is none), alive and with something to mend: one who is down is got up first. A
 * row's slot is the patient's entity id. The price is the config's {@code [services]}: each point of health the parts
 * are short of, each injury, each part at zero, the lethal wound. The player pays for all; the money counts towards the
 * merchant's faction's trust as any service's does. Paid at most what the screen showed: the price moves as wounds
 * bleed and heal, so a higher one is refused (the screen is drawn again), a lower one is what is paid.
 */
public final class Treat implements MerchantService {
    public static final String ID = "treat";
    public static final Treat INSTANCE = new Treat();
    public static final Codec<Treat> CODEC = Codec.STRING.comapFlatMap(
            s -> ID.equals(s) ? DataResult.success(INSTANCE) : DataResult.error(() -> "No such service: " + s), t -> ID);
    /** The ark's infirmary, an ark module. */
    public static final ResourceLocation INFIRMARY = ResourceLocation.fromNamespaceAndPath("apoc_ark", "infirmary");
    /** How near the merchant a patient has to be, in blocks. */
    public static final double RANGE = 8;

    private Treat() {}

    @Override
    public String id() {
        return ID;
    }

    /** Only with apoc-medical: without it nobody has wounds to mend. */
    @Override
    public boolean available() {
        return ApocServices.present(MedicalApi.KEY);
    }

    @Override
    public List<ServiceView> offers(ServerPlayer player, Seller seller) {
        Optional<Component> closed = closed(counter(player, seller));
        List<ServiceView> out = new ArrayList<>();
        for (LivingEntity patient : patients(player, seller)) {
            MedicalApi.Treatment treatment = MedicalApi.get().treatment(patient).orElse(null);
            if (treatment == null) continue;
            long price = price(treatment);
            ShelfView.Price paying = ShelfView.price(player, Service.costs(price));
            out.add(new ServiceView(ID, patient.getId(), treatment.lines(), price, paying.lines(), closed.or(paying::reason),
                    Optional.of(patient.getDisplayName())));
        }
        return out;
    }

    @Override
    public Optional<Component> serve(ServerPlayer player, Seller seller, int slot, long expected) {
        Optional<Component> refused = MerchantService.refused(player);
        if (refused.isPresent()) return refused;
        Optional<Component> closed = closed(counter(player, seller));
        if (closed.isPresent()) return closed;
        LivingEntity patient = patients(player, seller).stream().filter(p -> p.getId() == slot).findFirst().orElse(null);
        MedicalApi.Treatment treatment = patient == null ? null : MedicalApi.get().treatment(patient).orElse(null);
        if (treatment == null || price(treatment) > expected) return Optional.of(Component.translatable("apoc_trade.recycler.changed"));
        Optional<Component> unpaid = ShelfTrade.pay(player, Service.costs(price(treatment)), "service " + ID);
        if (unpaid.isPresent()) return unpaid;
        MedicalApi.get().treat(patient);
        return Optional.empty();
    }

    @Override
    public Component doneTo(ServerPlayer player, int slot) {
        Entity patient = player.level().getEntity(slot);
        return patient != null ? patient.getDisplayName() : Component.empty();
    }

    /** What treating what {@code treatment} lists costs now, by the config. */
    public static long price(MedicalApi.Treatment treatment) {
        return price(treatment, TradeConfig.rules().services());
    }

    /** What treating what {@code treatment} lists costs by {@code rules}: each point short, each injury, each part at zero, the lethal wound. */
    public static long price(MedicalApi.Treatment treatment, TradeConfig.ServiceRules rules) {
        double cost = treatment.missing() * rules.treatPoint() + treatment.wounds() * rules.treatWound()
                + treatment.disabled() * rules.treatDisabled() + (treatment.lethal() ? rules.treatLethal() : 0);
        return (long) Math.ceil(cost - 1e-6);
    }

    /**
     * Why nobody is treated at {@code counter} now: it is aboard the ark, and the ark's infirmary is not working. Empty on
     * the surface, and without apoc-ark.
     */
    public static Optional<Component> closed(Entity counter) {
        MinecraftServer server = counter.getServer();
        return closed(server != null && ApocServices.present(ArkQuery.KEY) && ArkQuery.get().aboard(counter.level()),
                () -> ArkQuery.get().moduleAvailable(server, INFIRMARY));
    }

    /** Why nobody is treated, aboard the ark or not ({@code aboard}) with its infirmary working or not ({@code infirmary}, asked only aboard). */
    static Optional<Component> closed(boolean aboard, BooleanSupplier infirmary) {
        return aboard && !infirmary.getAsBoolean() ? Optional.of(Component.translatable("apoc_trade.service.treat.closed")) : Optional.empty();
    }

    /** Where it is done: the merchant standing there, or with none the player. */
    static Entity counter(ServerPlayer player, Seller seller) {
        return seller.merchant().filter(Entity::isAlive).orElse(player);
    }

    /**
     * Whom {@code player} can have treated at {@code seller}'s: himself and his companions, within {@link #RANGE} of the
     * merchant (of the player where there is none) in the same level, alive.
     */
    public static List<LivingEntity> patients(ServerPlayer player, Seller seller) {
        Entity counter = counter(player, seller);
        Vec3 at = counter.position();
        List<LivingEntity> out = new ArrayList<>();
        if (player.level() == counter.level() && player.isAlive() && player.distanceToSqr(at) <= RANGE * RANGE) out.add(player);
        if (!(counter.level() instanceof ServerLevel level)) return out;
        for (UUID id : CompanionQuery.get().companionsOf(player.getUUID())) {
            if (level.getEntity(id) instanceof LivingEntity companion && companion != player && companion.isAlive()
                    && companion.distanceToSqr(at) <= RANGE * RANGE) out.add(companion);
        }
        return out;
    }
}
