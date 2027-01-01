package dev.apoc.mobs.ai;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.water.UnderIceGoal;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.threat.Ability;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Hearing ({@link Ability#HEAR}, T0): the infected within earshot of a noise go to see. Two sources: the lib's
 * {@link NoiseEvent} (apoc-raid and others post the player side's noise: shots, sprinting, breaking), and, so the mod
 * hears something on its own, vanilla game events in {@code #apoc_mobs:heard} carried as far as the event's own range,
 * when the players' side made them ({@link PlayerSide}, the lib contract's rule). Monsters' sounds are not noise. A
 * noise heard twice (raid posting what vanilla also announces) only sends them to the same place again.
 *
 * <p>Those of the water ({@link WaterInfected}) hear one thing more, which is none to those on land: somebody swimming fast.
 * And those of them that are at home under ice hear who walks on it.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Hearing {
    /** Vanilla game events the infected hear. */
    public static final TagKey<GameEvent> HEARD = TagKey.create(Registries.GAME_EVENT, ApocMobs.id("heard"));
    /** No noise carries further than this. */
    static final double MAX_RANGE = 128;
    /** They listen for swimmers, and for steps on the ice, this often, in ticks. */
    private static final int LISTENS = 10;

    private Hearing() {}

    @SubscribeEvent
    static void noise(NoiseEvent event) {
        hear(event.level(), event.pos(), event.loudness(), event.source());
    }

    @SubscribeEvent
    static void gameEvent(VanillaGameEvent event) {
        if (!event.getVanillaEvent().is(HEARD) || !(event.getLevel() instanceof ServerLevel level)) return;
        // Only what the players' side does: not monsters (a skeleton's shot, a door the infected broke), not a sound with
        // no one behind it (the top half of that door, removed by the bottom half).
        if (!PlayerSide.is(event.getCause())) return;
        hear(level, event.getEventPosition(), event.getVanillaEvent().value().notificationRadius(), event.getCause());
    }

    /** Whoever swims fast, and only so: not paddles, not one who takes his time. And whoever walks on ice, or runs. */
    @SubscribeEvent
    static void swimmers(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % LISTENS != 0) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            if (!p.isAlive() || !PlayerSide.is(p)) continue;
            if (p.isSwimming()) hear(p.serverLevel(), p.position(), (float) MobsConfig.swimmingHeard(), WaterInfected.class, w -> true);
            else if (UnderIceGoal.treadsIce(p)) hear(p.serverLevel(), p.position(), (float) MobsConfig.stepsOnIceHeard(), WaterInfected.class, WaterInfected::underIce);
        }
    }

    /** A gunner wakes the others, without adding a monster's shots to the players' noise. */
    public static void gunshot(ServerLevel level, Infected shooter) {
        Vec3 at = shooter.getEyePosition();
        hear(level, at, Crows.GUN, Infected.class, i -> i != shooter);
        Crows.startle(level, at, Crows.GUN);
    }

    /** Sends every infected that hears {@code loudness} blocks off to {@code pos}. */
    public static void hear(ServerLevel level, Vec3 pos, float loudness, @Nullable Entity source) {
        if (source != null && source.getType().is(ApocTags.Entities.INFECTED)) return;
        hear(level, pos, loudness, Infected.class, i -> true);
    }

    private static <T extends Infected> void hear(ServerLevel level, Vec3 pos, float loudness, Class<T> whom, Predicate<T> which) {
        if (!(loudness > 0)) return;
        double range = Math.min(loudness, MAX_RANGE);
        for (Infected i : level.getEntitiesOfClass(whom, new AABB(pos, pos).inflate(range),
                i -> i.has(Ability.HEAR) && i.isAlive() && i.distanceToSqr(pos) <= range * range && which.test(i))) {
            i.heard(pos);
        }
    }
}
