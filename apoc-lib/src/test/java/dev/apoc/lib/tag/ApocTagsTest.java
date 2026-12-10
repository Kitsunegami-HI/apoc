package dev.apoc.lib.tag;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.registries.Registries;
import org.junit.jupiter.api.Test;

class ApocTagsTest {
    /** The downed whitelist is one name across blocks and entities, so a pack fills both under the same path. */
    @Test
    void downedWhitelistsShareOneName() {
        assertEquals("apoc:carries_downed", ApocTags.Entities.CARRIES_DOWNED.location().toString());
        assertEquals("apoc:interactable_while_downed", ApocTags.Entities.INTERACTABLE_WHILE_DOWNED.location().toString());
        assertEquals(ApocTags.Blocks.INTERACTABLE_WHILE_DOWNED.location(), ApocTags.Entities.INTERACTABLE_WHILE_DOWNED.location());
        assertEquals(Registries.ENTITY_TYPE, ApocTags.Entities.INTERACTABLE_WHILE_DOWNED.registry());
        assertEquals("apoc:usable_while_downed", ApocTags.Items.USABLE_WHILE_DOWNED.location().toString());
    }

    /** The weapon tags share their paths with the damage type tags, in the item registry. */
    @Test
    void weaponTagsMirrorDamageTypes() {
        assertEquals(ApocTags.DamageTypes.SLASHING.location(), ApocTags.Items.SLASHING.location());
        assertEquals(ApocTags.DamageTypes.PIERCING.location(), ApocTags.Items.PIERCING.location());
        assertEquals(ApocTags.DamageTypes.BLUNT.location(), ApocTags.Items.BLUNT.location());
        assertEquals(Registries.ITEM, ApocTags.Items.BLUNT.registry());
    }
}
