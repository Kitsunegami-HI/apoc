package dev.apoc.anomaly.field;

import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Those that an anomaly has hold of for as long as they are in it (the {@link InvertedColumn}, the {@link SlowBubble}), and
 * what is remembered of each meanwhile. It is kept with them and not with the anomaly, so that they let go of it
 * themselves, wherever they are by then and whatever has become of the anomaly. Never saved, nor kept through death; each
 * side has its own.
 */
public final class Held {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocAnomaly.MODID);

    /** In an inverted column: how high they were a tick ago. */
    static final Supplier<AttachmentType<Double>> HEIGHT = TYPES.register("height", () -> AttachmentType.builder(() -> 0.0).build());
    /** In a slow bubble, and ticking only now and then. */
    static final Supplier<AttachmentType<SlowTicks>> TICKS = TYPES.register("slow_ticks", () -> AttachmentType.builder(() -> new SlowTicks()).build());
    /** In a slow bubble, or about to be, and too fast to be slowed so. */
    static final Supplier<AttachmentType<SlowShot>> SHOT = TYPES.register("slow_shot", () -> AttachmentType.builder(() -> new SlowShot()).build());
    /** In a slow bubble, and slowed by what their body can do. */
    static final Supplier<AttachmentType<SlowBody>> BODY = TYPES.register("slow_body", () -> AttachmentType.builder(() -> new SlowBody()).build());

    private Held() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    static <T> @Nullable T of(Entity e, Supplier<AttachmentType<T>> what) {
        return e.hasData(what) ? e.getData(what) : null;
    }

    /** Whether one of these takes hold of {@code e} at all: of all there is, dead or alive, but what no anomaly feels. */
    static boolean holds(Entity e) {
        return !(e instanceof AnomalyEntity) && !e.isSpectator() && !e.getType().is(AnomalyTags.UNFELT);
    }

    /**
     * The first anomaly with a behaviour of {@code type} that {@code e} is in, any of it; null if it is in none. What flies
     * is where its middle is: it is a point as it hits as well.
     */
    static @Nullable AnomalyEntity in(Entity e, Class<? extends Behaviour> type) {
        for (AnomalyEntity one : About.in(e.level())) {
            if (one.awake() && type.isInstance(one.kind().behaviour()) && (e instanceof Projectile ? one.outside(e.position()) == 0 : one.touches(e))) return one;
        }
        return null;
    }
}
