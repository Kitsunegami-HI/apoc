package dev.apoc.medical.downed;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.Skills;
import dev.apoc.lib.service.SquadView;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalConfig;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.Surgery;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Getting a downed player up (design doc, medical: downed and lethal wounds): another player holds the use key on them
 * for {@code rescueSeconds}. Holding the key on an entity makes the client send an interaction every four ticks, so a
 * rescuer counts as at it while their last one is under {@link #GRACE} ticks old (room for a lag spike or a jittery
 * connection) and they are within reach and can see the downed player. Rescuers add up (two get them up twice as fast);
 * while anyone is at it the downed clock stands still; once nobody is, the progress wears off a tick a tick rather than
 * all at once. By default anyone who is up can help; with {@code rescueSquadOnly} only squad mates (the lib's
 * {@link SquadView}: apoc-raid's squads, else scoreboard teams; a companion someone owns is of her owner's squad, lib
 * 1.24.0). Fake players (a machine clicking) never can. A downed non-player with a body (a companion) is got up the same
 * way; one nobody owns, by anyone.
 *
 * <p>The interaction is the rescue and nothing else: it is cancelled before the held item acts on the downed player.
 *
 * <p>One held (lib 1.27.0, {@link Downed#hold}: a death called off) is not got up by hand: only a rescuer holding a surgery
 * kit brings it round, in the kit's own time, spending a charge of it ({@link #tickHeld}), and only while it lies on a
 * surgery bed ({@link Lying}; lib 1.31.0, the lead 2026-12-19: carried there, {@link Carry}); off a bed the kit does
 * nothing and the rescuer is told so. A non-player (a companion) does it too, by the same rules, with a kit she hands in
 * each tick from wherever she carries it ({@link #rescue}, lib 1.29.0).
 *
 * <p>Sneaking with an empty main hand, the use key on one down is not a rescue: it picks them up ({@link Carry}). With
 * anything in the main hand (a gun, a surgery kit), sneaking or not, it is the rescue: one may help up crouched under fire.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Rescue {
    /** How long after their last interaction a rescuer still counts as at it, in ticks: three of the four-tick gaps. */
    static final int GRACE = 12;
    /** How far a rescuer may be from the downed player, in blocks (vanilla's entity reach, plus a little). */
    private static final double REACH = 4.5;

    /** How far off {@code downed} may be helped up, or picked up, from. */
    static double reach(LivingEntity downed) {
        return REACH + Downed.laidOff(downed);
    }

    /**
     * Per downed one: who is helping and the server tick of their last interaction, and the ticks done so far. For one
     * held, the ticks it takes: the surgery kit's use time (that of the kit the first rescuer held); and the kit each
     * rescuer who is not a player last handed in (a player's is the one in his main hand).
     */
    private static final class Effort {
        final Map<LivingEntity, Integer> rescuers = new LinkedHashMap<>();
        final Map<LivingEntity, ItemStack> kits = new java.util.HashMap<>();
        int progress;
        int needed;
    }

    private static final Map<LivingEntity, Effort> EFFORTS = Collections.synchronizedMap(new WeakHashMap<>());

    /** Whom a player has just got up, and the server tick his use key was last on them. */
    private record GotUp(LivingEntity who, int seen) {}

    private static final Map<Player, GotUp> GOT_UP = Collections.synchronizedMap(new WeakHashMap<>());

    private Rescue() {}

    /**
     * A rescuer's use key on a downed or fainted player, or non-player with a body. Both sides, so the client does not
     * also act with the held item (nor open a mob's own screen).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof LivingEntity target) || !Bodies.has(target)) return;
        Player rescuer = event.getEntity();
        if (!Downed.is(target) && !Downed.fainted(target)) {
            if (!stillHeld(rescuer, target)) return;
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (!canRescue(rescuer, target)) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (Carry.wantsToPickUp(rescuer, target)) {
            // Sneaking empty-handed: picked up, not got up (one already on his shoulder stays there).
            if (rescuer instanceof ServerPlayer r && !target.level().isClientSide && target.getVehicle() != r) Carry.pickUp(r, target);
            return;
        }
        if (rescuer instanceof ServerPlayer r && !target.level().isClientSide) {
            if (Downed.held(target)) {
                tryHeld(r, target);
                return;
            }
            EFFORTS.computeIfAbsent(target, p -> new Effort()).rescuers.put(r, r.server.getTickCount());
        }
    }

    /**
     * Whether {@code rescuer}'s use key on {@code target}, who is up, is still the one he got them up with: until he lets it go
     * it does nothing else (it would open a companion's screen the moment she is on her feet). On the server.
     */
    private static boolean stillHeld(Player rescuer, LivingEntity target) {
        GotUp last = GOT_UP.get(rescuer);
        if (last == null || last.who != target || target.level().isClientSide) return false;
        int now = target.getServer().getTickCount();
        if (now - last.seen > GRACE) {
            GOT_UP.remove(rescuer);
            return false;
        }
        GOT_UP.put(rescuer, new GotUp(target, now));
        return true;
    }

    /** {@code rescuers} have got {@code target} up. */
    private static void gotUp(LivingEntity target, java.util.Collection<LivingEntity> rescuers) {
        for (LivingEntity rescuer : rescuers) if (rescuer instanceof Player player) GOT_UP.put(player, new GotUp(target, target.getServer().getTickCount()));
    }

    /**
     * {@code rescuer}'s use key on one held (lib 1.27.0): it is brought round only with a surgery kit in hand, for as long as
     * the kit takes (its use time, the first rescuer's kit's), and only on a surgery bed (lib 1.31.0); off a bed, or
     * without a kit, nothing, and he is told which. Others with kits add up, as getting one up does.
     */
    private static void tryHeld(ServerPlayer rescuer, LivingEntity held) {
        if (!Lying.is(held)) {
            rescuer.displayClientMessage(Component.translatable("apoc_medical.held.needs_bed", held.getDisplayName()), true);
            return;
        }
        int kitTicks = kitTicks(rescuer);
        if (kitTicks <= 0) {
            rescuer.displayClientMessage(Component.translatable("apoc_medical.held.needs_kit", held.getDisplayName()), true);
            return;
        }
        Effort effort = EFFORTS.computeIfAbsent(held, p -> new Effort());
        if (effort.rescuers.isEmpty() && effort.progress <= 0) effort.needed = Drugs.useTicks(kitTicks, rescuer, held);
        effort.rescuers.put(rescuer, rescuer.server.getTickCount());
    }

    /** The use time of the surgery kit {@code player} holds in his main hand; 0 for none. */
    static int kitTicks(LivingEntity player) {
        return kitTicks(player.getMainHandItem());
    }

    /** The use time of {@code stack}, if it is a surgery kit; 0 if it is not. */
    static int kitTicks(ItemStack stack) {
        if (!Surgery.kit(stack)) return 0;
        ResourceLocation id = Drugs.idOf(stack.getItem());
        Drug drug = id == null ? null : Drugs.get(id);
        return drug == null ? 0 : Math.max(1, drug.useTicks());
    }

    /**
     * How {@code rescuer}, not a player (a companion), would bring {@code held} round with {@code kit} ({@code
     * MedicalApi#planRescue}, lib 1.29.0): the kit's use time, as a player's takes, and its motion. Null when {@code held}
     * is not held or does not lie on a surgery bed (lib 1.31.0), {@code kit} is no surgery kit, or the rescue is not hers
     * ({@link #may}: she is down, or not of their squad under {@code rescueSquadOnly}). Near enough and in sight are
     * {@link #rescue}'s.
     */
    public static @Nullable dev.apoc.lib.service.MedicalApi.Use planHeld(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        if (rescuer instanceof Player || !Bodies.has(held) || !Downed.held(held) || !Lying.is(held) || !may(rescuer, held)) return null;
        int ticks = kitTicks(kit);
        if (ticks <= 0) return null;
        Drug drug = Drugs.get(Drugs.idOf(kit.getItem()));
        return new dev.apoc.lib.service.MedicalApi.Use(Drugs.useTicks(ticks, rescuer, held), drug.animation().getSerializedName());
    }

    /**
     * {@code rescuer}, not a player (a companion), holds {@code kit} on {@code held} this tick ({@code MedicalApi#rescue},
     * lib 1.29.0): counted as a player's use key with a kit in hand is ({@link #tryHeld}), by the same clock, reach and
     * sight; the kit is kept as the one of hers to spend a charge of, should she be the first. Whether it counts.
     */
    public static boolean rescue(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        if (planHeld(rescuer, held, kit) == null || rescuer.level() != held.level() || rescuer.distanceTo(held) > reach(held)
                || !rescuer.hasLineOfSight(held)) return false;
        Effort effort = EFFORTS.computeIfAbsent(held, p -> new Effort());
        if (effort.rescuers.isEmpty() && effort.progress <= 0) effort.needed = Drugs.useTicks(kitTicks(kit), rescuer, held);
        effort.rescuers.put(rescuer, held.getServer().getTickCount());
        effort.kits.put(rescuer, kit);
        return true;
    }

    /** The kit {@code rescuer} is at {@code effort} with: a player's in his main hand, else the one last handed in. */
    private static ItemStack kitOf(LivingEntity rescuer, Effort effort) {
        if (rescuer instanceof Player) return rescuer.getMainHandItem();
        return effort.kits.getOrDefault(rescuer, ItemStack.EMPTY);
    }

    /**
     * {@code rescuer}, not a player (a companion), helps {@code downed} up this tick ({@code MedicalApi#help}): counted as a
     * player's use key is, by the same clock, reach and sight. Whether it counts.
     */
    public static boolean help(LivingEntity rescuer, LivingEntity downed) {
        if (rescuer instanceof Player || !Bodies.has(downed) || !(Downed.is(downed) || Downed.fainted(downed)) || Downed.held(downed)) return false;
        if (!may(rescuer, downed) || rescuer.distanceTo(downed) > reach(downed) || !rescuer.hasLineOfSight(downed)) return false;
        EFFORTS.computeIfAbsent(downed, p -> new Effort()).rescuers.put(rescuer, downed.getServer().getTickCount());
        return true;
    }

    /**
     * Whether {@code rescuer}, a player or not, may help {@code downed} up ({@link #canRescue} for a player; a non-player up
     * and alive, a squad mate if that is the rule).
     */
    private static boolean may(LivingEntity rescuer, LivingEntity downed) {
        if (rescuer instanceof Player player) return canRescue(player, downed);
        return rescuer != downed && rescuer.isAlive() && !rescuer.isRemoved() && !Downed.is(rescuer) && !Downed.out(rescuer) && squadAllows(rescuer, downed);
    }

    /**
     * Whether {@code rescuer} may help {@code downed} up: up themselves, not a spectator, a squad mate if that is the rule
     * (for one in a squad: a player, or a companion someone owns; anyone may help up a non-player nobody owns).
     */
    public static boolean canRescue(Player rescuer, LivingEntity downed) {
        if (rescuer == downed || rescuer instanceof FakePlayer || rescuer.isSpectator() || !rescuer.isAlive()
                || Downed.is(rescuer) || Downed.out(rescuer)) return false;
        return squadAllows(rescuer, downed);
    }

    /**
     * With {@code rescueSquadOnly}, one in a squad (a player, or a companion: lib 1.24.0, she takes a place in her owner's)
     * is helped up by squad mates alone, players or companions; without it, by anyone.
     */
    private static boolean squadAllows(LivingEntity rescuer, LivingEntity downed) {
        if (!MedicalConfig.value(MedicalConfig.RESCUE_SQUAD_ONLY)) return true;
        boolean inSquad = downed instanceof Player || CompanionQuery.get().ownerOf(downed) != null;
        return !inSquad || SquadView.get().sameSquad(rescuer, downed);
    }

    /**
     * From the downed clock, each tick: drops rescuers who let go, moved off or lost sight of the downed player, adds a
     * tick of progress for each who is still at it, and gets the player up once it is done; with nobody at it, a tick of
     * progress wears off. Whether anyone is at it (the clock then stands still).
     */
    static boolean tick(LivingEntity downed) {
        Effort effort = EFFORTS.get(downed);
        if (effort == null) return false;
        int now = downed.getServer().getTickCount();
        effort.rescuers.entrySet().removeIf(e -> !active(e.getKey(), e.getValue(), downed, now));
        if (effort.rescuers.isEmpty()) {
            if (--effort.progress <= 0) EFFORTS.remove(downed);
            return false;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress >= MedicalConfig.rescueTicks()) {
            List<LivingEntity> rescuers = List.copyOf(effort.rescuers.keySet());
            gotUp(downed, rescuers);
            Downed.revive(downed, rescuers.getFirst());
            // The revive event names the first alone.
            for (LivingEntity rescuer : rescuers) if (rescuer instanceof ServerPlayer player) Milestones.grant(player, Firsts.HELP_UP);
        }
        return true;
    }

    /** Waking a temporarily fainted player takes half as long as a full rescue and grants no lethal wound or milestone. */
    static boolean tickFainted(LivingEntity fainted) {
        Effort effort = EFFORTS.get(fainted);
        if (effort == null) return false;
        int now = fainted.getServer().getTickCount();
        effort.rescuers.entrySet().removeIf(e -> !active(e.getKey(), e.getValue(), fainted, now));
        if (effort.rescuers.isEmpty()) {
            if (--effort.progress <= 0) EFFORTS.remove(fainted);
            return false;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress >= wakeTicks()) {
            gotUp(fainted, effort.rescuers.keySet());
            Downed.wake(fainted, dev.apoc.medical.body.Bodies.of(fainted));
        }
        return true;
    }

    /**
     * From the clock of one held, each tick: as {@link #tick}, rescuers who still hold a surgery kit (a non-player, the one
     * she handed in) while it still lies on a surgery bed (taken off it, nobody is at it), and once it is done the one held
     * is brought round ({@link Downed#rescueHeld}) and a charge of the first rescuer's kit is spent: a player's in his main
     * hand (not in creative), a non-player's the one she handed in.
     */
    static void tickHeld(LivingEntity held) {
        Effort effort = EFFORTS.get(held);
        if (effort == null) return;
        int now = held.getServer().getTickCount();
        boolean bed = Lying.is(held);
        effort.rescuers.entrySet().removeIf(e -> !bed || !active(e.getKey(), e.getValue(), held, now) || kitTicks(kitOf(e.getKey(), effort)) <= 0);
        effort.kits.keySet().retainAll(effort.rescuers.keySet());
        if (effort.rescuers.isEmpty()) {
            if (--effort.progress <= 0) EFFORTS.remove(held);
            return;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress < Math.max(1, effort.needed)) return;
        List<LivingEntity> rescuers = List.copyOf(effort.rescuers.keySet());
        LivingEntity first = rescuers.getFirst();
        ItemStack kit = kitOf(first, effort);
        gotUp(held, rescuers);
        Downed.rescueHeld(held, first);
        Skills.get().did(first, Skills.SURGERY, 1);
        if (first instanceof ServerPlayer player) {
            if (!player.getAbilities().instabuild) {
                if (kit.isDamageableItem()) kit.hurtAndBreak(1, player, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                else kit.shrink(1);
            }
        } else if (kit.isDamageableItem()) {
            kit.hurtAndBreak(1, (net.minecraft.server.level.ServerLevel) held.level(), null, item -> {});
        } else {
            kit.shrink(1);
        }
        for (LivingEntity rescuer : rescuers) if (rescuer instanceof ServerPlayer player) Milestones.grant(player, Firsts.HELP_UP);
    }

    public static int wakeTicks() {
        return Math.max(20, MedicalConfig.rescueTicks() / 2);
    }

    /** Whether a rescuer last seen at {@code seen} is still at it. */
    private static boolean active(LivingEntity rescuer, int seen, LivingEntity downed, int now) {
        return now - seen <= GRACE && may(rescuer, downed) && !rescuer.isRemoved() && rescuer.level() == downed.level()
                && rescuer.distanceTo(downed) <= reach(downed) && rescuer.hasLineOfSight(downed);
    }

    /** A downed one who dies or leaves takes their rescue with them, and a rescuer who leaves lets go. */
    @SubscribeEvent
    static void died(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && Bodies.has(event.getEntity())) forgetAll(event.getEntity());
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forgetAll(player);
    }

    private static void forgetAll(LivingEntity player) {
        synchronized (EFFORTS) {
            EFFORTS.remove(player);
            for (Effort e : EFFORTS.values()) {
                e.rescuers.remove(player);
                e.kits.remove(player);
            }
        }
    }

    /** How far along getting {@code downed} up (or waking a fainted player) is, 0–1 (wearing off once nobody is at it). */
    public static float progress(LivingEntity downed) {
        Effort effort = EFFORTS.get(downed);
        int needed = Downed.held(downed) ? effort == null ? 1 : Math.max(1, effort.needed) : Downed.fainted(downed) ? wakeTicks() : MedicalConfig.rescueTicks();
        return effort == null ? 0 : Math.min(1, effort.progress / (float) needed);
    }

    /** The downed or fainted one {@code rescuer} is helping up right now, if any. */
    public static @Nullable LivingEntity helping(ServerPlayer rescuer) {
        int now = rescuer.server.getTickCount();
        synchronized (EFFORTS) {
            for (Map.Entry<LivingEntity, Effort> e : EFFORTS.entrySet()) {
                LivingEntity downed = e.getKey();
                Integer seen = e.getValue().rescuers.get(rescuer);
                if (seen == null || now - seen > GRACE || downed.isRemoved() || downed.isDeadOrDying()
                        || !(Downed.is(downed) || Downed.fainted(downed))) continue;
                return downed;
            }
        }
        return null;
    }

    /** Forgets any rescue of {@code player} (they are up). */
    static void forget(LivingEntity player) {
        EFFORTS.remove(player);
    }
}
