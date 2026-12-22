package dev.apoc.companion.brain;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * What a squad knows together (the squad AI plan, 一: 共享黑板): the enemies seen, by whom, where and when; who has hurt
 * one of them; when the squad was last seen by an enemy and last hit; where each companion means to stand and which way
 * she watches. Only what a companion or a squad player has seen goes in (不透视): a companion's own senses, noticing over
 * time (apoc-mobs' {@code Awareness}); a player's sightings a moment late, as if called out.
 *
 * <p>In a fight, also whom each fires at (the brain's split), who is reloading, the lines each fires along from her spot,
 * and when the squad last threw something.
 */
public final class Blackboard {
    /** An enemy known: where and when last seen, and by whom. */
    public record Known(LivingEntity who, Vec3 at, long seen, UUID by) {}

    /** How long whoever hurt one of the squad stays its enemy (ticks). */
    static final int GRUDGE = 1200;
    /** How long an enemy no one sees any more is remembered (ticks). */
    static final int FORGET = 200;

    final Map<UUID, Known> threats = new LinkedHashMap<>();
    /** Enemies a squad player sees and has not yet called out: since when. */
    final Map<UUID, Long> sighted = new HashMap<>();
    /** Whoever hurt one of the squad: until when they are its enemy. */
    final Map<UUID, Long> attackers = new HashMap<>();
    /** When an enemy was last after one of the squad, and when one of the squad was last hit (game time). */
    long seenAt = Long.MIN_VALUE / 2, hitAt = Long.MIN_VALUE / 2;
    /** Since when no enemy is known (game time); the least long for some known now. */
    long quietSince = Long.MIN_VALUE / 2;
    /** Where each companion means to stand, and which way she watches. */
    final Map<UUID, Vec3> claims = new HashMap<>();
    final Map<UUID, Float> watched = new HashMap<>();

    // --- in a fight

    /** Whom each companion fires at: her id to the enemy's. */
    final Map<UUID, UUID> targets = new HashMap<>();
    /** Who is reloading, until when (game time). */
    final Map<UUID, Long> reloading = new HashMap<>();
    /** The line each fires along from her spot: from her eyes there to where she aims. */
    final Map<UUID, Vec3[]> lines = new HashMap<>();
    /** When the squad last threw something; when its fight began; whether any of it fired in this one. */
    long threwAt = Long.MIN_VALUE / 2, fightSince = Long.MIN_VALUE / 2;
    boolean fired;
    /** Where and when the last contact was called out. */
    @Nullable Vec3 contactAt;
    long contactTick = Long.MIN_VALUE / 2;

    /**
     * Whether {@code e} is an enemy of the squad of itself, by the rules the companions go by (as the squad command's pings
     * count one hostile): one of the infected (not lying dormant), an elite, a boss, any monster (bandits are monsters) but
     * a neutral one; or someone who has hurt one of the squad. Not one down, nor a player in creative or spectating, nor
     * another player or someone's own (unless it hurt them). Whoever is after one of the squad is an enemy too: the brain's
     * to add ({@link SquadBrain#enemy}), knowing who the squad is.
     */
    public boolean enemy(LivingEntity e, long now) {
        if (!e.isAlive() || e.isRemoved()) return false;
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        if (MedicalApi.get().isDowned(e)) return false;
        Long until = attackers.get(e.getUUID());
        if (until != null && until >= now) return true;
        return hostile(e);
    }

    /** Whether {@code e} is hostile of itself: the infected (awake), elites, bosses, monsters but the neutral; no player, nothing owned, nothing better let be. */
    static boolean hostile(LivingEntity e) {
        if (e instanceof Player || e instanceof OwnableEntity owned && owned.getOwnerUUID() != null || e instanceof NeutralMob) return false;
        if (e instanceof Infected i && i.isDormant() || e.getType().is(ApocTags.Entities.LET_BE)) return false;
        return e.getType().is(ApocTags.Entities.INFECTED) || e.getType().is(ApocTags.Entities.ELITE) || e.getType().is(ApocTags.Entities.BOSS)
                || e instanceof Enemy;
    }

    void know(LivingEntity e, Vec3 at, long now, UUID by) {
        threats.put(e.getUUID(), new Known(e, at, now, by));
    }

    /** Someone's senses still hold {@code e}, out of sight, last seen at {@code at} at {@code tick}: kept if newer than what the board has. */
    void remember(LivingEntity e, Vec3 at, long tick, UUID by) {
        Known k = threats.get(e.getUUID());
        if (k == null || k.seen() < tick) threats.put(e.getUUID(), new Known(e, at, tick, by));
    }

    /** Someone hurt one of the squad: an enemy of all of it for a while. */
    void attacked(LivingEntity by, long now) {
        attackers.put(by.getUUID(), now + GRUDGE);
        hitAt = now;
    }

    void forgetMember(UUID id) {
        claims.remove(id);
        watched.remove(id);
        targets.remove(id);
        reloading.remove(id);
        lines.remove(id);
    }

    /** Forget threats the squad has lost track of. */
    void forget(long now, Predicate<LivingEntity> enemy) {
        for (Iterator<Known> it = threats.values().iterator(); it.hasNext(); ) {
            Known k = it.next();
            if (!k.who().isAlive() || k.who().isRemoved() || now - k.seen() > FORGET || !enemy.test(k.who())) it.remove();
        }
        attackers.values().removeIf(until -> until < now);
        sighted.keySet().removeIf(id -> !threats.containsKey(id) && sighted.get(id) < now - FORGET);
        reloading.values().removeIf(until -> until <= now);
        targets.values().removeIf(id -> !threats.containsKey(id));
        if (threats.isEmpty()) {
            if (quietSince == Long.MIN_VALUE / 2) quietSince = now;
        } else {
            quietSince = Long.MIN_VALUE / 2;
        }
    }

    /** The enemies known now. */
    public List<Known> known() {
        return new ArrayList<>(threats.values());
    }

    public boolean anyKnown() {
        return !threats.isEmpty();
    }

    public @Nullable Known known(UUID id) {
        return threats.get(id);
    }

    /** Where the known enemies are, on the whole; null for none. */
    public @Nullable Vec3 enemies() {
        if (threats.isEmpty()) return null;
        Vec3 sum = Vec3.ZERO;
        for (Known k : threats.values()) sum = sum.add(k.at());
        return sum.scale(1.0 / threats.size());
    }

    /** {@code who} means to stand at {@code at}. */
    public void claim(UUID who, Vec3 at) {
        claims.put(who, at);
    }

    /** Where the others mean to stand: every companion's but {@code but}'s. */
    public List<Vec3> claimedBy(UUID but) {
        List<Vec3> out = new ArrayList<>();
        for (Map.Entry<UUID, Vec3> e : claims.entrySet()) if (!e.getKey().equals(but)) out.add(e.getValue());
        return out;
    }

    /** Whom {@code her} is to fire at, as the brain split them; null for none. */
    public @Nullable UUID target(UUID her) {
        return targets.get(her);
    }

    /** Every companion's target, her id to the enemy's. */
    public Map<UUID, UUID> targets() {
        return Map.copyOf(targets);
    }

    /** Whether {@code her} is reloading now. */
    public boolean reloading(UUID her, long now) {
        Long until = reloading.get(her);
        return until != null && until > now;
    }

    /** How many are reloading now. */
    public int reloadingNow(long now) {
        int n = 0;
        for (long until : reloading.values()) if (until > now) n++;
        return n;
    }

    /** {@code her} fires from {@code from} at {@code to} (either null to clear it). */
    public void line(UUID her, @Nullable Vec3 from, @Nullable Vec3 to) {
        if (from == null || to == null) lines.remove(her);
        else lines.put(her, new Vec3[] {from, to});
    }

    /** The lines the others fire along: every companion's but {@code but}'s. */
    public List<Vec3[]> linesBut(UUID but) {
        List<Vec3[]> out = new ArrayList<>();
        for (Map.Entry<UUID, Vec3[]> e : lines.entrySet()) if (!e.getKey().equals(but)) out.add(e.getValue());
        return out;
    }

    /** When the squad last threw something (game time). */
    public long threwAt() {
        return threwAt;
    }

    public void threw(long now) {
        threwAt = now;
    }

    /** One of the squad fired in this fight. */
    public void fired() {
        fired = true;
    }
}
