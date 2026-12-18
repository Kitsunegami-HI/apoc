package dev.apoc.lib.event;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.neoforged.bus.api.ICancellableEvent;
import org.junit.jupiter.api.Test;

class DownedEventTest {
    /** A death about to happen may be called off (lib 1.26.0); the others only tell. */
    @Test
    void dyingMayBeCalledOff() {
        DownedEvent.Dying dying = new DownedEvent.Dying(null, null);
        assertFalse(dying.isCanceled());
        dying.setCanceled(true);
        assertTrue(dying.isCanceled());
        assertFalse(ICancellableEvent.class.isAssignableFrom(DownedEvent.Die.class), "a death that has happened cannot be called off");
        assertFalse(ICancellableEvent.class.isAssignableFrom(DownedEvent.Down.class));
    }
}
