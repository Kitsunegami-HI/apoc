package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * On duty or off (design doc: companions, the integrated screen; the lead: 组队可以选择解锁的并且能行动的同伴). On duty, as
 * she is when taken on, she takes a place in her owner's squad and goes with him. Off duty she takes none, does not
 * follow him, keeps where she is, and the ark leaves her when he travels (lib 1.25.0 {@code CompanionQuery#onDuty}). Only
 * her owner switches it, only while she can act (loaded, alive, up, not out cold), and on only if his squad has a place
 * for her (raid's cap counts players and companions on duty).
 */
public final class Duty {
    /** The action posted before the switch. */
    public static final ResourceLocation ACTION = ApocCompanion.id("hub/duty");

    /** Why the switch is refused: a translation key under {@code apoc_companion.duty.}. */
    public enum Refusal {
        NOT_YOURS, AWAY, CANNOT_ACT, FULL;

        public String key() {
            return "apoc_companion.duty." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private Duty() {}

    /** Whether {@code her} is on duty: as her hires say, on the server; on, for one nobody has taken on. */
    public static boolean on(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        return server == null || Hires.of(server).onDuty(her.getUUID());
    }

    /** Whether {@code her} can act: alive, not down, not out cold. */
    public static boolean canAct(CompanionEntity her) {
        MedicalApi medical = MedicalApi.get();
        return her.isAlive() && !medical.isDowned(her) && !medical.isOut(her);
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
     * {@code owner} puts {@code companion} on duty, or off, if {@link #check} lets him: she is told to stop where she is
     * when she goes off. Asking for what she already is does nothing and goes through.
     */
    public static SquadControl.Outcome set(ServerPlayer owner, UUID companion, boolean on) {
        Hires hires = Hires.of(owner.server);
        Hires.Hire hire = hires.of(companion).orElse(null);
        boolean his = hire != null && hire.owner().equals(owner.getUUID());
        CompanionEntity her = his ? Whereabouts.find(owner.server, companion) : null;
        Component name = her != null ? her.getDisplayName() : hire != null ? Who.name(hire.who()) : Component.translatable("apoc_companion.squad.companion");
        if (his && hire.onDuty() == on) return SquadControl.Outcome.done(Component.translatable(on ? "apoc_companion.duty.on" : "apoc_companion.duty.off", name));
        Refusal no = check(his, her != null, her != null && canAct(her), on, SquadView.get().room(owner));
        if (no != null) return SquadControl.Outcome.no(Component.translatable(no.key(), name));
        hires.setOnDuty(companion, on);
        if (!on) her.getNavigation().stop();
        return SquadControl.Outcome.done(Component.translatable(on ? "apoc_companion.duty.on" : "apoc_companion.duty.off", name));
    }
}
