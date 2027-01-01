package dev.apoc.companion.face;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * Which face she wears (the companion spec, 表情), worked out on her server every few ticks and synced to her clients. In
 * order, the first that holds:
 * <ol>
 *   <li>{@link Face#OUT}: nobody in her (out cold, waiting to be rescued, held);</li>
 *   <li>{@link Face#FLASHED}: blinded (a flashbang, tear gas);</li>
 *   <li>{@link Face#PAIN}: down but awake, or hurt in the last {@link #PAIN} ticks;</li>
 *   <li>a cue: the face of what she just did ({@link #ACTIONS}: a greeting, the money in her hand), then of the line she is
 *       saying ({@link #LINES}), for two or three seconds; angry a while at whoever hurts her or her owner;</li>
 *   <li>{@link Face#FOCUS}: in a fight;</li>
 *   <li>{@link Face#SAD}: calm, and her owner near and badly hurt;</li>
 *   <li>{@link Face#SLEEPY}: lying down to rest, or sitting a while;</li>
 *   <li>near her owner and calm, now and then a moment {@link Face#CONTENT} or {@link Face#HAPPY};</li>
 *   <li>{@link Face#DEFAULT}.</li>
 * </ol>
 */
public final class Mood {
    /** How long a hit keeps her face in pain (ticks). */
    static final int PAIN = 30;
    /** A line's face shows as long as the line, but this long at least and at most (ticks); the first of two faces this long. */
    static final int LINE_LEAST = 40, LINE_MOST = 60, FIRST = 20;
    /** An action's face shows this much longer than the action (ticks): its clip shows its own face while it plays. */
    static final int AFTER_ACTION = 30;
    /** Angry at whoever hurt her (this long, ticks), or her owner (this long, and not again sooner than that). */
    static final int ANGRY = 60, ANGRY_AT_OWNER = 50, ANGRY_AGAIN = 200;
    /** Sitting this long (ticks), she gets sleepy; lying down to rest, at once. */
    static final int SLEEPY_AFTER = 100;
    /** Her owner within this (blocks), calm: a moment of {@link #MOMENT} to {@link #MOMENT}+{@link #MOMENT_MORE} ticks now and then. */
    static final double NEAR = 8;
    static final int MOMENT = 60, MOMENT_MORE = 40, MOMENT_GAP = 400, MOMENT_GAP_MORE = 500;
    /** Her owner hurt this badly (share of his health), near, and nothing going on: sad for him. */
    static final float BADLY_HURT = 0.35F;

    /** The face of each line she says (the events of {@link Lines}); two faces: the first a second, then the other. */
    static final Map<String, Face[]> LINES = Map.ofEntries(
            Map.entry(Lines.CONTACT, faces(Face.ALERT)), Map.entry(Lines.PLAYER_DOWNED, faces(Face.ALERT, Face.WORRIED)),
            Map.entry(Lines.LOW_MEDS, faces(Face.WORRIED)), Map.entry(Lines.NO_ITEM, faces(Face.WORRIED)),
            Map.entry(Lines.NEEDS_BED, faces(Face.WORRIED)), Map.entry(Lines.ACK_BED, faces(Face.CONTENT)), Map.entry(Lines.BED_TAKEN, faces(Face.PUZZLED)),
            Map.entry(Lines.OUT_OF_REPAIRS, faces(Face.WORRIED)), Map.entry(Lines.JAMMED, faces(Face.WORRIED)), Map.entry(Lines.COVERING, faces(Face.FOCUS)),
            Map.entry(Lines.SIDEARM, faces(Face.ALERT, Face.FOCUS)), Map.entry(Lines.GUN_BROKEN, faces(Face.WORRIED, Face.SAD)),
            Map.entry(Lines.LOW_AMMO, faces(Face.WORRIED)), Map.entry(Lines.OUT_OF_AMMO, faces(Face.WORRIED)),
            Map.entry(Lines.REVIVING, faces(Face.WORRIED)), Map.entry(Lines.COVER_ME, faces(Face.WORRIED)),
            Map.entry(Lines.ROOM_CLEAR, faces(Face.SMUG)), Map.entry(Lines.CHARGE_SET, faces(Face.SMUG)), Map.entry(Lines.ENEMY_DOWN, faces(Face.SMUG)),
            Map.entry(Lines.FIGHT_OVER, faces(Face.HAPPY)), Map.entry(Lines.REVIVED_THANKS, faces(Face.HAPPY)), Map.entry(Lines.RECRUITED, faces(Face.HAPPY)),
            Map.entry(Lines.HURT, faces(Face.PAIN)), Map.entry(Lines.DOWNED, faces(Face.PAIN)),
            Map.entry(Lines.OUTFIT_SHOP, faces(Face.FLUSTERED)), Map.entry(Lines.OUTFIT_FIELD, faces(Face.FLUSTERED)),
            Map.entry(Lines.AT_EASE, faces(Face.CONTENT)), Map.entry(Lines.AFTER_MEAL, faces(Face.HAPPY, Face.CONTENT)),
            Map.entry(Lines.REST_CHAT, faces(Face.CONTENT)), Map.entry(Lines.CANT_REACH, faces(Face.PUZZLED)),
            Map.entry(Lines.BREACH_COUNTDOWN, faces(Face.FOCUS)), Map.entry(Lines.BREACH_GO, faces(Face.FOCUS)));
    /** The face of each action of hers that has one (her clips of the spec's action layer). */
    static final Map<String, Face> ACTIONS = Map.of("act_greet", Face.HAPPY, "act_hand_over", Face.HAPPY, "act_greedy", Face.GREEDY,
            "act_yawn", Face.SLEEPY, "act_pain", Face.PAIN, "act_flashed", Face.FLASHED, "act_tail_hug", Face.CONTENT);

    private static Face[] faces(Face... f) {
        return f;
    }

    /** What she is going through, as far as her face goes. */
    public record Seen(boolean out, boolean flashed, boolean down, boolean hurt, @Nullable Face cue, boolean fighting, boolean ownerBadlyHurt,
                       boolean sleepy, @Nullable Face moment) {}

    /** Her face, from what she is going through: the first of the class's list that holds. */
    public static Face choose(Seen s) {
        if (s.out()) return Face.OUT;
        if (s.flashed()) return Face.FLASHED;
        if (s.down() || s.hurt()) return Face.PAIN;
        if (s.cue() != null) return s.cue();
        if (s.fighting()) return Face.FOCUS;
        if (s.ownerBadlyHurt()) return Face.SAD;
        if (s.sleepy()) return Face.SLEEPY;
        if (s.moment() != null) return s.moment();
        return Face.DEFAULT;
    }

    private static final long LONG_AGO = Long.MIN_VALUE / 4;

    /** The face of what she did, until when (game time). */
    private @Nullable Face acted;
    private long actedUntil = LONG_AGO;
    /** The faces of what she says (or another cue), from when until when; the first shows {@link #FIRST} ticks. */
    private @Nullable Face[] cue;
    private long cueFrom = LONG_AGO, cueUntil = LONG_AGO;
    private @Nullable Face moment;
    private long momentUntil = LONG_AGO, nextMoment = LONG_AGO;
    private long hurtAt = LONG_AGO, angryAt = LONG_AGO, restingSince = -1;
    private @Nullable Face forced;

    /** She says (shows) a line of {@code event}, for {@code ticks}: its face, after the face of what she is doing if any. */
    public void said(String event, int ticks, long now) {
        Face[] f = LINES.get(event);
        if (f != null) cue(f, Math.max(LINE_LEAST, Math.min(LINE_MOST, ticks)), now);
    }

    /** A sudden report startles Akari. Once the task is clear, her attention is on it. */
    public void akariSaid(String event, int ticks, long now) {
        Face[] response = switch (event) {
            case Lines.CONTACT, Lines.PLAYER_DOWNED -> faces(Face.STARTLED, Face.FOCUS);
            case Lines.ACK_STACK, Lines.HALT_WATCH -> faces(Face.LISTEN);
            case Lines.CHARGE_SET, Lines.BREACH_COUNTDOWN, Lines.BREACH_GO, Lines.REVIVING -> faces(Face.FOCUS);
            case Lines.ROOM_CLEAR, Lines.FIGHT_OVER -> faces(Face.CONTENT, Face.HAPPY);
            case Lines.RECRUITED -> faces(Face.FLUSTERED, Face.HAPPY);
            default -> null;
        };
        if (response == null) said(event, ticks, now);
        else cue(response, Math.max(LINE_LEAST, Math.min(LINE_MOST, ticks)), now);
    }

    public void yuiSaid(String event, int ticks, long now) {
        Face[] response = switch (event) {
            case Lines.SALVAGE, Lines.FOUND_LOOT -> faces(Face.COLLECT, Face.HAPPY);
            case Lines.PACK_FULL -> faces(Face.PUZZLED, Face.FLUSTERED);
            case Lines.RECRUITED, Lines.HOMECOMING -> faces(Face.WELCOME, Face.CONTENT);
            case Lines.AFTER_MEAL -> faces(Face.PECKISH, Face.CONTENT);
            case Lines.ACK_MOVE, Lines.ACK_HOLD -> faces(Face.LISTEN);
            default -> null;
        };
        if (response == null) said(event, ticks, now);
        else cue(response, Math.max(LINE_LEAST, Math.min(LINE_MOST, ticks)), now);
    }

    public void haruSaid(String event, int ticks, long now) {
        Face[] response = switch (event) {
            case Lines.RECRUITED, Lines.ACK_FOLLOW, Lines.ACK_REGROUP, Lines.HOMECOMING -> faces(Face.WELCOME, Face.HAPPY);
            case Lines.ACK_HOLD -> faces(Face.WAIT, Face.LISTEN);
            case Lines.HALT_WATCH, Lines.ACK_MOVE, Lines.ACK_STACK -> faces(Face.LISTEN);
            case Lines.TRAIL, Lines.CONTACT, Lines.PLAYER_DOWNED -> faces(Face.ALERT, Face.FOCUS);
            case Lines.REVIVING, Lines.HEALING_OTHER, Lines.COVERING -> faces(Face.FOCUS);
            case Lines.FIGHT_OVER, Lines.ROOM_CLEAR -> faces(Face.CONTENT, Face.PRAISE);
            case Lines.AFTER_MEAL -> faces(Face.HAPPY, Face.CONTENT);
            default -> null;
        };
        if (response == null) said(event, ticks, now);
        else cue(response, Math.max(LINE_LEAST, Math.min(LINE_MOST, ticks)), now);
    }

    /** Her expression outlasts a one-off action by a short beat. */
    public void acted(String clip, int ticks, long now) {
        Face f = ACTIONS.get(clip);
        if (f == null) return;
        acted = f;
        actedUntil = now + ticks + AFTER_ACTION;
    }

    /** She is hurt; by {@code byEnemy}, someone not of her squad: angry with them a while after the pain. */
    public void hurt(long now, boolean byEnemy) {
        hurtAt = now;
        if (byEnemy) cue(faces(Face.ANGRY), ANGRY, now);
    }

    /** Someone not of his squad has hurt her owner: angry, now and then. */
    public void ownerHurt(long now) {
        if (now - angryAt < ANGRY_AGAIN) return;
        angryAt = now;
        cue(faces(Face.ANGRY), ANGRY_AT_OWNER, now);
    }

    /** {@code face} for {@code ticks} from now (after the face of what she is doing). */
    public void cue(Face face, int ticks, long now) {
        cue(faces(face), ticks, now);
    }

    private void cue(Face[] f, int ticks, long now) {
        cue = f;
        cueFrom = Math.max(now, actedUntil);
        cueUntil = cueFrom + ticks;
    }

    /** For the screenshot scenes and the GameTests: this face whatever happens; null to go back to choosing. */
    public void force(@Nullable Face face) {
        forced = face;
    }

    /** The face of what she just did or is saying, at {@code now}; null for none. */
    @Nullable Face cue(long now) {
        if (now < actedUntil) return acted;
        if (cue == null || now < cueFrom || now >= cueUntil) return null;
        return cue.length > 1 && now - cueFrom >= FIRST ? cue[1] : cue[0];
    }

    /** Her face now. */
    public Face update(CompanionEntity her, long now) {
        if (forced != null) return forced;
        MedicalApi medical = ApocServices.get(MedicalApi.KEY);
        boolean out = her.limp() || medical.isHeld(her);
        Doing.Stance stance = her.stance();
        boolean resting = stance == Doing.Stance.SIT || stance == Doing.Stance.LIE;
        if (!resting) restingSince = -1;
        else if (restingSince < 0) restingSince = now;
        boolean fighting = !her.calm();
        LivingEntity owner = her.getOwner();
        boolean near = owner != null && owner.isAlive() && owner.level() == her.level() && owner.distanceToSqr(her) < NEAR * NEAR;
        if (!her.reserve() && near && !fighting && !resting) {
            if (now >= nextMoment) {
                moment = her.rapport().moment(now, her.getRandom().nextInt(10) < 7 ? Face.CONTENT : Face.HAPPY);
                momentUntil = now + MOMENT + her.getRandom().nextInt(MOMENT_MORE);
                nextMoment = momentUntil + MOMENT_GAP + her.getRandom().nextInt(MOMENT_GAP_MORE);
            }
        } else {
            momentUntil = LONG_AGO;
            nextMoment = Math.max(nextMoment, now + MOMENT_GAP / 2);
        }
        Face current = her.together().expression(now);
        if (current == null) current = cue(now);
        if (current == null && her.bedside() > 0 && her.bed() != null) {
            int phase = her.bedside() & 7;
            current = (her.bedside() & 8) == 0 ? (phase < 3 ? Face.SLEEPY : Face.DEFAULT)
                    : switch (phase) {
                        case 1 -> Face.LISTEN;
                        case 2 -> Face.WORRIED;
                        case 3 -> her.character().getPath().equals("senryou") ? Face.HAPPY : Face.CONTENT;
                        default -> (her.bedside() & 16) != 0 ? Face.HAPPY : Face.FOCUS;
                    };
        }
        if (current == null && near && !fighting && stance != Doing.Stance.LIE && owner.getHealth() >= owner.getMaxHealth() * BADLY_HURT) {
            current = her.rapport().expression(now);
        }
        return choose(new Seen(out, her.hasEffect(MobEffects.BLINDNESS), her.downed(), now - hurtAt < PAIN, current, fighting,
                near && !fighting && owner.getHealth() < owner.getMaxHealth() * BADLY_HURT,
                resting && (stance == Doing.Stance.LIE || now - restingSince >= SLEEPY_AFTER), now < momentUntil ? moment : null));
    }
}
