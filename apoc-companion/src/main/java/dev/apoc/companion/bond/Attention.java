package dev.apoc.companion.bond;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.Squads;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** Short-lived, per witness. A missed turn never changes bond scores or the priority of a job. */
public final class Attention {
    private static final int WINDOW = 1800, SETTLE = 2400, COOLDOWN = 3600;
    private UUID owner, other;
    private long first, last, since = -1, next, recoverAt;
    private int count, listening;
    private boolean asked;

    public static long waitingSince(CompanionEntity c) {
        var a = c.together().attention;
        return a.owner != null && a.owner.equals(c.getOwnerUUID()) && a.waiting(c.level().getGameTime()) ? a.since : -1;
    }

    /** Includes walking into place, before the two models have actually met. */
    public static boolean occupied(CompanionEntity c) {
        if (!(c.getOwner() instanceof ServerPlayer p)) return false;
        return !p.serverLevel().getEntitiesOfClass(CompanionEntity.class, p.getBoundingBox().inflate(5),
                other -> p.getUUID().equals(other.getOwnerUUID()) && other.together().engaged()
                        && !other.together().sofa().independent()).isEmpty();
    }

    /** Forget a transient request without a bark, new memory or gesture. */
    public static void dismiss(CompanionEntity c) {
        c.together().attention.reset();
    }

    boolean waiting(long now) { return since >= 0 && now >= since && now - since < SETTLE; }

    void reset() {
        other = null;
        count = listening = 0;
        since = -1;
        asked = false;
    }

    void clear() { reset(); owner = null; next = recoverAt = 0; }

    static int turns(Closeness style, Bond b, long now) {
        if (style == Closeness.OTHER || !b.close() || !b.confides() || b.mood(now) < -8
                || b.recent(Bond.Event.HIT, now, 1200)) return 0;
        int base = switch (style) {
            case NEKOYASHIKI, KOSAKA_AKANE, UZUKI_AKARI -> 3;
            default -> 2;
        };
        return Math.clamp(base + (b.trust() >= 40 && b.mood(now) >= 6 ? 1 : 0)
                - (b.affection() >= 36 || b.mood(now) < 0 ? 1 : 0), 2, 4);
    }

    boolean observe(UUID leader, UUID friend, int threshold, long now) {
        if (!leader.equals(owner)) { clear(); owner = leader; }
        if (threshold == 0 || now < next || waiting(now)) return false;
        if (since >= 0) reset();
        if (friend.equals(other) && now - last < 40) return false;
        if (!friend.equals(other) || now - first > WINDOW) {
            first = now;
            count = 0;
            other = friend;
        }
        last = now;
        if (++count < threshold) return false;
        since = now;
        next = now + COOLDOWN;
        return true;
    }

    static void witnessed(ServerPlayer p, CompanionEntity friend, long now) {
        if (!p.getUUID().equals(friend.getOwnerUUID()) || Squads.orders(p).engagement().quiet()) return;
        for (var c : p.serverLevel().getEntitiesOfClass(CompanionEntity.class, p.getBoundingBox().inflate(6))) {
            if (c == friend || !p.getUUID().equals(c.getOwnerUUID()) || !c.relaxed() || !c.calm() || !Duty.free(c)
                    || c.together().engaged() || !c.meal().isEmpty() || c.distanceToSqr(p) > 36
                    || p.isInvisible() || friend.isInvisible() || !c.hasLineOfSight(p) || !c.hasLineOfSight(friend)) continue;
            var toward = p.getEyePosition().subtract(c.getEyePosition());
            if (c.getLookAngle().dot(toward.normalize()) < .15) continue;
            var b = Hires.of(p.server).bond(p.getUUID(), c.getUUID());
            var style = Closeness.of(c.character().getPath());
            if (c.together().attention.observe(p.getUUID(), friend.getUUID(), turns(style, b, now), now)) {
                c.setReaction(Together.stamp(now, Pose.NONE, Reply.ENVY));
            }
        }
    }

    void madeTime(ServerPlayer p, long now) { madeTime(p.getUUID(), now); }

    void madeTime(UUID leader, long now) {
        boolean relieved = leader.equals(owner) && waiting(now);
        reset();
        if (relieved) {
            recoverAt = now + 1;
            next = now + COOLDOWN;
        }
    }

    void tick(ServerPlayer p, CompanionEntity c, long now) {
        if (owner == null) return;
        var medical = dev.apoc.lib.service.MedicalApi.get();
        if (!owner.equals(p.getUUID()) || !Squads.orders(p).downtime().relaxed() || !c.calm()
                || !Duty.free(c) || c.hurtTime > 0 || !p.isAlive() || p.isSpectator() || p.hurtTime > 0
                || medical.isOut(p) || medical.isDowned(p) || medical.isHeld(p) || medical.tended(p)
                || medical.tended(c) || c.body().tending() || c.downed() || c.limp()) {
            clear();
            return;
        }
        if (recoverAt == 0 && since < 0 && count == 0 && now >= next) { clear(); return; }
        if (recoverAt != 0 && now >= recoverAt) {
            if (now - recoverAt > 140 && !c.together().engaged()) recoverAt = 0;
            else if ((c.relaxed() && !c.together().engaged() || c.togetherPose() == Pose.HAND) && c.meal().isEmpty()) {
                recoverAt = 0;
                c.setReaction(Together.stamp(now, Pose.NONE, Reply.RELIEF));
                c.together().sayAside(p, "relief");
            }
        }
        if (!waiting(now)) {
            if (since >= 0 || count > 0 && now - first > WINDOW) reset();
            return;
        }
        var focus = c.getEyePosition().subtract(p.getEyePosition());
        if (!c.together().engaged() && c.relaxed() && c.meal().isEmpty() && focus.lengthSqr() <= 9
                && p.isShiftKeyDown() && !p.isUsingItem() && !p.swinging && p.getMainHandItem().isEmpty()
                && p.getOffhandItem().isEmpty() && p.hasLineOfSight(c) && c.hasLineOfSight(p)
                && p.getLookAngle().dot(focus.normalize()) > .94) {
            if (++listening >= 40) madeTime(p, now);
        } else listening = 0;
    }

    Pose bid(Closeness style, Bond b, long now) {
        if (asked || !waiting(now) || listening > 0 || turns(style, b, now) == 0) return Pose.NONE;
        int delay = switch (style) {
            case MAKINO_HARU -> 46;
            case SENRYOU -> 65;
            case HAIBARA_YUI -> 85;
            case KOTOBA -> 98;
            case KOSAKA_AKANE -> 120;
            case UZUKI_AKARI -> 150;
            default -> 180;
        };
        if (now - since < delay || b.mood(now) < 0 && b.trust() < 24) return Pose.NONE;
        return switch (style) {
            case MAKINO_HARU -> Pose.HUG;
            case UZUKI_AKARI, HAIBARA_YUI -> Pose.PAT;
            case SENRYOU, KOSAKA_AKANE -> Pose.HAND;
            default -> Pose.LEAN;
        };
    }

    void offered() { asked = true; }
}
