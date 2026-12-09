package dev.apoc.medical.drug;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.SquadView;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.net.TreatPackets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Using a drug from an inventory slot on a part the player picks, on themselves or someone near (#135; design: medical,
 * M2 plan). The medical screen asks ({@link #request}); the server checks, in order, that the player may act at all (the
 * lib's {@link PlayerActionEvent}, which keeps a downed player to looking), that the slot holds a drug, that the patient
 * is in reach, that the drug can go on that part ({@link Drugs#chooseOn}), and, for someone else who is up, that they
 * agreed. The use then runs on the server's own clock (the drug need not be in hand), for as long as using it in hand
 * would take the user, with the motion's beats; it stops if the user is hurt (an interruptible drug) or goes down, the
 * patient leaves its reach, or the drug leaves its slot. When it is done the part is checked again, and only then is the
 * item spent and the drug put to work.
 *
 * <p>State is by player id, so a player who logs out or dies simply stops matching.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Treatments {
    /** The action posted before any of it. */
    public static final ResourceLocation ACTION = ApocMedical.id("use_on_part");

    /** A use under way, by its user. */
    private static final class Treatment {
        final UUID patient;
        final int slot;
        final Item item;
        final ResourceLocation drug;
        final Part part;
        final int length;
        /** Whether the user was down when it began: going down part way stops it. */
        final boolean userDowned;
        int done;

        Treatment(UUID patient, int slot, Item item, ResourceLocation drug, Part part, int length, boolean userDowned) {
            this.patient = patient;
            this.slot = slot;
            this.item = item;
            this.drug = drug;
            this.part = part;
            this.length = length;
            this.userDowned = userDowned;
        }
    }

    /** Who asks whom. */
    private record Pair(UUID patient, UUID user) {}

    /** A use waiting for the patient to agree, until the server tick {@code expires}. */
    private record Request(int slot, Part part, long expires) {}

    private static final Map<UUID, Treatment> UNDER_WAY = new HashMap<>();
    private static final Map<Pair, Request> REQUESTS = new HashMap<>();
    /** Until which server tick the patient lets the user treat them without asking. */
    private static final Map<Pair, Long> CONSENT = new HashMap<>();

    private Treatments() {}

    /** What became of a request. */
    public enum Kind { STARTED, ASKED, REFUSED }

    /** @param reason why it was refused (also shown to the user), or what they are waiting for */
    public record Outcome(Kind kind, @Nullable Component reason) {}

    /**
     * {@code user} uses the drug in their inventory {@code slot} on {@code part} of the player with entity id
     * {@code patientId} (their own for themselves): starts the use, asks the patient first, or refuses, saying why in the
     * user's action bar. A new use replaces one under way.
     */
    public static Outcome request(ServerPlayer user, int patientId, int slot, @Nullable Part part) {
        PlayerActionEvent action = PlayerActionEvent.check(user, ACTION);
        if (action.isCanceled()) {
            return refuse(user, action.reason() != null ? action.reason() : Component.translatable("apoc_medical.treat.refused"));
        }
        ItemStack stack = slot(user, slot);
        ResourceLocation id = stack.isEmpty() ? null : Drugs.idOf(stack.getItem());
        Drug drug = id == null ? null : Drugs.get(id);
        if (drug == null) return refuse(user, Component.translatable("apoc_medical.treat.not_a_drug"));
        ServerPlayer patient = user.getId() == patientId ? user
                : user.serverLevel().getEntity(patientId) instanceof ServerPlayer p ? p : null;
        Component away = patient == null ? Component.translatable("apoc_medical.treat.out_of_reach")
                : whyNot(user, patient, MedicalConfig.value(MedicalConfig.TREAT_RANGE), true);
        if (away != null) return refuse(user, away);
        if (part == null) return refuse(user, Component.translatable("apoc_medical.drug.wrong_part"));
        if (Drugs.chooseOn(Reconciler.settle(patient), id, drug, part) instanceof Drugs.Nothing nothing) {
            return refuse(user, nothing.reason());
        }
        MinecraftServer server = user.server;
        Pair pair = new Pair(patient.getUUID(), user.getUUID());
        if (patient != user && !Downed.is(patient) && CONSENT.getOrDefault(pair, -1L) < server.getTickCount()) {
            int seconds = MedicalConfig.value(MedicalConfig.TREAT_REQUEST_SECONDS);
            REQUESTS.put(pair, new Request(slot, part, server.getTickCount() + 20L * seconds));
            BodySync.sendTo(patient, new TreatPackets.Asked(user.getId(), stack.getItem(), part.id(), seconds));
            Component asking = Component.translatable("apoc_medical.treat.asking", patient.getDisplayName());
            user.displayClientMessage(asking, true);
            return new Outcome(Kind.ASKED, asking);
        }
        stop(user);
        user.stopUsingItem();
        boolean downed = Downed.is(user);
        Treatment treatment = new Treatment(patient.getUUID(), slot, stack.getItem(), id, part,
                Drugs.useTicks(Math.max(1, drug.useTicks()), downed), downed);
        UNDER_WAY.put(user.getUUID(), treatment);
        state(user, patient, treatment);
        return new Outcome(Kind.STARTED, null);
    }

    /**
     * The patient's answer to {@code user}'s request (by entity id). Yes lets that user treat them, without asking again,
     * for {@code treatConsentSeconds}, and starts the use asked for, checked again; no tells the user.
     */
    public static void answer(ServerPlayer patient, int userId, boolean yes) {
        if (!(patient.serverLevel().getEntity(userId) instanceof ServerPlayer user)) return;
        Pair pair = new Pair(patient.getUUID(), user.getUUID());
        Request asked = REQUESTS.remove(pair);
        if (asked == null || asked.expires() < patient.server.getTickCount()) return;
        if (!yes) {
            user.displayClientMessage(Component.translatable("apoc_medical.treat.declined", patient.getDisplayName()), true);
            return;
        }
        CONSENT.put(pair, patient.server.getTickCount() + 20L * MedicalConfig.value(MedicalConfig.TREAT_CONSENT_SECONDS));
        request(user, patient.getId(), asked.slot(), asked.part());
    }

    /** Stops {@code user}'s use under way, if any, without spending the drug. */
    public static void cancel(ServerPlayer user) {
        stop(user);
    }

    /** Whether {@code user} has a use under way from the screen. */
    public static boolean underWay(ServerPlayer user) {
        return UNDER_WAY.containsKey(user.getUUID());
    }

    /** How many ticks of {@code user}'s use under way are done, and of how many; null if none. */
    public static @Nullable int[] progress(ServerPlayer user) {
        Treatment t = UNDER_WAY.get(user.getUUID());
        return t == null ? null : new int[] {t.done, t.length};
    }

    private static ItemStack slot(ServerPlayer user, int slot) {
        boolean valid = slot >= 0 && slot < Inventory.INVENTORY_SIZE || slot == Inventory.SLOT_OFFHAND;
        return valid ? user.getInventory().getItem(slot) : ItemStack.EMPTY;
    }

    /**
     * Why {@code user} cannot treat {@code patient} now, or null: someone else must be alive, in the same world, within
     * {@code range} and (to start) in sight; a squad mate if that is the rescue rule; and neither may be a machine.
     */
    private static @Nullable Component whyNot(ServerPlayer user, ServerPlayer patient, double range, boolean sight) {
        if (user instanceof FakePlayer || patient instanceof FakePlayer) return Component.translatable("apoc_medical.treat.out_of_reach");
        if (patient == user) return null;
        if (!patient.isAlive() || patient.isRemoved() || patient.isSpectator() || patient.level() != user.level()
                || user.distanceTo(patient) > range || sight && !user.hasLineOfSight(patient)) {
            return Component.translatable("apoc_medical.treat.out_of_reach");
        }
        if (MedicalConfig.value(MedicalConfig.RESCUE_SQUAD_ONLY) && !SquadView.get().sameSquad(user, patient)) {
            return Component.translatable("apoc_medical.treat.not_squad");
        }
        return null;
    }

    private static Outcome refuse(ServerPlayer user, Component reason) {
        user.displayClientMessage(reason, true);
        return new Outcome(Kind.REFUSED, reason);
    }

    private static void stop(ServerPlayer user) {
        Treatment t = UNDER_WAY.remove(user.getUUID());
        if (t != null) ended(user, t);
    }

    /** Tells the user and the patient that a use began (so a screen can show it) or ended. */
    private static void state(ServerPlayer user, @Nullable ServerPlayer patient, Treatment t) {
        TreatPackets.Under under = new TreatPackets.Under(user.getId(), patient == null ? -1 : patient.getId(), t.item, t.part.id(), t.length);
        BodySync.sendTo(user, under);
        if (patient != null && patient != user) BodySync.sendTo(patient, under);
    }

    private static void ended(ServerPlayer user, Treatment t) {
        ServerPlayer patient = user.server.getPlayerList().getPlayer(t.patient);
        TreatPackets.Under over = new TreatPackets.Under(user.getId(), patient == null ? -1 : patient.getId(), t.item, t.part.id(), 0);
        BodySync.sendTo(user, over);
        if (patient != null && patient != user) BodySync.sendTo(patient, over);
    }

    /** Every server tick: requests and consent run out; each use goes on, stops, or is done. */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        for (Iterator<Map.Entry<Pair, Request>> it = REQUESTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Pair, Request> e = it.next();
            if (e.getValue().expires() >= now) continue;
            it.remove();
            ServerPlayer user = server.getPlayerList().getPlayer(e.getKey().user());
            ServerPlayer patient = server.getPlayerList().getPlayer(e.getKey().patient());
            if (user != null && patient != null) {
                user.displayClientMessage(Component.translatable("apoc_medical.treat.no_answer", patient.getDisplayName()), true);
            }
        }
        CONSENT.values().removeIf(until -> until < now);
        // A copy: putting a drug to work can hurt someone, which stops their own use (hurt).
        for (UUID id : List.copyOf(UNDER_WAY.keySet())) {
            Treatment t = UNDER_WAY.get(id);
            if (t == null) continue;
            ServerPlayer user = server.getPlayerList().getPlayer(id);
            if (user == null) {
                UNDER_WAY.remove(id);
                continue;
            }
            ServerPlayer patient = server.getPlayerList().getPlayer(t.patient);
            boolean goes = user.isAlive() && !(Downed.is(user) && !t.userDowned) && patient != null
                    && whyNot(user, patient, MedicalConfig.value(MedicalConfig.TREAT_KEEP_RANGE), false) == null
                    && slot(user, t.slot).is(t.item);
            if (!goes) {
                UNDER_WAY.remove(id);
                ended(user, t);
                continue;
            }
            t.done++;
            Drug drug = Drugs.get(t.drug);
            if (drug != null && DrugMotion.soundsNow(drug.animation(), t.length, t.length - t.done)) {
                SoundEvent sound = DrugSounds.of(drug.animation());
                if (sound != null) {
                    user.level().playSound(null, user.getX(), user.getY(), user.getZ(), sound, user.getSoundSource(), 0.8f,
                            0.95f + user.getRandom().nextFloat() * 0.1f);
                }
            }
            if (t.done < t.length) continue;
            UNDER_WAY.remove(id);
            finish(user, patient, t);
            ended(user, t);
        }
    }

    /** The use is done: checked once more, then the drug goes on and the item is spent (not a tourniquet taken off). */
    private static void finish(ServerPlayer user, ServerPlayer patient, Treatment t) {
        Drug drug = Drugs.get(t.drug);
        if (drug == null) return;
        Body body = Reconciler.settle(patient);
        if (Drugs.chooseOn(body, t.drug, drug, t.part) instanceof Drugs.Nothing nothing) {
            user.displayClientMessage(nothing.reason(), true);
            return;
        }
        if (Drugs.administer(user, patient, t.drug, t.part) != Drugs.Result.USED || user.getAbilities().instabuild) return;
        ItemStack stack = slot(user, t.slot);
        if (stack.isDamageableItem()) stack.hurtAndBreak(1, user.serverLevel(), user, item -> {});
        else stack.shrink(1);
    }

    /** Being hurt stops the user's use of an interruptible drug, as it does a use in hand. */
    @SubscribeEvent
    static void hurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer user) || event.getOriginalDamage() <= 0) return;
        Treatment t = UNDER_WAY.get(user.getUUID());
        Drug drug = t == null ? null : Drugs.get(t.drug);
        if (drug != null && drug.interruptible()) stop(user);
    }

    /** Starting to use something in hand stops the use from the screen: one thing at a time. */
    @SubscribeEvent
    static void startUsing(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer user) stop(user);
    }

    /** The tables belong to the server that kept them: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        UNDER_WAY.clear();
        REQUESTS.clear();
        CONSENT.clear();
    }
}
