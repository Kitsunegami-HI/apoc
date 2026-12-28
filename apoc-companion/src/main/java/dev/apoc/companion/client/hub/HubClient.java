package dev.apoc.companion.client.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.BondReport;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubPayloads;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.SkillReport;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** What this client knows for the integrated screen: the last view the server sent, and how the last button went. */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class HubClient {
    private static @Nullable HubView view;
    private static @Nullable Component notice;
    private static boolean noticeDone;
    private static long noticeAt;

    private static @Nullable BondReport book;

    private HubClient() {}

    public static void book(BondReport report) { book = report; }
    static @Nullable BondReport book() { return book; }

    private static @Nullable SkillReport skills;

    public static void skills(SkillReport report) {
        skills = report;
    }

    /** What his companions are good at; null where nobody learns anything (no apoc-skills). */
    static @Nullable SkillReport skills() {
        return skills;
    }

    public static void view(HubView v) {
        view = v;
        if (Minecraft.getInstance().screen instanceof HubScreen screen) screen.viewChanged();
    }

    public static void notice(HubPayloads.Notice n) {
        notice = n.message();
        noticeDone = n.done();
        noticeAt = Util.getMillis();
    }

    static @Nullable HubView view() {
        return view;
    }

    static @Nullable Component notice() {
        return notice;
    }

    static boolean noticeDone() {
        return noticeDone;
    }

    static long noticeAt() {
        return noticeAt;
    }

    /** Whether the server speaks the integrated screen's payloads. */
    static boolean served() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(HubPayloads.Ask.TYPE);
    }

    static void ask() {
        if (served()) PacketDistributor.sendToServer(new HubPayloads.Ask());
    }

    static void act(HubActions.Kind kind, @Nullable UUID target) {
        if (served()) PacketDistributor.sendToServer(new HubPayloads.Act(kind, Optional.ofNullable(target)));
    }

    /** The companion {@code her} is to wear {@code outfit}. */
    static void visit(HubActions.Kind kind, HubView.Mate mate, long value) {
        if (served()) PacketDistributor.sendToServer(new HubPayloads.Act(kind, Optional.of(mate.id()),
                Optional.empty(), mate.visit().episode(), value));
    }

    static void wear(UUID her, Outfit outfit) {
        if (served()) PacketDistributor.sendToServer(new HubPayloads.Act(HubActions.Kind.OUTFIT, Optional.of(her), Optional.of(outfit)));
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        view = null;
        book = null;
        skills = null;
        notice = null;
    }
}
