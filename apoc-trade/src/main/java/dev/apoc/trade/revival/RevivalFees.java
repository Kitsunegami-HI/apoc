package dev.apoc.trade.revival;

import dev.apoc.lib.service.RevivalFee;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.trust.Trust;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * The revival fee (design doc: trade, 复苏费; lib 1.27.0 {@link RevivalFee}): a set sum by how far the infirmary's
 * faction trusts the one who pays, from {@code [revival]} in apoc-trade's server config: {@code faction} (the church's
 * clinic by default) and {@code fees}, one for each level of trust from 1 up, the last for every level past it. One
 * schedule for every revival aboard: a companion of his who counted as dead, and he himself ({@link Revivals}, with the
 * debt and the newcomer's waiver, which are his alone). An empty list is no fee.
 */
public final class RevivalFees implements RevivalFee {
    public static final RevivalFees INSTANCE = new RevivalFees();
    /** The infirmary's people: the church's clinic. */
    public static final ResourceLocation CLINIC = ApocTrade.id("clinic");

    /**
     * Whose trust sets the fee, and the fee at each level from 1 up; whether players pay it for themselves, how many of
     * their deaths are free first, and how much of what they are paid goes to what they owe.
     */
    public record Schedule(ResourceLocation faction, List<Long> fees, boolean players, int free, double debtShare) {
        /** For companions alone. */
        public Schedule(ResourceLocation faction, List<Long> fees) {
            this(faction, fees, false, 0, 0);
        }
    }

    private static volatile @Nullable Schedule override;

    private RevivalFees() {}

    /** The schedule as the config has it, or as a GameTest put in its place. */
    public static Schedule schedule() {
        Schedule o = override;
        if (o != null) return o;
        ResourceLocation faction = TradeConfig.revivalFaction();
        return new Schedule(faction != null ? faction : CLINIC, TradeConfig.revivalFees(), TradeConfig.revivalPlayers(), TradeConfig.revivalFree(), TradeConfig.debtShare());
    }

    /** For GameTests: go by {@code schedule} instead of the config until called again with null. */
    public static void override(@Nullable Schedule schedule) {
        override = schedule;
    }

    /** The fee at trust {@code level} (1 up) by {@code fees}: the last for every level past the list; 0 for none. */
    public static long at(List<Long> fees, int level) {
        if (fees.isEmpty()) return 0;
        return Math.max(0, fees.get(Math.max(0, Math.min(level, fees.size()) - 1)));
    }

    @Override
    public long fee(ServerPlayer payer) {
        Schedule s = schedule();
        return at(s.fees(), Trust.level(payer, s.faction()));
    }
}
