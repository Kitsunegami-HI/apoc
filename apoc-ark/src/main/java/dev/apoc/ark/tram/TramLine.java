package dev.apoc.ark.tram;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.travel.Companions;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFx;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.service.Trams;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** The trams that are about (lib {@link Trams}), and taking those in one from where it left to where the next comes in. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class TramLine {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation ISSUER = ApocArk.id("tram");
    private static final int PERMIT_TICKS = 100;

    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocArk.MODID);
    public static final Supplier<EntityType<Tram>> TRAM = TYPES.register("tram", () -> EntityType.Builder.<Tram>of(Tram::new, MobCategory.MISC)
            .sized(3, 3.5f).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).build("tram"));
    public static final Supplier<EntityType<TramSeat>> SEAT = TYPES.register("tram_seat", () -> EntityType.Builder.<TramSeat>of(TramSeat::new, MobCategory.MISC)
            .sized(0.8f, 0.8f).noSave().noSummon().fireImmune().clientTrackingRange(12).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).build("tram_seat"));

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocArk.MODID);
    /** Two strokes of its bell; its doors; and, as long as it goes, its motor and wheels. */
    public static final Supplier<SoundEvent> BELL = sound("bell"), DOORS = sound("doors"), RUNS = sound("run");

    /** Those to be taken on as this tick ends, and whether it is the last time they are asked about. */
    private static final Map<Tram, Boolean> AWAY = new LinkedHashMap<>();
    /** The tram that a player who changes dimension at this moment comes in, and whether all their companions do. */
    private static final Map<UUID, Coming> COMING = new HashMap<>();

    private record Coming(Tram to, boolean everybody) {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register("tram." + name, () -> SoundEvent.createVariableRangeEvent(ApocArk.id("tram." + name)));
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        SOUNDS.register(modBus);
    }

    private TramLine() {}

    static void play(Tram tram, SoundEvent sound, float volume) {
        tram.level().playSound(null, tram.getX(), tram.getY() + 2, tram.getZ(), sound, SoundSource.NEUTRAL, volume, 1);
    }

    /** The lamps go out: nothing is to be seen until they are there. */
    static void dark(ServerPlayer rider) {
        ScreenFx.cover(rider, ScreenCover.black(10, 30, 24));
    }

    static void away(Tram tram, boolean last) {
        AWAY.put(tram, last);
    }

    /** The tram {@code player}, who changes dimension at this moment, comes in. */
    public static @Nullable Tram bringing(ServerPlayer player) {
        Coming coming = COMING.get(player.getUUID());
        return coming == null ? null : coming.to;
    }

    /** Whether all companions of {@code player}, who changes dimension at this moment, in their level come along. */
    public static boolean everybody(ServerPlayer player) {
        Coming coming = COMING.get(player.getUUID());
        return coming != null && coming.everybody;
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (AWAY.isEmpty()) return;
        Map<Tram, Boolean> all = new LinkedHashMap<>(AWAY);
        AWAY.clear();
        all.forEach(TramLine::takeOn);
    }

    private static void takeOn(Tram tram, boolean last) {
        List<ServerPlayer> riders = tram.riders();
        if (tram.isRemoved() || riders.isEmpty()) return;
        Trams.Onward onward = tram.trip().onward(tram).orElse(null);
        Tram next = onward == null ? null : Tram.send(onward.level(), onward.track(), onward.trip(), true).orElse(null);
        if (next == null) {
            if (!last) {
                // Still nothing: it stays dark.
                if (tram.clock() % 20 == 0) riders.forEach(TramLine::dark);
                return;
            }
            LOG.warn("The tram at {} gets nowhere: {} are back on the platform", tram.track().stop(), riders);
            for (ServerPlayer rider : riders) {
                rider.stopRiding();
                Vec3 at = Vec3.atBottomCenterOf(tram.track().stop().above()).add(Vec3.atLowerCornerOf((tram.track().doors() == Trams.Side.LEFT ? tram.track().way().getCounterClockWise()
                        : tram.track().way().getClockWise()).getNormal()).scale(2.5));
                rider.teleportTo(at.x, at.y, at.z);
            }
            tram.emptied();
            return;
        }
        for (ServerPlayer rider : riders) bring(rider, tram, next, tram.trip().everybody());
        tram.emptied();
    }

    /** {@code rider} is in the same place in {@code next} as they are in {@code tram}. */
    private static void bring(ServerPlayer rider, Tram tram, Tram next, boolean everybody) {
        int seat = rider.getVehicle() instanceof TramSeat on ? on.place() : -1;
        Vec3 local = seat < 0 ? Carrying.place(rider, tram) : TramShape.before(seat), at = next.pose().out(local);
        float yaw = (float) (rider.getYRot() - tram.pose().yaw()), pitch = rider.getXRot();
        ServerLevel to = (ServerLevel) next.level();
        boolean away = to != rider.level();
        // Through the gate to another dimension those who go with them are gathered there ({@link Companions}); within one, here.
        COMING.put(rider.getUUID(), new Coming(next, everybody));
        List<Entity> along = away ? List.of() : Companions.along(rider);
        if (away) TravelPermit.grant(rider, to.dimension(), PERMIT_TICKS, ISSUER);
        try {
            rider.stopRiding();
            rider.teleportTo(to, at.x, at.y, at.z, (float) next.pose().yaw() + yaw, pitch);
        } finally {
            COMING.remove(rider.getUUID());
        }
        if (rider.level() != to) return;
        next.trip().brought(rider, next);
        LOG.debug("{} goes on by tram from {} to {}, with {}", rider, tram.track().stop(), next.track().stop(), along);
        for (Entity one : along) {
            boolean sits = Companions.able(one);
            one.stopRiding();
            one.moveTo(at.x, at.y, at.z);
            TramCabin.arrive(next, one, sits);
        }
        if (seat >= 0 && rider.startRiding(next.seats().get(seat), true)) return;
        Carrying.put(rider, next, local, yaw);
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        AWAY.clear();
        COMING.clear();
    }
}
