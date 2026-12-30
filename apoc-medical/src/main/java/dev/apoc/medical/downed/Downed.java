package dev.apoc.medical.downed;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.Treatments;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Downed and the lethal wound (design doc, medical: downed and lethal wounds; decision 22). A player is downed when their
 * chest gives out, or by a death apoc-medical did not decide, and with it takes a lethal wound. Down, they crawl (vanilla's
 * one-block crawling pose, forced on land as well, on the server and on every client: {@link #crawl}; a player on two
 * disabled legs crawls the same way without being downed) and bleed out
 * after {@code downedSeconds} (90 by default) unless got up first: someone holds the use key on them for
 * {@code rescueSeconds} ({@link Rescue}), which stops the clock while it lasts; so does anyone else at a use on them, a
 * treatment or surgery ({@link Treatments#tended}; the lead, 2026-12-19). Getting up only stands them up: the
 * lethal wound stays, the chest a hidden tenth that drains away over {@code lethalWoundSeconds} (about ten minutes), and
 * any new damage that reaches it kills. A surgery kit stops the drain ({@link #stabilize}); a surgery kit used on someone
 * lying on a surgery bed ends the wound ({@link #operate}).
 *
 * <p>A non-player with a body ({@link Bodies#has}: a companion) goes down, faints, is got up and dies by the same rules
 * and clocks, but neither crawls nor lies down here: while it is down, out cold or fainted it holds still
 * ({@link #holdsStill}): its AI does not run ({@code LivingEntityMixin} makes it immobile, as vanilla makes the dying),
 * and it cannot walk or jump. Its look is its renderer's, from the synced marks.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Downed {
    /** What a revived player's chest comes back to at least, the lethal wound's hidden bar: a tenth. */
    public static final float REVIVED_CHEST = 0.1f;
    /**
     * Bleeding out when the downed clock runs out. In {@code #apoc_medical:passthrough}, so it empties the body and kills
     * as {@code /kill} does, and in the same vanilla bypass tags as {@code /kill}.
     */
    public static final ResourceKey<DamageType> BLEED_OUT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("bleed_out"));
    /** No jumping: the crawling pose alone does not stop a jump in the open (in vanilla only a low ceiling does). */
    static final AttributeModifier NO_JUMP = new AttributeModifier(ApocMedical.id("downed_no_jump"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    /** No moving while unconscious or in shock. */
    static final AttributeModifier NO_MOVE = new AttributeModifier(ApocMedical.id("downed_no_move"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    /** Hitbox while lying flat on the ground without a bed block: wide enough to be looked at and rescued. */
    public static final EntityDimensions FLAT_SIZE = EntityDimensions.fixed(1, 0.5f).withEyeHeight(0.3f);

    /**
     * Players whose crawl apoc-medical forced, so that only that forced pose is ever let go: one set for each side. In
     * single player both sides run in one process, and players are equal by entity id, so the server's player and the
     * client's would otherwise be one entry, and whichever side let go first would leave the other one crawling.
     */
    private static final Set<Player> CRAWLING_SERVER = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Player> CRAWLING_CLIENT = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Player> SLEEPING_SERVER = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Player> SLEEPING_CLIENT = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private Downed() {}

    /**
     * Downs the player (chest at zero, crawling): see {@link #enter(LivingEntity, Body, DamageSource, boolean)}.
     */
    public static void enter(LivingEntity player, Body body, DamageSource cause) {
        enter(player, body, cause, false);
    }

    /**
     * Downs the player: either chest-downed (crawling, 90s) or unconscious coma (head at zero, lying flat, 30s,
     * immobilized). Gives a lethal wound, syncs clients, stops what they were doing ({@link #knockedOver}), and posts
     * {@link DownedEvent.Down} (which stops a use from the medical screen). Nothing if already downed.
     */
    public static void enter(LivingEntity player, Body body, DamageSource cause, boolean unconscious) {
        if (body.downed()) return;
        if (!unconscious) body.set(Part.CHEST, 0);
        body.setDowned(true);
        body.setUnconscious(unconscious);
        body.setFaintTicks(0);
        body.setLethal(true);
        body.setStabilized(false);
        body.setDownedTicks(unconscious ? MedicalConfig.unconsciousTicks() : MedicalConfig.downedTicks());
        knockedOver(player);
        pose(player);
        Bodies.sync(player);
        NeoForge.EVENT_BUS.post(new DownedEvent.Down(player, cause));
    }

    /**
     * Temporarily knocks {@code player} out for {@code ticks} without downing them or giving a lethal wound: what they
     * were doing stops as when going down, a use from the medical screen too. Nothing if already downed, dead, or
     * {@link Subsystem#DOWNED} is off.
     */
    public static void faint(LivingEntity player, Body body, int ticks) {
        if (body.downed() || player.isDeadOrDying() || !Subsystem.DOWNED.on() || ticks <= 0) return;
        body.setFaintTicks(Math.max(body.faintTicks(), ticks));
        knockedOver(player);
        if (player instanceof ServerPlayer user) Treatments.cancel(user);
        pose(player);
        Bodies.sync(player);
    }

    /**
     * What going down or out stops, before the player is laid on the ground: a vanilla sleep (the night would pass, and the
     * bed would keep them when they come to), a ride that does not carry the downed (a surgery bed among them), a use in
     * hand, an open container; for a mob, the way it was walking. Whoever they carried is put down ({@link Carry}).
     */
    private static void knockedOver(LivingEntity entity) {
        knockedOver(entity, false);
    }

    /** As {@link #knockedOver(LivingEntity)}; {@code keepBed}: one lying on a surgery bed stays on it. */
    private static void knockedOver(LivingEntity entity, boolean keepBed) {
        if (entity.isSleeping()) {
            if (entity instanceof Player player) player.stopSleepInBed(true, true);
            else entity.stopSleeping();
        }
        if (entity instanceof Player carrier && !entity.level().isClientSide) Carry.drop(carrier);
        if (entity.isPassenger() && !carried(entity) && !(keepBed && Lying.is(entity))) entity.stopRiding();
        entity.stopUsingItem();
        if (entity instanceof Player player && player.containerMenu != player.inventoryMenu) player.closeContainer();
        if (entity instanceof Mob mob) mob.getNavigation().stop();
    }

    /** Wakes {@code player} from a temporary blackout and starts the pain shock cooldown. */
    public static void wake(LivingEntity player, Body body) {
        if (body.downed()) return;
        body.setFaintTicks(0);
        body.setShockCooldown(20 * MedicalConfig.value(MedicalConfig.PAIN_SHOCK_COOLDOWN));
        Rescue.forget(player);
        pose(player);
        Bodies.sync(player);
    }

    /**
     * Gets the player up (a rescue, the command, surgery on the chest), with at least a tenth of the head and chest back;
     * posts {@link DownedEvent.Revive}. The lethal wound stays, its clock started afresh. One held is held no longer:
     * surgery on its chest as it lies on a surgery bed is the rescue that brings it round.
     *
     * @param rescuer who helped them up; null for on their own
     */
    public static void revive(LivingEntity player, @Nullable Entity rescuer) {
        Body body = Bodies.of(player);
        if (!body.downed()) return;
        body.setHeld(false);
        body.setDowned(false);
        body.setUnconscious(false);
        body.setFaintTicks(0);
        body.setDownedTicks(0);
        body.setLethalTicks(MedicalConfig.lethalWoundTicks());
        Rescue.forget(player);
        body.set(Part.HEAD, Math.max(body.hp(Part.HEAD), body.max(Part.HEAD) * REVIVED_CHEST));
        float chestTarget = body.max(Part.CHEST) * REVIVED_CHEST;
        if (body.hp(Part.CHEST) <= 0 || body.hp(Part.CHEST) > chestTarget) body.set(Part.CHEST, chestTarget);
        Bodies.apply(player, body);
        pose(player);
        Bodies.sync(player);
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(player, rescuer));
    }

    /** What every part of one released ({@link #release}) comes back to: heavily hurt, under half. */
    public static final float RELEASED = 0.3f;

    /**
     * Holds {@code entity} instead of letting it die ({@code DownedEvent.Dying} cancelled, lib 1.27.0): down where it is,
     * still, out of every clock (nothing runs out), past harm ({@link dev.apoc.medical.damage.DamagePipeline}), and not
     * got up by hand ({@link Rescue}). Whatever had it dying is called off: the killing blow, a clock run out, the mark of
     * a decided death. Its vanilla health is the downed one again. What it was doing stops, as when going down, but one
     * laid on a surgery bed while down stays on it, and one carried stays carried.
     */
    public static void hold(LivingEntity entity, Body body) {
        body.setFatal(false);
        body.setHeld(true);
        body.setDowned(true);
        body.setUnconscious(false);
        body.setFaintTicks(0);
        body.setDownedTicks(0);
        body.setLethal(true);
        body.setStabilized(false);
        dev.apoc.medical.damage.DamagePipeline.spare(entity);
        Rescue.forget(entity);
        knockedOver(entity, true);
        if (entity instanceof ServerPlayer user) Treatments.cancel(user);
        Bodies.apply(entity, body);
        pose(entity);
        Bodies.sync(entity);
    }

    /** Whether {@code entity} is held ({@link #hold}). Either side where the body is known; the mark is not sent to clients. */
    public static boolean held(LivingEntity entity) {
        Body body = Bodies.peek(entity);
        return body != null && body.held();
    }

    /**
     * Brings one held round, rescued (a surgery kit on it as it lies on a surgery bed): up as getting one up does
     * ({@link #revive}), with a lethal wound, its clock started afresh. Posts {@link DownedEvent.Revive} naming
     * {@code rescuer}.
     */
    public static void rescueHeld(LivingEntity entity, @Nullable Entity rescuer) {
        Body body = Bodies.of(entity);
        if (!body.held()) return;
        body.setHeld(false);
        revive(entity, rescuer);
    }

    /**
     * Brings one held round without a rescue (lib 1.27.0 {@code MedicalApi#release}: a companion revived aboard): up, no
     * lethal wound, every part heavily hurt, at {@link #RELEASED} of what it holds. Posts {@link DownedEvent.Revive} with
     * no rescuer.
     */
    public static void release(LivingEntity entity) {
        Body body = Bodies.of(entity);
        if (!body.held()) return;
        upHeavilyHurt(entity, body);
    }

    /** Up from held or down, without a rescue: every part heavily hurt, no lethal wound; the revival posted, no rescuer. */
    private static void upHeavilyHurt(LivingEntity entity, Body body) {
        for (Part p : Part.ALL) body.set(p, body.max(p) * RELEASED);
        broughtRound(entity, body);
    }

    /**
     * Up from held or down, without a rescue, its parts as {@code body} has them now (heavily hurt on release or
     * extraction; whole after the nun's treatment, lib 1.33.0 {@code MedicalApi#bringRound}): not held, not down, no lethal
     * wound; posts {@link DownedEvent.Revive} with no rescuer. One held is rescued by it.
     */
    public static void broughtRound(LivingEntity entity, Body body) {
        body.setHeld(false);
        body.setDowned(false);
        body.setUnconscious(false);
        body.setFaintTicks(0);
        body.setDownedTicks(0);
        body.setLethal(false);
        body.setStabilized(false);
        Rescue.forget(entity);
        Bodies.apply(entity, body);
        pose(entity);
        Bodies.sync(entity);
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(entity, null));
    }

    /**
     * {@code entity} has extracted (lib 1.31.0 {@code MedicalApi#extracted}; the lead, 2026-12-19): the lethal wound and all
     * bleeding are gone, everything else stays. One down or held is brought round as {@link #release} brings one held: up,
     * every part heavily hurt ({@link #RELEASED}), no lethal wound; posts {@link DownedEvent.Revive} with no rescuer. One
     * up keeps its parts as they are: the chest of a lethal wound, at its hidden tenth, is an ordinary heavily hurt part.
     */
    public static void extracted(LivingEntity entity) {
        Body body = Bodies.of(entity);
        stopBleeding(body);
        if (body.held() || body.downed()) {
            upHeavilyHurt(entity, body);
            return;
        }
        body.setLethal(false);
        body.setStabilized(false);
        body.setLethalTicks(0);
        Bodies.apply(entity, body);
        Bodies.sync(entity);
    }

    /** Every wound that bleeds (its injury's untreated bleed above nothing: light, heavy, and any a pack adds) is gone. */
    static void stopBleeding(Body body) {
        body.removeWoundsIf((id, wound) -> dev.apoc.medical.injury.Injuries.bleeds(id));
    }

    /** Whether the player (or non-player with a body) is downed. Either side. */
    public static boolean is(LivingEntity player) {
        Body body = Bodies.peek(player);
        return body != null && body.downed();
    }

    /** Whether the player is in a dying coma (downed with head at zero). Either side. */
    public static boolean unconscious(LivingEntity player) {
        Body body = Bodies.peek(player);
        return body != null && body.unconscious();
    }

    /** See {@link #laidOff}. */
    private static final double LAID_OFF = 1.5;

    /**
     * How much further off {@code patient} may be treated, helped up or picked up from: some for one lying there who is no
     * player. A companion's ragdoll lies up to a block from where she is to the server, and it is her body as he sees it
     * that a player steps up to and clicks.
     */
    public static double laidOff(LivingEntity patient) {
        return !(patient instanceof Player) && (is(patient) || out(patient) || held(patient)) ? LAID_OFF : 0;
    }

    /** Whether the player is temporarily blacked out without being downed. Either side. */
    public static boolean fainted(LivingEntity player) {
        Body body = Bodies.peek(player);
        return body != null && body.fainted();
    }

    /** Whether the player is out cold (either dying coma or temporary blackout): lies flat, cannot move or act. Either side. */
    public static boolean out(LivingEntity player) {
        Body body = Bodies.peek(player);
        return body != null && (body.unconscious() || body.fainted());
    }

    /** Whether the player should be forced into {@link Pose#SLEEPING} on the ground. Either side. */
    public static boolean liesFlat(Player player) {
        return out(player) && !carried(player) && !Lying.is(player);
    }

    /**
     * Whether the player rides something that carries the downed ({@code #apoc:carries_downed}), or is carried on a
     * player's shoulder ({@link Carry}). Either side.
     */
    public static boolean carried(LivingEntity player) {
        return player.getVehicle() != null && (player.getVehicle() instanceof Player || player.getVehicle().getType().is(ApocTags.Entities.CARRIES_DOWNED));
    }

    /**
     * Whether the player crawls: downed (not unconscious), unless something carries them so ({@link #carried}), or unable
     * to stand on two disabled legs (#112) while not riding anything (a mount or a seat carries them as it is). Either side; dead or alive.
     */
    public static boolean crawls(Player player) {
        Body body = Bodies.peek(player);
        return body != null && !out(player) && (body.downed() ? !carried(player) && !Lying.is(player) : body.cannotStand() && !player.isPassenger());
    }

    /**
     * The surgery kit's work: the lethal wound no longer drains (design doc: a surgery kit stops the loss). Nothing for a
     * player without one.
     */
    public static void stabilize(LivingEntity player) {
        Body body = Bodies.of(player);
        if (body.lethal()) body.setStabilized(true);
    }

    /**
     * Surgery's work (a surgery kit on someone lying on a surgery bed): the lethal wound is over (a downed player is got up
     * first); the chest is an ordinary heavily hurt part again.
     */
    public static void operate(LivingEntity player) {
        revive(player, null);
        Body body = Bodies.of(player);
        body.setLethal(false);
        Bodies.apply(player, body);
    }

    /**
     * Every tick, for every player and non-player with a body: the crawl held (or let go once up again, whatever the way
     * up), or a non-player held still; for the downed the rescue moved on ({@link Rescue}) and, when nobody is at it nor
     * treating them ({@link Treatments#tended}), one tick off the clock; for the fainted the waking moved on and one tick off the faint, both at once, whichever ends it
     * first; for the lethally wounded who are up and not stabilized (fainted or not), the chest drained toward zero, a
     * step each second. Whoever runs out bleeds out.
     */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (LivingEntity player : Bodies.all(event.getServer())) {
            Body body = Bodies.peek(player);
            if (body == null || player.isDeadOrDying()) continue;
            pose(player);
            if (!(player instanceof Player)) outOfBed(player, body);
            if (body.held()) {
                // Out of every clock: only a rescue with a surgery kit on a surgery bed brings one held round.
                Rescue.tickHeld(player);
                continue;
            }
            if (body.downed()) {
                boolean helped = Rescue.tick(player);
                if (helped || Treatments.tended(player)) continue;
                if (body.tickDowned()) bleedOut(player);
                continue;
            }
            if (body.fainted()) {
                Rescue.tickFainted(player);
                if (body.tickFaint()) wake(player, body);
            }
            if (body.lethal() && !body.stabilized()) drain(player, body);
        }
    }

    /**
     * Non-players in a bed (an ordinary one, or a surgery bed) who were down or out there at some tick: laid in it so (a
     * companion carried there). Server side.
     */
    private static final Set<LivingEntity> LAID_DOWN = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /**
     * A non-player laid in a bed while down or out (an ordinary bed's sleeping, or a surgery bed's seat) gets out of it once
     * up again, however she came up. One who lay down in it up (her owner carried her there awake, or she lay down on it
     * herself: {@code MedicalApi#lieOnSurgeryBed}, lib 1.32.0) stays, up, until she gets out or the bed goes.
     */
    private static void outOfBed(LivingEntity entity, Body body) {
        boolean inBed = entity.isSleeping() || Lying.is(entity);
        if (!inBed) {
            LAID_DOWN.remove(entity);
        } else if (body.downed() || body.unconscious() || body.fainted()) {
            LAID_DOWN.add(entity);
        } else if (LAID_DOWN.remove(entity)) {
            if (entity.isSleeping()) entity.stopSleeping();
            if (Lying.is(entity)) entity.stopRiding();
        }
    }

    /** One tick of the lethal wound's clock; each second the chest comes down to what is left of it. */
    public static void drain(LivingEntity player, Body body) {
        if (Drugs.active(body, Drug.EffectTypes.HOLD_LETHAL)) return;
        if (body.lethalTicks() > 0) body.setLethalTicks(body.lethalTicks() - 1);
        if (body.lethalTicks() <= 0) {
            bleedOut(player);
            return;
        }
        if (body.lethalTicks() % 20 != 0) return;
        float left = body.max(Part.CHEST) * REVIVED_CHEST * body.lethalTicks() / Math.max(1, MedicalConfig.lethalWoundTicks());
        if (left < body.hp(Part.CHEST)) {
            body.set(Part.CHEST, left);
            Bodies.apply(player, body);
        }
    }

    /**
     * Updates crawl/flat-lying pose and immobilization modifiers for {@code entity} on either side; a non-player with a
     * body is only held still, on the server.
     */
    public static void pose(LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            if (entity.level().isClientSide) return;
            boolean still = entity.isAlive() && holdsStill(entity);
            hold(entity.getAttribute(Attributes.MOVEMENT_SPEED), NO_MOVE, still);
            hold(entity.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, still);
            return;
        }
        boolean alive = player.isAlive();
        boolean flat = alive && liesFlat(player);
        boolean crawl = alive && !flat && crawls(player);
        sleep(player, flat);
        crawl(player, crawl);
        if (!player.level().isClientSide) {
            boolean out = alive && out(player);
            hold(player.getAttribute(Attributes.MOVEMENT_SPEED), NO_MOVE, out);
            hold(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, out || crawl);
        }
    }

    /**
     * Forces {@link Pose#SLEEPING} when lying flat unconscious/fainted, and lets go only of what it forced, and not while
     * the player lies on a surgery bed (whose pose is {@link Lying}'s). Either side.
     */
    private static void sleep(Player player, boolean on) {
        Set<Player> sleeping = player.level().isClientSide ? SLEEPING_CLIENT : SLEEPING_SERVER;
        if (on) {
            // Held as its own even when the pose was already forced (by a surgery bed just got off), so it is let go after.
            sleeping.add(player);
            if (player.getForcedPose() != Pose.SLEEPING) player.setForcedPose(Pose.SLEEPING);
            if (!player.hasPose(Pose.SLEEPING)) player.setPose(Pose.SLEEPING);
            if (player.isSprinting()) player.setSprinting(false);
        } else if (sleeping.remove(player) && !Lying.is(player) && player.getForcedPose() == Pose.SLEEPING) {
            player.setForcedPose(null);
            if (player.hasPose(Pose.SLEEPING)) player.setPose(Pose.STANDING);
        }
    }

    /**
     * Puts the crawl on or takes it off, on either side: for the downed, and for players who cannot stand on two disabled
     * legs ({@link #crawls}). On: the forced crawling pose ({@link Pose#SWIMMING}, which on land is vanilla's one-block
     * crawl: the client slows the player to sneaking speed, too slow to start a sprint by key or double tap), and as a
     * fallback any sprint stopped; on the server, no jumping. Off (got up, a painkiller at work, or dead): the forced
     * pose let go, and the player's own tick picks their pose again. The server's pose reaches every client; each client
     * forces it too, as a player's own tick would otherwise stand them back up.
     */
    public static void crawl(Player player, boolean on) {
        Set<Player> crawling = player.level().isClientSide ? CRAWLING_CLIENT : CRAWLING_SERVER;
        if (on) {
            if (player.getForcedPose() != Pose.SWIMMING) {
                player.setForcedPose(Pose.SWIMMING);
                crawling.add(player);
            }
            if (!player.hasPose(Pose.SWIMMING)) player.setPose(Pose.SWIMMING);
            if (player.isSprinting()) player.setSprinting(false);
        } else if (crawling.remove(player)) {
            if (player.getForcedPose() == Pose.SWIMMING) player.setForcedPose(null);
            if (player.hasPose(Pose.SWIMMING)) player.setPose(Pose.STANDING);
        }
        if (!player.level().isClientSide && !out(player)) hold(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, on);
    }

    /**
     * Whether a non-player with a body is in no state to act (down, out cold or fainted): it holds still, its AI stopped
     * ({@code LivingEntityMixin}). Never a player, who crawls or lies down instead. Either side.
     */
    public static boolean holdsStill(LivingEntity entity) {
        Body body = Bodies.peek(entity);
        return body != null && (body.downed() || body.unconscious() || body.fainted()) && !(entity instanceof Player) && Bodies.has(entity);
    }

    private static void hold(@Nullable AttributeInstance attribute, AttributeModifier modifier, boolean on) {
        if (attribute == null || attribute.hasModifier(modifier.id()) == on) return;
        if (on) attribute.addTransientModifier(modifier);
        else attribute.removeModifier(modifier.id());
    }

    /** Kills the player with {@link #BLEED_OUT}: the final death of a downed player who was not got up in time. */
    public static void bleedOut(LivingEntity player) {
        // One laid in a bed (a non-player) stays in it if her death is called off: the hurt itself wakes one sleeping.
        java.util.Optional<net.minecraft.core.BlockPos> bed = player instanceof Player ? java.util.Optional.empty() : player.getSleepingPos();
        player.hurt(new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLEED_OUT)), Float.MAX_VALUE);
        if (bed.isPresent() && player.isAlive() && held(player) && !player.isSleeping() && !player.isPassenger()
                && player.level().getBlockState(bed.get()).isBed(player.level(), bed.get(), player)) player.startSleeping(bed.get());
    }
}
