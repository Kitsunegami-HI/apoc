package dev.apoc.medical.miasma;

import dev.apoc.medical.MedicalConfig;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The purifying lamps there are where anything is loaded, and what they leave of the miasma. */
public final class PurifyingLamps {
    private static final Map<Level, Set<PurifyingLampBlockEntity>> ALL = new WeakHashMap<>();

    private PurifyingLamps() {}

    static void add(PurifyingLampBlockEntity lamp) {
        if (!lamp.isRemoved() && lamp.getLevel() instanceof ServerLevel level) ALL.computeIfAbsent(level, l -> ConcurrentHashMap.newKeySet()).add(lamp);
    }

    static void remove(PurifyingLampBlockEntity lamp) {
        Set<PurifyingLampBlockEntity> here = ALL.get(lamp.getLevel());
        if (here != null) here.remove(lamp);
    }

    /** What share of the miasma is left at {@code at}: all of it, or what a lit lamp in reach leaves. More lamps leave no less. */
    public static float leaves(ServerLevel level, Vec3 at) {
        double reach = MedicalConfig.value(MedicalConfig.LAMP_RADIUS);
        for (PurifyingLampBlockEntity lamp : ALL.getOrDefault(level, Set.of())) {
            if (lamp.getBlockState().getValue(PurifyingLampBlock.LIT) && lamp.getBlockPos().getCenter().closerThan(at, reach)) {
                return (float) (double) MedicalConfig.value(MedicalConfig.LAMP_LEAVES);
            }
        }
        return 1;
    }
}
