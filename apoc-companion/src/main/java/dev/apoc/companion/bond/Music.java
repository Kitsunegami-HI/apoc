package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Body;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.compat.ark.pending.LivingRoom;
import dev.apoc.companion.compat.starbloom_orchestra.Orchestra;
import dev.apoc.companion.compat.starbloom_orchestra.Orchestra.Station;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.MedicalApi;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A temporary music order. Never store a chair in the roster, or take the player's instrument or score. */
public final class Music {
    private final CompanionEntity c;
    private final Aisle aisle=new Aisle();
    private Station station;
    private BoundingBox room;
    private Vec3 approach;
    private long deadline, nextPath, cooldown, soloStart, sounded, nextTry;
    private boolean mounted, spontaneous;
    private net.minecraft.world.entity.Entity mount;
    private Band.Beat accompaniment;
    private Object playingWith;
    private long togetherSince, lastShared;
    private boolean remembered;

    void share(ServerPlayer p,Object performance,long now) {
        if (now-lastShared>6 || !performance.equals(playingWith)) {
            playingWith=performance;
            togetherSince=now;
            remembered=false;
        }
        lastShared=now;
        if (!remembered && now-togetherSince>=160) {
            remembered=true;
            c.rapport().record(p,Bond.Event.MUSIC);
        }
    }
    void pause() { playingWith=null; }

    Music(CompanionEntity c) { this.c=c; }
    public boolean active() { return station!=null; }
    public Vec3 destination() { return active() ? approach : c.position(); }
    public boolean seated() { return mounted && active() && c.isPassenger(); }
    public boolean recentlyPlayed(long now) { return mounted && sounded>0 && now-sounded<32; }
    public Face face(long now) {
        return now-sounded<13 && sounded>0 ? (now%64<16?Closeness.of(c.character().getPath()).pleased:Face.FOCUS) : Face.CONTENT;
    }
    private Repertoire style() { return Repertoire.of(Closeness.of(c.character().getPath())); }
    private static void tell(ServerPlayer p,String key,Object... args) {
        p.displayClientMessage(Component.translatable("apoc_companion.music."+key,args),true);
    }
    private void line(ServerPlayer p,String key) {
        var role=Closeness.of(c.character().getPath());
        if (role!=Closeness.OTHER && !Squads.orders(p).engagement().quiet())
            tell(p,"says",c.getDisplayName(),Component.translatable("apoc_companion.music."+role.key()+"."+key));
    }

    private boolean ready(ServerPlayer p,long now) {
        var orders=Squads.orders(p);
        var id=c.getUUID();
        if (c.reserve() || c.level()!=p.level() || !p.getUUID().equals(c.getOwnerUUID()) || !p.isAlive() || p.isSpectator() || p.isSleeping()
                || p.hurtTime>0 || Aiming.aiming(p) || !orders.downtime().relaxed() || orders.engagement().quiet()
                || !Duty.on(c) || !Duty.free(c) || !c.isAlive() || c.limp() || c.downed() || !c.calm() || c.hurtTime>0
                || c.isVehicle() || c.isPassenger()!=mounted || !c.meal().isEmpty() || c.isInWater() || c.body().tending()
                || orders.standing(id).kind()!=OrderKind.FOLLOW || orders.bed(id)!=null || orders.help(id)!=null
                || orders.supplies().going(id) || orders.downtime().place(p,id,now)!=null) return false;
        var med=MedicalApi.get();
        if (med.isDowned(p) || med.isHeld(p) || med.isOut(p) || med.tended(p) || med.tended(c) || med.isHeld(c)) return false;
        var brain=SquadBrains.of(c);
        var job=c.body().job().kind();
        return brain!=null && brain.quietFor(c,now) && (job==Job.Kind.FORMATION || job==Job.Kind.STAY || job==Job.Kind.SOCIAL);
    }

    private static boolean inside(BoundingBox box,Station s) {
        return box==null || box.isInside(s.seat()) && box.isInside(s.source()) && box.isInside(BlockPos.containing(s.feet().add(0,.25,0)));
    }

    public static boolean point(ServerPlayer p,BlockPos pos,long now) {
        if (!Orchestra.loaded() || pos==null || !p.level().hasChunkAt(pos) || !Squads.orders(p).downtime().relaxed()) return false;
        var block=BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(pos).getBlock());
        if (!block.getNamespace().equals("starbloom_orchestra")) return false;
        var place=Orchestra.find(p.level(),pos);
        if (place==null) {
            if (!block.getPath().contains("piano") && !block.getPath().contains("organ") && !block.getPath().contains("harp")
                    && !block.getPath().contains("celesta") && !block.getPath().contains("timpani")
                    && !block.getPath().contains("harpsichord") && !block.getPath().contains("stand")) return false;
            tell(p,"needs_bench");
            return true;
        }
        if (p.distanceToSqr(place.feet())>24*24) { tell(p,"far");return true; }
        var orders=Squads.orders(p);
        var room=LivingRoom.of(p);
        if (room==null && p.level().dimension().location().toString().equals("apoc_ark:cabins") || !inside(room,place)) {
            tell(p,"room");return true;
        }
        var people=Squads.recipients(p).stream().filter(CompanionEntity.class::isInstance)
                .map(CompanionEntity.class::cast).filter(h->p.getUUID().equals(h.getOwnerUUID()))
                .map(h->h.together().music()).toList();
        for (var musician:people) if (place.conflicts(musician.station)) {
            if (orders.selected()!=null && !orders.selected().equals(musician.c.getUUID())) {tell(p,"busy");return true;}
            if (p.isShiftKeyDown()) {
                if (musician.seated() && musician.ready(p,now) && place.solo(p.serverLevel())
                        && PlayerActionEvent.allowed(p,ApocCompanion.id("music_order"))) {
                    musician.soloStart=now+6;
                    musician.spontaneous=false;
                    musician.deadline=now+6000;
                    musician.line(p,"solo");
                } else tell(p,"reserved");
            } else {
                musician.stop(now);
                tell(p,"leave",musician.c.getDisplayName());
            }
            return true;
        }
        if (orders.engagement().quiet()) {tell(p,"quiet");return true;}
        if (place.taken(p.level())) {tell(p,"busy");return true;}
        var candidates=people.stream().filter(m->orders.selected()==null || orders.selected().equals(m.c.getUUID()))
                .filter(m->(!m.c.together().engaged() || m.c.together().sofa().active() || orders.selected()!=null && m.active())
                        && (room==null || room.isInside(m.seated()?m.station.seat():m.c.blockPosition()))
                        && m.c.distanceToSqr(place.feet())<=24*24 && m.ready(p,now))
                .sorted(Comparator.comparingDouble(m->m.c.distanceToSqr(place.feet())-48*m.style().preference(place.kind()))).toList();
        for (var m:candidates) if (m.take(p,place,room,now,false)) {
            tell(p,"go",m.c.getDisplayName());
            return true;
        }
        tell(p,"blocked");
        return true;
    }

    private boolean reserved(Station place) {
        if (place.taken(c.level())) return true;
        for (var other:c.level().getEntitiesOfClass(CompanionEntity.class,new AABB(place.seat()).inflate(28),
                e->e!=c && e.isAlive())) if (place.conflicts(other.together().music().station)) return true;
        return false;
    }

    /** Try an actual floor tile, including the side of a long bench, with a clear final step. */
    private Vec3 entry(Station s,BoundingBox box) {
        var l=c.level();
        int y=s.seat().getY();
        var base=BlockPos.containing(s.feet().x,y,s.feet().z);
        Vec3 best=null;
        double cost=Double.MAX_VALUE;
        for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
            var at=base.offset(x,0,z);
            if (!l.hasChunkAt(at) || box!=null && !box.isInside(at) || !l.getFluidState(at).isEmpty()) continue;
            var v=Vec3.atBottomCenterOf(at);
            var shape=l.getBlockState(at).getCollisionShape(l,at);
            if (!shape.isEmpty()) {
                double height=shape.max(Direction.Axis.Y);
                if (height>.55) continue;
                v=v.add(0,height,0);
            } else if (!l.getBlockState(at.below()).isFaceSturdy(l,at.below(),Direction.UP)) continue;
            var body=c.getType().getDimensions().makeBoundingBox(v).deflate(.025);
            if (v.distanceToSqr(s.feet())>2.35 || !l.noCollision(c,body)
                    || !l.getEntitiesOfClass(LivingEntity.class,body,e->e!=c && e.isAlive() && !e.isSpectator()).isEmpty())continue;
            double weight=v.distanceToSqr(c.position())+v.distanceToSqr(s.feet())*3;
            if (weight<cost && clear(s,v)) {cost=weight; best=v;}
        }
        return best;
    }

    private boolean clear(Station place,Vec3 from) {
        var delta=place.feet().subtract(from);
        if (Math.abs(delta.y)>.85 || delta.horizontalDistanceSqr()>3.4) return false;
        // Clear the seat cushion but never mount through a wall.
        var fromChest=from.add(0,1.03,0);
        var toChest=place.feet().add(0,1.12,0);
        var ray=c.level().clip(new net.minecraft.world.level.ClipContext(fromChest,toChest,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,c));
        if (ray.getType()==net.minecraft.world.phys.HitResult.Type.MISS) return true;
        // The cello stool is part of its own solid block. Do not treat it as a wall.
        return place.equals(Orchestra.find(c.level(),ray.getBlockPos()));
    }

    private boolean take(ServerPlayer p,Station place,BoundingBox box,long now,boolean auto) {
        if (reserved(place) || !inside(box,place)) return false;
        var entrance=entry(place,box);
        if (entrance==null || !PlayerActionEvent.allowed(p,ApocCompanion.id("music_order"))) return false;
        if (active()) stop(now);
        if (c.together().sofa().active()) c.together().sofa().leave(now);
        c.together().room().stop(now,80);
        station=place;
        approach=entrance;
        room=box;
        spontaneous=auto;
        nextPath=now;
        deadline=now+300;
        aisle.reset();
        return true;
    }

    /** Called on a room decision, never once per tick. Don't call a second solo over the first. */
    boolean idle(ServerPlayer p,BoundingBox box,Bond b,long now) {
        if (!Orchestra.loaded() || now<cooldown || now<nextTry || b.mood(now)<-2 || !ready(p,now)
                || p.isPassenger() || p.isUsingItem() || !p.onGround() || p.getDeltaMovement().horizontalDistanceSqr()>.01) return false;
        nextTry=now+160;
        if (c.getRandom().nextInt(100)>=Math.clamp(55+b.mood(now)*2+b.affection()/4,35,90)) return false;
        var level=p.serverLevel();
        for (var other:level.getEntitiesOfClass(CompanionEntity.class,AABB.of(box))) {
            if (other.together().music().active()) return false;
        }
        Station choice=null;
        double score=Double.NEGATIVE_INFINITY;
        // Only look through block entities in loaded chunks of the owner's room.
        for(int i=box.minX()>>4;i<=box.maxX()>>4;i++) for(int j=box.minZ()>>4;j<=box.maxZ()>>4;j++) {
            var chunk=level.getChunkSource().getChunkNow(i,j);
            if (chunk==null) continue;
            for (var at:chunk.getBlockEntities().keySet()) {
                if (!box.isInside(at) || Math.abs(at.getY()-c.getY())>1) continue;
                var s=Orchestra.find(level,at);
                if (s==null || !inside(box,s) || !s.solo(level) || s.taken(level)) continue;
                int liking=style().preference(s.kind());
                double rank=liking*3-Math.sqrt(c.distanceToSqr(s.feet()));
                if (liking>0 && rank>score && entry(s,box)!=null) {choice=s;score=rank;}
            }
        }
        return choice!=null && take(p,choice,box,now,true);
    }

    public boolean approach(long now) {
        if (mounted) return true;
        if (station==null || !(c.getOwner() instanceof ServerPlayer p) || !ready(p,now)) {stop(now);return false;}
        c.setGun(Doing.Gun.LOWERED);
        c.setLean(Doing.Lean.NONE);
        c.setSprinting(false);
        c.setStance(Doing.Stance.STAND);
        double distance=c.distanceToSqr(approach);
        if ((distance<.29 || c.distanceToSqr(station.feet())<2.46) && c.distanceToSqr(station.feet())<=4 && clear(station,c.position())) {
            c.getNavigation().stop();
            if (!station.take(c)) {stop(now);return false;}
            mounted=true;
            mount=c.getVehicle();
            if (mount!=null) c.getPersistentData().putUUID("apoc_companion:music_seat",mount.getUUID());
            c.setYRot(station.facing().toYRot());
            c.yBodyRot=c.yHeadRot=c.getYRot();
            deadline=now+(spontaneous?style().beat()*64+60:6000);
            soloStart=spontaneous?now+18:0;
            line(p,spontaneous?"solo":"ready");
            return true;
        }
        if (room!=null && aisle.move(c,room,approach,now)) return true;
        if (distance<3 && c.level().noCollision(c,c.getBoundingBox().expandTowards(approach.subtract(c.position())).deflate(.04))) {
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(approach.x,approach.y,approach.z,Body.modifier(.11));
        } else if (now>=nextPath) {
            boolean ok=room!=null?RoomTime.navigate(c,room,approach):c.getNavigation().moveTo(approach.x,approach.y,approach.z,.97);
            if (!ok && (distance>4 || deadline-now<150)) {
                var alternative=entry(station,room);
                if (alternative!=null) approach=alternative;
            }
            nextPath=now+12;
        }
        return true;
    }

    boolean backing(Band.Beat beat,long now) {
        return beat!=null && beat.equals(accompaniment) && seated() && sounded!=0 && now-sounded<32;
    }

    boolean tick(ServerPlayer p,long now) {
        if (!active()) return false;
        var l=p.serverLevel();
        if (now>=deadline && !mounted && !spontaneous) tell(p,"blocked");
        if (now>=deadline || !ready(p,now) || c.distanceToSqr(p)>32*32 || p.distanceToSqr(station.feet())>32*32
                || room!=null && (!room.isInside(mounted?station.seat():c.blockPosition()) || !room.isInside(p.isPassenger() && Orchestra.source(p)!=null
                        ? p.getVehicle().blockPosition() : p.blockPosition())
                || now%20==0 && !room.equals(LivingRoom.of(p)))
                || !l.hasChunkAt(station.source()) || !l.hasChunkAt(station.seat())
                || mounted && (mount!=c.getVehicle() || !station.source().equals(Orchestra.source(c)))
                || now%5==0 && !station.equals(Orchestra.find(l,station.seat()))) {
            stop(now);return false;
        }
        if (!mounted) return true;
        if (station.kind().isEmpty()) return true;
        if (!station.solo(l) && !station.backing(p)) {
            soloStart=0;
            accompaniment=null;
            if (Orchestra.ensemble(c)!=null) {
                sounded=now;
                deadline=Math.max(deadline,now+200);
            }
            return true;
        }
        var beat=Band.rhythm(p,now);
        if (beat!=null) {
            if (!beat.equals(accompaniment)) sounded=0;
            accompaniment=beat;
            soloStart=0;
            deadline=Math.max(deadline,now+200);
        } else accompaniment=null;
        if (beat==null && soloStart==0) return true;
        long elapsed=now-(beat==null?soloStart:beat.start());
        if (beat==null && elapsed>=style().beat()*64L) {
            soloStart=0;
            line(p,"end");
            return true;
        }
        var note=style().note(station.kind(),elapsed,beat==null?-1:beat.key());
        if (note!=null && Orchestra.note(c,beat==null?null:p,note.pitch(),note.strength(),note.ms())) sounded=now;
        return true;
    }

    // A rider and the vehicle may be saved together, but the music order is deliberately transient.
    void recover() {
        if (active() || !c.getPersistentData().hasUUID("apoc_companion:music_seat")) return;
        if (c.isPassenger() && c.getVehicle().getUUID().equals(c.getPersistentData().getUUID("apoc_companion:music_seat")))
            c.stopRiding();
        c.getPersistentData().remove("apoc_companion:music_seat");
    }

    public void stop(long now) {
        if (!active()) return;
        station=null;
        aisle.reset();
        if (mounted && c.isPassenger() && c.getVehicle()==mount) c.stopRiding();
        c.getPersistentData().remove("apoc_companion:music_seat");
        mount=null;
        pause();
        if (!mounted) c.getNavigation().stop();
        mounted=spontaneous=false;
        accompaniment=null;
        soloStart=sounded=0;
        cooldown=now+2400;
        room=null;
        c.together().room().stop(now,60);
    }
}
