package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The slow bubble (时滞泡): all is slow in it. It stops no bullet, but holds one up; and whoever walks in is as slow, with
 * everyone outside as fast as ever. Nothing is changed for good: out of it all go on as they were.
 *
 * <p>Creatures and things tick less often ({@link SlowTicks}); what flies fast goes by short steps ({@link SlowShot});
 * players are slowed by their attributes ({@link SlowBody}). On both sides alike, each for itself, so nothing is sent but
 * the attributes.
 *
 * @param pace    how fast time goes in it, against outside
 * @param fastest what flies goes no faster than this in it, in blocks a tick: a bullet at a quarter of its speed is still too fast to be seen
 * @param people  how much is left of each of these to a player in it, 0–1
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record SlowBubble(float pace, float fastest, Map<Holder<Attribute>, Double> people) implements Behaviour {
    public static final MapCodec<SlowBubble> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0.01f, 1).optionalFieldOf("pace", 0.25f).forGetter(SlowBubble::pace),
            Codec.floatRange(0.01f, 100).optionalFieldOf("fastest", 0.4f).forGetter(SlowBubble::fastest),
            Codec.unboundedMap(Attribute.CODEC, Codec.doubleRange(0, 1)).optionalFieldOf("people", Map.of()).forGetter(SlowBubble::people)
    ).apply(i, SlowBubble::new));

    @Override
    public MapCodec<SlowBubble> codec() {
        return TYPE;
    }

    /**
     * It hurts nobody, and yet companions keep out: one in it is as good as held, and can be shot at leisure from outside.
     * They would walk straight in, as the shortest way, and be left behind in it.
     */
    @Override
    public boolean harms() {
        return true;
    }

    /** What share of its speed one that flies at {@code speed} has in here. */
    float share(double speed) {
        return (float) Math.min(pace, fastest / speed);
    }

    /** Before others see to the tick, which may not be one. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void before(EntityTickEvent.Pre event) {
        Entity e = event.getEntity();
        if (!Held.holds(e)) return;
        if (About.in(e.level()).isEmpty() && !e.hasData(Held.TICKS) && !e.hasData(Held.SHOT) && !e.hasData(Held.BODY)) return;
        boolean carries = e.hasPassenger(p -> p instanceof Player);
        boolean body = e instanceof LivingEntity && (carries || e instanceof Player);
        if (e instanceof LivingEntity living && (body || e.hasData(Held.BODY))) {
            SlowBody.before(living, body && !(e instanceof Player p && p.getAbilities().flying) ? in(e) : null);
        }
        if (body || carries) {
            e.removeData(Held.TICKS);
            return;
        }
        if (e instanceof Projectile p && !e.isPassenger() && SlowShot.before(p)) {
            e.removeData(Held.TICKS);
            return;
        }
        if (!ticks(e)) event.setCanceled(true);
    }

    private static @Nullable SlowBubble in(Entity e) {
        AnomalyEntity in = Held.in(e, SlowBubble.class);
        return in == null ? null : (SlowBubble) in.kind().behaviour();
    }

    /** Whether {@code e}, that is slowed by ticking less often if it is slowed, is to tick now. */
    private static boolean ticks(Entity e) {
        SlowTicks own = Held.of(e, Held.TICKS);
        SlowBubble in = null;
        SlowTicks carrier = null;
        boolean now;
        if (e.isPassenger()) {
            carrier = Held.of(e.getRootVehicle(), Held.TICKS);
            if (carrier == null) {
                e.removeData(Held.TICKS);
                return true;
            }
            if (own == null) (own = e.getData(Held.TICKS)).ticks(e, carrier.pace);
            now = own.with(carrier);
        } else {
            if (own == null && (in = in(e)) == null) return true;
            if (own == null) own = e.getData(Held.TICKS);
            now = own.next();
            // Only then: what it did last is drawn to the end, though it is out by it.
            if (now && in == null && (in = in(e)) == null) {
                e.removeData(Held.TICKS);
                return true;
            }
        }
        if (now) own.ticks(e, carrier != null ? carrier.pace : in.pace());
        else own.waits(e);
        return now;
    }

    @SubscribeEvent
    static void after(EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        SlowShot shot = Held.of(e, Held.SHOT);
        if (shot != null) shot.after((Projectile) e);
        SlowBody body = Held.of(e, Held.BODY);
        if (body != null) body.after((LivingEntity) e);
        // A boat or a minecart with a player in it ticks as they do, and has no attributes: it only gets less far.
        if (!(e instanceof LivingEntity) && !e.getPassengers().isEmpty() && e.hasPassenger(p -> p instanceof Player)) {
            SlowBubble in = in(e);
            if (in != null) e.setPos(Mth.lerp(in.pace, e.xOld, e.getX()), Mth.lerp(in.pace, e.yOld, e.getY()), Mth.lerp(in.pace, e.zOld, e.getZ()));
        }
    }

    /** After all who may have it miss yet. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void strikes(ProjectileImpactEvent event) {
        SlowShot shot = Held.of(event.getProjectile(), Held.SHOT);
        if (shot != null) shot.strikes(event.getProjectile());
    }

    @SubscribeEvent
    static void jumps(LivingJumpEvent event) {
        SlowBody body = Held.of(event.getEntity(), Held.BODY);
        if (body != null) body.jumps(event.getEntity());
    }

    /**
     * How far {@code e} is drawn between where it was before its last tick and where it is, on a client: as far as it has
     * got with its own time, which is {@code partialTick} for all that is not slowed so.
     */
    public static float partial(Entity e, float partialTick) {
        SlowTicks slow = Held.of(e.isPassenger() ? e.getRootVehicle() : e, Held.TICKS);
        return slow == null ? partialTick : Math.min(1, slow.owed + partialTick * slow.pace);
    }

    /** What times a player's speed of walking is taken by a bubble they are in: 1 for one in none. */
    public static float walks(Player who) {
        SlowBubble in = SlowBody.slows(who);
        return in == null ? 1 : in.people.getOrDefault(Attributes.MOVEMENT_SPEED, 1.0).floatValue();
    }
}
