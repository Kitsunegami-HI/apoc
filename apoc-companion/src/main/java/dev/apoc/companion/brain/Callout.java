package dev.apoc.companion.brain;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How a contact is called out (the squad AI plan, 二: 报点用玩家听得懂的说法): the clock bearing with where her player faces
 * as twelve o'clock, the distance from him in metres, the kind, and high or low against him, as in "十点钟，房顶，土匪，40 米".
 */
public final class Callout {
    /** More than this above or below him (blocks) is high or low. */
    static final double HIGH = 2.5;

    public enum Height {
        LEVEL, HIGH, LOW;

        /** The fill for {@code {height}}: nothing on the level. */
        Component text() {
            return this == LEVEL ? Component.empty() : Component.translatable("apoc_companion.squad.height." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private Callout() {}

    /**
     * The clock bearing of {@code to} from one at {@code from} facing {@code yaw} (Minecraft's): 12 ahead, 3 to his right,
     * 6 behind, 9 to his left.
     */
    public static int clock(Vec3 from, float yaw, Vec3 to) {
        float toward = (float) (Mth.atan2(-(to.x - from.x), to.z - from.z) * Mth.RAD_TO_DEG);
        int hour = Math.round(Mth.wrapDegrees(toward - yaw) / 30F);
        hour = Math.floorMod(hour, 12);
        return hour == 0 ? 12 : hour;
    }

    /** A distance as it is called: to the metre close by, to five out to fifty, to ten beyond. */
    public static int metres(double blocks) {
        if (blocks < 10) return Math.max(1, (int) Math.round(blocks));
        if (blocks < 50) return 5 * (int) Math.round(blocks / 5);
        return 10 * (int) Math.round(blocks / 10);
    }

    /** High or low, {@code rise} blocks above (below, negative) him. */
    public static Height height(double rise) {
        return rise > HIGH ? Height.HIGH : rise < -HIGH ? Height.LOW : Height.LEVEL;
    }

    /** The fills of a contact line: {@code {clock}}, {@code {distance}}, {@code {kind}}, {@code {height}}. */
    public static Map<String, Component> fills(Vec3 player, float yaw, Vec3 enemy, Component kind) {
        Map<String, Component> fills = new LinkedHashMap<>();
        fills.put("clock", Component.translatable("apoc_companion.squad.clock." + clock(player, yaw, enemy)));
        fills.put("distance", Component.translatable("apoc_companion.squad.distance", metres(Math.hypot(enemy.x - player.x, enemy.z - player.z))));
        fills.put("kind", kind);
        fills.put("height", height(enemy.y - player.y).text());
        return fills;
    }
}
