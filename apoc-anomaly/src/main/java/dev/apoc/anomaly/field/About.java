package dev.apoc.anomaly.field;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** The anomalies loaded in each level, on either side: asked far more often than they come and go. */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class About {
    /** Both sides of a single-player game are in here, each with levels of its own. */
    private static final Map<Level, CopyOnWriteArrayList<AnomalyEntity>> ALL = new ConcurrentHashMap<>();

    private About() {}

    public static Collection<AnomalyEntity> in(Level level) {
        List<AnomalyEntity> here = ALL.get(level);
        return here == null ? List.of() : here;
    }

    /** Those within {@code reach} blocks of {@code at}, from their edge. */
    public static List<AnomalyEntity> near(Level level, Vec3 at, double reach) {
        return in(level).stream().filter(a -> a.kind() != null && a.outside(at) <= reach).toList();
    }

    /**
     * Whether whoever stands at {@code feet} would be in one that harms: not one that is spent and will be for a while
     * yet, nor one that {@code who} is in already, as they have to get out of it.
     */
    public static boolean harmful(Level level, BlockPos feet, @Nullable Entity who) {
        Collection<AnomalyEntity> here = in(level);
        if (here.isEmpty()) return false;
        AABB stood = null;
        for (AnomalyEntity a : here) {
            AnomalyKind kind = a.kind();
            if (kind == null || !kind.behaviour().harms() || a.spentFor() > AnomalyEntity.SOON) continue;
            if (stood == null) stood = new AABB(feet).expandTowards(0, 1, 0);
            if (a.bounds().intersects(stood) && a.shape().touches(a.position(), a.bounds(), stood) && (who == null || !a.touches(who))) return true;
        }
        return false;
    }

    @SubscribeEvent
    static void came(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof AnomalyEntity a) here(a);
    }

    /**
     * {@code one} is in its level. Each says so itself as it ticks, too: one that is not saved leaves as its chunk goes out
     * of view, but stays in it, and does not join again as the chunk comes back.
     */
    static void here(AnomalyEntity one) {
        ALL.computeIfAbsent(one.level(), l -> new CopyOnWriteArrayList<>()).addIfAbsent(one);
    }

    @SubscribeEvent
    static void went(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof AnomalyEntity a) {
            List<AnomalyEntity> here = ALL.get(event.getLevel());
            if (here != null) here.remove(a);
        }
    }

    /** A level that is left tells of none of them. */
    @SubscribeEvent
    static void gone(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) ALL.remove(level);
    }
}
