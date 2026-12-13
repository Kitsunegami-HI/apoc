package dev.apoc.trade.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.trade.ApocTrade;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Shelf prices up while a map disaster is on (design doc, raid: M3b natural disasters and body temperature): from its
 * warning until it has cleared, what it makes wanted costs more, wherever on the map it is. Data,
 * {@code apoc_trade/disaster_price}: the disaster's id (the lib's {@link DisasterEvent}, apoc-raid's), the factor, and
 * the goods. Of several on at once, the highest counts. Known from the disaster's phases as they come: a server started
 * in the middle of one prices as usual until its next phase.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class DisasterPrices {
    /** {@code goods} cost {@code factor} times as much on a shelf while {@code disaster} is on. */
    public record Rise(ResourceLocation disaster, double factor, Ingredient goods) {
        static final Codec<Rise> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("disaster").forGetter(Rise::disaster),
                Codec.doubleRange(1, 100).fieldOf("factor").forGetter(Rise::factor),
                Ingredient.CODEC_NONEMPTY.fieldOf("goods").forGetter(Rise::goods)
        ).apply(i, Rise::new));
    }

    public static final CodecJsonLoader<Rise> LOADER = new CodecJsonLoader<>("apoc_trade/disaster_price", Rise.CODEC) {};
    /** The disasters on now: warned of, on, or clearing. */
    private static final Set<ResourceLocation> ON = ConcurrentHashMap.newKeySet();
    /** Counts each change to {@link #ON}: a shelf drawn before one is not bought from at its old prices. */
    private static final AtomicInteger EPOCH = new AtomicInteger();

    private DisasterPrices() {}

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    @SubscribeEvent
    static void phase(DisasterEvent.PhaseChanged event) {
        boolean changed = event.to() == DisasterEvent.Phase.CALM ? ON.remove(event.disaster()) : ON.add(event.disaster());
        if (changed) EPOCH.incrementAndGet();
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ON.clear();
        EPOCH.incrementAndGet();
    }

    /** Changes whenever what is on does, and with it these prices. */
    public static int epoch() {
        return EPOCH.get();
    }

    /** What {@code stack} costs on a shelf now, as a multiple of its worth: 1 unless a disaster on makes it wanted. */
    public static double factor(ItemStack stack) {
        if (ON.isEmpty() || stack.isEmpty()) return 1;
        double factor = 1;
        for (Rise rise : LOADER.entries().values()) {
            if (rise.factor() > factor && ON.contains(rise.disaster()) && rise.goods().test(stack)) factor = rise.factor();
        }
        return factor;
    }
}
