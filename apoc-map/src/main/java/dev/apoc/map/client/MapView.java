package dev.apoc.map.client;

import dev.apoc.map.TerrainSample;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * What an overlay sees of the map it draws on: the area on screen, how blocks map to it, and what the client knows of
 * the terrain there. Screen positions are in GUI pixels; block positions are world x and z.
 */
public interface MapView {
    /** The dimension whose surface the map shows. */
    ResourceKey<Level> dimension();

    int left();

    int top();

    int right();

    int bottom();

    /** Blocks per GUI pixel: larger is further out. */
    double blocksPerPixel();

    double toScreenX(double blockX);

    double toScreenY(double blockZ);

    double toBlockX(double screenX);

    double toBlockZ(double screenY);

    /** The block column under a screen position. */
    default int blockXAt(double screenX) {
        return (int) Math.floor(toBlockX(screenX));
    }

    default int blockZAt(double screenY) {
        return (int) Math.floor(toBlockZ(screenY));
    }

    default boolean contains(double screenX, double screenY) {
        return screenX >= left() && screenX < right() && screenY >= top() && screenY < bottom();
    }

    /** The westmost block column visible. */
    default double minVisibleX() {
        return toBlockX(left());
    }

    default double maxVisibleX() {
        return toBlockX(right());
    }

    default double minVisibleZ() {
        return toBlockZ(top());
    }

    default double maxVisibleZ() {
        return toBlockZ(bottom());
    }

    /**
     * What this client has of the terrain at a block column, at the finest level it holds there; empty where it has
     * nothing (not surveyed, not arrived yet, or refused).
     */
    Optional<TerrainSample> sampleAt(int blockX, int blockZ);

    /** Whether the chunk holding a block column has been surveyed, as far as this client knows. */
    boolean surveyed(int blockX, int blockZ);
}
