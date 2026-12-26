package dev.apoc.medical.drug;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.net.TreatPackets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Using a drug from an inventory slot on a part the player picks, on themselves or anyone near (#135; design: medical,
 * M2 plan): another player, or a non-player with a body ({@link Bodies#has}). The medical screen asks ({@link #request}), and the server checks that the slot holds a drug, that the
 * patient is in reach, and that the drug can go on that part ({@link Drugs#chooseOn}). The use then runs on the server's
 * own clock (the drug need not be in hand), for as long as using it in hand would take the user, with the motion's beats;
 * doing anything else, going down or out, parting from the patient or moving the drug stops it. When it is done the part
 * is checked again, and only then is the item spent and the drug put to work. Being hurt stops nothing, the user's use
 * or the patient's (the lead, 2026-12-19). Surgery ({@link Surgery}) is a surgery kit used this way where it operates:
 * on a patient lying on a surgery bed, or off one on an arm, a leg or the abdomen at zero; on a bed the screen's surgery
 * button picks the kit from the user's inventory ({@link #operate}), and getting off the bed stops a surgery begun there.
 * Whether a use is surgery, and where, is decided as it begins and kept: a surgery ends as that surgery or, if the part no
 * longer needs it (another has done it), as nothing, nothing spent; a plain use ends as a plain use, however the patient
 * lies by then. While someone other than the patient has a use under way on one down or out cold, their downed clock
 * stands still ({@link #tended}), as while they are helped up.
 *
 * <p>Nobody is asked or protected: a patient who minds walks off, and an overdose is the players' own business (the
 * owner's rule, #152: what players should mind themselves is left to them).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Treatments {
    /** The action posted before any of it. */
    public static final ResourceLocation ACTION = ApocMedical.id("use_on_part");

    /** A use under way, by its user. */
    private static final class Treatment {
        /** The user's entity id, which the clients know them by: kept for telling the patient once they have left. */
        final int userId;
        final UUID patient;
        final int slot;
        final Item item;
        final ResourceLocation drug;
        final Part part;
        final int length;
        /**
         * Begun as surgery ({@link Drugs.On#surgery}), on a surgery bed or off one ({@link Surgery.Site#NONE}: a plain
         * use): it ends as that surgery or not at all, and one begun on a bed needs the patient to stay there.
         */
        final Surgery.Site surgery;
        int done;

        Treatment(ServerPlayer user, LivingEntity patient, int slot, Item item, ResourceLocation drug, Part part, int length, Surgery.Site surgery) {
            this.userId = user.getId();
            this.patient = patient.getUUID();
            this.slot = slot;
            this.item = item;
            this.drug = drug;
            this.part = part;
            this.length = length;
            this.surgery = surgery;
        }

        /** Whether what it takes is still there: the drug in its slot, and for surgery begun on a bed the patient on one. */
        boolean holds(ServerPlayer user, LivingEntity patient) {
            return slot(user, slot).is(item) && (surgery != Surgery.Site.BED || Lying.is(patient));
        }

        /** The drug as the data has it; null if it is gone (a reload). */
        @Nullable Drug drug() {
            return Drugs.get(drug);
        }
    }

    private static final Map<UUID, Treatment> UNDER_WAY = new HashMap<>();

    private Treatments() {}

    /**
     * {@code user} uses the drug in their inventory {@code slot} on {@code part} of the player (or non-player with a body)
     * with entity id {@code patientId} (their own for themselves). A new use replaces one under way.
     *
     * @return why it did not start, also shown in the user's action bar; null if it did
     */
    public static @Nullable Component request(ServerPlayer user, int patientId, int slot, @Nullable Part part) {
        PlayerActionEvent action = PlayerActionEvent.check(user, ACTION);
        if (action.isCanceled()) {
            return refuse(user, action.reason() != null ? action.reason() : Component.translatable("apoc_medical.treat.refused"));
        }
        ItemStack stack = slot(user, slot);
        ResourceLocation id = stack.isEmpty() ? null : Drugs.idOf(stack.getItem());
        Drug drug = id == null ? null : Drugs.get(id);
        if (drug == null) return refuse(user, Component.translatable("apoc_medical.treat.not_a_drug"));
        LivingEntity patient = inReach(user, patientId);
        if (patient == null) return refuse(user, Component.translatable("apoc_medical.treat.out_of_reach"));
        if (part == null) return refuse(user, Component.translatable("apoc_medical.drug.wrong_part"));
        return start(user, patient, slot, stack, id, drug, part);
    }

    /**
     * {@code user} operates on {@code part} of the player with entity id {@code patientId} (their own for themselves), who
     * lies on a surgery bed ({@link Surgery}): the surgery button. It is the first surgery kit in the user's inventory used
     * there, as if dragged onto the part (the hand first, then the hotbar and the rest, the off hand last).
     *
     * @return why it did not start, also shown in the user's action bar; null if it did
     */
    public static @Nullable Component operate(ServerPlayer user, int patientId, @Nullable Part part) {
        PlayerActionEvent action = PlayerActionEvent.check(user, Surgery.ACTION);
        if (action.isCanceled()) {
            return refuse(user, action.reason() != null ? action.reason() : Component.translatable("apoc_medical.treat.refused"));
        }
        LivingEntity patient = inReach(user, patientId);
        if (patient == null) return refuse(user, Component.translatable("apoc_medical.treat.out_of_reach"));
        if (!Lying.is(patient)) return refuse(user, Component.translatable("apoc_medical.surgery.no_bed"));
        if (part == null || !operable(patient, part)) return refuse(user, Component.translatable("apoc_medical.surgery.nothing_here"));
        int slot = kitSlot(user);
        if (slot < 0) return refuse(user, Component.translatable("apoc_medical.surgery.no_kit"));
        ItemStack stack = slot(user, slot);
        ResourceLocation id = Drugs.idOf(stack.getItem());
        return start(user, patient, slot, stack, id, Drugs.get(id), part);
    }

    /** Checks that the drug can go on the part now, and begins its use; why it did not, or null. */
    private static @Nullable Component start(ServerPlayer user, LivingEntity patient, int slot, ItemStack stack, ResourceLocation id, Drug drug, Part part) {
        if (Severed.noHand(user)) return refuse(user, Component.translatable("apoc_medical.severed.no_hand"));
        Drugs.Choice choice = Drugs.chooseOn(Reconciler.settle(patient), id, drug, part, Surgery.Site.of(Lying.is(patient)));
        if (choice instanceof Drugs.Nothing nothing) return refuse(user, nothing.reason());
        if (Radiation.needsBed(patient, drug)) return refuse(user, Component.translatable("apoc_medical.drug.needs_bed"));
        Component lacks = drug.lacks(user, stack);
        if (lacks != null) return refuse(user, lacks);
        Surgery.Site surgery = choice instanceof Drugs.On on && on.surgery() ? on.site() : Surgery.Site.NONE;
        begin(user, new Treatment(user, patient, slot, stack.getItem(), id, part, Drugs.useTicks(Math.max(1, drug.useTicks()), user, patient), surgery));
        return null;
    }

    /** The slot of the first surgery kit the server knows as a drug: the selected one, the rest in order, the off hand; -1 for none. */
    private static int kitSlot(ServerPlayer user) {
        Inventory inventory = user.getInventory();
        if (isKit(inventory.getItem(inventory.selected))) return inventory.selected;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (isKit(inventory.getItem(i))) return i;
        return isKit(inventory.getItem(Inventory.SLOT_OFFHAND)) ? Inventory.SLOT_OFFHAND : -1;
    }

    private static boolean isKit(ItemStack stack) {
        ResourceLocation id = Surgery.kit(stack) ? Drugs.idOf(stack.getItem()) : null;
        return id != null && Drugs.get(id) != null;
    }

    /**
     * The player or non-player with a body with entity id {@code patientId} ({@code user} themselves, perhaps), if near and
     * in sight; otherwise null.
     */
    private static @Nullable LivingEntity inReach(ServerPlayer user, int patientId) {
        LivingEntity patient = user.getId() == patientId ? user
                : user.serverLevel().getEntity(patientId) instanceof LivingEntity p && Bodies.has(p) ? p : null;
        return patient != null && near(user, patient) && (patient == user || user.hasLineOfSight(patient)) ? patient : null;
    }

    /** The patient of {@code user}'s use {@code t}, if they are still in the user's level; null if not. */
    private static @Nullable LivingEntity patient(ServerPlayer user, Treatment t) {
        if (user.getUUID().equals(t.patient)) return user;
        return user.serverLevel().getEntity(t.patient) instanceof LivingEntity p ? p : null;
    }

    /** Whether surgery on a surgery bed would do anything for {@code part}. */
    private static boolean operable(LivingEntity patient, Part part) {
        Body body = Reconciler.settle(patient);
        return Surgery.needed(part, BodySync.part(body, part), body.lethal(), true);
    }

    private static void begin(ServerPlayer user, Treatment treatment) {
        cancel(user);
        user.stopUsingItem();
        UNDER_WAY.put(user.getUUID(), treatment);
        tell(user.server, user, treatment, treatment.length);
    }

    /** Stops {@code user}'s use under way, if any, without spending the drug. */
    public static void cancel(ServerPlayer user) {
        Treatment t = UNDER_WAY.remove(user.getUUID());
        if (t != null) tell(user.server, user, t, 0);
    }

    /**
     * Those not players at a use on someone (lib 1.38.0 {@code MedicalApi#tend}): by patient, each one at it and the server
     * tick she last said so.
     */
    private static final Map<LivingEntity, Map<LivingEntity, Integer>> TENDERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    /** How long after she last said so one not a player still counts as at it, in ticks: she says so every tick. */
    static final int TEND_GRACE = 5;

    /**
     * {@code user}, not a player, is at a use on {@code patient} this tick ({@code MedicalApi#tend}): someone else with a
     * body, both alive, within {@code treatRange}. Whether it counts.
     */
    public static boolean tend(LivingEntity user, LivingEntity patient) {
        if (user instanceof net.minecraft.world.entity.player.Player || user == patient || !Bodies.has(patient) || !user.isAlive() || !patient.isAlive()
                || user.level() != patient.level() || user.distanceTo(patient) > MedicalConfig.value(MedicalConfig.TREAT_RANGE) || patient.getServer() == null) return false;
        synchronized (TENDERS) {
            TENDERS.computeIfAbsent(patient, p -> new java.util.WeakHashMap<>()).put(user, patient.getServer().getTickCount());
        }
        return true;
    }

    /**
     * Whether someone other than {@code patient} is at a use on them now ({@code MedicalApi#tended}): a player's from the
     * medical screen under way (surgery too), or one not a player who {@link #tend tended} them within {@link #TEND_GRACE}
     * ticks and is still alive, in their level. While one down or out cold is tended, their downed clock stands still.
     */
    public static boolean tended(LivingEntity patient) {
        UUID id = patient.getUUID();
        for (Map.Entry<UUID, Treatment> e : UNDER_WAY.entrySet()) {
            if (e.getValue().patient.equals(id) && !e.getKey().equals(id)) return true;
        }
        MinecraftServer server = patient.getServer();
        if (server == null) return false;
        int now = server.getTickCount();
        synchronized (TENDERS) {
            Map<LivingEntity, Integer> at = TENDERS.get(patient);
            if (at == null) return false;
            at.entrySet().removeIf(e -> now - e.getValue() > TEND_GRACE || !e.getKey().isAlive() || e.getKey().level() != patient.level());
            if (at.isEmpty()) TENDERS.remove(patient);
            return !at.isEmpty();
        }
    }

    /** Whether {@code user} has a use under way from the screen. */
    public static boolean underWay(ServerPlayer user) {
        return UNDER_WAY.containsKey(user.getUUID());
    }

    private static ItemStack slot(ServerPlayer user, int slot) {
        boolean valid = slot >= 0 && slot < Inventory.INVENTORY_SIZE || slot == Inventory.SLOT_OFFHAND;
        return valid ? user.getInventory().getItem(slot) : ItemStack.EMPTY;
    }

    /** How much further off one lying there who is no player may be treated from: a companion's body may be drawn a block from where she is, and it is that one steps up to. */
    private static final double LAID_OFF = 1.5;

    /** How far off {@code patient} may be treated from: {@code treatRange}, and for one lying there who is no player {@link #LAID_OFF} more. */
    public static double range(LivingEntity patient) {
        boolean lies = !(patient instanceof net.minecraft.world.entity.player.Player)
                && (dev.apoc.medical.downed.Downed.is(patient) || dev.apoc.medical.downed.Downed.out(patient) || dev.apoc.medical.downed.Downed.held(patient));
        return MedicalConfig.value(MedicalConfig.TREAT_RANGE) + (lies ? LAID_OFF : 0);
    }

    /** Whether {@code user} can treat {@code patient} where they are: both alive and no spectators, within {@link #range}. */
    public static boolean near(ServerPlayer user, LivingEntity patient) {
        if (!user.isAlive() || user.isSpectator() || !patient.isAlive() || patient.isSpectator()) return false;
        return patient.level() == user.level() && user.distanceTo(patient) <= range(patient);
    }

    private static Component refuse(ServerPlayer user, Component reason) {
        user.displayClientMessage(reason, true);
        return reason;
    }

    /**
     * Tells the user and the patient, whichever are still here, that a use began ({@code length} ticks) or ended (0). A
     * non-player patient is told nothing, but the user is told who it is.
     */
    private static void tell(MinecraftServer server, @Nullable ServerPlayer user, Treatment t, int length) {
        LivingEntity patient = server.getPlayerList().getPlayer(t.patient);
        if (patient == null && user != null) patient = patient(user, t);
        TreatPackets.Under under = new TreatPackets.Under(t.userId, patient == null ? -1 : patient.getId(), t.item, t.part.id(), length);
        if (user != null) BodySync.sendTo(user, under);
        if (patient instanceof ServerPlayer player && player != user) BodySync.sendTo(player, under);
    }

    /** Every server tick: each use goes on, stops, or is done. */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        // A copy: putting a drug to work can hurt someone, which stops their own use (hurt).
        for (UUID id : List.copyOf(UNDER_WAY.keySet())) {
            Treatment t = UNDER_WAY.get(id);
            if (t == null) continue;
            ServerPlayer user = server.getPlayerList().getPlayer(id);
            LivingEntity patient = user == null ? null : patient(user, t);
            boolean goes = user != null && patient != null && near(user, patient) && !user.isSprinting() && t.holds(user, patient);
            if (goes) {
                t.done++;
                beat(user, t);
                if (t.done < t.length) continue;
            }
            UNDER_WAY.remove(id);
            if (goes) finish(user, patient, t);
            tell(server, user, t, 0);
        }
    }

    /** The sound of the drug's motion, on its beats. */
    private static void beat(ServerPlayer user, Treatment t) {
        Drug drug = t.drug();
        if (drug == null || !DrugMotion.soundsNow(drug.animation(), t.length, t.length - t.done)) return;
        SoundEvent sound = DrugSounds.of(drug.animation());
        if (sound != null) {
            user.level().playSound(null, user.getX(), user.getY(), user.getZ(), sound, user.getSoundSource(), 0.8f,
                    0.95f + user.getRandom().nextFloat() * 0.1f);
        }
    }

    /**
     * The use is done, as what it began as. A surgery: the part checked once more, and if it still needs it the kit
     * operates; if not, nothing is done or spent. A plain use: the part checked once more, no surgery, the drug goes on.
     * Either way the item is spent once used (not a tourniquet taken off).
     */
    private static void finish(ServerPlayer user, LivingEntity patient, Treatment t) {
        Drug drug = t.drug();
        if (drug == null) return;
        // What it takes may have gone since it began.
        Component lacks = drug.lacks(user, slot(user, t.slot));
        if (lacks != null) {
            user.displayClientMessage(lacks, true);
            return;
        }
        Drugs.Result result;
        if (t.surgery != Surgery.Site.NONE) {
            result = Drugs.operate(user, patient, t.drug, t.part, t.surgery);
            if (result == Drugs.Result.NOTHING) user.displayClientMessage(Component.translatable("apoc_medical.surgery.nothing_here"), true);
        } else if (Drugs.chooseOn(Reconciler.settle(patient), t.drug, drug, t.part, Surgery.Site.NONE) instanceof Drugs.Nothing nothing) {
            user.displayClientMessage(nothing.reason(), true);
            return;
        } else {
            result = Drugs.administer(user, patient, t.drug, t.part);
        }
        if (result != Drugs.Result.USED || user.getAbilities().instabuild) return;
        ItemStack stack = slot(user, t.slot);
        ItemStack whole = stack.copy();
        if (stack.isDamageableItem()) stack.hurtAndBreak(1, user.serverLevel(), user, item -> breaks(user, whole));
        else stack.shrink(drug.count());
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

    /** Going down stops it (fainting does too: {@link Downed#faint}). */
    @SubscribeEvent
    static void down(DownedEvent.Down event) {
        act(event.entity());
    }

    /**
     * Doing anything else stops the use: both hands are busy. Starting to use something in hand, an attack, a click on a
     * block, an entity or the air, refused by someone else's rule or not. Not what a machine does in its owner's name (a
     * fake player with their id).
     */
    private static void act(Entity entity) {
        if (entity instanceof ServerPlayer user && !(user instanceof FakePlayer)) cancel(user);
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

    /** The table belongs to the server that kept it: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        UNDER_WAY.clear();
        TENDERS.clear();
    }
}
