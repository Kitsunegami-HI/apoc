package dev.apoc.companion.brain;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.squad.SquadEvent;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The squad brains on the server: which companions are on duty with their owner here (hired, put on duty in the companion
 * list ({@link Duty}), her owner online, in her world and playing), grouped by squad (lib {@code SquadView}: a lone player's companions
 * are a squad of their own) and world, one {@link SquadBrain} each, thinking every {@link SquadBrain#EVERY} ticks and at
 * once on an order. Also what a brain hears between rounds: orders, rules, who hurt whom, who fired.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class SquadBrains {
    private static final Set<CompanionEntity> COMPANIONS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<String, SquadBrain> BRAINS = new HashMap<>();
    private static final Map<UUID, SquadBrain> OF = new HashMap<>();
    private static final Map<UUID, Leader> LEADERS = new HashMap<>();
    /** How near his aim a known enemy must be to be what a player fired at (degrees). */
    static final double AIMED_AT = 6;

    private SquadBrains() {}

    // --- who is in which

    @SubscribeEvent
    static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof CompanionEntity her) COMPANIONS.add(her);
        else if (event.getEntity() instanceof Projectile shot && shot.getOwner() instanceof ServerPlayer by && weapon(shot)) {
            fired(by, shot);
            // A flashbang of a squad player's: thrown into a room they are stacked on, it is his word to go in.
            if (shot instanceof ThrownOrdnanceEntity t && t.getItem().is(dev.apoc.mobs.bandit.Throwing.FLASHBANGS)) {
                for (SquadBrain brain : BRAINS.values()) if (brain.players.contains(by)) brain.playerFlashes.add(t);
            }
        }
    }

    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof CompanionEntity her) {
            COMPANIONS.remove(her);
            SquadBrain brain = OF.remove(her.getUUID());
            if (brain != null) brain.board().forgetMember(her.getUUID());
        }
    }

    /** Tear down a private squad before its simulated leader ID is reused in the same world tick. */
    public static void disband(ServerPlayer owner) {
        SquadBrain brain = BRAINS.remove(squadKey(owner) + "@" + owner.level().dimension().location());
        if (brain != null) OF.values().removeIf(b -> b == brain);
        LEADERS.remove(owner.getUUID());
    }

    /** The key of {@code player}'s squad: the least UUID of its players online. */
    public static UUID squadKey(ServerPlayer player) {
        UUID least = player.getUUID();
        for (ServerPlayer p : SquadView.get().onlineSquad(player)) if (p.getUUID().compareTo(least) < 0) least = p.getUUID();
        return least;
    }

    /** {@code her}'s owner, if she is on duty with him: hired, on duty, he online, alive, playing, in her world. */
    public static @Nullable ServerPlayer withOwner(CompanionEntity her) {
        UUID owner = her.getOwnerUUID();
        if (owner == null || her.keepsShop() || !her.isAlive() || her.isRemoved() || !Duty.on(her) || her.getServer() == null) return null;
        ServerPlayer p = her.getServer().getPlayerList().getPlayer(owner);
        if (p == null || !p.isAlive() || p.isSpectator() || p.level() != her.level()) return null;
        return p;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        boolean round = server.getTickCount() % SquadBrain.EVERY == 0;
        boolean replan = BRAINS.values().stream().anyMatch(b -> b.replan);
        if (round || replan) group(server);
        for (SquadBrain brain : List.copyOf(BRAINS.values())) {
            long now = brain.level.getGameTime();
            if (round || brain.replan) brain.think(now);
            brain.speak(now);
        }
    }

    /**
     * Sorts the companions on duty into their squads' brains; brains with none left go. Those held (待救, {@link
     * SquadBrain#rescuable}), off duty, go to their owner's squad's brain here as ones to bring round.
     */
    private static void group(MinecraftServer server) {
        Map<String, List<CompanionEntity>> squads = new HashMap<>();
        Map<String, ServerPlayer> anyOwner = new HashMap<>();
        OF.clear();
        for (CompanionEntity her : List.copyOf(COMPANIONS)) {
            ServerPlayer owner = withOwner(her);
            if (owner == null) continue;
            String key = squadKey(owner) + "@" + owner.level().dimension().location();
            squads.computeIfAbsent(key, k -> new ArrayList<>()).add(her);
            anyOwner.putIfAbsent(key, owner);
        }
        for (Iterator<Map.Entry<String, SquadBrain>> it = BRAINS.entrySet().iterator(); it.hasNext(); ) {
            if (!squads.containsKey(it.next().getKey())) it.remove();
        }
        for (Map.Entry<String, List<CompanionEntity>> e : squads.entrySet()) {
            ServerPlayer owner = anyOwner.get(e.getKey());
            SquadBrain brain = BRAINS.computeIfAbsent(e.getKey(), k -> new SquadBrain(squadKey(owner), owner.serverLevel(), LEADERS));
            for (CompanionEntity previous : brain.members) {
                if (!e.getValue().contains(previous)) brain.board().forgetMember(previous.getUUID());
            }
            brain.members.clear();
            brain.members.addAll(e.getValue());
            brain.members.sort((a, b) -> a.getUUID().compareTo(b.getUUID()));
            brain.players.clear();
            for (ServerPlayer p : SquadView.get().onlineSquad(owner)) if (p.level() == owner.level() && p.isAlive() && !p.isSpectator()) brain.players.add(p);
            for (CompanionEntity her : e.getValue()) OF.put(her.getUUID(), brain);
        }
        for (SquadBrain brain : BRAINS.values()) brain.held.clear();
        for (CompanionEntity her : List.copyOf(COMPANIONS)) {
            UUID owner = her.getOwnerUUID();
            ServerPlayer p = owner == null ? null : server.getPlayerList().getPlayer(owner);
            if (p == null || p.level() != her.level() || !SquadBrain.rescuable(her)) continue;
            SquadBrain brain = BRAINS.get(squadKey(p) + "@" + p.level().dimension().location());
            if (brain != null) brain.held.add(her);
        }
        for (SquadBrain brain : BRAINS.values()) brain.held.sort((a, b) -> a.getUUID().compareTo(b.getUUID()));
        LEADERS.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
    }

    /** {@code her}'s squad brain; null when she is in none (off duty, her owner away). */
    public static @Nullable SquadBrain of(CompanionEntity her) {
        return OF.get(her.getUUID());
    }

    /** {@code her}'s job now: her brain's, or staying where she is. */
    public static Job job(CompanionEntity her) {
        SquadBrain brain = of(her);
        SquadBrain.Assignment a = brain == null ? null : brain.assignment(her.getUUID());
        return a == null ? Job.stay(her.position(), her.getYRot()) : a.now(her.level().getGameTime());
    }

    public static @Nullable SquadBrain.Assignment assignment(CompanionEntity her) {
        SquadBrain brain = of(her);
        return brain == null ? null : brain.assignment(her.getUUID());
    }

    /** She could not get to {@code job}. */
    public static void unreachable(CompanionEntity her, Job job) {
        SquadBrain brain = of(her);
        if (brain != null) brain.unreachable(her, job, her.level().getGameTime());
    }

    /** What the brain keeps of the player {@code id}; null if he has no companions about. */
    public static @Nullable Leader leader(UUID id) {
        return LEADERS.get(id);
    }

    // --- what is heard between rounds

    @SubscribeEvent
    static void ordered(SquadEvent.Ordered event) {
        for (SquadBrain brain : BRAINS.values()) if (brain.players.contains(event.leader())) brain.heard(event.leader(), event.order(), null);
    }

    @SubscribeEvent
    static void word(SquadEvent.Word event) {
        for (SquadBrain brain : BRAINS.values()) if (brain.players.contains(event.leader())) brain.word(event.leader(), event.order());
    }

    @SubscribeEvent
    static void engaged(SquadEvent.Engaged event) {
        for (SquadBrain brain : BRAINS.values()) if (brain.players.contains(event.leader())) brain.heard(event.leader(), null, event.engagement());
    }

    /**
     * Someone of a squad hurt by one not of it: that one is an enemy of all the squad, and the squad has been hit. A squad
     * player hurting one not of his squad: he has fired, at that one.
     */
    @SubscribeEvent
    static void hurt(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || BRAINS.isEmpty()) return;
        Entity by = event.getSource().getEntity();
        long now = victim.level().getGameTime();
        for (SquadBrain brain : BRAINS.values()) {
            if (brain.level != victim.level()) continue;
            boolean ours = brain.ours(victim);
            if (ours && by instanceof LivingEntity attacker && attacker != victim && !brain.ours(attacker)) {
                brain.board.attacked(attacker, now);
                // Hit and still up, she says so (going down she says that instead, the next round).
                if (victim instanceof CompanionEntity her && brain.members.contains(her) && !SquadBrain.down(her)) {
                    dev.apoc.companion.speech.Speech.say(her, dev.apoc.companion.Lines.HURT, java.util.Map.of());
                }
            }
            if (!ours && by instanceof ServerPlayer shooter && brain.players.contains(shooter)) {
                Leader l = LEADERS.get(shooter.getUUID());
                if (l != null) l.fired(now, victim.getUUID());
            }
        }
    }

    /** {@code her} has just noticed {@code e} by her own senses: her brain may have her call it out. */
    public static void noticed(CompanionEntity her, LivingEntity e) {
        SquadBrain brain = of(her);
        if (brain != null) brain.noticed(her, e, her.level().getGameTime());
    }

    /**
     * A noise (lib's {@link dev.apoc.lib.event.NoiseEvent}) made by one of a squad's enemies: its companions within earshot
     * (by their senses' hearing) hear it, a clue to where they are.
     */
    @SubscribeEvent
    static void heard(dev.apoc.lib.event.NoiseEvent event) {
        if (BRAINS.isEmpty() || !(event.source() instanceof LivingEntity who)) return;
        long now = event.level().getGameTime();
        for (SquadBrain brain : BRAINS.values()) {
            if (brain.level != event.level() || !brain.enemy(who, now)) continue;
            for (CompanionEntity c : brain.members) {
                double reach = event.loudness() * c.senses().hearing();
                if (Duty.canAct(c) && c.position().distanceToSqr(event.pos()) <= reach * reach) c.awareness().hear(event.pos(), who);
            }
        }
    }

    /** A round of an enemy's goes past a companion (lib's {@link dev.apoc.lib.event.NearMissEvent}): it keeps her down, as one seen to. */
    @SubscribeEvent
    static void shotAt(dev.apoc.lib.event.NearMissEvent event) {
        if (event.target() instanceof CompanionEntity her && event.shooter() instanceof LivingEntity shooter) {
            SquadBrain brain = of(her);
            if (brain != null && brain.enemy(shooter, her.level().getGameTime())) her.awareness().wentPast(event.miss());
        }
    }

    /** An enemy a companion of a squad killed: she says so (when no one else is speaking). */
    @SubscribeEvent
    static void killed(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getSource().getEntity() instanceof CompanionEntity her)) return;
        SquadBrain brain = of(her);
        if (brain != null && !brain.ours(event.getEntity())) her.say(dev.apoc.companion.Lines.ENEMY_DOWN);
    }

    /** A projectile that is a shot or a throw (not a fishing hook, pearl or bottle). */
    private static boolean weapon(Projectile shot) {
        return shot instanceof AbstractArrow || shot instanceof AbstractHurtingProjectile || shot instanceof ThrownOrdnanceEntity
                || shot.getClass().getName().startsWith("com.tacz.");
    }

    /** {@code by} fired: at the known enemy nearest his aim, if one is near it. */
    private static void fired(ServerPlayer by, Projectile shot) {
        Leader l = LEADERS.get(by.getUUID());
        if (l == null) return;
        long now = by.level().getGameTime();
        Vec3 eye = by.getEyePosition(), look = by.getLookAngle();
        UUID aimed = null;
        double best = Math.cos(Math.toRadians(AIMED_AT));
        for (SquadBrain brain : BRAINS.values()) {
            if (!brain.players.contains(by)) continue;
            for (Blackboard.Known k : brain.board.threats.values()) {
                Vec3 to = k.who().getBoundingBox().getCenter().subtract(eye);
                double cos = to.normalize().dot(look);
                if (cos > best) {
                    best = cos;
                    aimed = k.who().getUUID();
                }
            }
        }
        l.fired(now, aimed);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        COMPANIONS.clear();
        BRAINS.clear();
        OF.clear();
        LEADERS.clear();
    }

    /** For tests: the brain of the squad keyed {@code key} in {@code level}; null for none. */
    public static @Nullable SquadBrain brain(UUID key, ResourceKey<Level> level) {
        return BRAINS.get(key + "@" + level.location());
    }

    /** For tests: whether the brains know of {@code her}. */
    public static boolean tracked(CompanionEntity her) {
        return COMPANIONS.contains(her);
    }
}
