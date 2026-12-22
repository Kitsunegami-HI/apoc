package dev.apoc.anomaly.field;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A player in a {@link SlowBubble}, or what one rides: they tick as ever, or their view and all they do on the screen would
 * go by jerks with them, and are slowed by what their body can do instead ({@link SlowBubble#people}, attributes). What no
 * attribute says is seen to here, by whichever side moves them: that they are slower at once and not in time, how they are
 * pushed, how they move in the air and climb.
 */
final class SlowBody {
    private static final ResourceLocation SLOWED = ApocAnomaly.id("slow_bubble");
    /** On an ordinary floor one goes so many times one's speed (the attribute) in a tick. */
    private static final double WALK = 2.16;
    /** Of the way sideways the air leaves one each tick; how fast one climbs down and up. The game's own. */
    private static final double AIR = 0.91, DOWN = 0.15, UP = 0.2;

    private @Nullable SlowBubble by;
    private Vec3 last = Vec3.ZERO;

    /** The bubble that slows {@code who} so; null if none does. */
    static @Nullable SlowBubble slows(LivingEntity who) {
        SlowBody body = Held.of(who, Held.BODY);
        return body == null ? null : body.by;
    }

    /** Whether this side moves them. A player on the server is where their client says. */
    private static boolean moves(LivingEntity who) {
        return who.isControlledByLocalInstance() && !(who instanceof ServerPlayer);
    }

    static void before(LivingEntity who, @Nullable SlowBubble in) {
        SlowBody body = Held.of(who, Held.BODY);
        if (in == null) {
            if (body != null) body.lets(who);
            return;
        }
        boolean here = moves(who), fresh = body == null;
        if (fresh) body = who.getData(Held.BODY);
        else if (body.by != in) weigh(who, body.by.people(), false);
        body.by = in;
        // Again each tick: what the server says of an attribute, of a while ago, is all a client then has.
        if (here || !who.level().isClientSide) weigh(who, in.people(), true);
        if (!here) return;
        Vec3 v = who.getDeltaMovement();
        // What has pushed them since their last tick pushes them as slowly.
        who.setDeltaMovement(fresh ? v.scale(in.pace()) : body.last.add(v.subtract(body.last).scale(in.pace())));
    }

    /** They are out: as fast as they would be by now. */
    private void lets(LivingEntity who) {
        who.removeData(Held.BODY);
        weigh(who, by.people(), false);
        if (moves(who)) who.setDeltaMovement(who.getDeltaMovement().scale(1 / by.pace()));
    }

    private static void weigh(LivingEntity who, Map<Holder<Attribute>, Double> people, boolean on) {
        people.forEach((what, times) -> {
            AttributeInstance one = who.getAttribute(what);
            if (one == null) return;
            AttributeModifier has = one.getModifier(SLOWED);
            if (!on) {
                if (has != null) one.removeModifier(SLOWED);
            } else if (has == null || has.amount() != times - 1) {
                one.removeModifier(SLOWED);
                one.addTransientModifier(new AttributeModifier(SLOWED, times - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        });
    }

    /** A jump at a run throws them forward as well, and at once. */
    void jumps(LivingEntity who) {
        if (by == null || !moves(who)) return;
        Vec3 v = who.getDeltaMovement();
        who.setDeltaMovement(Mth.lerp(by.pace(), last.x, v.x), v.y, Mth.lerp(by.pace(), last.z, v.z));
    }

    void after(LivingEntity who) {
        if (by == null || !moves(who)) return;
        Vec3 v = who.getDeltaMovement();
        if (who.onClimbable()) {
            v = new Vec3(v.x, Mth.clamp(v.y, -DOWN * by.pace(), UP * by.pace()), v.z);
        } else if (!who.onGround() && !who.isInWater() && !(who instanceof Player p && p.getAbilities().flying)) {
            // In the air one is no faster than one walks, but for what one brought along: how one moves there is no attribute.
            double most = Math.max(who.getSpeed() * WALK, last.horizontalDistance() * AIR), flat = v.horizontalDistance();
            if (flat > most) v = new Vec3(v.x / flat * most, v.y, v.z / flat * most);
        }
        who.setDeltaMovement(v);
        last = v;
    }
}
