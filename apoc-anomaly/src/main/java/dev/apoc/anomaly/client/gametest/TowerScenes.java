package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** The house that came apart (浮楼), each way it did: from the ground, from afar, up in a column, in what is left of it, from its top, by night. */
final class TowerScenes {
    private static final int LIFT = 10;

    private TowerScenes() {}

    static List<Scene> all() {
        List<Scene> all = new ArrayList<>();
        Hanging a = Hanging.of("floating_tower", 0, LIFT);
        all.add(a.put("afar", 120, new Vec3(78, 6, 92), new Vec3(24, 22, 24)));
        all.add(a.view("ground", new Vec3(44, -LIFT, 54), new Vec3(24, 24, 22)));
        all.add(a.view("under", new Vec3(20, -LIFT, 34), new Vec3(26, 20, 22)));
        all.add(a.view("behind", new Vec3(-20, 20, -18), new Vec3(24, 24, 24)));
        all.addAll(a.ride(30.5, 39.5, 34, new Vec3(27, 11, 26)));
        all.add(a.view("hall", new Vec3(30.5, 8, 30), new Vec3(20, 10, 23)));
        all.add(a.view("west", new Vec3(8.5, 19, 24.5), new Vec3(16, 21, 26)));
        all.add(a.view("east", new Vec3(41, 16, 27.5), new Vec3(34, 18, 31)));
        all.add(a.view("over", new Vec3(16, 27, 41), new Vec3(10, 29, 38)));
        all.add(a.view("crusher", new Vec3(38, 29.5, 28), new Vec3(37.5, 28, 18)));
        all.add(a.view("se", new Vec3(37, 29, 33), new Vec3(42, 30, 32)));
        all.add(a.view("ne", new Vec3(41, 28, 18), new Vec3(39, 27, 5)));
        all.add(a.view("top", new Vec3(18, 38, 24), new Vec3(30, 38, 24)));
        all.add(a.view("vault", new Vec3(4.5, 41, 9.5), new Vec3(8, 42, 9)));
        all.add(a.view("roof", new Vec3(20, 42, 26), new Vec3(6, 42, 9)));
        all.add(a.view("down", new Vec3(29.5, 48.6, 24.5), new Vec3(21.3, 42.9, 24.5)));
        all.add(a.view("above", new Vec3(60, 64, 60), new Vec3(24, 22, 24)));
        all.add(a.view("night", new Vec3(58, 20, 66), new Vec3(24, 22, 24), level -> {
            level.setDayTime(18000);
            a.compare(level);
        }));
        Hanging b = Hanging.of("floating_tower", 1, LIFT);
        all.add(b.put("afar", 120, new Vec3(34, 8, 100), new Vec3(24, 24, 24)));
        all.add(b.view("ground", new Vec3(29, -LIFT, 58), new Vec3(24, 24, 22)));
        all.add(b.view("above", new Vec3(-22, 52, 62), new Vec3(24, 24, 22)));
        all.addAll(b.ride(25.5, 37.5, 34, new Vec3(24, 24, 23)));
        all.add(b.view("hall", new Vec3(20.5, 10, 22.5), new Vec3(26, 15, 22)));
        all.add(b.view("w1", new Vec3(13.5, 15, 23.5), new Vec3(20, 16, 24)));
        all.add(b.view("w2", new Vec3(12.5, 22, 23.5), new Vec3(24, 27, 23)));
        all.add(b.view("crusher", new Vec3(20, 26, 28), new Vec3(24.5, 28.5, 22)));
        all.add(b.view("e2", new Vec3(34, 23, 22.5), new Vec3(37, 25, 27)));
        all.add(b.view("e3", new Vec3(31, 32, 22), new Vec3(20, 31, 22)));
        all.add(b.view("w3", new Vec3(12, 30, 22), new Vec3(8, 30, 27)));
        all.add(b.view("roof", new Vec3(12, 36, 27), new Vec3(24, 41, 8)));
        all.add(b.view("down", new Vec3(15, 41, 21), new Vec3(26, 12, 26)));
        all.add(b.view("night", new Vec3(32, 22, 68), new Vec3(24, 22, 24), level -> {
            level.setDayTime(18000);
            b.compare(level);
        }));

        Hanging c = Hanging.of("floating_tower", 2, LIFT);
        all.add(c.put("afar", 120, new Vec3(-30, 10, 88), new Vec3(24, 24, 24)));
        all.add(c.view("ground", new Vec3(-4, -LIFT, 50), new Vec3(24, 26, 24)));
        all.add(c.view("above", new Vec3(74, 56, -8), new Vec3(24, 26, 24)));
        all.addAll(c.ride(9.5, 23.5, 30, new Vec3(16, 13, 21)));
        all.add(c.view("fourth", new Vec3(13.5, 11, 22.5), new Vec3(20, 13, 26)));
        all.add(c.view("flat", new Vec3(16, 11, 21), new Vec3(14, 13, 28)));
        all.add(c.view("second", new Vec3(18.5, 20, 28), new Vec3(26, 21, 20)));
        all.add(c.view("third", new Vec3(24.5, 27, 30.5), new Vec3(18, 28, 25)));
        all.add(c.view("crusher", new Vec3(13, 25, 23), new Vec3(10.5, 28, 16.5)));
        all.add(c.view("under_garden", new Vec3(21, 29, 40), new Vec3(18, 36, 30)));
        all.add(c.view("ground_floor", new Vec3(19, 34, 34), new Vec3(24, 35, 26)));
        all.add(c.view("soil", new Vec3(30, 44, 36), new Vec3(12, 43, 22)));
        all.add(c.view("down", new Vec3(12, 43, 30), new Vec3(4, 10, 36)));
        all.add(c.view("night", new Vec3(-10, 24, 60), new Vec3(24, 26, 24), level -> {
            level.setDayTime(18000);
            c.compare(level);
        }));
        return all;
    }
}
