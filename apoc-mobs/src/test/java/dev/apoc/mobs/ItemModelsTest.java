package dev.apoc.mobs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Every item this mod registers (the spawn eggs) has an item model, or it shows as the missing-model cube. */
class ItemModelsTest {
    private static final File MODELS = new File(System.getProperty("apoc.resources"), "assets/" + ApocMobs.MODID + "/models/item");

    @Test
    void everyItemHasAModel() {
        List<ResourceLocation> items = BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(ApocMobs.MODID)).toList();
        assertFalse(items.isEmpty());
        for (ResourceLocation id : items) assertTrue(new File(MODELS, id.getPath() + ".json").isFile(), id + " has no item model");
    }
}
