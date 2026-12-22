package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The inverted column (倒悬柱): weight pulls up in it. Whoever and whatever gets in falls upwards, comes to hang just under
 * its top, and can walk out from there; whoever crouches sinks. Out of it they weigh what they did, and fall as far as they
 * are up.
 *
 * <p>One in it has no weight (their gravity, an attribute, is 0; it is synced, and the server does not take them for
 * flying), and their speed is seen to here instead, before each tick of theirs, by whichever side moves them: a player's own
 * client, or it would come late and stutter; the server for creatures; both for what both work out, such as dropped items.
 *
 * @param rise  the fastest it takes anything up, in blocks a tick
 * @param sink  how fast one who crouches goes down
 * @param pull  how hard it pulls up, against how hard they are pulled down elsewhere
 * @param hang  how far under its top they come to hang, with their feet
 * @param still how much of its way sideways a dropped item loses in it each tick, or it would only pass through
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record InvertedColumn(float rise, float sink, float pull, float hang, float still) implements Behaviour {
    public static final MapCodec<InvertedColumn> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0.01f, 3).optionalFieldOf("rise", 0.4f).forGetter(InvertedColumn::rise),
            Codec.floatRange(0, 3).optionalFieldOf("sink", 0.15f).forGetter(InvertedColumn::sink),
            Codec.floatRange(0, 10).optionalFieldOf("pull", 1f).forGetter(InvertedColumn::pull),
            Codec.floatRange(0, 8).optionalFieldOf("hang", 0.5f).forGetter(InvertedColumn::hang),
            Codec.floatRange(0, 1).optionalFieldOf("still", 0.15f).forGetter(InvertedColumn::still)
    ).apply(i, InvertedColumn::new));
    private static final ResourceLocation WEIGHTLESS = ApocAnomaly.id("inverted_column");
    private static final AttributeModifier NO_WEIGHT = new AttributeModifier(WEIGHTLESS, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    @Override
    public MapCodec<InvertedColumn> codec() {
        return TYPE;
    }

    /** It hurts nobody; the ground may. */
    @Override
    public boolean harms() {
        return false;
    }

    @SubscribeEvent
    static void before(EntityTickEvent.Pre event) {
        Entity e = event.getEntity();
        // One who rides goes with what they ride; one who flies by themselves (creative) goes where they like.
        AnomalyEntity in = !Held.holds(e) || e.isPassenger() || e instanceof Player p && p.getAbilities().flying ? null : Held.in(e, InvertedColumn.class);
        boolean moved = !(e instanceof LivingEntity) || e.isControlledByLocalInstance();
        if (e instanceof LivingEntity living && moved) weigh(living, in == null);
        if (in == null) {
            if (e.hasData(Held.HEIGHT)) e.removeData(Held.HEIGHT);
        } else if (moved) ((InvertedColumn) in.kind().behaviour()).lift(in, e);
    }

    private static void weigh(LivingEntity who, boolean again) {
        AttributeInstance gravity = who.getAttribute(Attributes.GRAVITY);
        if (gravity == null || gravity.hasModifier(WEIGHTLESS) != again) return;
        if (again) gravity.removeModifier(WEIGHTLESS);
        else gravity.addTransientModifier(NO_WEIGHT);
    }

    private void lift(AnomalyEntity self, Entity e) {
        double y = e.getY(), last = e.hasData(Held.HEIGHT) ? e.getData(Held.HEIGHT) : Double.NaN;
        e.setData(Held.HEIGHT, y);
        // A fall is undone in here as it was done outside: each block further down, already counted by now, takes one off it
        // instead. Going up, it is over.
        if (y > last) e.resetFallDistance();
        else if (y < last) e.fallDistance = Math.max(0, e.fallDistance - 2 * (float) (last - y));

        double weight = e instanceof LivingEntity living ? living.isNoGravity() ? 0 : living.getAttributeBaseValue(Attributes.GRAVITY) : e.getGravity();
        // A player on the server is where their client says.
        if (weight <= 0 || e instanceof ServerPlayer) return;
        Vec3 v = e.getDeltaMovement();
        if (e instanceof Projectile) {
            // Only its weight is turned round: it is too fast to be held back. One that sticks in something is not moved.
            if (y != last) e.setDeltaMovement(v.add(0, weight * (1 + pull), 0));
            return;
        }
        double wanted = e.isShiftKeyDown() ? -sink : rise * Mth.clamp(self.bounds().maxY - hang - y, -1, 1);
        double up = v.y + Mth.clamp(wanted - v.y, -rise / 2, weight * pull);
        double keeps = e instanceof ItemEntity ? 1 - still : 1;
        // What still weighs something (all but the living) loses that again as it ticks.
        e.setDeltaMovement(v.x * keeps, up + e.getGravity(), v.z * keeps);
    }
}
