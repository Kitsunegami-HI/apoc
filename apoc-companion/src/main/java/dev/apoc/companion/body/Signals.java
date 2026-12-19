package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Squads;
import java.util.Map;
import net.minecraft.network.chat.Component;

/**
 * Hand signals (design doc: companions, squad AI, 停火: 不说话，只打手势): holding fire, she signals instead of speaking. The
 * signals' clips are a batch proposed to the lead (the companion spec, 第四批); until they come, each plays as the wave
 * ({@code act_welcome}, the client's stand-in), and her line shows quietly as a whisper on the screen, as all she says
 * holding fire does ({@link Speech#quiet}).
 */
public final class Signals {
    /** The signals, and their clips (the action layer) and lengths (ticks). */
    public enum Signal {
        /** 停: a flat hand up. Wait, hold back. */
        STOP("act_sign_stop", 20),
        /** 跟上: a beckon. Come on, go. */
        COME("act_sign_come", 20),
        /** 前面有敌人: a flat hand, palm down, toward them. */
        ENEMY("act_sign_enemy", 24),
        /** 集合: a circle overhead. */
        REGROUP("act_sign_regroup", 24),
        /** 指方向: an arm out, pointing; a count on the fingers. */
        POINT("act_sign_point", 20);

        public final String clip;
        public final int ticks;

        Signal(String clip, int ticks) {
            this.clip = clip;
            this.ticks = ticks;
        }
    }

    private Signals() {}

    /**
     * She says {@code event} with {@code fills}; holding fire, she gives {@code signal} with it. Whether her line was taken
     * ({@link Speech#say}).
     */
    public static boolean say(CompanionEntity her, String event, Map<String, Component> fills, Signal signal) {
        boolean taken = Speech.say(her, event, fills);
        if (taken && signalling(her)) her.act(signal.clip, signal.ticks);
        return taken;
    }

    /** Whether she signals rather than speaks: her player has her hold fire. */
    public static boolean signalling(CompanionEntity her) {
        return her.getOwnerUUID() != null && Squads.orders(her.getOwnerUUID()).engagement() == Engagement.HOLD_FIRE;
    }
}
