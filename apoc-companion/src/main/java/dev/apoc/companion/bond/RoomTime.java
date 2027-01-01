package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Body;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.compat.ark.pending.LivingRoom;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Off duty, inside the owner's living quarters. A plan lives only as long as its actor and furniture. */
public final class RoomTime {
    private static final Direction[] HORIZONTAL = {Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};

    // The persisted part ranges are used only to resolve a mark on a multi-block piece.
    enum Piece {
        OPEN("",-2,1,1,1,Pose.VIEW),
        WINDOW("window_seat",18,3,1,1,Pose.SOFA), DESK("writing_desk",21,2,2,1,Pose.NOTES),
        FIRE("tile_stove",27,2,3,1,Pose.WARM), SOFA("settee",33,2,1,1,Pose.SOFA),
        TABLE("tea_table",38,2,1,2,Pose.TEA), RADIO("valve_radio",43,2,2,1,Pose.LISTEN),
        STARS("orrery",47,1,2,1,Pose.VIEW), BOOKS("book_wall",50,2,3,1,Pose.READ),
        ORANGE("citrus",58,2,3,2,Pose.LEAVES), SKY("cloud_window",70,3,3,1,Pose.VIEW),
        TEA("tea_set",87,1,1,1,Pose.TEA), TREE("olive_tree",97,3,5,3,Pose.LEAVES),
        CHART("star_chart",142,3,2,1,Pose.NOTES), SCOPE("telescope",159,1,2,1,Pose.VIEW),
        VASE("flower_vase",163,1,1,1,Pose.LEAVES);

        final String id;
        final int first,width,height,depth;
        final Pose action;
        Piece(String name,int first,int width,int height,int depth,Pose action) {
            this.id="apoc_ark:"+name; this.first=first; this.width=width;
            this.height=height; this.depth=depth; this.action=action;
        }
        BlockPos anchor(BlockPos hit, Direction front,int cell) {
            int i=cell-first;
            return hit.relative(front.getClockWise(),width/2-i%width)
                    .relative(front,i/width%depth-depth+1).below(i/(width*depth));
        }
    }

    private record Focus(Piece type,BlockPos pos,Direction front) {
        boolean present(Level level) {
            if (!level.hasChunkAt(pos)) return false;
            if (type==Piece.OPEN) return level.getBlockState(pos).isAir();
            var s=level.getBlockState(pos);
            return name(s).equals(type.id) && s.hasProperty(HorizontalDirectionalBlock.FACING)
                    && front==s.getValue(HorizontalDirectionalBlock.FACING);
        }
    }
    private record Plan(Focus focus,Vec3 spot,BlockPos at,Sofa.Cushion cushion,double score) {}
    private final CompanionEntity c;
    private final Aisle aisle=new Aisle();
    private BoundingBox bounds;
    private Plan plan;
    private long until, atRest, next, nextPath;
    private BlockPos previous, failed, noticed;
    private long firstSeen;
    private int failures;
    private boolean directed;

    RoomTime(CompanionEntity her) { c=her; }
    public boolean active() { return plan!=null; }
    boolean directed() { return active() && directed; }
    public Vec3 destination() { return active()?plan.spot:c.position(); }
    public boolean arrived() { return active() && atRest!=0; }

    static boolean inRoom(ServerPlayer p,CompanionEntity c,BlockPos pos) {
        var box=LivingRoom.of(p);
        return box!=null && p.level()==c.level() && box.isInside(c.blockPosition()) && box.isInside(pos);
    }
    private static String name(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
    private static Focus focus(Level l,BlockPos hit,boolean parts) {
        if (hit==null || !l.hasChunkAt(hit)) return null;
        var state=l.getBlockState(hit);
        if (!state.hasProperty(HorizontalDirectionalBlock.FACING)) return null;
        Direction facing=state.getValue(HorizontalDirectionalBlock.FACING);
        String id=name(state);
        int cell=parts && id.equals("apoc_ark:furniture_part")?Sofa.cell(state):-1;
        for (Piece piece: PIECES) {
            if (piece.id.equals(id)) return new Focus(piece,hit.immutable(),facing);
            if (cell>=piece.first && cell<piece.first+piece.width*piece.height*piece.depth) {
                var target=new Focus(piece,piece.anchor(hit,facing,cell).immutable(),facing);
                return target.present(l)?target:null;
            }
        }
        return null;
    }
    private static final Piece[] PIECES=Piece.values();

    /** Rank habits, not permanent assignments. A recently used object loses priority for the next choice. */
    static int affinity(Closeness style,Piece f) {
        return switch(style) {
            case SENRYOU -> switch(f) { case DESK -> 42; case TABLE,TEA -> 35; case RADIO -> 24; default -> 8; };
            case NEKOYASHIKI -> switch(f) { case WINDOW -> 59; case BOOKS -> 36; case SKY,SCOPE -> 28; default -> 6; };
            case KOTOBA -> switch(f) { case SOFA -> 46; case FIRE -> 37; case WINDOW,TREE,VASE -> 27; default -> 7; };
            case KOSAKA_AKANE -> switch(f) { case TABLE,TEA -> 46; case FIRE,SKY -> 32; case WINDOW -> 30; default -> 9; };
            case UZUKI_AKARI -> switch(f) { case BOOKS -> 45; case DESK -> 40; case STARS -> 27; default -> 7; };
            case MAKINO_HARU -> switch(f) { case RADIO -> 45; case ORANGE,VASE,TREE -> 39; case WINDOW -> 25; default -> 8; };
            case HAIBARA_YUI -> switch(f) { case CHART,STARS -> 49; case SCOPE,WINDOW -> 36; case DESK -> 26; default -> 7; };
            default -> 12;
        };
    }

    private boolean occupied(BlockPos focus,Vec3 at,BoundingBox room) {
        for (var other:c.level().getEntitiesOfClass(CompanionEntity.class,AABB.of(room))) {
            if (c==other || !other.isAlive()) continue;
            var otherPlan=other.together().room().plan;
            if (otherPlan!=null && (focus.equals(otherPlan.focus.pos) || otherPlan.spot.distanceToSqr(at)<1.35)) return true;
            var chair=other.together().sofa();
            if (chair.active() && chair.destination().distanceToSqr(at)<1.35) return true;
        }
        return false;
    }

    private Vec3 floor(BoundingBox room, BlockPos p) {
        var l=c.level();
        if (!room.isInside(p) || !l.hasChunkAt(p)) return null;
        var shape=l.getBlockState(p).getCollisionShape(l,p);
        double h=shape.isEmpty()?0:shape.max(Direction.Axis.Y);
        if (h>.56 || !l.getFluidState(p).isEmpty()) return null;
        if (h>.16 && !(l.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.SlabBlock)) return null;
        if (h==0 && !l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP)) return null;
        if (h==0 && p.getY()>room.minY()) {
            var support=name(l.getBlockState(p.below()));
            if (support.startsWith("apoc_ark:") && !support.equals("apoc_ark:tatami")) return null;
        }
        var at=Vec3.atBottomCenterOf(p).add(0,h,0);
        var body=c.getType().getDimensions().makeBoundingBox(at).inflate(.055,0,.055).deflate(0,.006,0);
        if (!room.isInside(BlockPos.containing(at.add(0,1.7,0))) || !l.noCollision(c,body)) return null;
        return at;
    }

    private Plan plan(ServerPlayer p,BoundingBox room,Focus f,Bond bond,long now,boolean mark) {
        if (!room.isInside(f.pos) || !f.present(c.level()) || !mark && f.pos.equals(failed)) return null;
        var role=Closeness.of(c.character().getPath());
        double base=affinity(role,f.type)+(f.pos.equals(previous)?-42:0)+c.getRandom().nextDouble()*6;
        if (bond.mood(now)<0 && (f.type==Piece.WINDOW || f.type==Piece.BOOKS || f.type==Piece.FIRE)) base+=13;
        if (f.type.action==Pose.SOFA) {
            if (p.isPassenger()) return null;
            var home=Sofa.at(c.level(),f.pos);
            if (home==null || !room.isInside(home.other())) return null;
            Sofa.Cushion[] seats=home.window()?new Sofa.Cushion[]{home.beside(),home.across().beside()}:new Sofa.Cushion[]{home,home.beside()};
            for(var s:seats) {
                if (s.window() && !room.isInside(s.pos()) || !c.together().sofa().clear(s)
                        || !room.isInside(BlockPos.containing(s.entry())) || occupied(f.pos,s.feet(),room)) continue;
                if (floor(room,BlockPos.containing(s.entry()))==null) continue;
                return new Plan(f,s.feet(),s.pos(),s,base-Math.sqrt(c.distanceToSqr(s.feet())));
            }
            return null;
        }
        int y=Math.max(room.minY(),Math.min(f.pos.getY(),c.blockPosition().getY()));
        var baseCell=new BlockPos(f.pos.getX(),y,f.pos.getZ());
        Plan best=null;
        for (var d:HORIZONTAL) {
            for(int ahead=1;ahead<=2;ahead++) {
                var at=baseCell.relative(d,ahead);
                Vec3 v=floor(room,at);
                if(v==null && room.isInside(at) && c.level().hasChunkAt(at) && name(c.level().getBlockState(at)).equals("apoc_ark:tatami")) {
                    at=at.above();
                    v=floor(room,at);
                }
                if (v==null || v.distanceToSqr(p.position())<1.18 || occupied(f.pos,v,room)) continue;
                var ray=new net.minecraft.world.level.ClipContext(v.add(0,1.22,0),f.pos.getCenter(),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,c);
                var hit=c.level().clip(ray);
                if (hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS && !hit.getBlockPos().equals(f.pos)
                        && !f.equals(focus(c.level(),hit.getBlockPos(),true))) continue;
                double rank=base+(d==f.front?6:0)-(ahead-1)*5-Math.sqrt(c.distanceToSqr(v))
                        -Math.sqrt(p.distanceToSqr(v))*(bond.confides()?.21:.07);
                if (best==null || best.score<rank) best=new Plan(f,v,at,null,rank);
            }
        }
        return best;
    }

    /** Validate every path node, not just the destination, before handing it to vanilla navigation. */
    static boolean navigate(CompanionEntity c,BoundingBox room,Vec3 to) {
        var path=c.getNavigation().createPath(BlockPos.containing(to),0);
        if (path==null || !path.canReach()) return false;
        for(int i=0;i<path.getNodeCount();i++)
            if (!room.isInside(path.getNode(i).asBlockPos())) return false;
        return c.getNavigation().moveTo(path,.94);
    }

    public static boolean point(ServerPlayer p, BlockPos pos,long now) {
        if (pos==null || !Squads.orders(p).downtime().relaxed()) return false;
        var f=focus(p.level(),pos,true);
        if (f==null || f.type.action==Pose.SOFA) return false;
        var room=LivingRoom.of(p);
        if (room==null || !room.isInside(pos) || !room.isInside(f.pos)) return false;
        var selected=Squads.orders(p).selected();
        var people=Squads.recipients(p).stream().filter(CompanionEntity.class::isInstance).map(CompanionEntity.class::cast)
                .filter(h->selected==null || selected.equals(h.getUUID()))
                .filter(h->room.isInside(h.blockPosition()) && h.together().sofa().ready(p,now)
                        && (!h.together().engaged() || h.together().sofa().active()))
                .sorted(Comparator.comparingDouble(h->h.distanceToSqr(pos.getCenter()))).toList();
        for(var h:people) {
            var r=h.together().room();
            if (r.active() && r.plan.focus.equals(f)) { r.stop(now,200); return true; }
            var proposal=r.plan(p,room,f,Hires.of(p.server).bond(p.getUUID(),h.getUUID()),now,true);
            if(proposal!=null && r.take(p,room,proposal,now,true)) return true;
        }
        p.displayClientMessage(Component.translatable("apoc_companion.room.blocked"),true);
        return true;
    }

    private boolean take(ServerPlayer owner,BoundingBox room,Plan proposal,long now,boolean marked) {
        if (proposal.cushion!=null) {
            if (c.distanceToSqr(proposal.spot)>144) return false;
            if (!c.together().sofa().rest(owner,proposal.cushion,now)) return false;
            previous=proposal.focus.pos;
            next=now+600;
            return true;
        }
        if (!PlayerActionEvent.allowed(owner,ApocCompanion.id("room_activity"))) return false;
        if (c.together().sofa().active()) c.together().sofa().leave(now);
        if (active()) stop(now,0);
        bounds=room;
        plan=proposal;
        directed=marked;
        failures=0;
        atRest=0;
        nextPath=now;
        aisle.reset();
        until=now+210+(long)(c.distanceToSqr(proposal.spot)/3);
        return true;
    }

    boolean tick(ServerPlayer owner,long now) {
        var rider=owner.isPassenger()?Sofa.rider(owner):null;
        if (rider==null) noticed=null;
        else if (!rider.pos().equals(noticed)) {
            noticed=rider.pos();
            firstSeen=now;
            if (active() && !directed) stop(now,20);
        }
        // She must have time to notice her seated owner before committing to a distant activity.
        if (rider!=null && now-firstSeen<115 && !active())return false;
        if (active()) {
            if (!bounds.isInside(owner.blockPosition()) || !bounds.isInside(c.blockPosition()) || now>=until
                    || c.together().sofa().active() || !c.together().sofa().ready(owner,now)
                    || !plan.focus.present(c.level()) || now%20==0 && (!inRoom(owner,c,plan.at) || floor(bounds,plan.at)==null)
                    || arrived() && c.distanceToSqr(plan.spot)>.81) {
                stop(now,35);
                return false;
            }
            return true;
        }
        if (now<next || (now+c.getId())%15!=0 || !c.relaxed()
                || !c.level().dimension().location().toString().equals("apoc_ark:cabins")
                || !c.together().sofa().ready(owner,now)) return false;
        next=now+75+c.getRandom().nextInt(35);
        var room=LivingRoom.of(owner);
        if(room==null || !room.isInside(c.blockPosition()))return false;
        var b=Hires.of(owner.server).bond(owner.getUUID(),c.getUUID());
        if (c.together().music().idle(owner,room,b,now)) return true;
        List<Plan> choices=new ArrayList<>();
        int feet=c.blockPosition().getY();
        var min=new BlockPos(room.minX(),Math.max(room.minY(),feet-1),room.minZ());
        var max=new BlockPos(room.maxX(),Math.min(room.maxY(),feet+3),room.maxZ());
        for (var at:BlockPos.betweenClosed(min,max)) {
            var f=focus(c.level(),at,false);
            if (f==null) continue;
            var candidate=plan(owner,room,f,b,now,false);
            if(candidate!=null)choices.add(candidate);
        }
        failed=null;
        choices.sort(Comparator.comparingDouble(Plan::score).reversed());
        for (var proposal:choices) if(take(owner,room,proposal,now,false))return true;
        // Even an unfurnished room has quiet corners. Keep a clear lane down the middle to the lift.
        for (int i=0;i<16;i++) {
            int x=room.minX()+c.getRandom().nextInt(room.getXSpan());
            int z=room.minZ()+c.getRandom().nextInt(room.getZSpan());
            if (Math.abs(x-room.getCenter().getX())<=1 && z>=room.getCenter().getZ()) continue;
            var pos=new BlockPos(x,feet,z);
            var at=floor(room,pos);
            if (at==null || !c.level().getBlockState(pos).isAir() || at.distanceToSqr(owner.position())<3
                    || c.distanceToSqr(at)<3 || occupied(pos,at,room))continue;
            var direction=Direction.fromYRot(Mth.wrapDegrees((float)Math.toDegrees(
                    Math.atan2(x-room.getCenter().getX(),room.getCenter().getZ()-z))));
            var proposal=new Plan(new Focus(Piece.OPEN,pos,direction),at,pos,null,0);
            if(take(owner,room,proposal,now,false))return true;
        }
        return false;
    }

    public boolean approach(long now) {
        if (!active()) return false;
        if (!(c.getOwner() instanceof ServerPlayer owner) || !c.together().sofa().ready(owner,now)
                || !bounds.isInside(owner.blockPosition()) || !bounds.isInside(c.blockPosition())) {
            stop(now,40);return false;
        }
        var spot=plan.spot;
        c.setGun(Doing.Gun.LOWERED);
        c.setLean(Doing.Lean.NONE);
        c.setStance(Doing.Stance.STAND);
        c.setSprinting(false);
        double distance=c.distanceToSqr(spot);
        if (distance>.19 && !arrived()) {
            if (aisle.move(c,bounds,spot,now)) return true;
            var here=c.position();
            if (distance<3 && Math.abs(spot.y-here.y)<.66 && c.level().noCollision(c,c.getBoundingBox()
                    .expandTowards(spot.subtract(here)).deflate(.04))) {
                c.getNavigation().stop();
                c.getMoveControl().setWantedPosition(spot.x,spot.y,spot.z,Body.modifier(.095));
            } else if (now>=nextPath) {
                if (!navigate(c,bounds,spot) && ++failures>=3) {
                    failed=plan.focus.pos; stop(now,10); return false;
                }
                nextPath=now+16;
            }
            return true;
        }
        c.getNavigation().stop();
        if (!arrived()) {
            atRest=now;
            previous=plan.focus.pos;
            until=now+300+c.getRandom().nextInt(601);
            c.setTogether(plan.focus.type.action);
            c.setReaction(Together.stamp(now,plan.focus.type.action,Closeness.Reply.NONE));
            if (directed && !Squads.orders(owner).engagement().quiet()) {
                owner.displayClientMessage(Component.translatable("apoc_companion.room."+Closeness.of(c.character().getPath()).key()),true);
            }
        }
        var focusAt=plan.focus.type==Piece.OPEN ? plan.spot.add(Vec3.atLowerCornerOf(plan.focus.front.getNormal()).scale(3)).add(0,1.25,0)
                :plan.focus.pos.getCenter();
        var target=focusAt;
        var gaze=owner.getEyePosition().subtract(c.getEyePosition());
        if (gaze.lengthSqr()<8 && owner.getLookAngle().dot(gaze.normalize())<-.9 && (now-atRest)%140<40)
            target=owner.getEyePosition();
        c.getLookControl().setLookAt(target.x,target.y,target.z,18,18);
        var diff=focusAt.subtract(c.position());
        float yaw=(float)Math.toDegrees(Math.atan2(-diff.x,diff.z));
        c.setYRot(Mth.rotLerp(.28f,c.getYRot(),yaw));
        c.setYBodyRot(c.getYRot());
        return true;
    }

    Face expression(long now) {
        if (!arrived()) return null;
        var style=Closeness.of(c.character().getPath());
        if(now-atRest<32) return style.first;
        return switch(plan.focus.type.action) {
            case WARM -> Face.SLEEPY;
            case LISTEN -> style.pleased;
            case READ, NOTES -> Face.LISTEN;
            default -> Face.CONTENT;
        };
    }

    public void stop(long now,int cooldown) {
        next=now+cooldown;
        if (!active()) return;
        c.getNavigation().stop();
        if (c.togetherPose()==plan.focus.type.action) {
            c.setReaction(0);
            c.setTogether(Pose.NONE);
        }
        aisle.reset();
        plan=null;
        atRest=0;
        bounds=null;
    }
}
