package dev.apoc.trade;

import dev.apoc.lib.data.Milestones;
import net.minecraft.resources.ResourceLocation;

/** The firsts in trade that a player gets an advancement for ({@link Milestones}). */
public final class TradeMilestones {
    /** Bought from or sold to a merchant, or had one do something else for money. */
    public static final ResourceLocation TRADE = ApocTrade.id("trade");
    /** Handed in a commission. */
    public static final ResourceLocation COMMISSION = ApocTrade.id("commission");
    /** Rose in a faction's trust. */
    public static final ResourceLocation TRUST = ApocTrade.id("trust");
    /** Unlocked something, by research or any other way. */
    public static final ResourceLocation UNLOCK = ApocTrade.id("unlock");
    /** Was paid a bounty. */
    public static final ResourceLocation BOUNTY = ApocTrade.id("bounty");

    private TradeMilestones() {}
}
