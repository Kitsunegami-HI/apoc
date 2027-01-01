package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.body.Body;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.MedicalApi;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Temporary invitations. Never changes the player's inventory, facing or position. */
public final class Together {
    public enum Pose {
        NONE(0, 0, 0), CRADLE(0, 0, 0), PAT(0, .65, 54), HUG(0, .45, 78),
        HAND(.74, .04, 1200), LEAN(.54, .02, 118),
        EAR(0, .69, 52), TAIL(-.035, .645, 56), OFFER(.43, 1.02, 180),
        CHEEK(0, .71, 78), CUP(0, .675, 90), NEST(.215, .502, 128),
        LINGER(.438, .317, 2400), LAP(.57, .48, 900), BRUSH(0, .72, 180), PARADE(0, 1.45, 240),
        PILLOW(0, .545, 900), RUB(0, .654, 126), CURL(.04, .709, 170), SOFA(0, 0, 0),
        READ(0, 0, 0), NOTES(0, 0, 0), LEAVES(0, 0, 0), TEA(0, 0, 0),
        LISTEN(0, 0, 0), WARM(0, 0, 0), VIEW(0, 0, 0),
        SNUG(.49, .36, 2400), DANCE(0, .885, 540);

        public final double left, forward;
        public final int duration;

        Pose(double left, double forward, int duration) {
            this.left = left;
            this.forward = forward;
            this.duration = duration;
        }

        public boolean tender() { return this == PILLOW || this == RUB || this == CURL; }
        public boolean duet() { return this == SNUG || this == DANCE; }
        public boolean company() { return duet() || tender() || this == LINGER || this == LAP || this == BRUSH || this == PARADE; }
        public boolean touch() { return this == EAR || this == TAIL; }
        public boolean closeUp() { return this == CHEEK || this == CUP || this == NEST; }
        public boolean atHome() { return ordinal()>=READ.ordinal() && ordinal()<=VIEW.ordinal(); }
        public boolean paired() { return this != NONE && this != CRADLE && this != SOFA && !atHome(); }

        public Vec3 spot(Vec3 feet, float yaw) {
            double a = Math.toRadians(yaw);
            return feet.add(left * Math.cos(a) - forward * Math.sin(a), 0,
                    left * Math.sin(a) + forward * Math.cos(a));
        }
    }

    private static final net.minecraft.resources.ResourceLocation SOCIAL = ApocCompanion.id("social_invite");
    private final CompanionEntity her;
    private Pose wanted = Pose.NONE;
    private long deadline, nextPath, joined, nextAsk, cooldown;
    private boolean moving;
    private Vec3 lastSpot;
    private int calmTicks;
    private Reply gift = Reply.NONE;
    private boolean passed;
    private long retryGift;

    /** Both automatic offers and retries use the same approach, permissions and delivery frame. */
    public void askGift(ServerPlayer p) {
        if (her.reserve()) return;
        if (!p.getUUID().equals(her.getOwnerUUID())) return;
        long now = p.level().getGameTime();
        if (!safe(p, now, true) || !her.relaxed() || now < retryGift || !beginGift(p, now))
            p.displayClientMessage(Component.translatable("apoc_companion.gift.wait"), true);
    }

    private boolean beginGift(ServerPlayer p, long now) {
        if (engaged() || Squads.orders(p).engagement().quiet() || Attention.occupied(her)) return false;
        var kind = Hires.of(p.server).gift(p, her);
        if (kind == Reply.NONE || !PlayerActionEvent.allowed(p, SOCIAL)) return false;
        gift = kind;
        wanted = Pose.OFFER;
        deadline = now + 90;
        nextPath = now;
        retryGift = now + 120;
        lastSpot = p.position();
        calmTicks = 0;
        return true;
    }

    private void handOver(ServerPlayer owner, long now) {
        if (passed || now - joined < Memento.PASS) return;
        if (owner.distanceToSqr(her) > 2.56 || !PlayerActionEvent.allowed(owner, SOCIAL)) { end(); return; }
        if (!Hires.of(owner.server).deliver(owner, her, gift)) {
            owner.displayClientMessage(Component.translatable("apoc_companion.gift.full", her.getName()), true);
            end();
            return;
        }
        passed = true;
        owner.serverLevel().playSound(null, her.getX(), her.getY(), her.getZ(),
                net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.NEUTRAL, .35f, 1.15f);
        line(owner, "apoc_companion.gift." + voice() + "." + gift.key());
    }

    private Pose proposal = Pose.NONE;
    private long touchAfter;
    private boolean opposite, counted, myTurn;
    private long lookUntil, askLookAfter;
    private long dampUntil, careAt;
    private boolean towel, offeredTowel, rested;
    private float restingYaw;
    private String care = "";
    private java.util.UUID caredBy;

    /** Recent completed care, scoped to the active owner. No scores and no saved positions. */
    public String recentCare(ServerPlayer owner) {
        long age = her.level().getGameTime() - careAt;
        return owner.getUUID().equals(caredBy) && owner.getUUID().equals(her.getOwnerUUID())
                && age >= 0 && age < 12000 ? care : "";
    }

    private void cared(ServerPlayer owner, long now) {
        rested = true;
        caredBy = owner.getUUID();
        careAt = now;
        care = wanted == Pose.LAP ? "lap" : opposite ? "tail" : towel ? "towel" : "hair";
        if (towel) dampUntil = 0;
        line(owner, "apoc_companion.care." + voice() + "." + care);
    }

    public void dryHair(ServerPlayer p) { invite(p, Pose.BRUSH, false, true); }
    private java.util.UUID dresser;
    private dev.apoc.companion.Outfit showing;

    public void changedLook() {
        if (her.reserve()) return;
        if (engaged()) end();
        dresser = her.getOwnerUUID();
        showing = her.outfit();
        lookUntil = her.level().getGameTime() + 1200;
    }

    private boolean familiarLook(ServerPlayer p) {
        var tag = her.getPersistentData().getCompound("apoc_companion:compliment");
        return tag.hasUUID("owner") && p.getUUID().equals(tag.getUUID("owner"))
                && her.outfit().serialName().equals(tag.getString("look"));
    }

    public void compliment(ServerPlayer p) {
        if (her.reserve()) return;
        long now = p.level().getGameTime();
        if (wanted != Pose.PARADE || her.togetherPose() != wanted || now >= deadline
                || !safe(p, now) || !stillWilling(p, now) || !PlayerActionEvent.allowed(p, SOCIAL)) return;
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putUUID("owner", p.getUUID());
        tag.putString("look", her.outfit().serialName());
        her.getPersistentData().put("apoc_companion:compliment", tag);
        end();
        her.setReaction(stamp(now, Pose.PARADE, Reply.RELIEF));
        line(p, "apoc_companion.together." + voice() + ".praise");
    }

    final Attention attention = new Attention();

    void sayAside(ServerPlayer p, String key) {
        if (her.distanceToSqr(p) <= 36 && p.hasLineOfSight(her))
            line(p, "apoc_companion.attention." + voice() + "." + key);
    }

    public static long stamp(long now, Pose part, Reply reply) {
        // Keep the old opposite-side marker in bit 8. Bit 9 extends the action id to five bits.
        return (now << 10) | ((part.ordinal() & 16) << 5) | ((part.ordinal() & 15) << 4) | reply.ordinal();
    }

    private static final Reply[] REPLIES = Reply.values();
    private static final Pose[] PARTS = Pose.values();
    public static Reply reply(long stamp) {
        int id = (int) (stamp & 15);
        return id < REPLIES.length ? REPLIES[id] : Reply.NONE;
    }
    public static Pose part(long stamp) {
        int id = (int) ((stamp >> 4 & 15) | (stamp >> 5 & 16));
        return id < PARTS.length ? PARTS[id] : Pose.NONE;
    }
    public static long age(long stamp, long now) { return now - (stamp >>> 10); }

    public static boolean opposite(long stamp) { return (stamp & 256) != 0; }

    public void answer(ServerPlayer player) {
        if (her.reserve()) return;
        if (!player.getUUID().equals(her.getOwnerUUID())) return;
        if (her.togetherPose() == Pose.OFFER && proposal != Pose.NONE
                && player.level().getGameTime() < deadline) invite(player, proposal, false, offeredTowel);
        else player.displayClientMessage(Component.translatable("apoc_companion.together.no_offer"), true);
    }

    private Closeness style() { return Closeness.of(her.character().getPath()); }

    private void line(ServerPlayer owner, String key) {
        if (!Speech.aside(her, key) && !Squads.orders(owner).engagement().quiet())
            owner.displayClientMessage(Component.translatable("apoc_companion.together.says",
                    her.getDisplayName(), Component.translatable(key)), true);
    }

    private void touchLine(ServerPlayer owner, Pose part, Reply reaction) {
        line(owner, "apoc_companion.touch." + voice() + (part == Pose.EAR ? ".ear." : ".tail.") + reaction.key());
    }

    private final Music music;
    public Music music() { return music; }
    private final Sofa sofa;
    public Sofa sofa() { return sofa; }
    private final RoomTime roomTime;
    public RoomTime room() { return roomTime; }
    public Together(CompanionEntity her) { this.her = her; this.sofa = new Sofa(her); this.music = new Music(her); this.roomTime = new RoomTime(her); }

    public static boolean willing(Pose pose, Bond bond, long now) {
        if (!pose.paired() || bond.mood(now) < -10) return false;
        if (pose.closeUp() || pose.company()) return readyFor(pose, bond, Closeness.OTHER, now);
        return pose == Pose.PAT || bond.close() || bond.confides();
    }

    public static boolean readyFor(Pose pose, Bond bond, Closeness style, long now) {
        if (!pose.closeUp() && !pose.company()) return willing(pose, bond, now);
        if (bond.mood(now) < -4 || bond.recent(Bond.Event.HIT, now, 1200)) return false;
        int trust = switch (style) {
            case NEKOYASHIKI, UZUKI_AKARI -> 17;
            case KOSAKA_AKANE, HAIBARA_YUI -> 15;
            default -> 12;
        };
        return switch (pose) {
            case PARADE -> bond.close() || bond.confides();
            case SNUG -> bond.affection() >= 27 && bond.trust() >= trust + 7 && bond.mood(now) >= -2;
            case DANCE -> bond.affection() >= 21 && bond.trust() >= trust + 4 && bond.mood(now) >= 0;
            case LINGER -> bond.affection() >= 20 && bond.trust() >= trust + 2;
            case RUB -> bond.affection() >= 23 && bond.trust() >= trust + 4 && bond.mood(now) >= 0
                    && style.respond(Pose.EAR, bond, now).accepts();
            case CURL -> bond.affection() >= 25 && bond.mood(now) >= 0 && bond.trust() >= trust + 5
                    && style.respond(style == Closeness.UZUKI_AKARI ? Pose.EAR : Pose.TAIL, bond, now).accepts();
            case LAP, PILLOW -> bond.affection() >= 28 && bond.trust() >= trust + 9 && bond.mood(now) >= 0;
            case BRUSH -> bond.affection() >= 18 && bond.trust() >= trust + 3;
            case CHEEK -> bond.affection() >= 16 && bond.trust() >= trust;
            case CUP -> bond.affection() >= 22 && bond.trust() >= trust + 4 && bond.mood(now) >= 0;
            case NEST -> bond.affection() >= 24 && bond.trust() >= trust + 6;
            default -> false;
        };
    }

    private boolean room(ServerPlayer p, Pose pose) {
        if ((pose.tender() || pose.duet()) && (style() == Closeness.OTHER || !p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
                || p.isFallFlying() || p.isSleeping() || Math.abs(p.getScale() - 1) > .03)) return false;
        if (pose.duet()) {
            if (Math.abs(her.getScale()-1) > .03 || !her.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
                    || Math.abs(p.getY()-her.getY()) > .15) return false;
            // Include the full step to either side and the return path of a large tail.
            Vec3 center = pose.spot(p.position(), p.yBodyRot);
            double a = Math.toRadians(p.yBodyRot);
            for (int i = -1; i <= 1; ++i) {
                double side = i * (pose == Pose.DANCE ? .26 : .095);
                Vec3 v = center.add(side*Math.cos(a), 0, side*Math.sin(a));
                var box = new net.minecraft.world.phys.AABB(v.x-.32, v.y+.03, v.z-.32, v.x+.32, v.y+1.96, v.z+.32);
                if (!her.level().noCollision(her, box) || her.level().containsAnyLiquid(box)
                        || !her.level().getBlockCollisions(her, box.deflate(.29,0,.29).move(0,-.10,0)).iterator().hasNext()) return false;
            }
            return true;
        }
        if (pose == Pose.LAP || pose == Pose.PILLOW) {
            if (!p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) return false;
            // Check the whole resting length, including the head end and the seat.
            double angle = Math.toRadians(p.yBodyRot);
            double forward = pose == Pose.PILLOW ? .09 : .48;
            for (int i = -1; i <= (pose == Pose.PILLOW ? 5 : 4); i++) {
                double x = p.getX() + .34 * i * Math.cos(angle) - forward * Math.sin(angle);
                double z = p.getZ() + .34 * i * Math.sin(angle) + forward * Math.cos(angle);
                var strip = new net.minecraft.world.phys.AABB(x - .36, p.getY() + .025, z - .36,
                        x + .36, p.getY() + 1.65, z + .36);
                if (!p.level().noCollision(her, strip) || !p.level().getBlockCollisions(her,
                        new net.minecraft.world.phys.AABB(x - .005, p.getY() - .09, z - .005,
                                x + .005, p.getY() + .01, z + .005)).iterator().hasNext())
                    return false;
            }
        }
        if (!pose.closeUp() && !pose.company()) return true;
        if (Math.abs(p.getY() - her.getY()) > .18 || !her.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
                || pose == Pose.NEST && !p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) return false;
        Vec3 at = pose.spot(p.position(), p.yBodyRot);
        var box = new net.minecraft.world.phys.AABB(at.x - .34, at.y + .035, at.z - .34,
                at.x + .34, at.y + 1.82, at.z + .34);
        return her.level().noCollision(her, box) && (!pose.tender() || her.level().getBlockCollisions(her,
                new net.minecraft.world.phys.AABB(at.x - .04, at.y - .10, at.z - .04,
                        at.x + .04, at.y + .01, at.z + .04)).iterator().hasNext());
    }

    private Bond bond(ServerPlayer owner) {
        return Hires.of(owner.server).bond(owner.getUUID(), her.getUUID());
    }

    private boolean well(ServerPlayer p) {
        var medical = MedicalApi.get();
        return her.isAlive() && p.isAlive() && !p.isSpectator() && !her.isRemoved()
                && p.level() == her.level() && p.getUUID().equals(her.getOwnerUUID()) && Duty.on(her)
                && !her.downed() && !her.limp() && Duty.canAct(her) && !medical.tended(her) && !medical.isHeld(her)
                && !medical.isDowned(p) && !medical.isOut(p) && !medical.isHeld(p) && !medical.tended(p)
                && !her.body().tending() && her.hurtTime == 0 && p.hurtTime == 0 && her.calm()
                && !Aiming.aiming(p) && !p.isUsingItem() && !p.isSleeping()
                && (!p.swinging || wanted == Pose.LINGER && p.containerMenu != p.inventoryMenu)
                && Squads.orders(p).downtime().relaxed();
    }

    private boolean safe(ServerPlayer p, long now) {
        return safe(p, now, gift != Reply.NONE);
    }

    private boolean safe(ServerPlayer p, long now, boolean receiving) {
        boolean beside = wanted == Pose.LINGER && her.togetherPose() == Pose.LINGER;
        if (!well(p) || !beside && p.containerMenu != p.inventoryMenu || !Duty.free(her) || p.isPassenger() || p.isVehicle() || her.isPassenger()
                || p.isShiftKeyDown() || p.isSprinting() || p.isSwimming() || p.isInWater() || her.isInWater()
                || !p.onGround() || !her.onGround() || !beside && !receiving && (!p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty())
                || !her.meal().isEmpty() || p.distanceToSqr(her) > 16 || !p.hasLineOfSight(her)
                || Math.abs(p.getY() - her.getY()) > .55) return false;
        var orders = Squads.orders(p);
        var brain = SquadBrains.of(her);
        var id = her.getUUID();
        var job = her.body().job().kind();
        return brain != null && brain.quietFor(her, now) && (job == Job.Kind.FORMATION || job == Job.Kind.SOCIAL || job == Job.Kind.STAY)
                && orders.standing(id).kind() == OrderKind.FOLLOW && orders.bed(id) == null && orders.help(id) == null
                && !orders.supplies().going(id) && orders.downtime().place(p, id, now) == null;
    }

    public void invite(ServerPlayer p, Pose pose) { invite(p, pose, false); }

    public void invite(ServerPlayer p, Pose pose, boolean otherEar) {
        invite(p, pose, otherEar, false);
    }

    private void invite(ServerPlayer p, Pose pose, boolean otherEar, boolean dry) {
        if (her.reserve()) return;
        if (!p.getUUID().equals(her.getOwnerUUID())) return;
        long now = p.level().getGameTime();
        if (pose == Pose.NONE || wanted == pose && (pose != Pose.BRUSH || opposite == otherEar && towel == dry)) {
            end();
            return;
        }
        if (music.active() || sofa.active() || !pose.paired() || !safe(p, now) || now < cooldown || p.containerMenu != p.inventoryMenu
                || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) {
            p.displayClientMessage(Component.translatable("apoc_companion.together.wait"), true);
            return;
        }
        if (pose == Pose.OFFER || !PlayerActionEvent.allowed(p, SOCIAL)) return;
        if (!room(p, pose)) {
            p.displayClientMessage(Component.translatable("apoc_companion.together.space"), true);
            return;
        }
        if (pose.touch() && pose == Pose.EAR && !her.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
            p.displayClientMessage(Component.translatable("apoc_companion.touch.helmet"), true);
            return;
        }
        if (pose == Pose.BRUSH && otherEar && !style().respond(Pose.TAIL, bond(p), now).accepts()) {
            touchLine(p, Pose.TAIL, Reply.DECLINE);
            return;
        }
        if (pose.touch()) {
            if (now < touchAfter) return;
            var reaction = style().respond(pose, bond(p), now);
            if (!reaction.accepts()) {
                end();
                her.setReaction(stamp(now, pose, reaction));
                touchLine(p, pose, reaction);
                nextAsk = now + 2400;
                touchAfter = now + 100;
                return;
            }
            touchAfter = now + 65;
        } else if (!readyFor(pose, bond(p), style(), now)) {
            p.displayClientMessage(Component.translatable("apoc_companion.together.later", her.getDisplayName()), true);
            cooldown = now + 40;
            return;
        }
        for (var other : p.level().getEntitiesOfClass(CompanionEntity.class, p.getBoundingBox().inflate(5)))
            if (p.getUUID().equals(other.getOwnerUUID())) other.together().end();
        her.setReaction(0);
        rested = false;
        towel = dry;
        opposite = (pose == Pose.EAR || pose == Pose.BRUSH) && otherEar;
        if (pose == Pose.PARADE) lookUntil = 0;
        wanted = pose;
        deadline = now + 80;
        nextPath = now;
        nextAsk = now + 6000;
        calmTicks = 0;
    }

    public boolean engaged() { return wanted != Pose.NONE || sofa.active() || music.active(); }

    public void end() {
        music.stop(her.level().getGameTime());
        sofa.leave(her.level().getGameTime());
        roomTime.stop(her.level().getGameTime(),60);
        if (wanted == Pose.NONE) return;
        if (moving) her.getNavigation().stop();
        moving = false;
        gift = Reply.NONE;
        passed = false;
        counted = myTurn = offeredTowel = false;
        proposal = Pose.NONE;
        her.setReaction(0);
        wanted = Pose.NONE;
        lastSpot = null;
        her.setTogether(Pose.NONE);
    }

    private boolean stillWilling(ServerPlayer owner, long now) {
        Bond history = bond(owner);
        if (wanted == Pose.BRUSH && opposite && !style().respond(Pose.TAIL, history, now).accepts()) return false;
        if (wanted.touch()) return style().respond(wanted, history, now).accepts()
                && (wanted != Pose.EAR || her.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty());
        if (gift != Reply.NONE) return !Squads.orders(owner).engagement().quiet()
                && (passed || Hires.of(owner.server).gift(owner, her) == gift);
        if (wanted == Pose.OFFER) return style().proposal(history, now) != Pose.NONE
                && (!(proposal.tender() || proposal.duet()) || readyFor(proposal, history, style(), now) && room(owner, proposal));
        if ((wanted == Pose.PILLOW || wanted.duet()) && her.togetherPose() == wanted
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(owner.yBodyRot - restingYaw)) > 22) return false;
        return room(owner, wanted) && readyFor(wanted, history, style(), now);
    }

    /** Ground no more than a step below one standing at {@code at}. The last steps go straight there, off a roof's edge too. */
    private boolean footing(Vec3 at) {
        var box = her.getBoundingBox().move(at.subtract(her.position())).deflate(.1, 0, .1);
        return !her.level().noCollision(her, new net.minecraft.world.phys.AABB(box.minX, box.minY - .6, box.minZ, box.maxX, box.minY, box.maxZ));
    }

    /** Called by Body only for ordinary jobs. Use her normal pathfinder, then the move control for the last step. */
    public boolean approach(long now) {
        if (!engaged()) return false;
        if (!(her.getOwner() instanceof ServerPlayer owner) || !safe(owner, now) || now >= deadline
                || !stillWilling(owner, now)) {
            end();
            return false;
        }
        var target = wanted.spot(owner.position(), owner.yBodyRot);
        double d = target.distanceToSqr(her.position());
        if ((her.togetherPose().paired() && d > (wanted == Pose.HAND || wanted == Pose.LINGER ? 1.25 : .49))
                || !her.level().noCollision(her, her.getBoundingBox().move(target.subtract(her.position())).deflate(.04))) {
            end();
            return false;
        }
        if (footing(her.position()) && !footing(target)) {
            end();
            return false;
        }
        her.setGun(Doing.Gun.LOWERED);
        her.setLean(Doing.Lean.NONE);
        her.setSprinting(false);
        // Vanilla navigation can report arrival a full block short, especially by a resting spot.
        // Finish directly only when the entire short corridor is free of blocks.
        var corridor = her.getBoundingBox().expandTowards(target.subtract(her.position())).deflate(.04);
        if (d > 4 || !her.level().noCollision(her, corridor)) {
            if (now >= nextPath) {
                her.getNavigation().moveTo(target.x, target.y, target.z, 1.05);
                nextPath = now + 8;
            }
            moving = true;
        } else {
            her.getNavigation().stop();
            if (d > .018) {
                // Match her owner's measured walking pace, with a short catch-up margin as she starts or turns.
                double pace = .12;
                if ((wanted == Pose.HAND || wanted == Pose.LINGER) && lastSpot != null) {
                    double travel = lastSpot.subtract(owner.position()).horizontalDistance();
                    pace = Math.clamp(travel + .22 * (Math.sqrt(d) - .16), .055, .285);
                }
                her.getMoveControl().setWantedPosition(target.x, target.y, target.z, Body.modifier(pace));
            }
            moving = d > .018;
        }
        if (d <= .145 && !her.togetherPose().paired()) {
            her.setTogether(wanted);
            deadline = now + wanted.duration;
            joined = now;
            lastSpot = owner.position();
            restingYaw = owner.yBodyRot;
            if (gift != Reply.NONE) {
                deadline = now + Memento.RELEASE;
                her.setReaction(stamp(now, Pose.NONE, gift));
            } else if (wanted == Pose.OFFER) {
                her.setReaction(stamp(now, proposal, myTurn ? Reply.BID : Reply.INVITE));
                String action = offeredTowel ? "towel" : proposal == Pose.HAND ? "stroll" : proposal.name().toLowerCase(java.util.Locale.ROOT);
                String line = !offeredTowel && style().recollection(bond(owner), now) == proposal ? "memory" : action;
                var offer = Component.translatable(myTurn ? "apoc_companion.attention." + voice() + ".bid"
                        : "apoc_companion.offer." + voice() + "." + line);
                owner.displayClientMessage(Component.translatable("apoc_companion.together.prompt", her.getDisplayName(),
                        offer, Component.translatable("apoc_companion.wheel." + action)), true);
            } else if (wanted.touch()) {
                Reply reaction = style().respond(wanted, bond(owner), now);
                her.setReaction(stamp(now, wanted, reaction) | (opposite ? 256 : 0));
                touchLine(owner, wanted, reaction);
            } else {
                if (wanted.company()) {
                    her.setReaction(stamp(now, wanted, towel ? Reply.DRY : bond(owner).mood(now) >= 5 ? Reply.PLAYFUL : Reply.GENTLE)
                            | (opposite ? 256 : 0));
                    String key = towel ? "towel" : wanted == Pose.BRUSH && opposite ? "comb_tail"
                            : wanted == Pose.PARADE && familiarLook(owner) ? "remember"
                            : wanted.name().toLowerCase(java.util.Locale.ROOT);
                    line(owner, "apoc_companion.together." + voice() + "." + key);
                    return true;
                }
                if (wanted.closeUp()) her.setReaction(stamp(now, wanted, bond(owner).mood(now) >= 5 ? Reply.PLAYFUL : Reply.GENTLE));
                line(owner, "apoc_companion.together." + voice() + "." + wanted.name().toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (gift != Reply.NONE && her.togetherPose() == Pose.OFFER) handOver(owner, now);
        if ((wanted == Pose.HAND || wanted == Pose.LINGER) && lastSpot != null) lastSpot = owner.position();
        her.getLookControl().setLookAt(owner, 40, 35);
        return true;
    }

    public void tick(long now) {
        music.recover();
        if (her.reaction() != 0 && !roomTime.active()) {
            var reaction = reply(her.reaction());
            boolean social = reaction == Reply.ENVY || reaction == Reply.RELIEF;
            if (social && age(her.reaction(), now) >= 60 || !engaged() && ((!social && age(her.reaction(), now) >= 32)
                    || her.isPassenger() || !her.relaxed() || !her.calm() || !Duty.free(her))) her.setReaction(0);
        }
        if (!(her.getOwner() instanceof ServerPlayer owner)) {
            end();
            attention.clear();
            her.setReaction(0);
            her.setTogether(Pose.NONE);
            return;
        }
        if (her.isUnderWater() || her.level().isRainingAt(her.blockPosition().above())) dampUntil = now + 2000;
        if (music.tick(owner,now)) return;
        if (wanted == Pose.NONE && sofa.tick(owner, now)) return;
        if (wanted == Pose.NONE && roomTime.tick(owner,now)) return;
        if (wanted != Pose.NONE && roomTime.active()) roomTime.stop(now,80);
        attention.tick(owner, her, now);
        if (her.getVehicle() instanceof Player carrier) {
            end();
            boolean cradle = carrier == owner && well(owner) && owner.getMainHandItem().isEmpty()
                    && owner.getOffhandItem().isEmpty() && !owner.isSwimming() && !owner.isPassenger();
            her.setTogether(cradle ? Pose.CRADLE : Pose.NONE);
            return;
        }
        if (her.togetherPose() == Pose.CRADLE) her.setTogether(Pose.NONE);
        if (engaged()) {
            if (now >= deadline || !safe(owner, now) || lastSpot != null && wanted != Pose.HAND && wanted != Pose.LINGER
                    && lastSpot.distanceToSqr(owner.position()) > .12) end();
            else if (!rested && her.togetherPose() == wanted && (wanted == Pose.BRUSH && now - joined >= 162
                    || wanted == Pose.LAP && now - joined >= 160) && stillWilling(owner, now)) cared(owner, now);
            else if (!counted && wanted != Pose.OFFER && her.togetherPose() == wanted && now - joined >= 20) {
                counted = true;
                attention.madeTime(owner, now);
                Attention.witnessed(owner, her, now);
            }
            return;
        }
        if (now < lookUntil && now >= askLookAfter && now % 10 == 0 && her.relaxed() && showing == her.outfit()
                && owner.getUUID().equals(dresser) && !Squads.orders(owner).engagement().quiet()
                && !attention.waiting(now) && safe(owner, now) && !Attention.occupied(her)
                && readyFor(Pose.PARADE, bond(owner), style(), now) && room(owner, Pose.PARADE)) {
            askLookAfter = now + 1200;
            invite(owner, Pose.PARADE);
            if (engaged()) return;
        }
        boolean waiting = attention.waiting(now);
        if (!her.relaxed() || her.stance() != Doing.Stance.SIT || !waiting && now < nextAsk || !her.meal().isEmpty()) {
            calmTicks = 0;
            return;
        }
        ++calmTicks;
        if ((!waiting && calmTicks < 100) || calmTicks % 10 != 0) return;
        var rest = Squads.orders(owner).downtime();
        if (!(waiting ? rest.turnAvailable(now) : rest.mayAsk(now))
                || Squads.orders(owner).engagement().quiet() || !safe(owner, now)) return;
        var history = bond(owner);
        if (!waiting && now >= retryGift && beginGift(owner, now)) {
            rest.asked(now);
            return;
        }
        if (!waiting && calmTicks < style().pause(history, now)) return;
        // A companion walks up and waits. Nobody makes contact until the owner answers.
        Pose idea = waiting ? attention.bid(style(), history, now) : style().proposal(history, now);
        if (idea == Pose.NONE || Attention.occupied(her)) return;
        if (!waiting) {
            var extra = now < dampUntil ? Pose.BRUSH : style().request(history, now);
            Pose bid = style().affection(history, now);
            if (now >= dampUntil && bid != Pose.NONE && readyFor(bid, history, style(), now) && room(owner, bid)) extra = bid;
            if (now >= dampUntil && style().recollection(history,now) == Pose.NONE) {
                Pose suggestion = style().duet(history, now);
                if (suggestion != Pose.NONE && room(owner, suggestion)) extra = suggestion;
            }
            if (extra != Pose.NONE && readyFor(extra, history, style(), now) && room(owner, extra)) idea = extra;
        }
        calmTicks = 0;
        if (!PlayerActionEvent.allowed(owner, SOCIAL)) {
            // Give a busy owner a quiet minute, even if a second task ends on the next tick.
            nextAsk = now + 1200;
            return;
        }
        myTurn = waiting;
        nextAsk = now + 12000;
        if (myTurn) {
            attention.offered();
            rest.takeTurn(now);
        } else rest.asked(now);
        offeredTowel = !waiting && idea == Pose.BRUSH && now < dampUntil;
        proposal = idea;
        wanted = Pose.OFFER;
        deadline = now + 80;
        nextPath = now;
        lastSpot = owner.position();
    }

    private String voice() { return style().key(); }

    static Face upset(Closeness style, long t) {
        return switch (style) {
            case SENRYOU -> t < 18 ? Face.SMUG : Face.PUZZLED;
            case NEKOYASHIKI -> t < 25 ? Face.DEFAULT : Face.WORRIED;
            case KOTOBA -> t < 20 ? Face.SLEEPY : Face.SMUG;
            case KOSAKA_AKANE -> t < 30 ? Face.SMUG : Face.FLUSTERED;
            case MAKINO_HARU -> t < 12 ? Face.STARTLED : Face.WAIT;
            case UZUKI_AKARI -> t < 12 ? Face.FLUSTERED : Face.WORRIED;
            default -> t < 20 ? Face.PUZZLED : Face.WAIT;
        };
    }

    public Face expression(long now) {
        if (music.seated()) return music.face(now);
        if (sofa.seated()) return sofa.face(now);
        if (roomTime.arrived()) return roomTime.expression(now);
        if (her.togetherPose() == Pose.CRADLE) return Face.CONTENT;
        long stamp = her.reaction();
        if (stamp != 0) {
            long t = age(stamp, now);
            if (Memento.handing(her)) return t < Memento.PASS ? style().first : style().pleased;
            if (her.togetherPose().company()) {
                if (t < 18) return style().first;
                if (her.togetherPose().duet()) {
                    boolean dancing = her.togetherPose() == Pose.DANCE;
                    long beat = t % (dancing ? 120 : 220);
                    if (t >= her.togetherPose().duration - 22) return style().pleased;
                    return switch (style()) {
                        case SENRYOU -> beat < 28 ? Face.SMUG : beat < 60 ? Face.FLUSTERED : Face.HAPPY;
                        case NEKOYASHIKI -> beat < 41 ? Face.DEFAULT : Face.CONTENT;
                        case KOTOBA -> !dancing && beat > 72 ? Face.SLEEPY : Face.CONTENT;
                        case KOSAKA_AKANE -> beat < 60 ? Face.SMUG : Face.CONTENT;
                        case UZUKI_AKARI -> beat < 46 ? Face.FOCUS : Face.PRAISE;
                        case MAKINO_HARU -> beat < 87 ? Face.HAPPY : Face.CONTENT;
                        default -> beat < 28 ? Face.PUZZLED : Face.CONTENT;
                    };
                }
                if (her.togetherPose() == Pose.PILLOW) return t % 210 < 55 ? style().pleased : Face.CONTENT;
                if (her.togetherPose() == Pose.LAP) return t > 96 ? Face.SLEEPY : Face.CONTENT;
                if (her.togetherPose() == Pose.PARADE) return t < 74 ? Face.FLUSTERED : style().pleased;
                return t % 154 < 70 ? style().pleased : Face.CONTENT;
            }
            if (her.togetherPose().closeUp()) {
                boolean nest = her.togetherPose() == Pose.NEST;
                if (t < (style() == Closeness.NEKOYASHIKI ? 29 : 16)) return style().first;
                if (nest && t > 56 && (style() == Closeness.KOTOBA || style() == Closeness.UZUKI_AKARI)) return Face.SLEEPY;
                if (t > her.togetherPose().duration - 16) return Face.CONTENT;
                if (style() == Closeness.KOSAKA_AKANE && t < 45) return Face.FLUSTERED;
                return reply(stamp) == Reply.PLAYFUL || t > 39 ? style().pleased : Face.CONTENT;
            }
            return switch (reply(stamp)) {
                case ENVY -> upset(style(), t);
                case BID -> t < 32 ? upset(style(), 40) : style().first;
                case RELIEF -> t < 17 ? Face.FLUSTERED : style().pleased;
                case INVITE -> t < 32 ? style().first : Face.LISTEN;
                case DECLINE -> t < 14 ? Face.WORRIED : Face.DEFAULT;
                case STARTLED -> t < 12 ? Face.STARTLED : style().first;
                case GENTLE -> t < 14 ? style().first : Face.CONTENT;
                case PLAYFUL -> t < 10 ? style().first : t < 38 ? style().pleased : Face.CONTENT;
                default -> null;
            };
        }
        if (!her.togetherPose().paired()) return null;
        long t = now - joined;
        return switch (voice()) {
            case "senryou" -> t < 18 ? Face.SMUG : t < 44 ? Face.FLUSTERED : Face.HAPPY;
            case "nekoyashiki" -> t < 25 ? Face.DEFAULT : Face.CONTENT;
            case "kotoba" -> t < 22 ? Face.HAPPY : Face.CONTENT;
            case "kosaka_akane" -> t < 30 ? Face.SMUG : Face.FLUSTERED;
            case "uzuki_akari" -> t < 23 ? Face.FLUSTERED : Face.PRAISE;
            case "makino_haru" -> t < 26 ? Face.WELCOME : Face.HAPPY;
            default -> t < 15 ? Face.HAPPY : Face.CONTENT;
        };
    }
}
