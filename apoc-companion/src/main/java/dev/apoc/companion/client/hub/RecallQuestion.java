package dev.apoc.companion.client.hub;

import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubPayloads;
import dev.apoc.companion.hub.HubView;
import dev.apoc.ui.client.UiButton;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;

/**
 * The duty button of a pane. Recalled out of the danger zone she leaves all she carries behind (the lead, 2026-12-24:
 * 危险区收回有二次确认), so there the first click only asks, saying what it costs, and a second one in time does it.
 */
final class RecallQuestion {
    /** How long the question stands, and how long it takes no answer: a double click is one press. */
    private static final long OPEN_MS = 5000, DEAF_MS = 400;
    private @Nullable UUID about;
    private long until;

    /** The question is taken back. */
    void drop() {
        about = null;
    }

    /** The button pressed about {@code m}. */
    void press(HubView.Mate m) {
        if (m.visit().available()) {
            HubClient.visit(m.visit().present() ? HubActions.Kind.BED_OUT : HubActions.Kind.BED_IN, m, 0);
            drop();
            return;
        }
        if (m.onDuty() && m.abandon() >= 0 && !asked(m)) {
            about = m.id();
            until = Util.getMillis() + OPEN_MS;
            HubClient.notice(new HubPayloads.Notice(false, cost(m)));
            return;
        }
        if (m.onDuty() && asked(m) && Util.getMillis() < until - OPEN_MS + DEAF_MS) return;
        HubClient.act(!m.onDuty() ? HubActions.Kind.DUTY_ON : m.abandon() >= 0 ? HubActions.Kind.ABANDON : HubActions.Kind.DUTY_OFF, m.id());
        drop();
    }

    /** What the button says about {@code m}, or about nobody; {@code usual} its tooltip where recalling her costs nothing. */
    void label(UiButton button, @Nullable HubView.Mate m, Component... usual) {
        if (m != null && m.visit().available()) {
            button.setMessage(Component.translatable(m.visit().present() ? "apoc_companion.care.out" : "apoc_companion.care.in"));
            button.tooltip(Component.translatable("apoc_companion.care.bed_tip"));
            return;
        }
        boolean off = m != null && m.onDuty();
        button.setMessage(Component.translatable(off && m.abandon() >= 0 && asked(m) ? "apoc_companion.hub.duty.sure"
                : off ? "apoc_companion.hub.duty.off" : "apoc_companion.hub.duty.on"));
        if (off && m.abandon() >= 0) button.tooltip(cost(m));
        else button.tooltip(usual);
    }

    private boolean asked(HubView.Mate m) {
        return m.id().equals(about) && Util.getMillis() < until;
    }

    private static Component cost(HubView.Mate m) {
        return Component.translatable("apoc_companion.hub.duty.abandon", m.abandon());
    }
}
