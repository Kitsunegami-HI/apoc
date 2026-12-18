package dev.apoc.lib.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.apoc.lib.client.StatusPanel;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class StatusPanelsEventTest {
    private record Panel(String name, int order) implements StatusPanel {
        @Override
        public Component title() {
            return Component.literal(name);
        }

        @Override
        public int height(int width) {
            return 10;
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {}
    }

    @Test
    void panelsComeLowestOrderFirstAndOtherwiseAsAdded() {
        StatusPanelsEvent event = new StatusPanelsEvent();
        Panel trade = new Panel("trade", 200), body = new Panel("body", 100), surge = new Panel("surge", 300), other = new Panel("other", 100);
        event.add(trade);
        event.add(body);
        event.add(surge);
        event.add(other);
        assertEquals(List.of(body, other, trade, surge), event.panels());
    }

    @Test
    void noneIsNoPanels() {
        assertEquals(List.of(), new StatusPanelsEvent().panels());
        assertThrows(NullPointerException.class, () -> new StatusPanelsEvent().add(null));
    }
}
