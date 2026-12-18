package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.speech.LineSpoken;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the squad GameTests hear: every line a companion said ({@link LineSpoken}), kept until taken. */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class SpeechLog {
    private static final List<LineSpoken> HEARD = new CopyOnWriteArrayList<>();

    private SpeechLog() {}

    @SubscribeEvent
    static void spoken(LineSpoken event) {
        HEARD.add(event);
        while (HEARD.size() > 400) HEARD.removeFirst();
    }

    /** The lines said by any of {@code who} since the last call for them; theirs are taken out. */
    static List<LineSpoken> take(CompanionEntity... who) {
        List<LineSpoken> out = new ArrayList<>();
        for (LineSpoken l : HEARD) {
            for (CompanionEntity c : who) {
                if (l.her() == c) {
                    out.add(l);
                    HEARD.remove(l);
                    break;
                }
            }
        }
        return out;
    }

    /** Forgets what {@code who} said so far. */
    static void forget(CompanionEntity... who) {
        take(who);
    }
}
