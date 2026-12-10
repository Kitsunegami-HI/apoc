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
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Using a drug from an inventory slot on a part the player picks, on themselves or someone near (#135; design: medical,
 * M2 plan). The medical screen asks ({@link #request}); the server checks, in order, that the player may act at all (the
 * lib's {@link PlayerActionEvent}, which keeps a downed player to looking), that the slot holds a drug, that the patient
 * is in reach, that the drug can go on that part ({@link Drugs#chooseOn}), and, for someone else who is up, that they
 * agreed. The use then runs on the server's own clock (the drug need not be in hand), for as long as using it in hand
 * would take the user, with the motion's beats; it stops if the user does anything else ({@link #act}, sprinting), is
 * hurt (an interruptible drug) or goes down, the patient leaves its reach, or the drug leaves its slot. When it is done
 * the part is checked again, and only then is the item spent and the drug put to work.
 *
 * <p>The packets come from a client that may have been changed, so nothing is left to it: what the patient agreed to is
 * the drug they were shown and no other, and no worse an overdose ({@link Overdose#mayGive}), a request is not sent
 * again while one is open or just after a no, and the user's hands are kept busy by the server. Once the screen is a server menu, leaving it will stop the use as well.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Treatments {
    /** The action posted before any of it. */
    public static final ResourceLocation ACTION = ApocMedical.id("use_on_part");

    /** A use under way, by its user. */
    private static final class Treatment {
        final UUID user;
        /** The user's entity id, which the clients know them by: kept for telling the patient once they have left. */
        final int userId;
        final UUID patient;
        final int slot;
        final Item item;
        final ResourceLocation drug;
        final Part part;
        final int length;
        /** Whether the user was down when it began: going down part way stops it. */
        final boolean userDowned;
        /** The worst overdose stage the patient agreed to. */
        final int agreed;
        int done;

        Treatment(ServerPlayer user, UUID patient, int slot, Item item, ResourceLocation drug, Part part, int length, boolean userDowned, int agreed) {
            this.user = user.getUUID();
            this.userId = user.getId();
            this.patient = patient;
            this.slot = slot;
            this.item = item;
            this.drug = drug;
            this.part = part;
            this.length = length;
            this.userDowned = userDowned;
            this.agreed = agreed;
        }
    }

    /** Who asks whom. */
    private record Pair(UUID patient, UUID user) {}

    /**
     * A use waiting for the patient to agree, until the server tick {@code expires}; {@code item} and the overdose
     * {@code stage} it would bring them to are what they were shown.
     */
    private record Request(int slot, Item item, Part part, int stage, long expires) {}

    /** What the patient agreed to: nothing yet. */
    private static final int NO = -1;
    /** The worst overdose stage that takes no asking of its own: up to here, agreeing once is agreeing for a while. */
    private static final int FREE = Overdose.MODERATE;

    /** What the patient agreed to: this drug, from this user. */
    private record Consent(Pair pair, ResourceLocation drug) {}

    private static final Map<UUID, Treatment> UNDER_WAY = new HashMap<>();
    private static final Map<Pair, Request> REQUESTS = new HashMap<>();
    /** Until which server tick the patient lets the user go on with a drug without asking. */
    private static final Map<Consent, Long> CONSENT = new HashMap<>();
    /** Until which server tick the user may not ask the patient again: they said no, or did not answer. */
    private static final Map<Pair, Long> COOLDOWN = new HashMap<>();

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
        return request(user, patientId, slot, part, NO);
    }

    /** @param agreed the worst overdose stage the patient has just agreed to for this very use; {@link #NO} if they have not */
    private static Outcome request(ServerPlayer user, int patientId, int slot, @Nullable Part part, int agreed) {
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
        Body body = Reconciler.settle(patient);
        Drugs.Choice choice = Drugs.chooseOn(body, id, drug, part);
        if (choice instanceof Drugs.Nothing nothing) return refuse(user, nothing.reason());
        if (patient != user) {
            Pair pair = new Pair(patient.getUUID(), user.getUUID());
            if (agreed != NO || CONSENT.getOrDefault(new Consent(pair, id), -1L) >= user.server.getTickCount()) agreed = Math.max(agreed, FREE);
            boolean gives = choice instanceof Drugs.On on && !on.takeOff();
            if (gives ? !Overdose.mayGive(body, drug, agreed) : !body.downed() && agreed == NO) {
                if (body.downed()) return refuse(user, Component.translatable("apoc_medical.treat.would_kill"));
                return ask(user, patient, pair, slot, stack.getItem(), part, gives ? Overdose.after(body, drug) : Overdose.NONE);
            }
        }
        stop(user);
        user.stopUsingItem();
        boolean downed = Downed.is(user);
        Treatment treatment = new Treatment(user, patient.getUUID(), slot, stack.getItem(), id, part,
                Drugs.useTicks(Math.max(1, drug.useTicks()), downed), downed, Math.max(agreed, FREE));
        UNDER_WAY.put(user.getUUID(), treatment);
        tell(user.server, treatment, treatment.length);
        return new Outcome(Kind.STARTED, null);
    }

    /** Asks the patient, unless they have a request of the user's open already or have just turned one down. */
    private static Outcome ask(ServerPlayer user, ServerPlayer patient, Pair pair, int slot, Item item, Part part, int stage) {
        long now = user.server.getTickCount();
        Component asking = Component.translatable("apoc_medical.treat.asking", patient.getDisplayName());
        Request open = REQUESTS.get(pair);
        if (open == null || open.expires() < now) {
            if (COOLDOWN.getOrDefault(pair, -1L) >= now) {
                return refuse(user, Component.translatable("apoc_medical.treat.wait", patient.getDisplayName()));
            }
            int seconds = MedicalConfig.value(MedicalConfig.TREAT_REQUEST_SECONDS);
            REQUESTS.put(pair, new Request(slot, item, part, stage, now + 20L * seconds));
            BodySync.sendTo(patient, new TreatPackets.Asked(user.getId(), item, part.id(), stage, seconds));
        }
        user.displayClientMessage(asking, true);
        return new Outcome(Kind.ASKED, asking);
    }

    /**
     * The patient's answer to {@code user}'s request (by entity id). Yes starts the use they were asked about, checked
     * again, if the drug they were shown is still in its slot, and lets that user use that drug on them for
     * {@code treatConsentSeconds} without asking, short of a severe overdose; if it would be a worse one by now than they
     * were shown, they are asked again. A user who has meanwhile begun something else is left to it, and starts the use
     * when they like. No tells the user, who cannot ask again for a while.
     */
    public static void answer(ServerPlayer patient, int userId, boolean yes) {
        if (!(patient.serverLevel().getEntity(userId) instanceof ServerPlayer user)) return;
        Pair pair = new Pair(patient.getUUID(), user.getUUID());
        Request asked = REQUESTS.remove(pair);
        long now = patient.server.getTickCount();
        if (asked == null || asked.expires() < now) return;
        if (!yes) {
            cooldown(pair, now);
            user.displayClientMessage(Component.translatable("apoc_medical.treat.declined", patient.getDisplayName()), true);
            return;
        }
        ResourceLocation drug = Drugs.idOf(asked.item());
        if (drug == null || !slot(user, asked.slot()).is(asked.item())) {
            refuse(user, Component.translatable("apoc_medical.treat.changed"));
            return;
        }
        boolean busy = user.isUsingItem() || underWay(user);
        if (busy) user.displayClientMessage(Component.translatable("apoc_medical.treat.agreed", patient.getDisplayName()), true);
        if (busy || request(user, patient.getId(), asked.slot(), asked.part(), asked.stage()).kind() == Kind.STARTED) {
            CONSENT.put(new Consent(pair, drug), now + 20L * MedicalConfig.value(MedicalConfig.TREAT_CONSENT_SECONDS));
        }
    }

    private static void cooldown(Pair pair, long now) {
        COOLDOWN.put(pair, now + 20L * MedicalConfig.value(MedicalConfig.TREAT_COOLDOWN_SECONDS));
    }

    /**
     * Stops {@code user}'s use under way, if any, without spending the drug, and takes back what they have asked anyone.
     * They cannot ask those again for a while, or taking it back would be a way to ask over and over.
     */
    public static void cancel(ServerPlayer user) {
        stop(user);
        withdraw(user.server, user.getId(), p -> p.user().equals(user.getUUID()));
    }

    /** Takes back requests; their patients, where still here, no longer see the one from the entity id {@code userId}. */
    private static void withdraw(MinecraftServer server, int userId, Predicate<Pair> which) {
        for (Iterator<Map.Entry<Pair, Request>> it = REQUESTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Pair, Request> e = it.next();
            if (!which.test(e.getKey())) continue;
            it.remove();
            cooldown(e.getKey(), server.getTickCount());
            ServerPlayer patient = server.getPlayerList().getPlayer(e.getKey().patient());
            Request r = e.getValue();
            if (patient != null) BodySync.sendTo(patient, new TreatPackets.Asked(userId, r.item(), r.part().id(), r.stage(), 0));
        }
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
     * Why {@code user} cannot treat {@code patient} now, or null: the user must be alive and no spectator; someone else
     * must be too, in the same world, within {@code range} and (to start) in sight; a squad mate if that is the rescue
     * rule; and neither may be a machine.
     */
    private static @Nullable Component whyNot(ServerPlayer user, ServerPlayer patient, double range, boolean sight) {
        if (!user.isAlive() || user.isRemoved() || user.isSpectator()) return Component.translatable("apoc_medical.treat.refused");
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
        if (t != null) ended(user.server, t);
    }

    /** Tells the user and the patient, whichever are still here, that a use began ({@code length} ticks) or ended (0). */
    private static void tell(MinecraftServer server, Treatment t, int length) {
        ServerPlayer user = server.getPlayerList().getPlayer(t.user), patient = server.getPlayerList().getPlayer(t.patient);
        TreatPackets.Under under = new TreatPackets.Under(t.userId, patient == null ? -1 : patient.getId(), t.item, t.part.id(), length);
        if (user != null) BodySync.sendTo(user, under);
        if (patient != null && patient != user) BodySync.sendTo(patient, under);
    }

    private static void ended(MinecraftServer server, Treatment t) {
        tell(server, t, 0);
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
            cooldown(e.getKey(), now);
            ServerPlayer user = server.getPlayerList().getPlayer(e.getKey().user());
            ServerPlayer patient = server.getPlayerList().getPlayer(e.getKey().patient());
            if (user != null && patient != null) {
                user.displayClientMessage(Component.translatable("apoc_medical.treat.no_answer", patient.getDisplayName()), true);
            }
        }
        CONSENT.values().removeIf(until -> until < now);
        COOLDOWN.values().removeIf(until -> until < now);
        // A copy: putting a drug to work can hurt someone, which stops their own use (hurt).
        for (UUID id : List.copyOf(UNDER_WAY.keySet())) {
            Treatment t = UNDER_WAY.get(id);
            if (t == null) continue;
            ServerPlayer user = server.getPlayerList().getPlayer(id);
            ServerPlayer patient = server.getPlayerList().getPlayer(t.patient);
            boolean goes = user != null && patient != null && !(Downed.is(user) && !t.userDowned) && !user.isSprinting()
                    && whyNot(user, patient, MedicalConfig.value(MedicalConfig.TREAT_KEEP_RANGE), false) == null
                    && slot(user, t.slot).is(t.item);
            if (!goes) {
                UNDER_WAY.remove(id);
                ended(server, t);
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
            ended(server, t);
        }
    }

    /** The use is done: checked once more, then the drug goes on and the item is spent (not a tourniquet taken off). */
    private static void finish(ServerPlayer user, ServerPlayer patient, Treatment t) {
        Drug drug = Drugs.get(t.drug);
        if (drug == null) return;
        Body body = Reconciler.settle(patient);
        Drugs.Choice choice = Drugs.chooseOn(body, t.drug, drug, t.part);
        if (choice instanceof Drugs.Nothing nothing) {
            user.displayClientMessage(nothing.reason(), true);
            return;
        }
        // Again: someone else may have given them more meanwhile, or they went down.
        if (patient != user && choice instanceof Drugs.On on && !on.takeOff() && !Overdose.mayGive(body, drug, t.agreed)) {
            user.displayClientMessage(Component.translatable(body.downed() ? "apoc_medical.treat.would_kill" : "apoc_medical.treat.more_load"), true);
            return;
        }
        if (Drugs.administer(user, patient, t.drug, t.part) != Drugs.Result.USED || user.getAbilities().instabuild) return;
        ItemStack stack = slot(user, t.slot);
        ItemStack whole = stack.copy();
        if (stack.isDamageableItem()) stack.hurtAndBreak(1, user.serverLevel(), user, item -> breaks(user, whole));
        else stack.shrink(1);
    }

    /**
     * The last of an item that wears out goes: its sound and crumbs, and the statistic. Vanilla's own show the item in a
     * hand, and this one need not be in one.
     */
    private static void breaks(ServerPlayer user, ItemStack stack) {
        user.level().playSound(null, user.getX(), user.getY(), user.getZ(), stack.getBreakingSound(), user.getSoundSource(), 0.8f,
                0.8f + user.getRandom().nextFloat() * 0.4f);
        Vec3 at = user.getEyePosition().add(user.getLookAngle().scale(0.6)).add(0, -0.4, 0);
        user.serverLevel().sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack), at.x, at.y, at.z, 5, 0.1, 0.1, 0.1, 0.05);
        user.awardStat(Stats.ITEM_BROKEN.get(stack.getItem()));
    }

    /** Being hurt stops the user's use of an interruptible drug, as it does a use in hand. */
    @SubscribeEvent
    static void hurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer user) || user instanceof FakePlayer || event.getOriginalDamage() <= 0) return;
        Treatment t = UNDER_WAY.get(user.getUUID());
        Drug drug = t == null ? null : Drugs.get(t.drug);
        if (drug != null && drug.interruptible()) stop(user);
    }

    /**
     * Doing anything else stops the use: both hands are busy. Starting to use something in hand, an attack, a click on a
     * block, an entity or the air, refused by someone else's rule or not; and shooting ({@link #shoots}). Not what a
     * machine does in its owner's name (a fake player with their id).
     */
    private static void act(@Nullable Entity entity) {
        if (entity instanceof ServerPlayer user && !(user instanceof FakePlayer)) stop(user);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void startUsing(LivingEntityUseItemEvent.Start event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void attack(AttackEntityEvent event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void hitBlock(PlayerInteractEvent.LeftClickBlock event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void useItem(PlayerInteractEvent.RightClickItem event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void useEntity(PlayerInteractEvent.EntityInteract event) {
        act(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    static void useEntityAt(PlayerInteractEvent.EntityInteractSpecific event) {
        act(event.getEntity());
    }

    /**
     * A projectile of the user's is in the air: they shot or threw something. A gun's mod handles the trigger itself, so
     * none of the clicks above are seen, but its bullet is (TaCZ's {@code tacz:bullet} among them). Found by vanilla's
     * {@link Projectile} rather than that mod's own event: apoc-medical links to none of TaCZ's classes (design doc:
     * never both TaCZ's and Logos's from one jar).
     */
    @SubscribeEvent
    static void shoots(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() && event.getEntity() instanceof Projectile shot && !event.getLevel().isClientSide) act(shot.getOwner());
    }

    /** Someone leaves: their use ends, the patient told, and nobody waits for an answer to or from them. */
    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        cancel(player);
        REQUESTS.keySet().removeIf(p -> p.patient().equals(player.getUUID()));
    }

    /** The tables belong to the server that kept them: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        UNDER_WAY.clear();
        REQUESTS.clear();
        CONSENT.clear();
        COOLDOWN.clear();
    }
}
