package dev.apoc.companion.bond;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.body.Body;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** Local walking on furniture-free floor cells. No block edits, jumping over tables or teleports. */
final class Aisle {
    private static final int[] LEVELS={0,1,-1};
    private final ArrayDeque<Vec3> steps=new ArrayDeque<>();
    private double best;
    private long last, retry;
    private Vec3 goal;

    void reset() { steps.clear(); goal=null; retry=0; best=Double.MAX_VALUE; }

    private static Vec3 step(CompanionEntity c,BoundingBox box,BlockPos pos) {
        var l=c.level();
        if (!box.isInside(pos) || !l.hasChunkAt(pos) || !l.getFluidState(pos).isEmpty())return null;
        var floor=l.getBlockState(pos);
        var shape=floor.getCollisionShape(l,pos);
        double h=shape.isEmpty()?0:shape.max(Direction.Axis.Y);
        if (h>0 && !(floor.getBlock() instanceof SlabBlock || floor.getBlock() instanceof StairBlock)
                && h>.155) return null;
        if(h==0) {
            var below=l.getBlockState(pos.below());
            if (!below.isFaceSturdy(l,pos.below(),Direction.UP)) return null;
            if (pos.getY()>box.minY()) {
                var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(below.getBlock());
                if (key.getNamespace().equals("apoc_ark") && !key.getPath().equals("tatami")) return null;
            }
        }
        if(h>=1)return null;
        var v=Vec3.atBottomCenterOf(pos).add(0,h,0);
        var body=c.getType().getDimensions().makeBoundingBox(v).deflate(.005);
        if(!box.isInside(BlockPos.containing(v.add(0,1.65,0))) || l.getBlockCollisions(c,body).iterator().hasNext()) return null;
        return v;
    }

    private boolean plot(CompanionEntity c,BoundingBox room,Vec3 to,long now) {
        reset();
        var from=c.blockPosition();
        var end=BlockPos.containing(to);
        if (!room.isInside(from) || !room.isInside(end))return false;
        var open=new ArrayDeque<BlockPos>();
        Map<BlockPos,Vec3> floor=new HashMap<>();
        Map<BlockPos,BlockPos> parent=new HashMap<>();
        open.add(from);
        floor.put(from,c.position());
        parent.put(from,from);
        while (!open.isEmpty() && parent.size()<=900) {
            var here=open.removeFirst();
            if(here.equals(end)) {
                for(var pos=end;!pos.equals(from);pos=parent.get(pos))steps.addFirst(floor.get(pos));
                if(steps.isEmpty())steps.add(to);
                last=now; goal=to;
                c.getNavigation().stop();
                return true;
            }
            var v=floor.get(here);
            for(var d:Direction.Plane.HORIZONTAL) {
                var next=here.relative(d);
                for(int dy:LEVELS) {
                    var pos=next.above(dy);
                    if(parent.containsKey(pos) || !room.isInside(pos))continue;
                    if(!floor.containsKey(pos))floor.put(pos,step(c,room,pos));
                    var dest=floor.get(pos);
                    if(dest==null || dest.y-v.y>.61 || v.y-dest.y>1.05)continue;
                    if (!pos.equals(end) && !c.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                            c.getType().getDimensions().makeBoundingBox(dest).deflate(.045),e->e!=c && e.isAlive()).isEmpty()) continue;
                    parent.put(pos,here);open.add(pos);break;
                }
            }
        }
        return false;
    }

    boolean move(CompanionEntity c,BoundingBox room,Vec3 to,long now) {
        if (now<retry) return false;
        if (!to.equals(goal) && !plot(c,room,to,now)) {
            retry=now+20;
            return false;
        }
        while (steps.size()>1 && c.distanceToSqr(steps.getFirst())<.092) {
            steps.removeFirst();last=now;best=Double.MAX_VALUE;
        }
        var target=steps.peekFirst();
        if(target==null)return false;
        double d=c.distanceToSqr(target);
        if(d<best-.013) { best=d;last=now; }
        if(now-last>19 || d>5 || !room.isInside(c.blockPosition())
                || step(c,room,BlockPos.containing(target))==null) {reset();return false;}
        c.getMoveControl().setWantedPosition(target.x,target.y,target.z,Body.modifier(d<.32?.075:.13));
        return true;
    }
}
