package dev.apoc.trade.wallet;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.value.Values;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Settles each player's mailbox when they log in and tells them what came and went while they were away.
 *
 * <p>A reason shows as the translation {@code apoc_trade.reason.<namespace>.<path>} (slashes in the path become dots),
 * or as its id when no language file has one: a mod that pays or charges players adds the key for its own reasons.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Mailbox {
    /** At most this many entries are listed at login; the rest are counted. */
    static final int MAX_LINES = 8;

    private Mailbox() {}

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) settle(player);
    }

    /** Moves the player's mailbox into their balance and tells them; nothing if it is empty. */
    public static void settle(ServerPlayer player) {
        Accounts accounts = Accounts.get(player.server);
        List<Accounts.Mail> mail = accounts.settle(player.getUUID());
        if (mail.isEmpty()) return;
        player.sendSystemMessage(Component.translatable("apoc_trade.mail.header").withStyle(ChatFormatting.GOLD));
        int from = Math.max(0, mail.size() - MAX_LINES);
        if (from > 0) {
            player.sendSystemMessage(Component.translatable("apoc_trade.mail.earlier", from).withStyle(ChatFormatting.GRAY));
        }
        for (Accounts.Mail m : mail.subList(from, mail.size())) {
            player.sendSystemMessage(Component.translatable("apoc_trade.mail.entry", signed(m.amount()), reason(m.reason())));
        }
        player.sendSystemMessage(Component.translatable("apoc_trade.mail.balance", money(accounts.balance(player.getUUID()))));
    }

    /** An amount of money as players read it. */
    public static MutableComponent money(long amount) {
        return Component.translatable("apoc_trade.money", amount);
    }

    /** An amount of money that may have a fraction: a price for one, say. */
    public static MutableComponent money(double amount) {
        return Component.translatable("apoc_trade.money", Values.text(amount));
    }

    /** An amount with its sign, green when paid in and red when taken out. */
    public static Component signed(long amount) {
        return amount >= 0
                ? Component.translatable("apoc_trade.money.in", amount).withStyle(ChatFormatting.GREEN)
                : Component.translatable("apoc_trade.money.out", -amount).withStyle(ChatFormatting.RED);
    }

    /** A reason for a payment as players read it. */
    public static Component reason(ResourceLocation reason) {
        String key = "apoc_trade.reason." + reason.getNamespace() + "." + reason.getPath().replace('/', '.');
        return Component.translatableWithFallback(key, reason.toString());
    }
}
