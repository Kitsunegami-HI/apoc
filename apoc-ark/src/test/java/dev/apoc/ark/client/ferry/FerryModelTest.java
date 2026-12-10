package dev.apoc.ark.client.ferry;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

/** tools/art writes {@link FerryModel}, and {@link FerryRenderer} moves its parts by name: this catches a renamed one. */
class FerryModelTest {
    @Test
    void hasEveryPartThatMoves() {
        ModelPart root = FerryModel.createBodyLayer().bakeRoot();
        for (String name : List.of("ring_left", "ring_right", "thruster_left", "thruster_right", "door_left", "door_right", "ramp",
                "leg_front_left", "leg_front_right", "leg_back_left", "leg_back_right", "crystal_left", "crystal_right", "lantern",
                "glass", "cabin")) {
            assertTrue(root.getAllParts().anyMatch(p -> p.hasChild(name)), "no " + name);
        }
    }
}
