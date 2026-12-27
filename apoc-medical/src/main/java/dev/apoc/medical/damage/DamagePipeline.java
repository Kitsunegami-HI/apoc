package dev.apoc.medical.damage;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Severed;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The three ways into a player's health, all apoc-medical's (design doc, medical, principle 2): damage, healing and
 * death. Damage and healing are booked into the body first; vanilla is then told the change that brings its health to
 * what the body shows as, so absorption, the combat tracker and kill credit work as they always do. Players, and the
 * non-players with a body ({@link Bodies#has}) the same way; other entities stay vanilla.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class DamagePipeline {
    /** A death that apoc-medical did not decide, turned into downed. */
    public static final ResourceLocation UNEXPLAINED_DEATH = ApocMedical.id("unexplained_death");

    /** A death apoc-medical decided, overturned by another mod (see {@link #overturned}). */
    public static final ResourceLocation OVERTURNED = ApocMedical.id("death_overturned");
    /** Those whose damage this time raises their health (downed from under the downed health): written in Post. */
    private static final Set<LivingEntity> RISING = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private DamagePipeline() {}

    /**
     * After armour, enchantments and effects, before absorption. Absorption is left to vanilla: the damage it will soak
     * stays in the amount, and the rest is booked into the body. The amount becomes "absorbed + health now − health
     * after" (never less than the absorption: when the body's health goes up, a player at under 1 health being downed,
     * apoc-medical writes it after vanilla). The chest giving out downs the player, unless the damage is a fall: a fall
     * that reaches an empty chest kills. A downed player who takes drowning damage dies. Lowest priority, to book what
     * other mods leave.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDamage(LivingDamageEvent.Pre event) {
        LivingEntity player = event.getEntity();
        if (!bodied(player)) return;
        float damage = event.getNewDamage();
        if (!(damage > 0)) return;
        Body body = Reconciler.settle(player);
        float before = player.getHealth();
        DamageSource source = event.getSource();
        float absorbed;
        float toBody;
        if (source.is(MedicalTags.PASSTHROUGH)) {
            absorbed = Math.min(player.getAbsorptionAmount(), damage);
            toBody = damage - absorbed;
            body.fitTo(before - toBody);
            if (before - toBody <= 0) body.setFatal(true);
        } else {
            Hits.Hit hit = Hits.of(player, event.getContainer());
            float total = damage * hit.multiplier();
            absorbed = Math.min(player.getAbsorptionAmount(), Math.min(damage, total));
            toBody = total - absorbed;
            if (player instanceof ServerPlayer p) Infection.exposed(p, body, source, hit);
            book(player, body, source, hit.shares(), toBody);
        }
        float after = body.health();
        Bodies.expect(body, after);
        event.setNewDamage(absorbed + Math.max(0, before - after));
        if (after > before) RISING.add(player);
        if (toBody > 0 && after >= before) {
            // Vanilla records nothing when health does not drop (a limb hit, any hit on a downed player); keep the
            // combat record and the hunger cost as they would be.
            player.getCombatTracker().recordDamage(source, toBody);
            if (player instanceof Player p) p.causeFoodExhaustion(source.getFoodExhaustion());
        }
    }

    /**
     * Books {@code amount} into the body split by {@code shares}, gives the injuries it causes, takes off a limb it is enough
     * for ({@link Severed}), and settles what it
     * leads to (design doc, medical: downed and lethal wounds):
     *
     * <ul>
     *   <li>Damage in {@link MedicalTags#DIRECT_DEATH} (falls, drowning, lava) that empties the chest kills rather than
     *       downs, and kills a player who is already down outright: nobody can be got up from under water or lava.</li>
     *   <li>A lethally wounded body that has been got up (and not operated on) dies of any new damage that reaches the
     *       chest ("hurt again, dead", decision 30), and of its chest running empty: nobody goes down twice. Lingering
     *       conditions ({@link MedicalTags#LINGERING}: bleeding, starving, poison, wither, freezing) are not new damage:
     *       they drain the chest's hidden bar until it runs out. While down, damage is booked as ever: only the head
     *       giving out and the direct deaths kill.</li>
     *   <li>In the coma (the head already at zero) a new hit that lands on the head kills ("hit on the head again, dead"),
     *       as do the direct deaths; what lands elsewhere, or lingers, does not. The rest of the shot that emptied the
     *       head (a gun deals one shot in two goes, {@link Gunfire}) is not a new hit.</li>
     *   <li>Otherwise the chest giving out downs the player, which starts the lethal wound; with {@link Subsystem#DOWNED} off
     *       it kills.</li>
     * </ul>
     *
     * Does not write vanilla health; the caller does.
     */
    public static void book(LivingEntity player, Body body, DamageSource source, float[] shares, float amount) {
        if (!(amount > 0)) return;
        boolean wasDowned = body.downed();
        boolean wasOut = body.unconscious();
        boolean wasLethal = body.lethal();
        float[] perPart = new float[Part.COUNT];
        int most = 0;
        for (int i = 0; i < Part.COUNT; i++) {
            perPart[i] = shares[i] * amount;
            if (shares[i] > shares[most]) most = i;
        }
        body.setLastHit(Part.ALL[most]);
        boolean[] spent = Severed.spent(body);
        float toChest = Subsystem.PARTS.on() || wasDowned ? body.hit(shares, amount, MedicalConfig.limbOverflow(), MedicalConfig.abdomenOverflow())
                : hitWhole(body, amount);
        float[] sameShot = Gunfire.already(player, source, perPart);
        if (!(player instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            Injuries.inflict(body, source, sameShot, perPart, player.getRandom());
            Severed.struck(player, body, source, spent, perPart);
        }
        if (body.dead() && (wasDowned || wasLethal || !Subsystem.DOWNED.on())) return;
        boolean direct = source.is(MedicalTags.DIRECT_DEATH);
        boolean lingering = source.is(MedicalTags.LINGERING);
        boolean headDown = body.hp(Part.HEAD) <= 0;
        boolean chestDown = body.hp(Part.CHEST) <= 0;
        if (wasOut) {
            int head = Part.HEAD.ordinal();
            if (direct || perPart[head] > 0 && sameShot[head] <= 0 && !lingering) body.setFatal(true);
        } else if (wasDowned) {
            if (direct || headDown) body.setFatal(true);
        } else if (wasLethal) {
            if (headDown || chestDown || (toChest > 0 || perPart[Part.HEAD.ordinal()] > 0) && !lingering) body.setFatal(true);
        } else if (headDown) {
            if (direct || !Subsystem.DOWNED.on()) body.setFatal(true);
            else Downed.enter(player, body, source, true);
        } else if (chestDown) {
            if (direct || !Subsystem.DOWNED.on()) body.setFatal(true);
            else Downed.enter(player, body, source, false);
        }
    }

    /** {@code amount} off health that is one ({@link Subsystem#PARTS} off): off every part alike, and once none is left the chest gives out. */
    private static float hitWhole(Body body, float amount) {
        float left = body.health() - amount;
        if (left > 0) body.fitTo(left);
        else body.set(Part.CHEST, 0);
        return amount;
    }

    /**
     * Damage apoc-medical deals itself, past vanilla's hurt (bleeding): booked like any hit, then vanilla health is
     * written to match. When it kills, the entity dies by {@code source} through {@link #kill}.
     */
    public static void hurtDirectly(LivingEntity player, Body body, DamageSource source, float[] shares, float amount) {
        if (!(amount > 0) || player.isDeadOrDying() || body.held()) return;
        book(player, body, source, shares, amount);
        if (body.dead()) {
            kill(player, source);
            return;
        }
        Bodies.apply(player, body);
    }

    /** Those whose death apoc-medical has decided and is carrying out, with the damage it is killing them by. */
    private static final Map<LivingEntity, DamageSource> KILLING = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Kills a player whose body apoc-medical has decided is dead, through vanilla's hurt so the death goes the usual way
     * (death message, drops, the death event). A blow vanilla refuses (the invulnerability after joining) is tried again
     * every tick until it lands, the player is gone, or the body is alive again (a totem); meanwhile the reconciliation
     * leaves the body alone ({@link #killing}).
     */
    public static void kill(LivingEntity player, DamageSource source) {
        killLater(player, source);
        strike(player);
    }

    /** As {@link #kill}, from the next tick on (for one still joining a level). */
    static void killLater(LivingEntity player, DamageSource source) {
        // One held is past harm (lib 1.27.0): nothing apoc-medical decides kills it.
        if (Bodies.of(player).held()) return;
        Bodies.of(player).setFatal(true);
        KILLING.put(player, source);
    }

    /** Calls off any killing of {@code player} under way ({@link #kill}): it is held instead ({@code Downed#hold}). */
    public static void spare(LivingEntity player) {
        KILLING.remove(player);
    }

    /** Whether apoc-medical is killing the entity ({@link #kill}). */
    public static boolean killing(LivingEntity player) {
        return KILLING.containsKey(player);
    }

    private static void strike(LivingEntity player) {
        DamageSource source = KILLING.get(player);
        if (source == null) return;
        Body body = Bodies.peek(player);
        if (player.isRemoved() || player.isDeadOrDying() || body == null || !body.dead()) {
            KILLING.remove(player);
            return;
        }
        player.invulnerableTime = 0;
        boolean landed = player.hurt(source, Float.MAX_VALUE);
        // One that landed and did not kill was called off by the mod going down is left to.
        if (player.isDeadOrDying() || landed && Subsystem.DOWNED.yields()) KILLING.remove(player);
    }

    /** Blows that were refused, tried again. */
    @SubscribeEvent
    static void strikeAgain(ServerTickEvent.Post event) {
        LivingEntity[] pending;
        synchronized (KILLING) {
            pending = KILLING.keySet().toArray(LivingEntity[]::new);
        }
        for (LivingEntity player : pending) strike(player);
    }

    /**
     * A death apoc-medical decided (the head gave out, a direct death, a lethal wound hit again) that another mod then
     * overturned: something cancelled the death and gave the player health back (a mod's own totem), or kept vanilla from
     * dying past the totem event. Logged as {@link #OVERTURNED}. With the pack rule {@code disableTotems} the death goes
     * ahead anyway; otherwise it stands as a totem's would, the head and chest back to at least a point each and the body
     * fitted to the health the player was left with, no part past its cap. Called from the reconciliation, which finds such a player.
     */
    static void overturned(LivingEntity player, Body body) {
        ViolationLog.record(OVERTURNED, "{} was given back {} health after apoc-medical decided they were dead", Reconciler.who(player), player.getHealth());
        if (deathsStand()) {
            kill(player, new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Downed.BLEED_OUT)));
            return;
        }
        float health = player.getHealth();
        for (Part p : new Part[] {Part.HEAD, Part.CHEST}) body.set(p, Math.max(body.hp(p), 1));
        body.fitWithin(health);
        Bodies.apply(player, body);
    }

    /** Whether a death apoc-medical decided goes ahead whatever another mod does: no totems, and no mod that downs players instead. */
    private static boolean deathsStand() {
        return MedicalConfig.totemsDisabled() && !Subsystem.DOWNED.yields();
    }

    /**
     * A decided death that someone cancelled after apoc-medical let it through (lowest priority, cancelled events too).
     * With {@code disableTotems} it is put back on its way at once, health zero; otherwise the reconciliation takes the
     * player as given back ({@link #overturned}).
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void deathCancelled(LivingDeathEvent event) {
        LivingEntity player = event.getEntity();
        if (!event.isCanceled() || !bodied(player)) return;
        Body body = Bodies.peek(player);
        if (body == null || !body.dead() || !deathsStand()) return;
        ViolationLog.record(OVERTURNED, "{}: the death apoc-medical decided was cancelled by another mod; went ahead (disableTotems)", Reconciler.who(player));
        event.setCanceled(false);
        HealthWrites.asMedical(() -> player.setHealth(0));
    }

    /**
     * Before vanilla checks for death: writes the body's health where it went up (vanilla only takes health away), and
     * otherwise clears the rounding error of a few units in the last place that subtracting the absorption can leave.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterDamage(LivingDamageEvent.Post event) {
        LivingEntity player = event.getEntity();
        if (!bodied(player)) return;
        boolean rising = RISING.remove(player);
        Body body = Bodies.peek(player);
        if (body != null && (rising || Math.abs(player.getHealth() - body.health()) <= Bodies.EPSILON)) Bodies.apply(player, body);
    }

    /** Heals go to the parts, each in proportion to what it is missing; vanilla adds what the body's health rose by. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onHeal(LivingHealEvent event) {
        LivingEntity player = event.getEntity();
        if (!bodied(player) || player.getHealth() <= 0) return;
        float amount = event.getAmount();
        if (!(amount > 0)) return;
        Body body = Reconciler.settle(player);
        float before = player.getHealth();
        body.heal(amount);
        float after = body.health();
        Bodies.expect(body, after);
        event.setAmount(Math.max(0, after - before));
    }

    /**
     * A death goes ahead if apoc-medical decided it (the head gave out) or the damage is {@code #apoc_medical:passthrough}
     * ({@code /kill}, falling out of the world), but for one whose death someone calls off ({@link DownedEvent.Dying}, lib
     * 1.27.0): that one is held instead ({@link Downed#hold}). Any other death was decided elsewhere, past the body: it is
     * cancelled and the entity is downed instead ({@link Subsystem#DOWNED} off: it goes ahead too). Highest priority, so
     * nobody acts on a death that is not happening.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onDeath(LivingDeathEvent event) {
        LivingEntity player = event.getEntity();
        if (!bodied(player)) return;
        DamageSource source = event.getSource();
        Body body = Bodies.of(player);
        if (source.is(MedicalTags.PASSTHROUGH) || body.dead() || !Subsystem.DOWNED.on()) {
            // The death goes ahead, unless someone calls it off (lib 1.27.0: a hired companion's 待救): then it is held.
            if (NeoForge.EVENT_BUS.post(new DownedEvent.Dying(player, source)).isCanceled()) {
                event.setCanceled(true);
                Downed.hold(player, body);
            }
            return;
        }
        event.setCanceled(true);
        ViolationLog.record(UNEXPLAINED_DEATH, "{} would have died of {} with the head still holding; downed instead",
                Reconciler.who(player), source.getMsgId());
        Downed.enter(player, body, source, body.hp(Part.HEAD) <= 0);
        Bodies.apply(player, body);
    }

    /**
     * One held takes no harm (lib 1.27.0, {@code Downed#hold}): all but what passes through ({@code /kill}, the void) is
     * called off before it lands. Highest priority, so nothing else acts on a blow that is not happening.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void unharmed(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (bodied(entity) && Downed.held(entity) && !event.getSource().is(MedicalTags.PASSTHROUGH)) event.setCanceled(true);
    }

    /** A downed player (or non-player with a body) who dies for good: the final death, when the corpse comes. Only deaths nobody cancelled. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterDeath(LivingDeathEvent event) {
        LivingEntity player = event.getEntity();
        if (bodied(player) && Downed.is(player)) {
            NeoForge.EVENT_BUS.post(new DownedEvent.Die(player, event.getSource()));
        }
    }

    /** Pack rule {@code disableTotems}: totems do nothing, for anyone. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void refuseTotem(LivingUseTotemEvent event) {
        if (MedicalConfig.totemsDisabled()) event.setCanceled(true);
    }

    /**
     * A totem goes off (nobody cancelled it): vanilla is about to set health to 1. The head and the chest come back to
     * at least a point each and the body is fitted to 1, so the two agree.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void totemUsed(LivingUseTotemEvent event) {
        LivingEntity player = event.getEntity();
        if (!bodied(player)) return;
        Body body = Bodies.of(player);
        for (Part p : new Part[] {Part.HEAD, Part.CHEST}) body.set(p, Math.max(body.hp(p), 1));
        body.fitTo(1);
        Bodies.expect(body, body.health());
    }

    /** Whether the pipeline takes {@code entity}'s health: on the server, a player or a non-player with a body. */
    private static boolean bodied(LivingEntity entity) {
        return !entity.level().isClientSide && Bodies.has(entity);
    }
}
