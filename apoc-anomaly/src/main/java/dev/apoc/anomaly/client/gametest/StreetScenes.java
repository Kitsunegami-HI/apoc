package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** The street that stopped (静止街区), each way it is bent: from the ground, from afar, up in a column, the crash from all sides and from in it, the shops, what is under it, by night. */
final class StreetScenes {
    private static final int LIFT = 6;

    private StreetScenes() {}

    static List<Scene> all() {
        List<Scene> all = new ArrayList<>();
        Hanging a = Hanging.of("still_street", 0, LIFT);
        all.add(a.put("afar", 120, new Vec3(40, 24, 78), new Vec3(24, 14, 18)));
        all.add(a.view("ground", new Vec3(-12, -LIFT, 40), new Vec3(24, 14, 18)));
        all.add(a.view("under", new Vec3(48, -LIFT, 40), new Vec3(26, 8, 20)));
        all.addAll(a.ride(1.5, 21.5, 26, new Vec3(24, 17, 19)));
        all.add(a.view("mouth", new Vec3(5, 11.5, 20), new Vec3(26, 17, 19)));
        all.add(a.view("crash", new Vec3(17, 15.5, 10.5), new Vec3(26, 17.5, 20)));
        all.add(a.view("in_it", new Vec3(25, 14.5, 14), new Vec3(23, 17, 22)));
        all.add(a.view("over_it", new Vec3(24, 27, 28), new Vec3(24, 15, 18)));
        all.add(a.view("shops", new Vec3(9, 14, 25), new Vec3(17, 14, 8)));
        all.add(a.view("market", new Vec3(9, 13, 10.5), new Vec3(6, 13, 4)));
        all.add(a.view("upstairs", new Vec3(12, 18, 10), new Vec3(6, 17.5, 4)));
        all.add(a.view("noodles", new Vec3(34, 14.5, 20), new Vec3(41, 14, 10)));
        all.add(a.view("sewer", new Vec3(31.5, 8, 17.5), new Vec3(20, 8, 17)));
        all.add(a.view("night", new Vec3(40, 24, 60), new Vec3(22, 14, 16), level -> {
            level.setDayTime(18000);
            a.compare(level);
        }));
        all.add(a.view("night_street", new Vec3(40, 13.5, 21), new Vec3(22, 16, 17), level -> level.setDayTime(18000)));

        Hanging b = Hanging.of("still_street", 1, LIFT);
        all.add(b.put("afar", 120, new Vec3(40, 28, 80), new Vec3(24, 14, 18)));
        all.add(b.view("ground", new Vec3(-12, -LIFT, 44), new Vec3(24, 15, 18)));
        all.add(b.view("gap", new Vec3(24, -LIFT, 46), new Vec3(24, 15, 19)));
        all.addAll(b.ride(46.5, 25.5, 28, new Vec3(24, 18, 20)));
        all.add(b.view("west", new Vec3(5, 14, 24), new Vec3(28, 19, 20)));
        all.add(b.view("in_it", new Vec3(24.5, 15, 23), new Vec3(26, 20, 16)));
        all.add(b.view("east", new Vec3(38, 19, 28), new Vec3(20, 14, 14)));
        all.add(b.view("hotel", new Vec3(8.5, 20.5, 8.5), new Vec3(4, 20, 4)));
        all.add(b.view("lobby", new Vec3(8.5, 10.5, 10.5), new Vec3(6, 11.5, 5)));
        all.add(b.view("cafe", new Vec3(19.5, 13, 11), new Vec3(14, 11, 6)));
        all.add(b.view("roof", new Vec3(6, 27, 9), new Vec3(27, 15, 22)));
        all.add(b.view("night", new Vec3(40, 26, 62), new Vec3(24, 14, 18), level -> {
            level.setDayTime(18000);
            b.compare(level);
        }));

        Hanging c = Hanging.of("still_street", 2, LIFT);
        all.add(c.put("afar", 120, new Vec3(-14, 30, 74), new Vec3(24, 18, 18)));
        all.add(c.view("ground", new Vec3(-16, -LIFT, 44), new Vec3(26, 20, 18)));
        all.add(c.view("behind", new Vec3(80, 24, 56), new Vec3(26, 18, 18)));
        all.addAll(c.ride(2.5, 23.5, 24, new Vec3(30, 20, 20)));
        all.add(c.view("mouth", new Vec3(5, 10.5, 25), new Vec3(34, 22, 19)));
        all.add(c.view("crash", new Vec3(14, 10.5, 16), new Vec3(26, 14.5, 23)));
        all.add(c.view("in_it", new Vec3(22, 10.5, 17), new Vec3(29, 17, 21)));
        all.add(c.view("cafe", new Vec3(31.5, 19, 21), new Vec3(35, 21.5, 11)));
        all.add(c.view("cafe_in", new Vec3(35, 18.8, 11.5), new Vec3(35, 22.5, 6)));
        all.add(c.view("noodles", new Vec3(28.5, 30.5, 11), new Vec3(29, 32, 5)));
        all.add(c.view("top", new Vec3(38, 44, 34), new Vec3(26, 36, 16)));
        all.add(c.view("down", new Vec3(23, 36, 30), new Vec3(18, 10, 20)));
        all.add(c.view("night", new Vec3(-10, 26, 60), new Vec3(24, 18, 18), level -> {
            level.setDayTime(18000);
            c.compare(level);
        }));
        return all;
    }
}
