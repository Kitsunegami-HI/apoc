package dev.apoc.ui.client;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;

/**
 * A place a drag can end: a list, a bin, a body part. Register it with the screen ({@link UiScreen#addDropTarget});
 * while something is dragged every target that would take it is lightly marked, the one under the cursor is marked
 * green or red, and a refusal's reason shows by the cursor.
 *
 * <p>Any shape: {@link #isDropOver} does the hit test and {@link #renderDropState} the marking (by default the
 * {@link #dropBounds} rectangle). For a plain rectangle use {@link #region}.
 *
 * <pre>{@code
 * addDropTarget(DropTarget.region(() -> armRect,
 *         drag -> canTreat(drag.stack(), ARM) ? DropCheck.OK : DropCheck.deny(Component.translatable("…no_wound"))),
 *         (drag, pos) -> PacketDistributor.sendToServer(new UseOn(drag.slot(), ARM))));
 * }</pre>
 */
public interface DropTarget {
    boolean isDropOver(double x, double y);

    /** Whether it takes {@code drag}. Called every frame while dragging, so keep it cheap. */
    DropCheck checkDrop(UiDrag drag);

    /** The drag ended here and {@link #checkDrop} accepted it. */
    void acceptDrop(UiDrag drag, double x, double y);

    /** The area the default marking covers; null for none. */
    @Nullable
    default Rect dropBounds() {
        return null;
    }

    /**
     * Marks the target while something is dragged: {@code hovered} if the cursor is over it. Not called when the
     * check {@linkplain DropCheck#ignored ignores} the drag.
     */
    default void renderDropState(GuiGraphics g, DropCheck check, boolean hovered) {
        Rect r = dropBounds();
        if (r == null) return;
        UiSkin skin = UiSkin.get();
        String key = hovered ? (check.accepted() ? UiSkin.DROP_OK : UiSkin.DROP_DENIED) : (check.accepted() ? UiSkin.DROP_HINT : null);
        if (key == null) return;
        int colour = skin.colour(key);
        g.pose().pushPose();
        g.pose().translate(0, 0, 260);
        UiDraw.fill(g, r, colour);
        UiDraw.outline(g, r, colour | 0xFF000000);
        g.pose().popPose();
    }

    /** A rectangle (asked for each frame, so it can move) that checks and takes drops with the given functions. */
    static DropTarget region(Supplier<Rect> bounds, Function<UiDrag, DropCheck> check, BiConsumer<UiDrag, Rect> drop) {
        return new DropTarget() {
            @Override
            public boolean isDropOver(double x, double y) {
                return bounds.get().contains(x, y);
            }

            @Override
            public DropCheck checkDrop(UiDrag drag) {
                return check.apply(drag);
            }

            @Override
            public void acceptDrop(UiDrag drag, double x, double y) {
                drop.accept(drag, bounds.get());
            }

            @Override
            public Rect dropBounds() {
                return bounds.get();
            }
        };
    }
}
