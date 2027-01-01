package dev.apoc.raid.client;

import dev.apoc.fx.client.Curtain;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.SummarySeen;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Opens the sortie summaries the server sends once the player can see them (#129): never over the death screen or while
 * a level loads, nor over another summary, nor while something plays over the whole screen ({@link Curtain}). An extraction's or a sortie given up opens as soon as it may; a death's waits
 * until the player has respawned, nothing else is open, and they have landed (or have been up with nothing open for
 * {@link #LANDING_TICKS}). As a death's opens the server is told ({@link SummarySeen}); one still waiting here when the
 * player leaves the world goes again from the server the next time they log in there.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SummaryPopups {
    /** How long a death's summary waits for the player to land before it opens anyway. */
    static final int LANDING_TICKS = 100;
    private static final Deque<SortieSummary> WAITING = new ArrayDeque<>();
    /** Ticks the player has been alive with nothing open while a summary waited: they could have seen it. */
    private static int waited;

    private SummaryPopups() {}

    /** A summary from the server: shown now if it may be, else as soon as it may. One already waiting is not taken twice. */
    public static void receive(SortieSummary summary) {
        if (WAITING.stream().anyMatch(s -> s.outcome() == summary.outcome() && s.sortie().equals(summary.sortie()))) return;
        WAITING.add(summary);
        tryOpen();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (WAITING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive()) waited = 0;
        else if (mc.screen == null) waited++;
        tryOpen();
    }

    @SubscribeEvent
    static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        WAITING.clear();
        waited = 0;
    }

    private static void tryOpen() {
        Minecraft mc = Minecraft.getInstance();
        SortieSummary next = WAITING.peek();
        if (next == null || !ready(mc, next)) return;
        WAITING.poll();
        waited = 0;
        mc.setScreen(new SummaryScreen(next));
        if (next.outcome() == SortieSummary.Outcome.DIED) seen(mc, next);
    }

    /** Tells the server a death's summary was shown, so it stops keeping it; a server without the payload is not told. */
    private static void seen(Minecraft mc, SortieSummary summary) {
        ClientPacketListener connection = mc.getConnection();
        if (connection != null && connection.hasChannel(SummarySeen.TYPE)) PacketDistributor.sendToServer(new SummarySeen(summary.sortie()));
    }

    private static boolean ready(Minecraft mc, SortieSummary summary) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) return false;
        if (Curtain.down()) return false;
        if (mc.screen instanceof DeathScreen || mc.screen instanceof ReceivingLevelScreen || mc.screen instanceof SummaryScreen) return false;
        if (summary.outcome() != SortieSummary.Outcome.DIED) return true;
        return mc.screen == null && (landed(player) || waited >= LANDING_TICKS);
    }

    private static boolean landed(LocalPlayer player) {
        return player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable() || player.getAbilities().flying;
    }
}
