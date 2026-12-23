package dev.apoc.anomaly.field;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The black cloud that is stable (黑云，稳定): whoever walks in, or whatever is thrown in to try it, comes out at its
 * marker's {@code exit}. One at either end makes a way there and back. It takes only those who <em>come into</em> it:
 * whoever is in it already as it is first looked at, or was put there by another, has to step out before it takes them. So
 * nobody goes back and forth by standing still.
 *
 * <p>Without an exit it does nothing. It never takes anybody out of their level.
 *
 * @param companions the companions on duty of a player who goes through come along from within this many blocks of them,
 *                   as far back as the last of a full squad runs in a file; not those told to hold a place
 */
public record BlackCloud(float companions) implements Behaviour {
    public static final MapCodec<BlackCloud> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 32).optionalFieldOf("companions", 20f).forGetter(BlackCloud::companions)
    ).apply(i, BlackCloud::new));
    private static final Logger LOG = LogUtils.getLogger();
    /** Another cloud this near an exit is the one that whoever comes out there may be standing in. */
    private static final double BESIDE = 3;

    private static final class Noted {
        /** Who was in it as it was last looked at; null before it ever was. */
        @Nullable Set<UUID> in;
        boolean told;
    }

    @Override
    public MapCodec<BlackCloud> codec() {
        return TYPE;
    }

    /** Going off is only for it to be seen and heard: it takes those who come meanwhile, too. */
    @Override
    public boolean remembers() {
        return true;
    }

    @Override
    public boolean harms() {
        return false;
    }

    @Override
    public void tick(AnomalyEntity self, ServerLevel level) {
        Noted noted = self.memory(Noted::new);
        Placement.Exit exit = self.placement().exit().orElse(null);
        if (exit == null) {
            if (!noted.told) LOG.warn("The black cloud at {} has no exit: it does nothing", self.blockPosition().toShortString());
            noted.told = true;
            return;
        }
        List<Entity> touching = self.felt(0);
        Set<UUID> before = noted.in;
        noted.in = ids(touching);
        if (before == null) return;
        touching.removeIf(e -> before.contains(e.getUUID()) || Passage.carried(e));
        if (touching.isEmpty()) return;
        Set<UUID> went = new HashSet<>();
        for (Entity e : touching) {
            List<Entity> along = e instanceof ServerPlayer p ? following(level, p) : List.of();
            // What flies goes on flying from the height of a hand.
            Passage.take(level, e, e instanceof LivingEntity ? exit.at() : exit.at().add(0, 1, 0), exit.turn());
            went.add(e.getUUID());
            for (Entity her : along) {
                if (!went.add(her.getUUID())) continue;
                Passage.take(level, her, beside(level, her, exit.at()), exit.turn());
            }
        }
        for (AnomalyEntity there : About.near(level, exit.at(), BESIDE)) {
            if (!(there.kind().behaviour() instanceof BlackCloud)) continue;
            Set<UUID> in = there.memory(Noted::new).in;
            if (in != null) in.addAll(went);
            there.goOff();
        }
        self.goOff();
    }

    private static Set<UUID> ids(List<Entity> of) {
        return of.stream().map(Entity::getUUID).collect(Collectors.toCollection(HashSet::new));
    }

    /** The companions who go through with {@code p}: their own, on duty, near, on their feet, and not told to keep to a place. */
    private List<Entity> following(ServerLevel level, ServerPlayer p) {
        CompanionQuery query = CompanionQuery.get();
        return query.onDutyOf(p.getUUID()).stream().filter(id -> !query.countedDead(id) && query.follows(id)).map(level::getEntity).filter(Objects::nonNull)
                .filter(e -> AnomalyEntity.feels(e) && !e.isPassenger() && e.distanceTo(p) <= companions && !(e instanceof LivingEntity her && MedicalApi.get().isDowned(her))
                        && !(e instanceof Mob mob && mob.hasRestriction())).toList();
    }

    /** A step to a side of {@code at} with room for {@code who}; right there without any. */
    private static Vec3 beside(ServerLevel level, Entity who, Vec3 at) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Vec3 there = at.add(side.getStepX(), 0, side.getStepZ());
            if (Block.canSupportRigidBlock(level, BlockPos.containing(there).below()) && level.noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(there).deflate(1.0e-3))) return there;
        }
        return at;
    }
}
