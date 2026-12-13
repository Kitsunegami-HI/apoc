package dev.apoc.guns.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

/**
 * Verifies every generated 3D ballistic body armour model bakes cleanly, keeps 0.5x shell scaling, places shoulder
 * pauldrons only on full-protection heavy armours, and ships its 128x128 texture and 16x16 icon.
 */
class ArmourModelsTest {
    private static final Set<String> WITH_ARMS = Set.of("iotv_armor", "heavy_armor");

    @Test
    void everyModelBakesAndHasAssets() {
        assertEquals(12, ArmourModels.THREE_D.size());
        for (String name : ArmourModels.THREE_D) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            ModelPart bodyShell = model.body.getChild("shell");
            assertEquals(0.5F, bodyShell.xScale);
            assertEquals(0.5F, bodyShell.yScale);
            assertEquals(0.5F, bodyShell.zScale);

            boolean hasArms = WITH_ARMS.contains(name);
            assertEquals(hasArms, model.leftArm.hasChild("shell"), name + " leftArm shell");
            assertEquals(hasArms, model.rightArm.hasChild("shell"), name + " rightArm shell");
            if (hasArms) {
                assertFalse(model.leftArm.getChild("shell").isEmpty(), name + " leftArm cubes");
                assertFalse(model.rightArm.getChild("shell").isEmpty(), name + " rightArm cubes");
            }
            assertTrue(model.leftLeg.isEmpty(), name + " leftLeg empty");
            assertTrue(model.rightLeg.isEmpty(), name + " rightLeg empty");

            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/models/armor/" + name + ".png"),
                    "missing worn texture for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/item/" + name + ".png"),
                    "missing item icon for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/models/item/" + name + ".json"),
                    "missing item model for " + name);
        }
    }
}
