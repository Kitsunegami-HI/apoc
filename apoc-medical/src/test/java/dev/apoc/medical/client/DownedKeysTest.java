package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.medical.MedicalClientConfig;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import org.junit.jupiter.api.Test;

/**
 * The downed key whitelist. The mixin that applies it needs a client: unit tests run as a dedicated server, where client
 * mixins are not applied.
 */
class DownedKeysTest {
    @Test
    void namesAndCategoriesBothCount() {
        var keys = MedicalClientConfig.defaultKeys();
        assertTrue(DownedKeys.allowed("key.forward", KeyMapping.CATEGORY_MOVEMENT, keys));
        assertTrue(DownedKeys.allowed("key.sneak", KeyMapping.CATEGORY_MOVEMENT, keys));
        // Crawling: no jumping or sprinting.
        assertFalse(DownedKeys.allowed("key.jump", KeyMapping.CATEGORY_MOVEMENT, keys));
        assertFalse(DownedKeys.allowed("key.sprint", KeyMapping.CATEGORY_MOVEMENT, keys));
        assertTrue(DownedKeys.allowed("key.drop", KeyMapping.CATEGORY_INVENTORY, keys));
        assertFalse(DownedKeys.allowed("key.swapOffhand", KeyMapping.CATEGORY_INVENTORY, keys));
        assertTrue(DownedKeys.allowed("key.chat", KeyMapping.CATEGORY_MULTIPLAYER, keys));
        assertTrue(DownedKeys.allowed("key.playerlist", KeyMapping.CATEGORY_MULTIPLAYER, keys));
        assertTrue(DownedKeys.allowed("key.togglePerspective", KeyMapping.CATEGORY_MISC, keys));
        assertFalse(DownedKeys.allowed("key.attack", KeyMapping.CATEGORY_GAMEPLAY, keys));
        // Using items and picking them from the hotbar: the server decides which may be used.
        assertTrue(DownedKeys.allowed("key.use", KeyMapping.CATEGORY_GAMEPLAY, keys));
        for (int slot = 1; slot <= 9; slot++) assertTrue(DownedKeys.allowed("key.hotbar." + slot, KeyMapping.CATEGORY_INVENTORY, keys));
        assertFalse(DownedKeys.allowed("key.inventory", KeyMapping.CATEGORY_INVENTORY, keys));
        assertFalse(DownedKeys.allowed("key.pickItem", KeyMapping.CATEGORY_GAMEPLAY, keys));
        assertFalse(DownedKeys.allowed("key.some_mod.cast", "key.categories.some_mod", keys));

        assertFalse(DownedKeys.allowed("key.forward", KeyMapping.CATEGORY_MOVEMENT, keys, true));
        assertFalse(DownedKeys.allowed("key.use", KeyMapping.CATEGORY_GAMEPLAY, keys, true));
        assertFalse(DownedKeys.allowed("key.hotbar.1", KeyMapping.CATEGORY_INVENTORY, keys, true));
        assertTrue(DownedKeys.allowed("key.chat", KeyMapping.CATEGORY_MULTIPLAYER, keys, true));
        assertTrue(DownedKeys.allowed("key.playerlist", KeyMapping.CATEGORY_MULTIPLAYER, keys, true));
    }

    /** Keys a mod lists in its resource files work while downed, by name or category, as the config's do; not out cold. */
    @Test
    void modsListKeysForTheDowned() {
        var keys = MedicalClientConfig.defaultKeys();
        Set<String> listed = Set.of("key.some_mod.command", "key.categories.other_mod");
        assertTrue(DownedKeys.allowed("key.some_mod.command", "key.categories.some_mod", keys, listed, false));
        assertFalse(DownedKeys.allowed("key.some_mod.cast", "key.categories.some_mod", keys, listed, false));
        assertTrue(DownedKeys.allowed("key.other_mod.anything", "key.categories.other_mod", keys, listed, false));
        // The config's own keys still work beside them.
        assertTrue(DownedKeys.allowed("key.forward", KeyMapping.CATEGORY_MOVEMENT, keys, listed, false));
        // Out cold, a mod's key is held back like any other.
        assertFalse(DownedKeys.allowed("key.some_mod.command", "key.categories.some_mod", keys, listed, true));
        assertFalse(DownedKeys.allowed("key.other_mod.anything", "key.categories.other_mod", keys, listed, true));
    }
}
