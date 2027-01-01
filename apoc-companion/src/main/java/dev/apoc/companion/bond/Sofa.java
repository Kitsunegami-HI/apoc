package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.MedicalApi;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An unpersisted reservation on one cushion. The real passenger always has priority. */
public final class Sofa {
    private static final String SETTEE = "apoc_ark:settee";
    private static final String WINDOW = "apoc_ark:window_seat";
    private static final String PART = "apoc_ark:furniture_part";
    private static final String SEAT = "apoc_ark:watch_seat";
    private static final double HEIGHT = 9 / 16.0;
    private final CompanionEntity her;
    private final Aisle aisle=new Aisle();
    private Cushion seat;
    private BlockPos observed;
    private long until, nextPath, since, retry;
    private boolean sharing, ownTime;
    private net.minecraft.world.level.levelgen.structure.BoundingBox home;
    private int wait;

    Sofa(CompanionEntity her) { this.her = her; }
    public boolean active() { return seat != null; }
    boolean independent() { return ownTime && !sharing; }
    public boolean seated() { return active() && her.togetherPose() == Pose.SOFA; }

    /** A three-cell window seat has two possible neighbours when sitting in the middle. */
    public record Cushion(BlockPos pos, BlockPos other, Direction front, BlockPos middle) {
        public Cushion(BlockPos pos, BlockPos other, Direction front) { this(pos,other,front,null); }
        public boolean window() { return middle!=null; }
        public Cushion beside() { return new Cushion(other,pos,front,middle); }
        public int side() { return pos.relative(front.getClockWise()).equals(other) ? 1 : -1; }
        public boolean samePlace(Cushion b) {
            return b!=null && front==b.front && pos.equals(b.pos) && (window()
                    ? middle.equals(b.middle) : !b.window() && other.equals(b.other));
        }
        public boolean nextTo(Cushion b) {
            return b!=null && pos.distManhattan(b.pos)==1 && front==b.front
                    && (window()?middle.equals(b.middle):!b.window() && other.equals(b.pos));
        }
        public Cushion across() {
            if (!pos.equals(middle)) return null;
            return new Cushion(pos,pos.relative(side()>0 ? front.getCounterClockWise() : front.getClockWise()),front,middle);
        }
        Vec3 feet() { return Vec3.atBottomCenterOf(pos).add(front.getStepX() * .115, HEIGHT, front.getStepZ() * .115); }
        Vec3 entry() { return Vec3.atBottomCenterOf(pos.relative(front)); }
    }

    static int cell(BlockState s) {
        var key=s.getBlock().getStateDefinition().getProperty("cell");
        return key!=null && s.getValue(key) instanceof Integer i ? i : -1;
    }

    private static boolean matches(Level level, BlockPos at, Direction front, String block, int index) {
        if (!level.hasChunkAt(at)) return false;
        var s=level.getBlockState(at);
        var face=HorizontalDirectionalBlock.FACING;
        return s.hasProperty(face) && s.getValue(face)==front && (index<0 || cell(s)==index)
                && BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(block);
    }

    public static Cushion at(Level level, BlockPos pos) {
        if (pos==null || !level.hasChunkAt(pos)) return null;
        var s=level.getBlockState(pos);
        var facing=HorizontalDirectionalBlock.FACING;
        if (!s.hasProperty(facing)) return null;
        var front=s.getValue(facing);
        var id=BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        int piece=PART.equals(id)?cell(s):-1;
        if (WINDOW.equals(id) || piece==18 || piece==20) {
            var right=front.getClockWise();
            var root=pos.relative(right,piece==18?1:piece==20?-1:0).immutable();
            if (!matches(level,root,front,WINDOW,-1) || !matches(level,root.relative(right,-1),front,PART,18)
                    || !matches(level,root.relative(right),front,PART,20)) return null;
            return new Cushion(pos.immutable(),pos.equals(root)?root.relative(right):root,front,root);
        }
        boolean root=SETTEE.equals(id);
        if (!root && piece!=33) return null;
        var other=pos.relative(root?front.getCounterClockWise():front.getClockWise());
        if (!matches(level,other,front,root?PART:SETTEE,root?33:-1)) return null;
        return new Cushion(pos.immutable(),other,front);
    }

    public static Cushion rider(Player p) {
        var e = p.getVehicle();
        return e != null && SEAT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())
                ? at(p.level(), e.blockPosition()) : null;
    }

    public static boolean neighbours(Player p, CompanionEntity c) {
        if (c.togetherPose() != Pose.SOFA || p.level() != c.level() || !p.getUUID().equals(c.getOwnerUUID())) return false;
        var own = rider(p);
        var hers=at(c.level(),c.blockPosition());
        return own!=null && own.nextTo(hers) && c.distanceToSqr(hers.feet()) < .10;
    }

    public static boolean windowPair(Player p, CompanionEntity c) {
        var place=rider(p);
        return place!=null && place.window() && neighbours(p,c);
    }

    boolean clear(Cushion place) {
        Level level = her.level();
        var feet = place.feet();
        var box = her.getType().getDimensions().makeBoundingBox(feet).deflate(.002);
        if (!level.noCollision(her, box) || level.getBlockCollisions(her,
                new AABB(feet.x-.28, feet.y+.5, feet.z-.28, feet.x+.28, feet.y+1.63, feet.z+.28)).iterator().hasNext()) return false;
        if (!level.getEntitiesOfClass(Player.class, new AABB(place.pos).inflate(.4),
                p -> p.getVehicle() != null && p.getVehicle().blockPosition().equals(place.pos)).isEmpty()) return false;
        return level.getEntitiesOfClass(CompanionEntity.class, new AABB(place.pos).inflate(16),
                c -> c != her && place.samePlace(c.together().sofa().seat)).isEmpty();
    }

    boolean ready(ServerPlayer p, long now) {
        if (her.reserve() || p.level() != her.level() || !p.getUUID().equals(her.getOwnerUUID()) || !her.relaxed() || !her.calm()
                || !p.isAlive() || p.isSpectator() || p.isSleeping() || p.isVehicle() || p.hurtTime > 0 || p.isUsingItem()
                || p.isPassenger() && rider(p) == null || Aiming.aiming(p) || !Duty.on(her) || !Duty.free(her)
                || !her.isAlive() || her.limp() || her.downed() || her.hurtTime > 0 || her.isPassenger() || her.isVehicle()
                || her.body().tending() || !her.meal().isEmpty() || her.isInWater() || p.distanceToSqr(her) > 144 && !ownTime && !her.together().room().active()
                && !RoomTime.inRoom(p,her,her.blockPosition())) return false;
        var med = MedicalApi.get();
        if (med.tended(her) || med.isHeld(her) || med.isHeld(p) || med.isDowned(p) || med.isOut(p) || med.tended(p)) return false;
        var orders = Squads.orders(p);
        UUID id = her.getUUID();
        var brain = SquadBrains.of(her);
        var job = her.body().job().kind();
        return orders.downtime().relaxed() && orders.standing(id).kind() == OrderKind.FOLLOW
                && orders.bed(id) == null && orders.help(id) == null && !orders.supplies().going(id)
                && orders.downtime().place(p,id,now) == null && brain != null && brain.quietFor(her, now)
                && (job == Job.Kind.FORMATION || job == Job.Kind.STAY || job == Job.Kind.SOCIAL);
    }

    private void say(ServerPlayer owner, String action) {
        if (Squads.orders(owner).engagement().quiet()) return;
        var key = Closeness.of(her.character().getPath()).key();
        owner.displayClientMessage(Component.translatable("apoc_companion.together.says",her.getDisplayName(),
                Component.translatable("apoc_companion.sofa." + key + "." + action)),true);
    }

    public static boolean point(ServerPlayer p, BlockPos pos, long now) {
        var orders = Squads.orders(p);
        if (!orders.downtime().relaxed()) return false;
        var place = at(p.level(), pos);
        if (place == null || p.distanceToSqr(place.feet()) > 100) return false;
        var own = rider(p);
        var target = place.samePlace(own) ? place.beside() : place;
        if (place.window() && dev.apoc.companion.compat.ark.pending.LivingRoom.of(p)==null) {
            p.displayClientMessage(Component.translatable("apoc_companion.room.owner"),true);
            return true;
        }
        var selected = orders.selected();
        var candidate = Squads.recipients(p).stream().filter(CompanionEntity.class::isInstance)
                .map(CompanionEntity.class::cast).filter(c -> selected == null || selected.equals(c.getUUID()))
                .map(c -> c.together().sofa()).filter(s -> !s.her.together().engaged() || s.active())
                .filter(s -> s.ready(p,now) && s.her.distanceToSqr(target.feet()) < 144)
                .min(Comparator.comparingDouble(s -> target.samePlace(s.seat) ? -1 : s.her.distanceToSqr(target.feet()))).orElse(null);
        if (candidate != null && target.samePlace(candidate.seat)) candidate.leave(now);
        else if (candidate == null || !candidate.start(p,place.samePlace(own) ? candidate.adjacent(own) : target,now))
            p.displayClientMessage(Component.translatable("apoc_companion.sofa.wait"),true);
        return true;
    }

    boolean rest(ServerPlayer p,Cushion place,long now) {
        if (!start(p,place,now)) return false;
        ownTime=true;
        home=dev.apoc.companion.compat.ark.pending.LivingRoom.of(p);
        return true;
    }

    private Cushion adjacent(Cushion own) {
        var first=own.beside();
        var second=own.across();
        if (second==null) return first;
        var alternate=second.beside();
        if (!clear(first) || her.distanceToSqr(alternate.entry())<her.distanceToSqr(first.entry()) && clear(alternate)) return alternate;
        return first;
    }

    private boolean start(ServerPlayer p, Cushion place, long now) {
        if (place.window() && !RoomTime.inRoom(p,her,place.pos)) return false;
        if (!clear(place) || !PlayerActionEvent.allowed(p, ApocCompanion.id("sit_beside"))) return false;
        if (active()) leave(now);
        her.together().room().stop(now,40);
        aisle.reset();
        seat = place;
        home = place.window()?dev.apoc.companion.compat.ark.pending.LivingRoom.of(p):null;
        ownTime=false;
        until = now + 180;
        nextPath = now;
        sharing = false;
        return true;
    }

    /** Observe one uninterrupted rest. A selection is a preference, not a squad-wide summons. */
    boolean tick(ServerPlayer owner, long now) {
        if (active()) {
            if (now >= until || !seat.samePlace(at(her.level(),seat.pos)) || !ready(owner,now)
                    || !ownTime && owner.distanceToSqr(seat.feet()) > 100 || her.distanceToSqr(seat.feet()) > 196
                    || home!=null && (!home.isInside(owner.blockPosition()) || !home.isInside(her.blockPosition())
                    || now%20==0 && !RoomTime.inRoom(owner,her,seat.pos))
                    || seated() && her.distanceToSqr(seat.feet()) > .36) {
                leave(now);
                return false;
            }
            var own=rider(owner);
            if (ownTime && own!=null && !seat.nextTo(own) && !seat.samePlace(own)) {
                leave(now);
                retry=now;
                return false;
            }
            if (!clear(seat)) {
                boolean taken=seat.samePlace(own);
                leave(now);
                if (!taken || !start(owner,adjacent(own),now)) return false;
            }
            if (seated()) {
                boolean near = neighbours(owner,her);
                if (near && (!sharing || !seat.other.equals(own.pos))) {
                    seat=new Cushion(seat.pos,own.pos,seat.front,seat.middle);
                    ownTime=false;
                    say(owner, seat.window()?"window":"together");
                    since = now;
                    stamp(owner,now,true);
                    until = now + 2400;
                }
                if (sharing && !near) { leave(now); return false; }
                sharing = near;
            }
            return true;
        }
        if (now < retry || now % 10 != 0 || !owner.isPassenger() || !her.relaxed()) {
            if (!owner.isPassenger()) observed = null;
            return false;
        }
        var own = rider(owner);
        var orders = Squads.orders(owner);
        if (her.together().room().directed() || own == null || orders.selected() != null && !orders.selected().equals(her.getUUID())
                || orders.engagement().quiet() || !ready(owner,now) || !owner.hasLineOfSight(her)
                || her.distanceToSqr(owner)>64 || Attention.occupied(her)) { observed=null; return false; }
        var b = Hires.of(owner.server).bond(owner.getUUID(),her.getUUID());
        if ((!b.close() && !b.confides()) || b.mood(now)<-3 || b.recent(Bond.Event.HIT,now,1200)) { observed=null; return false; }
        if (!own.pos.equals(observed)) {
            observed = own.pos;
            wait = 0;
        }
        wait += 10;
        if (wait < delay(Closeness.of(her.character().getPath()),b,now)) return false;
        retry = now + 160;
        observed = null;
        return start(owner,adjacent(own),now);
    }

    static int delay(Closeness style, Bond b, long now) {
        int pause = switch (style) {
            case MAKINO_HARU -> 34;
            case SENRYOU -> 42;
            case KOTOBA -> 54;
            case HAIBARA_YUI -> 60;
            case KOSAKA_AKANE -> 67;
            case UZUKI_AKARI -> 81;
            default -> 94;
        };
        return Math.max(20, pause - Math.min(20,b.mood(now)+b.trust()/4));
    }

    private void stamp(ServerPlayer owner,long now,boolean near) {
        var bond = Hires.of(owner.server).bond(owner.getUUID(),her.getUUID());
        var reply = !near ? Closeness.Reply.NONE : bond.mood(now) >= 5 && bond.close() ? Closeness.Reply.PLAYFUL : Closeness.Reply.GENTLE;
        her.setReaction(Together.stamp(now,Pose.SOFA,reply) | (seat.side()<0 ? 256L : 0));
    }

    public Vec3 destination() { return seat==null ? her.position() : seat.feet(); }

    Face face(long now) {
        var style=Closeness.of(her.character().getPath());
        if (now-since < 38) return style.first;
        return sharing && (now-since)%185 < 65 ? style.pleased : Face.CONTENT;
    }

    public boolean approach(long now) {
        if (!active() || !(her.getOwner() instanceof ServerPlayer owner)) return false;
        if (!ready(owner,now) || now >= until || !seat.samePlace(at(her.level(),seat.pos))) { leave(now); return false; }
        var feet=seat.feet();
        her.setGun(Doing.Gun.LOWERED);
        her.setLean(Doing.Lean.NONE);
        her.setSprinting(false);
        if (!seated()) {
            her.setStance(Doing.Stance.STAND);
            Vec3 entry=seat.entry();
            Vec3 here=her.position();
            var box=her.getType().getDimensions().makeBoundingBox(feet).deflate(.005);
            boolean close=here.distanceToSqr(entry)<.55 || here.distanceToSqr(feet)<.35;
            if (!close || !her.level().noCollision(her,box.expandTowards(here.x-feet.x,0,here.z-feet.z))) {
                if (home!=null && aisle.move(her,home,entry,now)) return true;
                // The navigator accepts a nearby node, even on the wrong side of a low tea table.
                // Steer the last steps down the open aisle. Never cross a wall or a missing floor.
                var lane=her.getBoundingBox().move(0,Math.max(0,feet.y-here.y),0)
                        .expandTowards(entry.x-here.x,0,entry.z-here.z).deflate(.03);
                if (here.distanceToSqr(entry)<4 && Math.abs(here.y-entry.y)<.68
                        && her.level().noCollision(her,lane)
                        && her.level().getBlockState(BlockPos.containing(entry).below()).isFaceSturdy(
                                her.level(),BlockPos.containing(entry).below(),Direction.UP)) {
                    her.getNavigation().stop();
                    her.getMoveControl().setWantedPosition(entry.x,entry.y,entry.z,
                            dev.apoc.companion.body.Body.modifier(.125));
                } else if (now>=nextPath) {
                    if (home==null) her.getNavigation().moveTo(entry.x,entry.y,entry.z,1.05);
                    else RoomTime.navigate(her,home,entry);
                    nextPath=now+12;
                }
                return true;
            }
            if (!clear(seat)) return true;
            her.getNavigation().stop();
            her.setTogether(Pose.SOFA);
            since=now;
            until=now+(ownTime?440+Math.floorMod(her.getId()*61,260):900);
            stamp(owner,now,false);
            if (!ownTime && !seat.nextTo(rider(owner))) say(owner,seat.window()?"offer":"save");
        }
        her.setPos(feet.x,feet.y,feet.z);
        her.setDeltaMovement(Vec3.ZERO);
        her.setStance(Doing.Stance.SIT);
        float yaw=seat.front.toYRot();
        her.setYRot(yaw);
        her.setYBodyRot(yaw);
        her.setYHeadRot(yaw);
        her.setXRot(0);
        return true;
    }

    void leave(long now) {
        if (active()) {
            her.getNavigation().stop();
            if (seated()) {
                her.setTogether(Pose.NONE);
                her.setReaction(0);
                if (her.stance()==Doing.Stance.SIT) her.setStance(Doing.Stance.STAND);
            }
            aisle.reset();
            if (ownTime || sharing) her.together().room().stop(now,75);
            seat=null;
            home=null;
            ownTime=false;
            observed=null;
            retry=now+600;
            sharing=false;
        }
    }
}
