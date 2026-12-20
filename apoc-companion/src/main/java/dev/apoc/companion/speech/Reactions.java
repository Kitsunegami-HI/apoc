package dev.apoc.companion.speech;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.service.MedicalApi;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The sounds a companion makes with no words (design doc: companions, 配音; the pack folder's {@code
 * 配音/千两首批配音清单.md}, 二、无台词反应 and 三、按状态选声音): hit, going down, breathing while down, treated, blinded,
 * dragging one of them, out of breath after a fight. Her character's {@link VoiceTable} has the takes of each kind; a
 * character without has none, and makes no sound. Heard by everyone near her (her body's sounds, as a mob's), where her
 * lines are her squad's only.
 *
 * <p>One mouth: her clients play one sound of hers at a time, and a new one goes over what she is making only if it is
 * at least as sure to be heard ({@link #BREATH} to {@link #KNOCKED_OUT}): a groan as she falls cuts her off mid-sentence,
 * a graze does not; getting up cuts off her call for help; going out cold stops all she was saying. Lines are the same: an answer to an order is {@link #LINE},
 * a warning {@link #URGENT}, a word of chatter {@link #CHATTER}.
 *
 * <p>Recorded but not made yet, for want of a way to tell them apart (apoc-lib does not tell a faint from a dying coma,
 * nor who is carried): {@code faint}, {@code coma_breath}, {@code wake}, {@code rescued}, {@code lifted}, {@code
 * set_down}. Going out cold she makes the one short breath out ({@link #OUT}) whichever it is, as the list says to.
 */
public final class Reactions {
    /** How sure a sound of hers is to be heard over another (the higher, the surer). */
    public static final int BREATH = 0, CHATTER = 1, LIGHT = 2, LINE = 3, URGENT = 4, HEAVY = 5, KNOCKED_OUT = 6;

    /** Hit, lightly (R01) and hard ({@link dev.apoc.companion.brain.Jams#HIT_HARD} or more, R02). */
    public static final String HURT = "hurt", HURT_HARD = "hurt_hard";
    /** Gone down awake (R03); breathing hard now and then while down and awake (R04); helped up awake (R11). */
    public static final String FALL = "fall", DOWN_BREATH = "down_breath", GOT_UP = "got_up";
    /** Out cold (R09: a short, weak breath out, then quiet). */
    public static final String OUT = "out";
    /** Treated: something tightened on her (R06, a tourniquet, a bandage, a splint), or a kit at her (R06, the sting). */
    public static final String TREAT_TIGHT = "treat_tight", TREAT_STING = "treat_sting";
    /** Blinded (a flashbang, R12); taking hold of one of them down to drag (R13); out of breath after a fight (R14). */
    public static final String FLASHED = "flashed", DRAG = "drag", CATCH_BREATH = "catch_breath";

    /** How sure each kind is to be heard, and how long before she makes it again (ticks). */
    record Kind(int priority, int again) {}

    static final Map<String, Kind> KINDS = Map.ofEntries(
            Map.entry(HURT, new Kind(LIGHT, 0)), Map.entry(HURT_HARD, new Kind(HEAVY, 0)),
            Map.entry(FALL, new Kind(HEAVY, 60)), Map.entry(DOWN_BREATH, new Kind(BREATH, 0)),
            // Up again: over what she was saying down there (her call for help is over).
            Map.entry(GOT_UP, new Kind(HEAVY, 100)),
            Map.entry(OUT, new Kind(KNOCKED_OUT, 60)),
            Map.entry(TREAT_TIGHT, new Kind(LIGHT, 60)), Map.entry(TREAT_STING, new Kind(LIGHT, 60)),
            Map.entry(FLASHED, new Kind(HEAVY, 100)), Map.entry(DRAG, new Kind(LIGHT, 200)), Map.entry(CATCH_BREATH, new Kind(BREATH, 1200)));
    /** Sent to the players this near her (blocks): beyond what the loudest of them carries (sounds.json). */
    static final double HEARD = 32;
    /** Hits this close together are one (ticks): the first, and a hard one after a light one. */
    static final int HIT_GAP = 40;
    /** Down and awake, she breathes hard this long after going down or her last breath ended, and up to this much more (ticks). */
    static final int BREATH_GAP = 160, BREATH_GAP_MORE = 140;

    /** What she went through when last looked at, and when she last made each kind and which take. */
    public static final class State {
        boolean seen, down, out, held, blind, hitHard;
        long hitAt = Long.MIN_VALUE / 2, nextBreath;
        final Map<String, Long> made = new HashMap<>();
        final Map<String, Integer> take = new HashMap<>();
    }

    private Reactions() {}

    /**
     * She makes a sound of {@code kind}, if her voice has it and she has not made it too lately: a take of it at random,
     * not the one before, to the players near her. Whether she did.
     */
    public static boolean make(CompanionEntity her, String kind) {
        if (!(her.level() instanceof ServerLevel level)) return false;
        VoiceTable table = VoiceTable.of(her.character());
        int takes = table.takes(kind);
        if (takes <= 0) return false;
        Kind k = KINDS.getOrDefault(kind, new Kind(LIGHT, 0));
        State s = her.voice().body;
        long now = level.getGameTime();
        Long last = s.made.get(kind);
        if (last != null && now - last < k.again()) return false;
        int n = other(takes, s.take.getOrDefault(kind, 0), her.getRandom());
        s.made.put(kind, now);
        s.take.put(kind, n);
        send(her, new ReactionPayload(her.getId(), VoiceTable.reactionSound(her.character(), kind, n).toString(), k.priority(), table.reactionTicks(kind, n)));
        return true;
    }

    /** She falls silent at once: whatever she was saying or making stops (held to be rescued, dead). */
    public static void hush(CompanionEntity her) {
        if (her.level() instanceof ServerLevel) send(her, new ReactionPayload(her.getId(), "", KNOCKED_OUT, 0));
    }

    /** She was hit for {@code amount}, still up: a groan, the hits close together as one. */
    public static void hit(CompanionEntity her, float amount) {
        if (!(her.level() instanceof ServerLevel level) || !her.isAlive() || her.downed() || her.limp()) return;
        State s = her.voice().body;
        long now = level.getGameTime();
        boolean hard = amount >= dev.apoc.companion.brain.Jams.HIT_HARD;
        if (now - s.hitAt < HIT_GAP) {
            // One more of the same hits: only a hard one after a light one is heard, over it.
            if (!hard || s.hitHard) return;
        } else {
            s.hitAt = now;
        }
        s.hitHard = hard;
        make(her, hard ? HURT_HARD : HURT);
    }

    /** {@code patient} is treated by a companion, the motion {@code motion} (MedicalApi.Use): tightened on, or stung. */
    public static void treated(LivingEntity patient, String motion) {
        if (!(patient instanceof CompanionEntity her) || her.limp()) return;
        switch (motion) {
            case "tighten", "wrap", "splint" -> make(her, TREAT_TIGHT);
            case "kit" -> make(her, TREAT_STING);
            default -> {}
        }
    }

    /**
     * Each tick, on the server: what has changed for her since the last. Out cold, a breath out; held to be rescued,
     * silent; down awake, a groan as she falls, then hard breaths now and then while she says nothing; up again from
     * down awake, the effort of it; blinded, a cry.
     */
    public static void watch(CompanionEntity her) {
        if (!(her.level() instanceof ServerLevel level)) return;
        State s = her.voice().body;
        long now = level.getGameTime();
        boolean held = her.awaitingRescue() || MedicalApi.get().isHeld(her);
        boolean out = her.limp() || held;
        boolean down = her.downed();
        boolean blind = her.hasEffect(MobEffects.BLINDNESS);
        if (!s.seen) {
            // As she was when she came into the world: nothing has happened to her yet.
            s.seen = true;
        } else if (held && !s.held) {
            hush(her);
        } else if (out && !s.out) {
            make(her, OUT);
        } else if (!out) {
            if (down && !s.down) {
                make(her, FALL);
                s.nextBreath = now + BREATH_GAP + her.getRandom().nextInt(BREATH_GAP_MORE);
            } else if (!down && s.down && !s.out && her.isAlive()) {
                make(her, GOT_UP);
            }
            if (blind && !s.blind) make(her, FLASHED);
            if (down && now >= s.nextBreath) {
                int ticks = 0;
                if (!her.talking() && make(her, DOWN_BREATH)) ticks = VoiceTable.of(her.character()).reactionTicks(DOWN_BREATH, s.take.get(DOWN_BREATH));
                s.nextBreath = now + ticks + BREATH_GAP + her.getRandom().nextInt(BREATH_GAP_MORE);
            }
        }
        s.down = down;
        s.out = out;
        s.held = held;
        s.blind = blind;
    }

    /** For tests: whether {@code her} made a sound of {@code kind} within the last {@code ticks}. */
    public static boolean madeWithin(CompanionEntity her, String kind, long ticks) {
        Long last = her.voice().body.made.get(kind);
        return last != null && her.level().getGameTime() - last <= ticks;
    }

    /** One of {@code n} takes at random, from 1, not {@code not} if there is another. */
    static int other(int n, int not, RandomSource random) {
        if (n <= 1) return 1;
        int pick = 1 + random.nextInt(not >= 1 && not <= n ? n - 1 : n);
        return not >= 1 && not <= n && pick >= not ? pick + 1 : pick;
    }

    private static void send(CompanionEntity her, ReactionPayload payload) {
        if (!(her.level() instanceof ServerLevel level)) return;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(her) <= HEARD * HEARD && p.connection != null && p.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(p, payload);
        }
    }

    /** The sound of take {@code n} of {@code kind} in {@code her} voice (for tests). */
    public static ResourceLocation sound(CompanionEntity her, String kind, int n) {
        return VoiceTable.reactionSound(her.character(), kind, n);
    }
}
