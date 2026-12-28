package dev.apoc.trade.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.trade.ApocTrade;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Prices up while a map disaster is on (design doc, raid: M3b natural disasters and body temperature): from its warning
 * until it has cleared, what it makes wanted costs more on the shelves, and merchants who buy it pay more, wherever on the
 * map it is. Data, {@code apoc_trade/disaster_price}: the disaster's id (the lib's {@link DisasterEvent}, apoc-raid's;
 * {@link #SURGE} for the surge, which has events of its own), the factor, and the goods. Of several on at once, the highest
 * counts. Known from the phases as they come, and kept ({@link DisastersOn}): a server started in the middle of one goes on
 * at its prices.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class DisasterPrices {
    /** What the surge is called in the data: on from its warning until it has ebbed. */
    public static final ResourceLocation SURGE = ResourceLocation.fromNamespaceAndPath(ApocLib.MODID, "surge");

    /** {@code goods} cost {@code factor} times as much, on a shelf and to a merchant who buys them, while {@code disaster} is on. */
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
        set(event.server(), event.disaster(), event.to() != DisasterEvent.Phase.CALM);
    }

    @SubscribeEvent
    static void phase(SurgeEvent.PhaseChanged event) {
        set(event.server(), SURGE, switch (event.to()) {
            case WARNING, WAVE, EBB -> true;
            case AFTERMATH, CALM -> false;
        });
    }

    private static void set(MinecraftServer server, ResourceLocation disaster, boolean on) {
        if (!(on ? ON.add(disaster) : ON.remove(disaster))) return;
        DisastersOn.get(server).set(ON);
        EPOCH.incrementAndGet();
    }

    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        restore(event.getServer());
    }

    /** Goes on from what was on when the server was last saved. */
    public static void restore(MinecraftServer server) {
        ON.clear();
        ON.addAll(DisastersOn.get(server).on());
        EPOCH.incrementAndGet();
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        forget();
    }

    /** As with no server running; what is kept stays. */
    public static void forget() {
        ON.clear();
        EPOCH.incrementAndGet();
    }

    /** Changes whenever what is on does, and with it these prices. */
    public static int epoch() {
        return EPOCH.get();
    }

    /** What {@code stack} costs and fetches now, as a multiple of what it does in calm: 1 unless a disaster on makes it wanted. */
    public static double factor(ItemStack stack) {
        if (ON.isEmpty() || stack.isEmpty()) return 1;
        double factor = 1;
        for (Rise rise : LOADER.entries().values()) {
            if (rise.factor() > factor && ON.contains(rise.disaster()) && rise.goods().test(stack)) factor = rise.factor();
        }
        return factor;
    }

    /** The most {@link #factor} can be for {@code stack}, whatever is on, going by the data whose ids pass {@code which}. */
    public static double most(ItemStack stack, Predicate<ResourceLocation> which) {
        double most = 1;
        for (Map.Entry<ResourceLocation, Rise> rise : LOADER.entries().entrySet()) {
            if (which.test(rise.getKey()) && rise.getValue().goods().test(stack)) most = Math.max(most, rise.getValue().factor());
        }
        return most;
    }
}
