package dev.apoc.anomaly.field;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/** The anomalies loaded in each level, on either side: asked far more often than they come and go. */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class About {
    /** Both sides of a single-player game are in here, each with levels of its own. */
    private static final Map<Level, List<AnomalyEntity>> ALL = Collections.synchronizedMap(new WeakHashMap<>());

    private About() {}

    public static Collection<AnomalyEntity> in(Level level) {
        return ALL.getOrDefault(level, List.of());
    }

    /** Those within {@code reach} blocks of {@code at}, from their edge. */
    public static List<AnomalyEntity> near(Level level, Vec3 at, double reach) {
        return in(level).stream().filter(a -> a.kind() != null && a.outside(at) <= reach).toList();
    }

    /** Whether whoever stands at {@code feet} would be in one that harms and is not spent. */
    public static boolean harmful(Level level, BlockPos feet) {
        Collection<AnomalyEntity> here = in(level);
        if (here.isEmpty()) return false;
        AABB stood = null;
        for (AnomalyEntity a : here) {
            AnomalyKind kind = a.kind();
            if (kind == null || !kind.behaviour().harms() || a.phase() == AnomalyEntity.Phase.SPENT) continue;
            if (stood == null) stood = new AABB(feet).expandTowards(0, 1, 0);
            if (a.bounds().intersects(stood) && a.shape().touches(a.position(), a.bounds(), stood)) return true;
        }
        return false;
    }

    @SubscribeEvent
    static void came(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof AnomalyEntity a) ALL.computeIfAbsent(event.getLevel(), l -> new CopyOnWriteArrayList<>()).add(a);
    }

    @SubscribeEvent
    static void went(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof AnomalyEntity a) {
            List<AnomalyEntity> here = ALL.get(event.getLevel());
            if (here != null) here.remove(a);
        }
    }
}
