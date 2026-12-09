package dev.apoc.ui.client;

/**
 * A screen with an apoc-ui {@link UiLayer}: its widgets find it with {@link UiLayer#current()} for tooltips and drag
 * and drop, and its tooltips take the skin's colours. {@link UiScreen} is one; a screen that has to extend something
 * else implements this, passes its mouse and key events to the layer first and calls {@link UiLayer#render} last.
 */
public interface UiHost {
    UiLayer ui();
}
