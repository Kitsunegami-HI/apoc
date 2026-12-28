package dev.apoc.facility.weapon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.DoubleSummaryStatistics;
import org.junit.jupiter.api.Test;

class BallTurretModelTest {
    private static final Path MODELS = Path.of(System.getProperty("apoc.resources", "src/main/resources"),
            "assets/apoc_facility/models/block");

    private static DoubleSummaryStatistics[] bounds(String part) throws IOException {
        var model = JsonParser.parseString(Files.readString(MODELS.resolve("ark_aa_turret_" + part + ".json"))).getAsJsonObject();
        var axes = new DoubleSummaryStatistics[] {
                new DoubleSummaryStatistics(), new DoubleSummaryStatistics(), new DoubleSummaryStatistics()};
        for (JsonElement quad : model.getAsJsonArray("quads")) {
            for (JsonElement point : quad.getAsJsonObject().getAsJsonArray("points")) {
                for (int i = 0; i < 3; i++) axes[i].accept(point.getAsJsonArray().get(i).getAsDouble() / 16);
            }
        }
        assertTrue(axes[0].getCount() > 0);
        return axes;
    }

    @Test
    void barrelMeshesMeetTheTwoShotOriginsAtRest() throws IOException {
        var pivot = BallTurretWeapon.PIVOT;
        for (int side : new int[] {-1, 1}) {
            var barrel = bounds(side < 0 ? "barrel_l" : "barrel_r");
            assertEquals(pivot.x + side * BallTurretWeapon.BARREL_OFFSET, (barrel[0].getMin() + barrel[0].getMax()) / 2, 1e-5);
            assertEquals(pivot.y, (barrel[1].getMin() + barrel[1].getMax()) / 2, 1e-5);
            assertEquals(pivot.z - BallTurretWeapon.BARREL_LENGTH, barrel[2].getMin(), 1e-5);
        }
    }

    @Test
    void rotatingShellMeetsButNeverCutsIntoTheFixedRace() throws IOException {
        // Y extents are invariant through a full turn about the vertical axis.
        assertEquals(bounds("base")[1].getMax(), bounds("ball")[1].getMin(), 1e-5);
        assertEquals(bounds("underslung_base")[1].getMin(), bounds("underslung_ball")[1].getMax(), 1e-5);
    }
}
