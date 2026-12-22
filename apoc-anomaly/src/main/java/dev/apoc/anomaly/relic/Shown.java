package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.function.Supplier;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What clients have to be told of whom a relic works on, as what others carry they do not know: kept on them, sent to
 * whoever sees them and to themselves, and not saved.
 */
public final class Shown {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ApocAnomaly.MODID);
    /** How much of what they hear is left ({@link Muffle}). */
    static final Supplier<AttachmentType<Float>> MUFFLED = TYPES.register("muffled", () -> AttachmentType.builder(() -> 1f).sync(ByteBufCodecs.FLOAT).build());
    /** That they give off heat ({@link Beacon}). */
    static final Supplier<AttachmentType<Boolean>> BEACON = TYPES.register("beacon", () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    private Shown() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** How much of what {@code who} hears is left: 1 is all of it. Either side. */
    public static float muffled(Entity who) {
        Float left = who.getExistingDataOrNull(MUFFLED);
        return left == null ? 1 : left;
    }

    /** Whether {@code who} gives off heat as a lamp does light. Either side. */
    public static boolean beacon(Entity who) {
        return who.hasData(BEACON);
    }
}
