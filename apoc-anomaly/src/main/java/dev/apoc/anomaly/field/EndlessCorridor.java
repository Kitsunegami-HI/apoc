package dev.apoc.anomaly.field;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.place.FloatingPiece;
import dev.apoc.anomaly.relic.LyingRelic;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.slf4j.Logger;

/**
 * The corridor without an end (走不完的走廊): stretches of it are all alike, and whoever goes over a line far down it is
 * so many of them back again, where everything looks the same. They keep their speed and their view, so they do not
 * notice; going on they never get to its end, and turning round they walk out as they came.
 *
 * <p>What its marker says of it: the anomaly is on the corridor's floor <em>before</em> the line, {@code area} is the
 * corridor from the line on (wall to wall, a few blocks deep), and {@code exit} is the place that looks as the marker's
 * does, further back. So forward is from the marker to the area, the line is the side of the area that looks at the marker,
 * and how far back is from the marker to the exit: whole blocks, in any direction (a floor up, where the corridor winds
 * down). The exit's turn is not looked at: all it does is move things along.
 *
 * <p>Whoever is in sight of the one who goes over it goes back too, and whoever is in sight of those: a companion a few
 * steps behind, or what is after them, would be gone from there and come towards them otherwise. What lies on the ground
 * stays where it is, as the walls do; past it again, they may notice.
 */
public record EndlessCorridor() implements Behaviour {
    public static final MapCodec<EndlessCorridor> TYPE = MapCodec.unit(new EndlessCorridor());
    private static final Logger LOG = LogUtils.getLogger();
    /**
     * Who is this near the area is kept an eye on, to know which side of the line they come from, in blocks: as far as a
     * player gets in one tick of the server's when their client has been out of touch for a second.
     */
    private static final double WATCH = 8;
    /** Those further from each other than this do not see one another go. */
    private static final double SIGHT = 32;
    private static final double WHOLE = 1.0e-3;

    /** What the marker's data comes to. */
    public record Line(Direction.Axis axis, double at, int forward, Vec3 back) {
        /** How far over the line {@code p} is; less than 0 before it. */
        double over(Vec3 p) {
            return (p.get(axis) - at) * forward;
        }

        /** Of a corridor whose anomaly is at {@code from}; empty, and what is wrong with it said, if it will not do. */
        public static Optional<Line> of(Vec3 from, Placement placement, Consumer<String> say) {
            if (placement.area().isEmpty() || placement.exit().isEmpty()) {
                say.accept("has no " + (placement.area().isEmpty() ? "area" : "exit"));
                return Optional.empty();
            }
            AABB area = placement.area().get();
            Vec3 to = area.getCenter().subtract(from);
            Direction.Axis axis = Math.abs(to.x) > Math.abs(to.z) ? Direction.Axis.X : Direction.Axis.Z;
            int forward = to.get(axis) < 0 ? -1 : 1;
            Line line = new Line(axis, forward > 0 ? area.min(axis) : area.max(axis), forward,
                    // From the marker's floor: the anomaly itself is half a block over it, if its data does not say.
                    placement.exit().get().at().subtract(from.x, Math.floor(from.y + WHOLE), from.z));
            if (line.over(from) >= 0) say.accept("is not before its area");
            else if (!whole(line.back)) say.accept("goes back by " + line.back + ", which is not whole blocks");
            else return Optional.of(line);
            return Optional.empty();
        }

        private static boolean whole(Vec3 v) {
            return v.length() >= 1 && Math.abs(v.x - Math.round(v.x)) < WHOLE && Math.abs(v.y - Math.round(v.y)) < WHOLE && Math.abs(v.z - Math.round(v.z)) < WHOLE;
        }
    }

    private static final class Noted {
        @Nullable Optional<Line> line;
        /** How far over the line those about it were, a tick ago. */
        Map<UUID, Double> over = new HashMap<>();
    }

    @Override
    public MapCodec<EndlessCorridor> codec() {
        return TYPE;
    }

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
        if (noted.line == null) noted.line = Line.of(self.position(), self.placement(), w -> LOG.warn("The endless corridor at {} {}: it does nothing", self.blockPosition().toShortString(), w));
        Line line = noted.line.orElse(null);
        if (line == null) return;
        Map<UUID, Double> now = new HashMap<>();
        List<Entity> gone = new ArrayList<>();
        for (Entity e : level.getEntities(self, self.bounds().inflate(WATCH), EndlessCorridor::goes)) {
            double over = line.over(e.position());
            Double before = noted.over.get(e.getUUID());
            // Where they went over it, not where they have got to since: in the corridor, not on another floor or beside it.
            if (before != null && before < 0 && over >= 0 && self.bounds().intersects(e.getBoundingBox().move(Vec3.ZERO.with(line.axis, -over * line.forward)))) gone.add(e);
            now.put(e.getUUID(), over);
        }
        noted.over = now;
        if (gone.isEmpty()) return;
        Set<Entity> all = new LinkedHashSet<>();
        for (Entity e : gone) if (room(level, e, line.back)) withThose(level, line, e, all);
        for (Entity e : all) now.computeIfPresent(e.getUUID(), (id, over) -> line.over(e.position().add(line.back)));
        Shift.back(all, line.back);
    }

    /** Adds {@code first} to {@code all}, those who see them, those who see those, and what is past the line, which nobody gets to again. */
    private static void withThose(ServerLevel level, Line line, Entity first, Collection<Entity> all) {
        ArrayDeque<Entity> todo = new ArrayDeque<>(List.of(first));
        while (!todo.isEmpty()) {
            Entity one = todo.remove();
            if (all.contains(one)) continue;
            all.add(one);
            todo.addAll(level.getEntities(one, one.getBoundingBox().inflate(SIGHT), e -> !all.contains(e) && !partOfThePlace(e)
                    && (goes(e) || !e.isPassenger() && line.over(e.position()) >= 0) && one.distanceToSqr(e) <= SIGHT * SIGHT && sees(level, one, e) && room(level, e, line.back)));
        }
    }

    /** Whoever goes there by themselves, or what they ride. */
    private static boolean goes(Entity e) {
        return !e.isPassenger() && e.getSelfAndPassengers().anyMatch(AnomalyEntity::feels);
    }

    /** What belongs to the building, and stays as it does. */
    private static boolean partOfThePlace(Entity e) {
        return e instanceof AnomalyEntity || e instanceof FloatingPiece || e instanceof LyingRelic || e instanceof BlockAttachedEntity || e instanceof ArmorStand
                || e instanceof Display || e instanceof Interaction || e instanceof Marker || e instanceof PartEntity<?> || e.isSpectator();
    }

    private static boolean sees(ServerLevel level, Entity a, Entity b) {
        return open(level, a, a.getEyePosition(), b.getEyePosition()) || open(level, a, a.getEyePosition(), b.position().add(0, 0.1, 0));
    }

    private static boolean open(ServerLevel level, Entity who, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
    }

    /** Whether they fit there, or do not here either: who is pressed into a wall is so in the one like it. What is thrown or lies about always does. */
    private static boolean room(ServerLevel level, Entity e, Vec3 by) {
        AABB box = e.getBoundingBox().deflate(1.0e-3);
        return !(e instanceof LivingEntity) || level.noBlockCollision(e, box.move(by)) || !level.noBlockCollision(e, box);
    }
}
