package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.rescue.CarriedSnapshot;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.squad.Squads;
import dev.apoc.gear.Gear;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadView;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

/**
 * Server-thread handoff between a world entity and its owner's roster. A hire's duty flag is
 * the owner's choice. Only a deployed hire takes a squad place. Never re-run recruitment on restore.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Roster {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String GENERATION = "apoc_companion:roster_generation";
    private static final Set<CompanionEntity> ARRIVING = new HashSet<>();
    private static final TicketType<ChunkPos> LEGACY = TicketType.create("apoc_companion_roster", Comparator.comparingLong(ChunkPos::toLong), 80);

    private Roster() {}

    static void markNew(CompanionEntity her) {
        her.getPersistentData().putLong(GENERATION, 0);
    }

    private static boolean matches(Hires.Hire hire, CompanionEntity her) {
        return hire.companion().equals(her.getUUID()) && hire.owner().equals(her.getOwnerUUID())
                && hire.who().equals(Recruiting.who(her)) && !her.keepsShop() && !her.candidate();
    }

    /** A rescue or a watch belongs at its world position until the rescue system resolves it. */
    public static boolean movable(Hires.Hire hire) {
        return hire.plight() == Plight.FINE && hire.waiting().isEmpty();
    }

    private static CompoundTag snapshot(CompanionEntity her) {
        Gear.of(her).flush();
        CompoundTag tag = her.saveWithoutId(new CompoundTag());
        tag.remove("Passengers");
        tag.remove("leash");
        tag.remove("Leash");
        return tag;
    }

    /** Snapshot before discard. No death, item drops, hire fee or fresh loadout. */
    public static boolean park(Hires hires, Hires.Hire hire, CompanionEntity her) {
        UUID id = her.getUUID();
        if (!movable(hire) || !matches(hire, her) || !her.isAlive() || hires.parked(id)) return false;
        ServerPlayer carrier = her.getVehicle() instanceof ServerPlayer player ? player : null;
        her.getUpFromBed();
        if (her.isPassenger()) her.stopRiding();
        her.ejectPassengers();
        her.getNavigation().stop();
        hires.remember(id, snapshot(her), true);
        her.discard();
        Squads.recalled(her.getServer(), hire.owner(), id);
        if (carrier != null) CarriedSnapshot.write(carrier);
        return true;
    }

    public static boolean summon(ServerPlayer owner, Hires.Hire hire) {
        Hires hires = Hires.of(owner.server);
        UUID id = hire.companion();
        if (!owner.getUUID().equals(hire.owner()) || !hires.of(id).filter(hire::equals).isPresent() || !movable(hire) || !hires.parked(id)
                || Whereabouts.find(owner.server, id) != null || SquadView.get().room(owner) < 1) return false;
        CompoundTag tag = hires.snapshot(id).orElseThrow();
        if (!tag.hasUUID("UUID") || !tag.getUUID("UUID").equals(id) || !tag.hasUUID("owner")
                || !tag.getUUID("owner").equals(hire.owner())) return false;
        ServerLevel level = owner.serverLevel();
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        if (her == null) return false;
        try {
            her.load(tag);
        } catch (RuntimeException ex) {
            LOG.error("Could not read companion {}, keeping her saved data", id, ex);
            return false;
        }
        if (!matches(hire, her) || !her.isAlive() || !Arrival.place(owner, her)) return false;
        long generation = hires.generation(id) + 1;
        her.getPersistentData().putLong(GENERATION, generation);
        ARRIVING.add(her);
        try {
            if (!level.addFreshEntity(her)) return false;
        } finally {
            ARRIVING.remove(her);
        }
        hires.arrived(id, generation);
        Squads.returned(owner, id);
        hires.setOnDuty(id, true);
        hires.seen(id, GlobalPos.of(level.dimension(), her.blockPosition()));
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void joining(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity her)
                || her.getOwnerUUID() == null || ARRIVING.contains(her)) return;
        Hires hires = Hires.of(level.getServer());
        UUID id = her.getUUID();
        long generation = her.getPersistentData().getLong(GENERATION);
        Hires.Hire hire = hires.of(id).orElse(null);
        if (hires.parked(id) || generation != hires.generation(id)
                || hire != null && !hire.owner().equals(her.getOwnerUUID())
                || hire == null && her.getPersistentData().contains(GENERATION)) {
            event.setCanceled(true);
            return;
        }
        if (event.loadedFromDisk() && hire != null) hires.reconcile.add(id);
    }

    /** Keep a fallback when the owner's chunk unloads before the owner logs out. */
    @SubscribeEvent
    static void unloaded(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity her)
                || her.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK || her.getOwnerUUID() == null) return;
        Hires hires = Hires.of(level.getServer());
        UUID id = her.getUUID();
        Hires.Hire hire = hires.of(id).orElse(null);
        if (hire == null || !movable(hire) || !matches(hire, her) || hires.parked(id) || her.getHealth() <= 0) return;
        if (her.getPersistentData().getLong(GENERATION) != hires.generation(id)) return;
        boolean park = !hire.onDuty() || level.getServer().getPlayerList().getPlayer(hire.owner()) == null;
        CompoundTag tag = snapshot(her);
        MedicalApi medical = MedicalApi.get();
        tag.putBoolean("apoc_can_recall", !medical.isDowned(her) && !medical.isOut(her) && !her.laidUp() && !her.isPassenger() && !her.isVehicle());
        hires.remember(id, tag, park);
    }

    @SubscribeEvent
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner) depart(owner);
    }

    @SubscribeEvent
    static void stopping(ServerStoppingEvent event) {
        for (ServerPlayer owner : event.getServer().getPlayerList().getPlayers()) depart(owner);
    }

    private static void depart(ServerPlayer owner) {
        Hires hires = Hires.of(owner.server);
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            Hires.Hire hire = hires.of(id).orElseThrow();
            if (hires.parked(id)) continue;
            CompanionEntity her = Whereabouts.find(owner.server, id);
            if (movable(hire) && (her != null ? park(hires, hire, her) : hires.parkBackup(id))) continue;
            hires.reconcile.add(id);
        }
    }

    @SubscribeEvent
    static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer owner)) return;
        Hires hires = Hires.of(owner.server);
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            Hires.Hire hire = hires.of(id).orElseThrow();
            if (hires.parked(id) || !movable(hire)) continue;
            hires.reconcile.add(id);
            if (Whereabouts.find(owner.server, id) != null) continue;
            if (hires.parkBackup(id)) continue;
            hires.locate.add(id);
            // One bounded ticket for an older save with only a last sighting. Never fabricate a replacement.
            hire.seen().ifPresent(at -> {
                ServerLevel level = owner.server.getLevel(at.dimension());
                ChunkPos pos = new ChunkPos(at.pos());
                if (level != null) level.getChunkSource().addRegionTicket(LEGACY, pos, 1, pos);
            });
        }
    }

    /** Called by the existing once-a-second whereabouts pass after player and chunk loading. */
    public static void tick(MinecraftServer server, Hires hires, Hires.Hire hire, @Nullable CompanionEntity her) {
        UUID id = hire.companion();
        if (her != null) hires.clearBackup(id);
        if (!movable(hire)) return;
        if (hires.parked(id)) {
            hires.reconcile.remove(id);
            hires.locate.remove(id);
            if (hire.onDuty()) {
                ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
                if (owner != null && owner.isAlive() && !owner.isSpectator()) summon(owner, hire);
            }
        } else if (her != null && hires.reconcile.remove(id)) {
            ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
            boolean legacy = hires.locate.remove(id);
            if (!hire.onDuty() || owner == null || legacy) park(hires, hire, her);
        }
    }
}
