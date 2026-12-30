package dev.apoc.companion.bond;

import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.face.Face;
import java.util.Locale;

/** A preferred way of asking, and independent boundaries for ears and tail. */
public enum Closeness {
    SENRYOU(10, 19, 245, Pose.HAND, Pose.HUG, Face.SMUG, Face.HAPPY, 1.0f, .86f),
    NEKOYASHIKI(18, 26, 405, Pose.LEAN, Pose.HAND, Face.DEFAULT, Face.CONTENT, .44f, .38f),
    KOTOBA(9, 16, 295, Pose.LEAN, Pose.HUG, Face.SLEEPY, Face.CONTENT, .67f, .58f),
    KOSAKA_AKANE(15, 23, 350, Pose.HAND, Pose.LEAN, Face.SMUG, Face.FLUSTERED, .78f, .63f),
    UZUKI_AKARI(19, 14, 375, Pose.PAT, Pose.HAND, Face.FLUSTERED, Face.PRAISE, .57f, .88f),
    MAKINO_HARU(6, 11, 210, Pose.HAND, Pose.HUG, Face.WELCOME, Face.HAPPY, 1.22f, 1.38f),
    HAIBARA_YUI(12, 21, 315, Pose.PAT, Pose.LEAN, Face.PUZZLED, Face.GREEDY, .94f, .79f),
    OTHER(16, 22, 360, Pose.PAT, Pose.HAND, Face.LISTEN, Face.HAPPY, .65f, .65f);

    public enum Reply {
        NONE, DECLINE, STARTLED, GENTLE, PLAYFUL, INVITE, ENVY, BID, RELIEF, DRY, TOKEN, SNACK;
        public String key() { return name().toLowerCase(Locale.ROOT); }
        public boolean accepts() { return this == GENTLE || this == PLAYFUL; }
    }

    private final int earTrust, tailTrust, pause;
    private final Pose usual, bright;
    public final Face first, pleased;
    public final float ears, tail;

    Closeness(int earTrust, int tailTrust, int pause, Pose usual, Pose bright,
              Face first, Face pleased, float ears, float tail) {
        this.earTrust = earTrust;
        this.tailTrust = tailTrust;
        this.pause = pause;
        this.usual = usual;
        this.bright = bright;
        this.first = first;
        this.pleased = pleased;
        this.ears = ears;
        this.tail = tail;
    }

    public String key() { return name().toLowerCase(Locale.ROOT); }

    public static Closeness of(String id) {
        return switch (id) {
            case "senryou" -> SENRYOU;
            case "nekoyashiki" -> NEKOYASHIKI;
            case "kotoba" -> KOTOBA;
            case "kosaka_akane" -> KOSAKA_AKANE;
            case "uzuki_akari" -> UZUKI_AKARI;
            case "makino_haru" -> MAKINO_HARU;
            case "haibara_yui" -> HAIBARA_YUI;
            default -> OTHER;
        };
    }

    public Reply respond(Pose part, Bond bond, long now) {
        int mood = bond.mood(now);
        if (!part.touch() || mood < -8 || bond.recent(Bond.Event.HIT, now, 1200)) return Reply.DECLINE;
        int trust = part == Pose.EAR ? earTrust : tailTrust;
        if (bond.trust() < trust || bond.affection() < (part == Pose.EAR ? 6 : 12)) return Reply.STARTLED;
        return bond.affection() >= 24 && bond.trust() >= trust + 4 && mood >= 4 ? Reply.PLAYFUL : Reply.GENTLE;
    }

    /** A meaningful recent event can change what she suggests, without awarding points for the suggestion. */
    public Pose recollection(Bond b, long now) {
        if (b.rapport() != Bond.Rapport.TRUSTED || b.mood(now) < 0 || b.recent(Bond.Event.HIT, now, 1200))
            return Pose.NONE;
        return switch (this) {
            case SENRYOU -> b.recent(Bond.Event.MEAL, now, 6000) ? Pose.HAND : Pose.NONE;
            case NEKOYASHIKI -> b.recent(Bond.Event.COMPANY, now, 6000) ? Pose.LEAN : Pose.NONE;
            case KOTOBA -> b.recent(Bond.Event.AID, now, 6000) ? Pose.LEAN : Pose.NONE;
            case KOSAKA_AKANE -> b.recent(Bond.Event.COVER, now, 6000) ? Pose.HAND : Pose.NONE;
            case UZUKI_AKARI -> b.recent(Bond.Event.BREACH, now, 6000) ? Pose.PAT : Pose.NONE;
            case MAKINO_HARU -> b.recent(Bond.Event.JOINT_RESCUE, now, 6000) ? Pose.HUG : Pose.NONE;
            case HAIBARA_YUI -> b.recent(Bond.Event.POINT, now, 6000) ? Pose.HAND : Pose.NONE;
            default -> Pose.NONE;
        };
    }

    /** Rotate quiet requests with the usual invitations. A recent experience biases her first choice. */
    public Pose affection(Bond bond, long now) {
        if (this == OTHER || bond.mood(now) < 0 || proposal(bond, now) == Pose.NONE) return Pose.NONE;
        int beat = Math.floorMod(now / 1200 + ordinal(), 5);
        boolean remembered = recollection(bond, now) != Pose.NONE;
        if (!remembered && beat < 2) return Pose.NONE;
        Pose first = switch (this) {
            case KOTOBA -> Pose.PILLOW;
            case KOSAKA_AKANE, NEKOYASHIKI, HAIBARA_YUI -> Pose.CURL;
            default -> Pose.RUB;
        };
        Pose option = remembered || beat == 2 ? first : beat == 3 ? Pose.PILLOW : first == Pose.RUB ? Pose.CURL : Pose.RUB;
        return dev.apoc.companion.bond.Together.readyFor(option, bond, this, now) ? option : Pose.NONE;
    }

    /** Take a turn in the existing invitation rotation without displacing remembered promises. */
    public Pose duet(Bond bond, long now) {
        if (this == OTHER || proposal(bond,now) == Pose.NONE) return Pose.NONE;
        int turn = Math.floorMod(now / 1800 + ordinal(), 7);
        int threshold = switch (this) {
            case MAKINO_HARU, SENRYOU -> 1;
            case KOSAKA_AKANE, HAIBARA_YUI -> 3;
            case UZUKI_AKARI -> 5;
            default -> 7;
        };
        Pose idea = switch (turn) {
            case 0 -> Pose.SNUG;
            case 1 -> Pose.DANCE;
            case 2 -> bond.mood(now) >= threshold ? Pose.DANCE : Pose.SNUG;
            default -> Pose.NONE;
        };
        return idea != Pose.NONE && Together.readyFor(idea, bond, this, now) ? idea : Pose.NONE;
    }

    public Pose request(Bond bond, long now) {
        if (bond.affection() < 24 || proposal(bond, now) == Pose.NONE || bond.mood(now) < -3) return Pose.NONE;
        int period = (int) ((now / 1200 + ordinal()) % 4);
        if (period == 0 && recollection(bond, now) == Pose.NONE) return Pose.NONE;
        if (bond.mood(now) < 0) return Pose.LINGER;
        return switch (this) {
            case KOTOBA -> period == 2 ? Pose.BRUSH : Pose.LAP;
            case NEKOYASHIKI, SENRYOU, MAKINO_HARU -> period == 3 ? Pose.LAP : Pose.LINGER;
            case KOSAKA_AKANE, UZUKI_AKARI -> period == 2 ? Pose.LINGER : Pose.BRUSH;
            case HAIBARA_YUI -> period == 1 ? Pose.BRUSH : Pose.LINGER;
            default -> Pose.NONE;
        };
    }

    public Pose proposal(Bond bond, long now) {
        int mood = bond.mood(now);
        if (this == OTHER || !bond.close() || !bond.confides() || mood < -6
                || bond.recent(Bond.Event.HIT, now, 1200)) return Pose.NONE;
        if (mood < 0) return bond.trust() >= 24 ? Pose.LEAN : Pose.NONE;
        Pose remembered = recollection(bond, now);
        if (remembered != Pose.NONE) return remembered;
        return mood >= 5 && bond.affection() >= 26 && bond.trust() >= 18 ? bright : usual;
    }

    public int pause(Bond bond, long now) {
        return pause - Math.min(60, bond.affection()) - Math.clamp(bond.mood(now), -10, 10) * 3;
    }
}
