package dev.apoc.companion.bond;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BandTest {
    @Test void badgeRequiresFiveOverlappingPerformersInOneGroup() {
        var band=new Band.SetList();
        var members=new HashSet<UUID>();
        for (int i=0;i<4;i++) members.add(UUID.randomUUID());
        assertFalse(band.enough("first",members,0));
        assertFalse(band.enough("first",members,200));
        var fifth=UUID.randomUUID();
        members.add(fifth);
        assertFalse(band.enough("first",members,201));
        assertFalse(band.enough("first",members,220));
        members.remove(fifth);
        members.add(UUID.randomUUID());
        assertFalse(band.enough("first",members,221));
        assertFalse(band.enough("second",members,241));
        assertTrue(band.enough("second",members,261));
        members.add(fifth);
        assertTrue(band.enough("second",members,262));
        assertFalse(band.enough("second",Set.of(),270));
        assertFalse(band.enough("second",members,275));
    }

    @Test void sevenPartsCoverAllVoicesAndEndWithSilence() {
        var choices=new HashSet<String>();
        var styles=new HashSet<String>();
        for (var role:Closeness.values()) {
            if (role==Closeness.OTHER) continue;
            var r=Repertoire.of(role);
            choices.add(r.favourites().getFirst());
            for (String voice:r.favourites()) {
                styles.add(voice);
                assertTrue(r.preference(voice)>0);
                int notes=0;
                for (int tick=-6;tick<r.beat()*64;tick++) {
                    var n=r.note(voice,tick,-1);
                    if (n==null) continue;
                    assertTrue(tick>=0 && tick<=r.beat()*60);
                    assertTrue(n.strength()>0 && n.strength()<=127 && n.ms()>0 && n.ms()<=950);
                    notes++;
                }
                assertTrue(notes>5);
                assertTrue(r.preference("")==0);
            }
        }
        assertEquals(7,choices.size());
        assertEquals(28,styles.size());
    }
}
