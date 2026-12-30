package dev.apoc.companion.bond;

import static org.junit.jupiter.api.Assertions.*;
import static dev.apoc.companion.bond.RoomTime.Piece.*;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class RoomTimeTest {
    @Test void threeCushionsInEveryDirection() {
        var centre=new BlockPos(0,64,-16);
        for(var front:Direction.Plane.HORIZONTAL) {
            var right=front.getClockWise();
            var a=new Sofa.Cushion(centre,centre.relative(right),front,centre);
            var b=a.across();
            assertTrue(a.samePlace(b));
            assertTrue(a.nextTo(b.beside()));
            assertTrue(a.nextTo(a.beside()));
            assertFalse(a.beside().nextTo(b.beside()));
            assertFalse(a.nextTo(new Sofa.Cushion(a.other(),centre,front)));
            assertEquals(-b.side(),a.side());
            assertEquals(a,b.across());
            assertNull(a.beside().across());
            assertEquals(centre,WINDOW.anchor(centre.relative(right,-1),front,18));
            assertEquals(centre,WINDOW.anchor(centre.relative(right),front,20));
            assertEquals(1,a.feet().distanceTo(b.beside().feet()),1e-5);
        }
    }

    @Test void partRangesAreUnambiguousAndResolveToTheSameObject() {
        var occupied=new HashSet<Integer>();
        var anchor=new BlockPos(-4,64,8);
        for(var item:RoomTime.Piece.values()) {
            if(item==OPEN) continue;
            for(int y=0;y<item.height;y++) for(int z=0;z<item.depth;z++) for(int x=0;x<item.width;x++) {
                int cell=item.first+(y*item.depth+z)*item.width+x;
                assertTrue(occupied.add(cell));
                for(var d:Direction.Plane.HORIZONTAL) {
                    var at=anchor.above(y).relative(d.getClockWise(),x-item.width/2).relative(d,item.depth-1-z);
                    assertEquals(anchor,item.anchor(at,d,cell));
                }
            }
        }
    }

    @Test void preferencesReflectAllSevenRoles() {
        var roles=new Closeness[]{Closeness.SENRYOU,Closeness.NEKOYASHIKI,Closeness.KOTOBA,Closeness.KOSAKA_AKANE,
                Closeness.UZUKI_AKARI,Closeness.MAKINO_HARU,Closeness.HAIBARA_YUI};
        var preferred=new RoomTime.Piece[]{DESK,WINDOW,SOFA,TABLE,BOOKS,RADIO,STARS};
        for(int i=0;i<roles.length;i++)
            for(var item:RoomTime.Piece.values())
                assertTrue(RoomTime.affinity(roles[i],preferred[i])>=RoomTime.affinity(roles[i],item));
    }

    @Test void activityStampsNeverDecodeAsContact() {
        for(var pose:Together.Pose.values()) if(pose.atHome()) {
            assertFalse(pose.paired());
            assertEquals(pose,Together.part(Together.stamp(99,pose,Closeness.Reply.NONE)));
        }
    }
}
