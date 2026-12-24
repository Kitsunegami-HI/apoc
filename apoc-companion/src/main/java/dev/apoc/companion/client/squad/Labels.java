package dev.apoc.companion.client.squad;

import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.WheelEntry;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/** The words for the squad's commands, from the lang files. */
final class Labels {
    private Labels() {}

    static Component kind(PingKind kind) {
        return Component.translatable("apoc_companion.ping." + kind.key());
    }

    static Component order(OrderKind order) {
        return Component.translatable("apoc_companion.order." + order.key());
    }

    static Component engagement(Engagement engagement) {
        return Component.translatable("apoc_companion.engagement." + engagement.key());
    }

    /** An entry's name on the wheel; selecting reads "let her go" when she is selected already. */
    static Component entry(WheelEntry entry, boolean selectedAlready) {
        if (entry == WheelEntry.DOWNTIME && SquadClient.downtime()) return Component.translatable("apoc_companion.wheel.downtime.off");
        return Component.translatable("apoc_companion.wheel." + entry.key() + (entry == WheelEntry.SELECT && selectedAlready ? ".off" : ""));
    }

    /** What an entry does, under the wheel. */
    static Component description(WheelEntry entry, boolean selectedAlready) {
        if (entry == WheelEntry.DOWNTIME && SquadClient.downtime()) return Component.translatable("apoc_companion.wheel.downtime.off.desc");
        return Component.translatable("apoc_companion.wheel." + entry.key() + (entry == WheelEntry.SELECT && selectedAlready ? ".off" : "") + ".desc");
    }

    /** Whom an order is for: the companion named, or the whole squad. */
    static Component recipient(@Nullable Component to) {
        return to != null ? to : Component.translatable("apoc_companion.squad.all");
    }
}
