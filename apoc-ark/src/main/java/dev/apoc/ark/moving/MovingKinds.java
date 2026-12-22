package dev.apoc.ark.moving;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/** The kinds of structures that change place there are ({@link MovingKind}), in the order they come. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class MovingKinds {
    /** The shop, and Alpha Wolf's sniper nest: apoc-ark's own two. */
    public static final ResourceLocation STALL = ApocArk.id("stall"), SNIPER_NEST = ApocArk.id("sniper_nest");
    /** The scoreboard tag a shopkeeper bears while she keeps shop, which apoc-companion puts on her and takes off. */
    public static final String KEEPS_SHOP = "apoc.keeps_shop";

    /** A kind and its id. */
    public record Named(ResourceLocation id, MovingKind kind) {}

    private static final CodecJsonLoader<MovingKind> LOADER = new CodecJsonLoader<>("apoc_ark/moving_structure", MovingKind.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, MovingKind> entries) {
            all = sorted(entries);
        }
    };

    private static volatile List<Named> all = List.of();
    private static volatile @Nullable List<Named> override;

    private MovingKinds() {}

    private static List<Named> sorted(Map<ResourceLocation, MovingKind> kinds) {
        return kinds.entrySet().stream().map(e -> new Named(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt((Named n) -> n.kind().order()).thenComparing(Named::id)).toList();
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /**
     * Those that come on this server. On the GameTest server only those a test sets ({@link #override}): else every batch
     * with a landing area would build and move them all, slowing the other batches' timed tests (a ferry late to land).
     */
    public static List<Named> all(MinecraftServer server) {
        List<Named> o = override;
        return o != null ? o : server instanceof GameTestServer ? List.of() : all;
    }

    /** Whether structures change place on this server at all: on the GameTest server only while a test has set the kinds. */
    static boolean running(MinecraftServer server) {
        return override != null || !(server instanceof GameTestServer);
    }

    public static Optional<Named> byId(MinecraftServer server, ResourceLocation id) {
        return all(server).stream().filter(n -> n.id().equals(id)).findFirst();
    }

    /** As its data file has it, whatever a test has set. */
    public static Optional<MovingKind> loaded(ResourceLocation id) {
        return LOADER.get(id);
    }

    /** For GameTests: these are the kinds there are, until called again with null. */
    public static void override(@Nullable Map<ResourceLocation, MovingKind> kinds) {
        override = kinds == null ? null : sorted(kinds);
    }
}
