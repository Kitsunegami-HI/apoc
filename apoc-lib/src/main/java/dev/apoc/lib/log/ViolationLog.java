package dev.apoc.lib.log;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.ApocConfig;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * What the guards turned away: a spawn the gate refused, a dimension change without a permit, a health change that
 * bypassed the damage events. Each guard records here under its own id; the counts are always kept, and with
 * {@code violationLog} on in the lib's server config each one is logged too (for load tests and audits).
 */
public final class ViolationLog {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<ResourceLocation, LongAdder> COUNTS = new ConcurrentHashMap<>();

    private ViolationLog() {}

    /**
     * @param guard  which guard (such as {@code apoc_raid:spawn_gate})
     * @param detail what it refused, as an SLF4J message with {@code {}} for each of {@code args}
     */
    public static void record(ResourceLocation guard, String detail, Object... args) {
        COUNTS.computeIfAbsent(guard, g -> new LongAdder()).increment();
        if (ApocConfig.violationLog()) LOG.info("[" + guard + "] " + detail, args);
    }

    /** The counts so far, by guard. */
    public static Map<ResourceLocation, Long> counts() {
        Map<ResourceLocation, Long> out = new TreeMap<>();
        COUNTS.forEach((g, n) -> out.put(g, n.sum()));
        return out;
    }

    public static void reset() {
        COUNTS.clear();
    }
}
