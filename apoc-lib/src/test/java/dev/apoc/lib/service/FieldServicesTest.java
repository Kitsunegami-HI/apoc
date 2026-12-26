package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class FieldServicesTest {
    @Test
    void discoveryAndSessionsAreUnavailableWithoutAProvider() {
        assertNull(FieldSearch.ABSENT.browsing(null));
        assertNull(FieldSearch.ABSENT.inspect(null, null));
        assertNull(FieldSearch.ABSENT.open(null, null, null));
    }

    @Test
    void practiceWithoutAProviderDoesNotGrantLevels() {
        for (var skill : FieldSkills.Skill.values()) {
            FieldSkills.ABSENT.practiced(null, skill);
            assertEquals(0, FieldSkills.ABSENT.level(null, skill));
        }
    }
}
