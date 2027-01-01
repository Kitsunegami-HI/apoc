package dev.apoc.medical.miasma;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.radiation.HazmatItem;
import dev.apoc.medical.temperature.Temperature;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Miasma (design doc, medical: body, temperature and miasma). The air where a player is is as foul as apoc-raid says
 * the region's miasma is ({@link RegionQuery}; clean without it), and outdoors during a surge's waves fouler still; near a
 * lit purifying lamp it is a tenth of that ({@link PurifyingLamps}).
 *
 * <p>Each second, each point of it above a mark is breathed in as a dose. What is worn on the head or the face keeps out its
 * share, the best of them ({@link MiasmaProtection}); a mask with a filter spends the filter by as much as it keeps out.
 * The hazmat suit keeps out its share of the rest, as it does radiation. Each second nothing is breathed in, the dose
 * goes down a little. Past three marks the player is sicker, with what being data ({@code illness/miasma.json}); past
 * the fourth they die of it.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Miasma {
    /** The dose, among the body's ({@link Body#doses}), the illness it makes and the damage type it kills by. */
    public static final ResourceLocation MIASMA = ApocMedical.id("miasma");
    public static final ResourceKey<DamageType> DEATH = ResourceKey.create(Registries.DAMAGE_TYPE, MIASMA);

    private Miasma() {}

    /** How foul the air is where {@code player} breathes: what a purifying lamp leaves of it, near one. */
    public static float air(ServerPlayer player) {
        return air(player.serverLevel(), player.getEyePosition(), RegionQuery.get().at(player.serverLevel(), BlockPos.containing(player.getEyePosition())));
    }

    /** The same at {@code eyes}, in a region that is as {@code here}. */
    public static float air(ServerLevel level, Vec3 eyes, RegionQuery.Info here) {
        return air(here, Temperature.openAbove(level, BlockPos.containing(eyes))) * PurifyingLamps.leaves(level, eyes);
    }

    /** How foul the air is in a region as {@code here} has it: its miasma, and more under the open sky ({@code open}) during a surge's waves. */
    public static float air(RegionQuery.Info here, boolean open) {
        float air = here.miasma();
        if (here.surge() == SurgePhase.WAVE && open) air += (float) (double) MedicalConfig.value(MedicalConfig.MIASMA_SURGE_WAVE);
        return air;
    }

    /** Drug interactions depend on the air here, even through a mask. */
    public static void sample(Body body, float air) {
        body.setInMiasma(Subsystem.MIASMA.on() && air > MedicalConfig.value(MedicalConfig.MIASMA_SAFE_BELOW));
    }

    /** What a second of breathing {@code air} gives, before anything worn keeps any out: none at or below the mark. */
    public static float rate(float air) {
        double above = air - MedicalConfig.value(MedicalConfig.MIASMA_SAFE_BELOW);
        return above > 0 ? (float) (above * MedicalConfig.value(MedicalConfig.MIASMA_PER_POINT)) : 0;
    }

    /**
     * {@code player} breathes in {@code dose}: the piece worn on the head or the face that keeps the most of it out does,
     * and spends its filter by as much; the hazmat suit keeps out its share of the rest. Returns what got through.
     */
    public static float breathe(ServerPlayer player, float dose) {
        if (!Subsystem.MIASMA.on() || player.getAbilities().invulnerable || !(dose > 0)) return 0;
        ItemStack mask = mask(player.getItemBySlot(EquipmentSlot.HEAD), GearQuery.get().worn(player).get(GearQuery.FACE), dose);
        float kept = MiasmaProtection.keeps(mask, dose);
        MiasmaProtection.spend(mask, kept, player.getRandom());
        float taken = (dose - kept) * HazmatItem.leak(player);
        if (taken > 0) Bodies.of(player).addDose(MIASMA, taken);
        return taken;
    }

    /** Of {@code head} and {@code face}, the one that keeps the most of {@code dose} out now, the head's if as much; empty for neither. */
    public static ItemStack mask(ItemStack head, ItemStack face, float dose) {
        ItemStack best = ItemStack.EMPTY;
        float most = 0;
        for (ItemStack worn : List.of(head, face)) {
            float kept = MiasmaProtection.keeps(worn, dose);
            if (kept > most) {
                most = kept;
                best = worn;
            }
        }
        return best;
    }

    public static float dose(Body body) {
        return body.doses().getOrDefault(MIASMA, 0f);
    }

    /** Takes {@code amount} of the dose out. */
    public static void purge(Body body, float amount) {
        body.setDose(MIASMA, dose(body) - amount);
    }

    /** How sick of it the body is: 1–3, 0 for not yet. */
    public static int stage(Body body) {
        float dose = dose(body);
        if (!(dose > 0)) return 0;
        if (dose >= MedicalConfig.value(MedicalConfig.MIASMA_SEVERE)) return 3;
        if (dose >= MedicalConfig.value(MedicalConfig.MIASMA_BAD)) return 2;
        return dose >= MedicalConfig.value(MedicalConfig.MIASMA_SICK) ? 1 : 0;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) second(player, body, air(player));
        }
    }

    /** One second of breathing {@code air}, and of the dose they carry. Public for GameTests, which run the clock by hand. */
    public static void second(ServerPlayer player, Body body, float air) {
        sample(body, air);
        if (!Subsystem.MIASMA.on()) {
            body.setDose(MIASMA, 0);
            return;
        }
        float taken = breathe(player, rate(air));
        if (dose(body) > 0 && dose(body) >= MedicalConfig.value(MedicalConfig.MIASMA_LETHAL) && !player.getAbilities().invulnerable) {
            DamagePipeline.kill(player, new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DEATH)));
            return;
        }
        if (!(taken > 0)) purge(body, (float) (double) MedicalConfig.value(MedicalConfig.MIASMA_CLEARS));
    }
}
