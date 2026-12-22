package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidClientConfig;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.search.SearchableEntity;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Under the crosshair, what may be searched there ({@link SearchHints}): its name and the use key to search it, or a grey
 * “searched” once there is nothing left in it the player cannot see; a creative player also sees a container's loot
 * marks. Small text a little below the crosshair, fading in and out; nothing while a screen is open, for spectators, or
 * with {@code searchHints} off in the client config.
 *
 * <p>When the crosshair comes onto a block that may be a container (raid's own; one the server's data names, wherever it
 * is) or onto a corpse or a supply crate, the client asks the server once and keeps the answer a few seconds; it asks again after a screen
 * closes (the player may have searched it) and when their game mode changes.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SearchHintHud {
    /** How long fading in or out takes, and how long an answer is kept. */
    private static final long FADE_MS = 150, KEEP_MS = 5000, RETRY_MS = 1000;
    /** How far below the crosshair's middle the first line starts, and the second. */
    private static final int BELOW = 12, LINE = 10;

    /** An answer, the block it was asked about as it was then, and when it came. */
    private record Known(SearchHints.Hint hint, @Nullable BlockState state, long at) {}

    private static final Map<SearchHints.Target, Known> KNOWN = new HashMap<>();
    /** Questions not yet answered, and when they were sent. */
    private static final Map<SearchHints.Target, Long> ASKED = new HashMap<>();
    private static @Nullable SearchHints.Target looking;
    private static @Nullable GameType mode;
    /** What was last shown, kept while it fades out, and how far it is faded in. */
    private static @Nullable SearchHints.Hint shown;
    private static float alpha;
    private static long lastFrame;

    private SearchHintHud() {}

    static void receive(SearchHints.Answer answer) {
        Minecraft mc = Minecraft.getInstance();
        ASKED.remove(answer.target());
        BlockState state = answer.target().block() != null && mc.level != null ? mc.level.getBlockState(answer.target().block()) : null;
        KNOWN.put(answer.target(), new Known(answer.hint(), state, Util.getMillis()));
    }

    /** What the crosshair is on, if it may be searchable; null otherwise. */
    private static @Nullable SearchHints.Target target(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.player.isSpectator() || mc.screen != null || !RaidClientConfig.searchHints()) return null;
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(block.getBlockPos());
            if (state.getBlock() instanceof SearchContainerBlock || SearchableBlocks.mayBeSearchable(state)) return SearchHints.Target.block(block.getBlockPos());
        } else if (hit instanceof EntityHitResult on && hit.getType() == HitResult.Type.ENTITY) {
            Entity entity = on.getEntity();
            if (entity instanceof PartEntity<?> part) entity = part.getParent();
            if (entity instanceof SearchableEntity) return SearchHints.Target.entity(entity.getId());
        }
        return null;
    }

    /** The answer for {@code target} still worth having; null if there is none. */
    private static @Nullable Known known(Minecraft mc, SearchHints.Target target, long now) {
        Known known = KNOWN.get(target);
        if (known == null) return null;
        boolean changed = target.block() != null && mc.level != null && mc.level.getBlockState(target.block()) != known.state();
        if (changed || now - known.at() > KEEP_MS) {
            KNOWN.remove(target);
            return null;
        }
        return known;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        GameType now = mc.gameMode == null ? null : mc.gameMode.getPlayerMode();
        if (now != mode) {
            mode = now;
            forget();
        }
        looking = target(mc);
        if (looking == null) return;
        long millis = Util.getMillis();
        if (KNOWN.size() > 64) KNOWN.values().removeIf(known -> millis - known.at() > KEEP_MS);
        if (ASKED.size() > 64) ASKED.values().removeIf(asked -> millis - asked > RETRY_MS);
        if (known(mc, looking, millis) != null) return;
        Long asked = ASKED.get(looking);
        if (asked != null && millis - asked < RETRY_MS) return;
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || !connection.hasChannel(SearchHints.Ask.TYPE)) return;
        ASKED.put(looking, millis);
        PacketDistributor.sendToServer(new SearchHints.Ask(looking));
    }

    /** After a screen (a search), what was searched may have changed. */
    @SubscribeEvent
    static void screenClosed(ScreenEvent.Closing event) {
        forget();
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
        shown = null;
        alpha = 0;
    }

    private static void forget() {
        KNOWN.clear();
        ASKED.clear();
    }

    /** Drawn as a layer over the crosshair (registered by {@link RaidClient}). */
    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float step = Math.min(1, (now - lastFrame) / (float) FADE_MS);
        lastFrame = now;
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator() || mc.screen != null || !RaidClientConfig.searchHints()) {
            alpha = 0;
            return;
        }
        Known known = looking == null ? null : known(mc, looking, now);
        SearchHints.Hint want = known == null || known.hint().state() == SearchHints.State.NONE ? null : known.hint();
        if (want != null) {
            shown = want;
            alpha = Math.min(1, alpha + step);
        } else {
            alpha = Math.max(0, alpha - step);
        }
        int a = Math.round(alpha * 255);
        // The font draws anything nearly transparent as opaque.
        if (shown == null || a < 8) return;
        UiSkin skin = UiSkin.get();
        Font font = UiDraw.font();
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + BELOW;
        MutableComponent line = Component.empty();
        shown.name().ifPresent(name -> line.append(name.copy().withColor(skin.colour(UiSkin.TITLE) & 0xFFFFFF)).append(" · "));
        line.append(action(mc, shown.state()).withColor(skin.colour(shown.state() == SearchHints.State.SEARCH || shown.state() == SearchHints.State.OPEN ? UiSkin.BODY : UiSkin.MUTED) & 0xFFFFFF));
        int colour = a << 24 | skin.colour(UiSkin.BODY) & 0xFFFFFF;
        UiDraw.text(g, line.getVisualOrderText(), x - font.width(line) / 2, y, colour);
        shown.marks().ifPresent(marks -> {
            Component muted = marks.copy().withColor(skin.colour(UiSkin.MUTED) & 0xFFFFFF);
            UiDraw.text(g, muted.getVisualOrderText(), x - font.width(muted) / 2, y + LINE, colour);
        });
    }

    private static MutableComponent action(Minecraft mc, SearchHints.State state) {
        return switch (state) {
            case SEARCHED -> Component.translatable("apoc_raid.search_hint.searched");
            case ELSEWHERE -> Component.translatable("apoc_raid.search_hint.elsewhere");
            case OPEN -> Component.translatable("apoc_raid.search_hint.open", mc.options.keyUse.getTranslatedKeyMessage());
            default -> Component.translatable("apoc_raid.search_hint.search", mc.options.keyUse.getTranslatedKeyMessage());
        };
    }
}
