package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/** The drag and drop rules of {@link UiLayer}, with targets that record what they get. */
class DragDropTest {
    private static final int LEFT = 0, RIGHT = 1, ESC = 256;

    /** A rectangle that answers every drag the same way and keeps what is dropped on it. */
    private static final class Box implements DropTarget {
        final Rect rect;
        final DropCheck answer;
        final List<UiDrag> got = new ArrayList<>();

        Box(Rect rect, DropCheck answer) {
            this.rect = rect;
            this.answer = answer;
        }

        @Override
        public boolean isDropOver(double x, double y) {
            return rect.contains(x, y);
        }

        @Override
        public DropCheck checkDrop(UiDrag drag) {
            return answer;
        }

        @Override
        public void acceptDrop(UiDrag drag, double x, double y) {
            got.add(drag);
        }
    }

    private static UiDrag apple(int slot) {
        return new UiDrag(new ItemStack(Items.APPLE), slot, "inventory");
    }

    @Test
    void aHeldDragDropsWhereTheButtonIsLetGo() {
        UiLayer ui = new UiLayer();
        Box bin = ui.addTarget(new Box(new Rect(100, 0, 50, 50), DropCheck.OK));
        ui.press(apple(12), 10, 10, null);
        assertTrue(ui.mouseDragged(11, 11, LEFT), "a small move is still a press");
        assertFalse(ui.isDragging());
        assertTrue(ui.mouseDragged(30, 10, LEFT));
        assertTrue(ui.isDragging());
        assertFalse(ui.isCarrying());
        assertSame(bin, ui.targetAt(120, 20));
        assertTrue(ui.mouseReleased(120, 20, LEFT));
        assertFalse(ui.isDragging());
        assertEquals(1, bin.got.size());
        assertEquals(12, bin.got.get(0).slot());
    }

    @Test
    void aRefusingTargetGetsNothing() {
        UiLayer ui = new UiLayer();
        Box arm = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.deny(Component.literal("no wound there"))));
        ui.press(apple(3), 100, 100, null);
        ui.mouseDragged(10, 10, LEFT);
        assertSame(arm, ui.targetAt(10, 10), "a refusing target is still the one under the cursor");
        assertTrue(ui.check(arm).denied());
        ui.mouseReleased(10, 10, LEFT);
        assertTrue(arm.got.isEmpty());
        assertFalse(ui.isDragging());
    }

    @Test
    void anIgnoringTargetLetsTheOneBelowTakeIt() {
        UiLayer ui = new UiLayer();
        Box below = ui.addTarget(new Box(new Rect(0, 0, 100, 100), DropCheck.OK));
        Box above = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.IGNORE));
        ui.press(apple(0), 200, 200, null);
        ui.mouseDragged(10, 10, LEFT);
        assertSame(below, ui.targetAt(10, 10));
        ui.mouseReleased(10, 10, LEFT);
        assertEquals(1, below.got.size());
        assertTrue(above.got.isEmpty());
    }

    @Test
    void theTopmostTargetWins() {
        UiLayer ui = new UiLayer();
        Box below = ui.addTarget(new Box(new Rect(0, 0, 100, 100), DropCheck.OK));
        Box above = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.OK));
        ui.press(apple(0), 200, 200, null);
        ui.mouseDragged(10, 10, LEFT);
        ui.mouseReleased(10, 10, LEFT);
        assertEquals(1, above.got.size());
        assertTrue(below.got.isEmpty());
    }

    @Test
    void aClickDoesTheSourcesActionInstead() {
        UiLayer ui = new UiLayer();
        Box bin = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.OK));
        int[] clicks = {0};
        ui.press(apple(5), 10, 10, () -> clicks[0]++);
        assertTrue(ui.mouseReleased(10, 10, LEFT));
        assertEquals(1, clicks[0]);
        assertFalse(ui.isDragging());
        assertTrue(bin.got.isEmpty());
    }

    @Test
    void aClickWithNoActionCarriesTheItemToTheNextClick() {
        UiLayer ui = new UiLayer();
        Box bin = ui.addTarget(new Box(new Rect(100, 0, 50, 50), DropCheck.OK));
        ui.press(apple(7), 10, 10, null);
        ui.mouseReleased(10, 10, LEFT);
        assertTrue(ui.isCarrying());
        assertFalse(ui.mouseReleased(60, 60, LEFT), "letting go again does not drop a carried item");
        assertTrue(ui.isCarrying());
        assertTrue(ui.mouseClicked(120, 20, LEFT));
        assertEquals(1, bin.got.size());
        assertFalse(ui.isDragging());
    }

    @Test
    void rightClickOrEscapePutsItBack() {
        UiLayer ui = new UiLayer();
        Box bin = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.OK));
        ui.press(apple(1), 100, 100, null);
        ui.mouseReleased(100, 100, LEFT);
        assertTrue(ui.mouseClicked(10, 10, RIGHT));
        assertFalse(ui.isDragging());
        ui.press(apple(1), 100, 100, null);
        ui.mouseDragged(10, 10, LEFT);
        assertTrue(ui.keyPressed(ESC));
        assertFalse(ui.isDragging());
        assertFalse(ui.mouseReleased(10, 10, LEFT), "nothing left to drop");
        assertTrue(bin.got.isEmpty());
        assertNull(ui.drag());
    }

    @Test
    void droppingOnNothingLosesNothing() {
        UiLayer ui = new UiLayer();
        Box bin = ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.OK));
        ui.press(apple(1), 100, 100, null);
        ui.mouseDragged(200, 200, LEFT);
        assertNull(ui.targetAt(200, 200));
        assertTrue(ui.mouseReleased(200, 200, LEFT));
        assertFalse(ui.isDragging());
        assertTrue(bin.got.isEmpty());
    }

    @Test
    void clearingTheTargetsLeavesNoneBehind() {
        UiLayer ui = new UiLayer();
        ui.addTarget(new Box(new Rect(0, 0, 50, 50), DropCheck.OK));
        ui.clearTargets();
        assertTrue(ui.targets().isEmpty());
    }
}
