package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.WalkableBoats;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * On duty or off (design doc: companions, the integrated screen; the lead: 组队可以选择解锁的并且能行动的同伴). On duty, as
 * she is when taken on, she takes a place in her owner's squad and goes with him. Off duty she takes none, does not
 * follow him, and waits in the roster with all her belongings (lib 1.25.0 {@code CompanionQuery#onDuty}). Only
 * her owner switches it, only while she can act (loaded, alive, up, not out cold, well), and on only if his squad has a
 * place for her (raid's cap counts players and companions on duty). Waiting to be rescued, in the infirmary and resting
 * she is off duty whatever the switch says, and may not be switched; resting, he is told how long she has left.
 */
public final class Duty {
    /** The action posted before the switch. */
    public static final ResourceLocation ACTION = ApocCompanion.id("hub/duty");

    /** Why the switch is refused: a translation key under {@code apoc_companion.duty.}. */
    public enum Refusal {
        NOT_YOURS, AWAY, CANNOT_ACT, FULL, RESTING, NO_SPACE;

        public String key() {
            return "apoc_companion.duty." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private Duty() {}

    /**
     * Whether {@code her} is on duty with her owner now: as her hires say (his switch, and well: not waiting to be rescued,
     * in the infirmary or resting), on the server, and not keeping watch by his corpse (out of her squad's brain until he
     * comes back for her). On, for one nobody has taken on.
     */
    public static boolean on(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        return server == null || Hires.of(server).onDuty(her.getUUID()) && !Rescues.watching(her);
    }

    /**
     * Whether {@code her} can act: alive, not down, not out cold, and well (not waiting to be rescued, in the infirmary or
     * resting: design doc, companions, 倒下、待救和复活).
     */
    public static boolean canAct(CompanionEntity her) {
        MedicalApi medical = MedicalApi.get();
        if (her instanceof dev.apoc.companion.rescue.Fallen || !her.isAlive() || medical.isDowned(her) || medical.isOut(her)) return false;
        MinecraftServer server = her.getServer();
        return server == null || Hires.of(server).plight(her.getUUID()) == Plight.FINE;
    }

    /**
     * Whether {@code her} can act ({@link #canAct}) and is free to: not lying in a bed nor carried on a shoulder
     * ({@link CompanionEntity#laidUp}), nor taken along in a ferry's seat ({@link CraftCabin#takenAlong}), where she takes no
     * job, fires at nothing and keeps still.
     */
    public static boolean free(CompanionEntity her) {
        return canAct(her) && !her.laidUp() && !CraftCabin.get().takenAlong(her)
                && (her.aboard() == null || !WalkableBoats.get().lying(her));
    }

    /**
     * Why the switch is refused, by the facts: whether she is his, whether she is loaded (to be seen to act), whether she
     * can act, whether she is being put on duty, and how many places his squad has left. Null if it is not.
     */
    static @Nullable Refusal check(boolean his, boolean loaded, boolean canAct, boolean on, int room) {
        if (!his) return Refusal.NOT_YOURS;
        if (!loaded) return Refusal.AWAY;
        if (!canAct) return Refusal.CANNOT_ACT;
        if (on && room < 1) return Refusal.FULL;
        return null;
    }

    /**
     * {@code owner} puts {@code companion} on duty, or off, if {@link #check} lets him: she leaves the world
     * when recalled, keeping her state in the roster. Asking for what she already is does nothing and goes through.
     */
    public static SquadControl.Outcome set(ServerPlayer owner, UUID companion, boolean on) {
        return set(owner, companion, on, false);
    }

    /**
     * {@link #set(ServerPlayer, UUID, boolean)}. Recalled out of the danger zone, she leaves her things behind as one given up
     * does ({@link Rescues#abandon}; the lead, 2026-12-24): refused unless he is {@code sure}.
     */
    static SquadControl.Outcome set(ServerPlayer owner, UUID companion, boolean on, boolean sure) {
        Hires hires = Hires.of(owner.server);
        Hires.Hire hire = hires.of(companion).orElse(null);
        boolean his = hire != null && hire.owner().equals(owner.getUUID());
        CompanionEntity her = his ? Whereabouts.find(owner.server, companion) : null;
        Component name = her != null ? her.getDisplayName() : hire != null ? Who.name(hire) : Component.translatable("apoc_companion.squad.companion");
        if (!his) return SquadControl.Outcome.no(Component.translatable(Refusal.NOT_YOURS.key()));
        if (hire.plight() == Plight.RESTING && hires.care(companion) != null)
            return dev.apoc.companion.rescue.Ward.bed(owner, hire, her, on);
        boolean parked = hires.parked(companion);
        Component message = Component.translatable(on ? "apoc_companion.duty.on" : "apoc_companion.duty.off", name);
        if (hire.onDuty() == on && (on ? her != null : parked)) return SquadControl.Outcome.done(message);
        // Resting after her revival she may not go out again until her time is over: how long is left.
        if (hire.plight() == Plight.RESTING) {
            return SquadControl.Outcome.no(Component.translatable(Refusal.RESTING.key(), name, Rescues.clock(Rescues.restLeft(hire))));
        }
        boolean remote = !on && her == null && !parked && hires.canRecallBackup(companion);
        boolean ready = Roster.movable(hire) && (parked || remote || her != null && owner.getUUID().equals(her.getOwnerUUID())
                && free(her) && !her.isPassenger() && !her.isVehicle());
        Refusal no = check(his, parked || remote || her != null, ready, on, SquadView.get().room(owner));
        if (no != null) return SquadControl.Outcome.no(Component.translatable(no.key(), name));
        if (!on && Rescues.inDanger(owner.server, hire, her)) {
            if (!sure) return SquadControl.Outcome.no(Component.translatable("apoc_companion.duty.danger", name));
            // Still to come back beside him there: she comes back where she was, to leave her things.
            if (parked) {
                her = Roster.putBack(owner, hire);
                if (her == null) return SquadControl.Outcome.no(Component.translatable(Refusal.NO_SPACE.key(), name));
            }
            Rescues.abandon(owner, companion, her);
            return SquadControl.Outcome.done(Component.translatable("apoc_companion.duty.abandoned", name));
        }
        if (remote && hires.parkBackup(companion)) {
            dev.apoc.companion.squad.Squads.recalled(owner.server, hire.owner(), companion);
            parked = true;
        }
        if (on && parked && !Roster.summon(owner, hire)) {
            return SquadControl.Outcome.no(Component.translatable(Refusal.NO_SPACE.key(), name));
        }
        if (!on && !parked && !Roster.park(hires, hire, her)) {
            return SquadControl.Outcome.no(Component.translatable(Refusal.CANNOT_ACT.key(), name));
        }
        hires.setOnDuty(companion, on);
        if (!on) Hires.write(owner.server);
        return SquadControl.Outcome.done(message);
    }
}
