package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * How long the drug use under way takes in all, as it was when it started, for timing its motion and beats (#132).
 * A drug takes longer while downed, and vanilla works the length out again each time it is asked
 * ({@code getUseDuration}, which {@code getTicksUsingItem} also goes through): a player helped up halfway through a use
 * would see the motion jump back and hear a beat twice. The ticks left do not change, so the use still ends when it was
 * going to; this keeps the length it started with. Each entity has its own clock, on each side (the server's and the
 * client's copies of a player are different objects), wound by {@link DrugItem#onUseTick} every tick of a use and set
 * back when one starts.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class UseClock {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMedical.MODID);
    /** Not saved or sent: a use does not outlive the session, and each side keeps its own. */
    private static final Supplier<AttachmentType<Clock>> CLOCK = TYPES.register("drug_use_clock", () -> AttachmentType.builder(Clock::new).build());

    private UseClock() {}

    /** On the mod bus. */
    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** A use starts: its first tick cannot then be taken for the one after the last use's, however the ticks left fall. */
    @SubscribeEvent
    static void start(LivingEntityUseItemEvent.Start event) {
        Clock clock = event.getEntity().getExistingDataOrNull(CLOCK);
        if (clock != null) clock.next = -1;
    }

    /**
     * One tick of a use, given the ticks left before it (as {@code onUseTick} is); returns the use's length. A tick that
     * does not follow on from the last one the clock saw (one tick later, one tick fewer left) starts a new use, whose
     * ticks left are then all of it.
     */
    static int tick(LivingEntity entity, int remaining) {
        Clock clock = entity.getData(CLOCK);
        if (remaining != clock.next || entity.tickCount != clock.tick + 1) clock.length = remaining;
        clock.next = remaining - 1;
        clock.tick = entity.tickCount;
        return clock.length;
    }

    /**
     * The length of the use under way, between ticks (to draw it); {@code fallback} (what the use was started with)
     * before its first tick.
     */
    public static int length(LivingEntity entity, int fallback) {
        Clock clock = entity.getExistingDataOrNull(CLOCK);
        boolean current = clock != null && clock.tick == entity.tickCount && clock.next == entity.getUseItemRemainingTicks();
        return current ? clock.length : fallback;
    }

    static final class Clock {
        int length;
        /** The ticks left the next tick should see, and the tick the clock last saw. */
        int next = -1, tick;
    }
}
