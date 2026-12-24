package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.*;

import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.squad.Downtime;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Orders;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class DowntimeTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    @Test
    void changingPostureDoesNotChangeFireControl() {
        var orders = new Orders();
        for (var rule : Engagement.values()) {
            orders.engage(rule);
            assertFalse(orders.downtime().relaxed());
            orders.downtime().toggle();
            assertTrue(orders.downtime().relaxed());
            assertSame(rule, orders.engagement());
            orders.downtime().toggle();
            assertSame(rule, orders.engagement());
        }
    }

    @Test
    void distinctSeatsLeaveAnOpeningForTheOwner() {
        Vec3 centre = new Vec3(22.5, 68, 17.5);
        for (int size = 1; size <= 8; size++) {
            var seats = new ArrayList<Vec3>();
            for (int i = 0; i < size; i++) {
                Vec3 seat = Downtime.seat(centre, 0, i, size);
                assertTrue(seat.distanceTo(centre) >= 2);
                assertTrue(seat.distanceTo(centre.add(0, 0, -2)) > 1.5);
                for (Vec3 old : seats) assertTrue(old.distanceTo(seat) > 1.3);
                seats.add(seat);
            }
        }
    }

    @Test
    void standardRationsRemainOptionalInTheStandaloneModule() throws Exception {
        var tag = GsonHelper.parse(Files.readString(RESOURCES.resolve("data/apoc_companion/tags/item/rations.json")));
        var entries = tag.getAsJsonArray("values");
        for (String name : List.of("apoc_raid:ration_can", "apoc_raid:mre_ration")) {
            assertTrue(entries.asList().stream().anyMatch(o -> o.isJsonObject()
                    && o.getAsJsonObject().get("id").getAsString().equals(name)
                    && !o.getAsJsonObject().get("required").getAsBoolean()));
        }
        assertTrue(entries.asList().stream().anyMatch(o -> o.isJsonPrimitive() && o.getAsString().equals("minecraft:bread")));
    }

    @Test
    void upperBodyMealKeepsLegPoseAndSeatHeightsMatchTheRigs() throws Exception {
        var clips = Clip.read(GsonHelper.parse(Files.readString(RESOURCES.resolve("assets/apoc_companion/animations/common/meal.animation.json"))));
        var gesture = clips.get("act_meal");
        assertTrue(gesture.tracks().containsKey("RightHand"));
        assertFalse(gesture.tracks().containsKey("Root"));
        assertFalse(gesture.tracks().containsKey("RightLeg"));
        for (String key : List.of("sit_ground", "sit_ground_tall", "sit_ground_long_tail")) {
            var seat = clips.get(key);
            float[] delta = new float[3];
            seat.tracks().get("Root").position().sample(0, delta);
            double hip = key.equals("sit_ground_tall") ? 24.21 : 20.46;
            assertEquals(3.42, hip + delta[1], .001);
            for (String side : List.of("Right", "Left")) {
                seat.tracks().get(side + "Leg").rotation().sample(0, delta);
                double thigh = Math.toRadians(delta[0]);
                seat.tracks().get(side + "LowerLeg").rotation().sample(0, delta);
                double shin = thigh + Math.toRadians(delta[0]);
                assertEquals(3.54, 3.42 - (hip - 12.68) * Math.cos(thigh) - 9.22 * Math.cos(shin), .01);
            }
        }
    }
}
