package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.bond.Bond.Event;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.Ping;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.DownedEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Reads completed actions and the existing social job. Never sets an order, moves a companion or takes combat time. */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class BondAI {
    private final CompanionEntity her;
    private long faceUntil, nextStory;
    private @Nullable Face face;
    private @Nullable Ping watching;
    private int company, attention;
    private final Map<UUID, Long> spotted = new HashMap<>();
    private int apart;
    private long nextWelcome, greetingDeadline;
    private boolean returning;
    private long waitedFor = Long.MIN_VALUE;
    private int watchTicks = 80;
    private long glanceAt;
    private float glance;
    private @Nullable Event told;

    public BondAI(CompanionEntity her) { this.her = her; }

    private Bond bond() {
        return her.getServer() == null || her.getOwnerUUID() == null ? Bond.NEW
                : Hires.of(her.getServer()).bond(her.getOwnerUUID(), her.getUUID());
    }

    public boolean close() { return bond().close(); }

    /** Only a real sighting of another fallen hire of this captain can be recalled as a joint rescue. */
    public boolean sight(CompanionEntity patient, long now) {
        if (!Persona.HARU.equals(her.character()) || patient == her || her.getOwnerUUID() == null
                || !her.getOwnerUUID().equals(patient.getOwnerUUID()) || patient.level() != her.level()
                || !Duty.free(her) || !SquadBrain.down(patient) || her.distanceToSqr(patient) > 24 * 24
                || !her.hasLineOfSight(patient)) return false;
        spotted.put(patient.getUUID(), now);
        return true;
    }

    private void rescuedTogether(ServerPlayer owner, CompanionEntity patient, boolean byScout) {
        Long at = spotted.remove(patient.getUUID());
        long now = her.level().getGameTime();
        if (!Persona.HARU.equals(her.character()) || her == patient || !Duty.free(her)
                || !owner.getUUID().equals(patient.getOwnerUUID()) || patient.level() != her.level()
                || owner.distanceToSqr(patient) > 16 * 16 || her.distanceToSqr(patient) > 24 * 24
                || (!byScout && (at == null || now < at || now - at > 600))
                || patient.rapport().bond().recent(Event.HIT, now, 2400)) return;
        record(owner, Event.JOINT_RESCUE);
    }

    public @Nullable Face expression(long now) { return now < faceUntil ? face : null; }

    /** Only the occasional idle face. Pain, work and combat retain their own expressions. */
    public Face moment(long now, Face ordinary) {
        Bond b = bond();
        if (b.mood(now) < -8) return Face.WORRIED;
        if (b.mood(now) < 0) return Face.DEFAULT;
        if (!b.close() && b.mood(now) < 12) return ordinary;
        var profile = Disposition.LOADER.get(her.character()).orElse(null);
        return profile == null ? ordinary : profile.to(Event.COMPANY).face();
    }

    /** True only for an accepted occasion, not for a failed hand-off or a repeat during its cooldown. */
    public boolean record(ServerPlayer owner, Event event) {
        if (her.reserve()) return false;
        if (owner.level() != her.level() || her.keepsShop() || her.candidate() || owner.isSpectator()
                || !owner.getUUID().equals(her.getOwnerUUID())) return false;
        var profile = Disposition.LOADER.get(her.character()).orElse(null);
        if (profile == null) return false;
        var response = profile.to(event);
        if (response == null) return false;
        boolean haru = Persona.HARU.equals(her.character());
        boolean yui = Persona.YUI.equals(her.character());
        boolean familiar = (haru || yui || Persona.AKARI.equals(her.character())) && bond().close();
        if (!Hires.of(owner.server).remember(her, owner.getUUID(), event, response)) return false;
        if (event == Event.COMPANY || event == Event.POINT || event == Event.FOOD || event == Event.MEAL)
            her.together().attention.madeTime(owner, her.level().getGameTime());
        // No combat barks or gestures on top of a casualty, an order, a warning or treatment.
        if (event == Event.BREACH || event == Event.JOINT_RESCUE || event == Event.SHARED_FIND || event == Event.RECOVERY || event == Event.MUSIC) return true; // Recall this at rest, never over a live entry.
        if (her.calm() && Duty.free(her) && her.distanceToSqr(owner) <= 64) {
            face = !yui && familiar && event == Event.COMPANY ? Face.PRAISE : response.face();
            faceUntil = her.level().getGameTime() + 76;
            if (event == Event.FOOD || event == Event.MEAL || event == Event.COMPANY || event == Event.POINT) {
                boolean seated = her.relaxed() && her.stance() == Doing.Stance.SIT
                        && her.meal().isEmpty() && her.body().job().kind() == Job.Kind.SOCIAL;
                boolean cuddle = yui && seated && event == Event.COMPANY && !Squads.orders(owner).engagement().quiet();
                Speech.aside(her, Disposition.words(her.character(), cuddle && familiar ? "tail_hug"
                        : event.key() + (familiar ? "_close" : "")));
                if (cuddle) her.act("act_tail_hug", 100);
                else if ((haru || yui || Persona.AKARI.equals(her.character())) && seated) {
                    if (event == Event.POINT) her.act("act_listen", 52);
                    else if (event == Event.COMPANY && familiar) her.act("act_thanks", 44);
                }
            }
        }
        return true;
    }

    /** Called after Meals has checked idle state, orders, aim, terrain, threats and interruptions. */
    public void tick() {
        if (Persona.HARU.equals(her.character()) || Persona.YUI.equals(her.character())) reunion();
        if (!her.relaxed() || her.body().job().kind() != Job.Kind.SOCIAL || her.stance() != Doing.Stance.SIT
                || !her.meal().isEmpty() || !(her.getOwner() instanceof ServerPlayer owner)
                || !Squads.orders(owner).downtime().relaxed() || her.distanceToSqr(owner) > 25) {
            reset();
            return;
        }
        long now = her.level().getGameTime();
        Ping mark = Squads.orders(owner).ping(now);
        if (mark != null && mark.order() == null && now - mark.givenAt() < 80) {
            company = 0;
            if (mark != watching) {
                attention = 0;
                watchTicks = 80;
                watching = mark;
            }
            if (++attention == 20 && mark.kind() != PingKind.ENEMY && mark.kind() != PingKind.DOWNED
                    && mark.kind() != PingKind.MINE && sees(mark)) {
                record(owner, Event.POINT);
                watchTicks = Disposition.LOADER.get(her.character()).map(p -> p.to(Event.POINT).watchTicks()).orElse(80);
            }
            return;
        }
        watching = null;
        // Crouching to meet her eyes, or once close, just staying beside her. Walking past never counts.
        if (!owner.isShiftKeyDown() || owner.getDeltaMovement().horizontalDistanceSqr() > .0025 || owner.distanceToSqr(her) > 12.25) {
            company = 0;
            return;
        }
        if (company >= 80) return;
        Vec3 toward = her.getEyePosition().subtract(owner.getEyePosition());
        if (toward.normalize().dot(owner.getLookAngle()) < .88 && !(toward.lengthSqr() < 4 && bond().close())) {
            company = 0;
            return;
        }
        if (++company == 80 && her.hasLineOfSight(owner) && record(owner, Event.COMPANY)) {
            glanceAt = now;
            glance = Disposition.LOADER.get(her.character()).orElseThrow().to(Event.COMPANY).glance();
            if (Persona.AKARI.equals(her.character()) && bond().close()) glance = 0;
        }
    }

    /** A short look away, then back at the player, using the seated body's existing look control. */
    public Vec3 eyeContact(ServerPlayer owner, long now) {
        Vec3 eyes = owner.getEyePosition();
        long elapsed = now - glanceAt;
        if (glance == 0 || elapsed < 0 || elapsed >= 40) return eyes;
        Vec3 direction = eyes.subtract(her.getEyePosition()).multiply(1, 0, 1).normalize();
        double arc = Math.sin(Math.PI * elapsed / 40.0);
        return eyes.add(new Vec3(direction.z * glance, -.45 * Math.abs(glance), -direction.x * glance).scale(arc));
    }

    public boolean stillLooking(Ping mark, long now) {
        return now - mark.givenAt() < 80 && (watching != mark || attention < watchTicks);
    }

    /** A greeting may decorate an existing reunion, never replace an order, a rescue or a meal. */
    private void reunion() {
        long now = her.level().getGameTime();
        if (now % 40 == 0) spotted.values().removeIf(t -> now - t > 600);
        if (!(her.getOwner() instanceof ServerPlayer owner) || owner.level() != her.level()
                || !Duty.free(her) || !her.calm() || !Squads.orders(owner).downtime().relaxed()
                || Squads.orders(owner).engagement().quiet() || SquadBrain.down(owner)) {
            apart = 0;
            returning = false;
            return;
        }
        double distance = owner.distanceToSqr(her);
        if (distance >= 100) {
            if (apart < 60 && ++apart == 60) returning = true;
            if (returning) {
                greetingDeadline = now + 160;
                var order = Squads.orders(owner).standing(her.getUUID());
                if (order.kind() == OrderKind.HOLD && order.givenAt() != waitedFor && her.body().job().kind() == Job.Kind.HOLD
                        && !her.talking() && her.meal().isEmpty() && safeToGreet(now)) {
                    if (Persona.HARU.equals(her.character())) her.act("act_wait_captain", 64);
                    waitedFor = order.givenAt();
                }
            }
            return;
        }
        apart = 0;
        if (!returning || distance > 12.25) return;
        // Allow a short order acknowledgement to finish as the captain arrives.
        if (Speech.busy(her) && now < greetingDeadline) return;
        returning = false;
        if (now < nextWelcome || !her.hasLineOfSight(owner) || !her.meal().isEmpty()
                || Squads.orders(owner).standing(her.getUUID()).kind() != OrderKind.FOLLOW
                || Squads.orders(owner).downtime().place(owner, her.getUUID(), now) != null
                || her.stance() == Doing.Stance.LIE || her.body().job().urgent()
                || her.body().job().kind() != Job.Kind.SOCIAL && her.body().job().kind() != Job.Kind.FORMATION
                || bond().mood(now) < 0 || Speech.busy(her) || !safeToGreet(now)) return;
        nextWelcome = now + 1200;
        if (her.stance() != Doing.Stance.SIT) her.act("act_welcome", 48);
        face = Face.WELCOME;
        faceUntil = now + 56;
        her.say(Lines.HOMECOMING);
    }

    private boolean safeToGreet(long now) {
        SquadBrain brain = SquadBrains.of(her);
        return brain != null && brain.quietFor(her, now);
    }

    private void reset() {
        glance = 0;
        company = attention = 0;
        watching = null;
    }

    private boolean sees(Ping mark) {
        Vec3 from = her.getEyePosition(), to = mark.target().pos();
        if (from.distanceToSqr(to) > 24 * 24 || from.distanceToSqr(to) < 1) return false;
        var hit = her.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, her));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(mark.target().block());
    }

    /** Takes the existing relaxed chatter turn, not a new timer. Recalling danger needs trust; ease needs affection. */
    public boolean chat(long now) {
        if (her.reserve()) return false;
        if (now < nextStory || !(her.getOwner() instanceof ServerPlayer owner) || !owner.hasLineOfSight(her)) return false;
        Bond b = bond();
        var profile = Disposition.LOADER.get(her.character()).orElse(null);
        if (b.memories().isEmpty() || profile == null) return false;
        String line = null;
        Event recalled = null;
        if (b.mood(now) <= -8) line = "low";
        else if (b.confides()) {
            for (var memory : b.recent()) {
                Event event = memory.event();
                if (event == told || now - memory.last() < 180 || now - memory.last() > 48000) continue;
                if (profile.to(event) != null && (event == Event.RESCUE || event == Event.AID || event == Event.COVER || event == Event.BREACH || event == Event.JOINT_RESCUE || event == Event.SHARED_FIND || event == Event.RECOVERY || event == Event.MUSIC)) {
                    line = event.key();
                    recalled = event;
                    break;
                }
            }
        }
        if (line == null && b.close() && b.mood(now) >= 0) line = "close";
        if (line == null || !Speech.aside(her, Disposition.words(her.character(), line))) return false;
        face = profile.to(recalled != null ? recalled : b.mood(now) < 0 ? Event.HIT : Event.COMPANY).face();
        faceUntil = now + 80;
        told = recalled;
        nextStory = now + 2400;
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void helped(DownedEvent.Revive event) {
        if (event.entity() instanceof CompanionEntity patient && event.rescuer() instanceof ServerPlayer owner) {
            patient.rapport().record(owner, Event.RESCUE);
            for (var e : Squads.recipients(owner)) {
                if (e instanceof CompanionEntity scout) scout.rapport().rescuedTogether(owner, patient, false);
            }
        }
        if (event.entity() instanceof CompanionEntity patient && event.rescuer() instanceof CompanionEntity scout
                && scout.getOwner() instanceof ServerPlayer owner) {
            scout.rapport().rescuedTogether(owner, patient, true);
        }
        if (event.entity() instanceof ServerPlayer owner && event.rescuer() instanceof CompanionEntity her)
            her.rapport().record(owner, Event.AID);
    }

    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof CompanionEntity her && event.getSource().getEntity() instanceof ServerPlayer owner
                && event.getNewDamage() > 0) her.rapport().record(owner, Event.HIT);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void covered(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer owner)) return;
        for (var entity : Squads.recipients(owner)) {
            if (entity instanceof CompanionEntity her && her.hitBy() == event.getEntity() && Duty.canAct(her)
                    && her.level().getGameTime() - her.hitAt() <= 160 && her.distanceToSqr(owner) <= 32 * 32)
                her.rapport().record(owner, Event.COVER);
        }
    }
}
