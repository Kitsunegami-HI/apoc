package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.rescue.CarriedSnapshot;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Beds;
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
    private static final TicketType<ChunkPos> FETCH = TicketType.create("apoc_companion_roster", Comparator.comparingLong(ChunkPos::toLong), 80);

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

    /** A seat that the game never saves would take its passenger with it unless we keep her on unload. */
    public static boolean keepsSnapshot(CompanionEntity her) {
        Hires.Hire hire = current(Hires.of(her.getServer()), her);
        return hire != null && movable(hire);
    }

    private static @Nullable Hires.Hire current(Hires hires, CompanionEntity her) {
        UUID id = her.getUUID();
        Hires.Hire hire = hires.of(id).orElse(null);
        if (hire == null || !matches(hire, her) || hires.parked(id) || her.getHealth() <= 0) return null;
        return her.getPersistentData().getLong(GENERATION) == hires.generation(id) ? hire : null;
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
        return movable(hire) && store(hires, hire, her);
    }

    private static boolean patient(Hires.Hire hire) {
        return hire.plight() == Plight.RESTING && hire.aboard();
    }

    public static boolean dischargeBed(Hires hires, Hires.Hire hire, CompanionEntity her) {
        if (!patient(hire) || hires.care(hire.companion()) == null || !hires.of(hire.companion()).filter(hire::equals).isPresent()) return false;
        hires.care(hire.companion()).pause();
        return store(hires, hire, her);
    }

    private static boolean store(Hires hires, Hires.Hire hire, CompanionEntity her) {
        UUID id = her.getUUID();
        if (!matches(hire, her) || !her.isAlive() || her.isRemoved() || hires.parked(id) || leftover(her)) return false;
        ServerPlayer carrier = her.getVehicle() instanceof ServerPlayer player ? player : null;
        her.bedside(0);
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

    /**
     * Out of the roster and to {@code owner}'s side. He logged off with her in the danger zone and is out of it now: she is
     * where she was then, her things with her, for him to fetch.
     */
    public static boolean summon(ServerPlayer owner, Hires.Hire hire) {
        if (SquadView.get().room(owner) < 1) return false;
        return arrive(owner, hire, Rescues.inDanger(owner.server, hire, null) && !Rescues.inDanger(owner)) != null;
    }

    /** Out of the roster and where she was as she went into it; null if she could not be. */
    public static @Nullable CompanionEntity putBack(ServerPlayer owner, Hires.Hire hire) {
        return arrive(owner, hire, true);
    }

    private static @Nullable CompanionEntity arrive(ServerPlayer owner, Hires.Hire hire, boolean back) {
        return arrive(owner, hire, back, null);
    }

    public static boolean admitBed(ServerPlayer owner, Hires.Hire hire, Beds.Bed bed) {
        if (!patient(hire) || Hires.of(owner.server).care(hire.companion()) == null || bed.taken()) return false;
        return arrive(owner, hire, false, bed) != null;
    }

    private static @Nullable CompanionEntity arrive(ServerPlayer owner, Hires.Hire hire, boolean back, @Nullable Beds.Bed bed) {
        Hires hires = Hires.of(owner.server);
        UUID id = hire.companion();
        if (!owner.getUUID().equals(hire.owner()) || !hires.of(id).filter(hire::equals).isPresent() || !(bed == null ? movable(hire) : patient(hire)) || !hires.parked(id)
                || Whereabouts.find(owner.server, id) != null) return null;
        CompoundTag tag = hires.snapshot(id).orElseThrow();
        if (!tag.hasUUID("UUID") || !tag.getUUID("UUID").equals(id) || !tag.hasUUID("owner")
                || !tag.getUUID("owner").equals(hire.owner())) return null;
        ServerLevel level = back ? hire.seen().map(at -> owner.server.getLevel(at.dimension())).orElse(null) : owner.serverLevel();
        CompanionEntity her = level == null ? null : ApocCompanion.COMPANION.get().create(level);
        if (her == null) return null;
        try {
            her.load(tag);
        } catch (RuntimeException ex) {
            LOG.error("Could not read companion {}, keeping her saved data", id, ex);
            return null;
        }
        if (!matches(hire, her) || !her.isAlive()) return null;
        if (back) {
            ChunkPos chunk = her.chunkPosition();
            level.getChunkSource().addRegionTicket(FETCH, chunk, 1, chunk);
            level.getChunk(chunk.x, chunk.z);
        } else if (bed != null) {
            her.bedside(1 + hires.care(id).stage());
            her.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            her.moveTo(bed.head().getX() + .5, bed.head().getY() + .6, bed.head().getZ() + .5, bed.toHead().toYRot(), 0);
            her.resetFallDistance();
        } else if (!Arrival.place(owner, her)) {
            return null;
        }
        long generation = hires.generation(id) + 1;
        her.getPersistentData().putLong(GENERATION, generation);
        // On duty as she joins the level: a full cabin of the ark's lets in his squad mates, no other creature.
        hires.leaving(id);
        if (bed == null) hires.setOnDuty(id, true);
        boolean in = false;
        ARRIVING.add(her);
        try {
            in = level.addFreshEntity(her);
            if (in && bed != null) {
                in = false;
                var current = Beds.at(level, bed.head());
                if (bed.equals(current) && Beds.operational(owner, current)) {
                    if (bed.surgery()) in = MedicalApi.get().lieOnSurgeryBed(her, bed.head());
                    else {
                        her.startSleeping(bed.head());
                        in = her.bed() != null && her.bed().head().equals(bed.head());
                    }
                }
            }
        } finally {
            ARRIVING.remove(her);
            if (!in) {
                if (bed != null && her.isAddedToLevel()) {
                    her.getUpFromBed();
                    her.discard();
                }
                hires.parkBackup(id);
                hires.setOnDuty(id, hire.onDuty());
            }
        }
        if (!in) return null;
        hires.arrived(id, generation);
        if (bed == null) Squads.returned(owner, id);
        hires.seen(id, GlobalPos.of(level.dimension(), her.blockPosition()));
        return her;
    }

    /** Her as she went into the roster, to be asked of what she is; never to be put into the world. Empty for one not in it. */
    public static java.util.Optional<CompanionEntity> asKept(ServerLevel level, UUID id) {
        return Hires.of(level.getServer()).snapshot(id).map(tag -> {
            CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
            try {
                if (her == null) return null;
                her.load(tag);
                dev.apoc.companion.character.Aptitudes.endow(her);
                return her;
            } catch (RuntimeException e) {
                LOG.error("Could not read companion {} in the roster", id, e);
                return null;
            }
        });
    }

    /**
     * A body left over: hers is in the roster, or she has been summoned again since. As her chunk unloads she can be
     * recalled before the game lets go of her body in it; is the chunk loaded again by then, that body is back without
     * joining the level ({@link #joining}).
     */
    public static boolean leftover(CompanionEntity her) {
        if (her.getOwnerUUID() == null || !(her.level() instanceof ServerLevel level)) return false;
        Hires hires = Hires.of(level.getServer());
        UUID id = her.getUUID();
        return hires.of(id).isPresent() && (hires.parked(id) || her.getPersistentData().getLong(GENERATION) != hires.generation(id));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void joining(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity her)
                || her.getOwnerUUID() == null || ARRIVING.contains(her)) return;
        Hires hires = Hires.of(level.getServer());
        UUID id = her.getUUID();
        Hires.Hire hire = hires.of(id).orElse(null);
        if (leftover(her)
                || hire != null && !hire.owner().equals(her.getOwnerUUID())
                || hire == null && her.getPersistentData().contains(GENERATION)) {
            event.setCanceled(true);
            return;
        }
        if (event.loadedFromDisk() && hire != null) hires.reconcile.add(id);
    }

    /**
     * Keep a fallback when the owner's chunk unloads before the owner logs out. The game tells of it as the chunk is
     * hidden, before it removes her: there is no reason yet.
     */
    @SubscribeEvent
    static void unloaded(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof CompanionEntity her) || her.getOwnerUUID() == null
                || her.getRemovalReason() != null && her.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK) return;
        Hires hires = Hires.of(level.getServer());
        UUID id = her.getUUID();
        Hires.Hire hire = current(hires, her);
        if (hire == null) return;
        if (patient(hire) && hires.care(id) != null) {
            hires.care(id).pause();
            her.getUpFromBed();
            hires.remember(id, snapshot(her), true);
            return;
        }
        if (!movable(hire)) return;
        boolean park = (!hire.onDuty() || level.getServer().getPlayerList().getPlayer(hire.owner()) == null)
                && !Rescues.inDanger(level.getServer(), hire, her);
        CompoundTag tag = snapshot(her);
        MedicalApi medical = MedicalApi.get();
        tag.putBoolean("apoc_can_recall", !medical.isDowned(her) && !medical.isOut(her) && !her.laidUp() && !her.isPassenger() && !her.isVehicle());
        hires.remember(id, tag, park);
    }

    @SubscribeEvent
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer owner && depart(owner)) Hires.write(owner.server);
    }

    @SubscribeEvent
    static void stopping(ServerStoppingEvent event) {
        for (ServerPlayer owner : event.getServer().getPlayerList().getPlayers()) depart(owner);
    }

    /**
     * Parks {@code owner}'s companions; whether any was. One in the danger zone goes with him only if he is there and she on
     * duty: he out of it (extracted, dead, elsewhere), logging off does not bring her and her things home (the lead,
     * 2026-12-24). She stays where she is.
     */
    private static boolean depart(ServerPlayer owner) {
        boolean parked = false;
        Hires hires = Hires.of(owner.server);
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            Hires.Hire hire = hires.of(id).orElseThrow();
            if (hires.parked(id)) continue;
            CompanionEntity her = Whereabouts.find(owner.server, id);
            if (patient(hire) && her != null && dischargeBed(hires, hire, her)) {
                parked = true;
                continue;
            }
            if (movable(hire) && Rescues.inDanger(owner.server, hire, her) && !(hire.onDuty() && Rescues.inDanger(owner))) continue;
            if (movable(hire) && (her != null ? park(hires, hire, her) : hires.parkBackup(id))) {
                parked = true;
                continue;
            }
            hires.reconcile.add(id);
        }
        return parked;
    }

    @SubscribeEvent
    static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer owner)) return;
        Hires hires = Hires.of(owner.server);
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            Hires.Hire hire = hires.of(id).orElseThrow();
            if (hires.parked(id) || !movable(hire)) continue;
            hires.reconcile.add(id);
            // Found, or left behind in the danger zone, she stays where she is.
            if (Whereabouts.find(owner.server, id) != null || Rescues.inDanger(owner.server, hire, null)) continue;
            if (hires.parkBackup(id)) continue;
            hires.locate.add(id);
            // One bounded ticket for an older save with only a last sighting. Never fabricate a replacement.
            hire.seen().ifPresent(at -> {
                ServerLevel level = owner.server.getLevel(at.dimension());
                ChunkPos pos = new ChunkPos(at.pos());
                if (level != null) level.getChunkSource().addRegionTicket(FETCH, pos, 1, pos);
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
            if ((!hire.onDuty() || owner == null || legacy) && !Rescues.inDanger(server, hire, her) && park(hires, hire, her)) Hires.write(server);
        }
    }
}
