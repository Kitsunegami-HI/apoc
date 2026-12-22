package dev.apoc.raid.extraction;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.sortie.Sorties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The extraction beacon: set down anywhere on a sortie, indoors and underground too, it takes whoever set it home after
 * {@code beaconSeconds}, with the squadmates within {@code beaconRadius} of it. It is used up as it is set down, and it
 * goes out for good once its owner is more than {@link #STAY} blocks off it. It hums, loud enough for what is near.
 * As with the other ways out ({@link Extractions}), one who is down at the end does not get out by their own beacon.
 */
public final class ExtractionBeacons {
    public static final ResourceLocation BEACON = ApocRaid.id("beacon");
    public static final ResourceLocation LIGHT_BEACON = ApocRaid.id("light_beacon");
    /** How far off its beacon its owner may be, in blocks, across and up or down: a shove is not enough to break it. */
    public static final double STAY = 1;
    /** It is heard this often, in ticks. */
    private static final int HUM_EVERY = 60;

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocRaid.MODID);
    public static final DeferredItem<ExtractionBeaconItem> ITEM = ITEMS.registerItem("extraction_beacon", ExtractionBeaconItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    public static final Supplier<EntityType<LitBeacon>> LIT = ENTITIES.register("extraction_beacon",
            () -> EntityType.Builder.<LitBeacon>of(LitBeacon::new, MobCategory.MISC).sized(0.6f, 0.4f).noSave().noSummon().clientTrackingRange(8).updateInterval(20)
                    .build("extraction_beacon"));

    private static final class Burning {
        private final LitBeacon beacon;
        private final long endsAt;
        private long hums;

        private Burning(LitBeacon beacon, long now, long endsAt) {
            this.beacon = beacon;
            this.endsAt = endsAt;
            hums = now;
        }
    }

    private static final Map<UUID, Burning> BURNING = new HashMap<>();

    private ExtractionBeacons() {}

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
    }

    /** Whether {@code player} has a beacon burning. */
    public static boolean burning(ServerPlayer player) {
        return BURNING.containsKey(player.getUUID());
    }

    /** Whether {@code beacon} is still somebody's: one that is not is gone. */
    static boolean isSomebodys(LitBeacon beacon) {
        return BURNING.values().stream().anyMatch(b -> b.beacon == beacon);
    }

    /**
     * Sets a beacon down at {@code player}'s feet: only on a sortie, standing, one at a time, and if no mod refuses
     * {@code apoc_raid:light_beacon}.
     *
     * @return whether it was (the caller uses the item up)
     */
    public static boolean light(ServerPlayer player) {
        if (!Sorties.current(player).active()) {
            Extractions.tell(player, "beacon.no_sortie");
            return false;
        }
        if (burning(player)) {
            Extractions.tell(player, "beacon.already");
            return false;
        }
        if (!player.onGround()) {
            Extractions.tell(player, "beacon.no_footing");
            return false;
        }
        if (Extractions.refused(player, LIGHT_BEACON)) return false;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        int ticks = RaidConfig.beaconSeconds() * 20;
        LitBeacon beacon = new LitBeacon(level, player.position(), player.getYRot(), now, ticks);
        BURNING.put(player.getUUID(), new Burning(beacon, now, now + ticks));
        level.addFreshEntity(beacon);
        beacon.playSound(SoundEvents.BEACON_ACTIVATE, 1.2f, 1.1f);
        player.displayClientMessage(Component.translatable("apoc_raid.extraction.beacon.lit", RaidConfig.beaconSeconds()), false);
        return true;
    }

    /** One look at {@code player}'s beacon, at game time {@code now}. */
    static void tick(ServerPlayer player, long now) {
        Burning burning = BURNING.get(player.getUUID());
        if (burning == null) return;
        ServerLevel level = player.serverLevel();
        Vec3 at = burning.beacon.position();
        if (burning.beacon.level() != level || !within(player.position(), at, STAY)) {
            forget(player.getUUID());
            Extractions.tell(player, "beacon.left");
            return;
        }
        if (now < burning.endsAt) {
            Extractions.tell(player, "beacon.counting", (burning.endsAt - now + 19) / 20);
            if (now >= burning.hums) {
                burning.hums = now + HUM_EVERY;
                NoiseEvent.post(level, at, (float) RaidConfig.beaconLoudness(), BEACON, player);
                float through = 1 - (burning.endsAt - now) / (float) (RaidConfig.beaconSeconds() * 20);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.2f, 0.8f + 0.9f * through);
            }
            return;
        }
        // Asked again as it ends: one who went down meanwhile is carried out by a squadmate, not by their own beacon.
        if (Extractions.refused(player, LIGHT_BEACON)) {
            forget(player.getUUID());
            return;
        }
        BURNING.remove(player.getUUID());
        burning.beacon.discard();
        level.sendParticles(ParticleTypes.FLASH, at.x, at.y + 1, at.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1, at.z, 60, 0.4, 1.2, 0.4, 0.15);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5f, 1.3f);
        double radius = RaidConfig.beaconRadius();
        List<ServerPlayer> group = Extractions.group(player, m -> m.level() == level && within(m.position(), at, radius));
        for (ServerPlayer member : group) {
            Extractions.forget(member.getUUID());
            Sorties.extract(member, BEACON);
        }
    }

    private static boolean within(Vec3 who, Vec3 at, double radius) {
        double x = who.x - at.x, z = who.z - at.z;
        return x * x + z * z <= radius * radius && Math.abs(who.y - at.y) <= radius;
    }

    /** Puts out the beacon {@code player} has burning, if any. */
    static void forget(UUID player) {
        Burning burning = BURNING.remove(player);
        if (burning == null || burning.beacon.isRemoved()) return;
        burning.beacon.playSound(SoundEvents.BEACON_DEACTIVATE, 1, 1.2f);
        if (burning.beacon.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, burning.beacon.getX(), burning.beacon.getY() + 0.3, burning.beacon.getZ(), 6, 0.1, 0.1, 0.1, 0.01);
        }
        burning.beacon.discard();
    }

    /** For the GameTests: the beacon {@code player} has burning. */
    public static @Nullable LitBeacon of(ServerPlayer player) {
        Burning burning = BURNING.get(player.getUUID());
        return burning == null ? null : burning.beacon;
    }
}
