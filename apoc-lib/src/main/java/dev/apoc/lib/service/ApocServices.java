package dev.apoc.lib.service;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;

/**
 * The service interfaces one apoc mod provides and the others use, each with an absent implementation for when its
 * provider is not installed (design rule 2: degrade, never fail).
 *
 * <p>A provider calls {@link #provide} in its mod constructor; users call {@link #get} from
 * {@code FMLCommonSetupEvent} on. Every mod is constructed before any common setup runs, so by then each provider has
 * spoken. The first {@code get} closes the list: a provider that comes later is refused loudly, since someone may
 * already hold the absent implementation in its place.
 */
public final class ApocServices {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<ServiceKey<?>, Provided> PROVIDED = new ConcurrentHashMap<>();
    private static volatile boolean closed;

    private record Provided(Object impl, String by) {}

    private ApocServices() {}

    /** Offers {@code impl} as the provider of {@code key}; {@code by} names the mod, for messages. */
    public static synchronized <T> void provide(ServiceKey<T> key, T impl, String by) {
        if (closed) {
            throw new IllegalStateException(by + " provides " + key.id() + " after the services were first asked for;"
                    + " provide it in the mod constructor");
        }
        Provided was = PROVIDED.putIfAbsent(key, new Provided(key.type().cast(impl), by));
        if (was != null) {
            throw new IllegalStateException(key.id() + " is provided by both " + was.by() + " and " + by);
        }
        LOG.debug("{} provides {}", by, key.id());
    }

    /** The provider of {@code key}, or its absent implementation when no installed mod provides it. */
    public static <T> T get(ServiceKey<T> key) {
        closed = true;
        Provided p = PROVIDED.get(key);
        return p == null ? key.absent() : key.type().cast(p.impl());
    }

    /** Whether an installed mod provides {@code key}. */
    public static boolean present(ServiceKey<?> key) {
        closed = true;
        return PROVIDED.containsKey(key);
    }
}
