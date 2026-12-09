package dev.apoc.ui.client;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * A drop target's answer to a drag: it takes it ({@link #OK}), it refuses it and says why ({@link #deny}: it turns red
 * under the cursor and the reason shows), or the drag is none of its business ({@link #IGNORE}: it is not marked at
 * all, and a target under it may take the drop instead).
 */
public record DropCheck(boolean accepted, @Nullable Component reason) {
    public static final DropCheck OK = new DropCheck(true, null);
    public static final DropCheck IGNORE = new DropCheck(false, null);

    public static DropCheck deny(Component reason) {
        return new DropCheck(false, reason);
    }

    public boolean ignored() {
        return !accepted && reason == null;
    }

    public boolean denied() {
        return !accepted && reason != null;
    }
}
