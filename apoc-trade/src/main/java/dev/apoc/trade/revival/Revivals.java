package dev.apoc.trade.revival;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * A player who dies for good pays the revival fee ({@link RevivalFees}; config {@code [revival] players}): out of his
 * account wherever he is, and what is not in it he owes ({@link Accounts#debt}), to be paid off out of what he is paid
 * from then on ({@code wallet.TradeWallet}). His first few deaths are free. One who only goes down does not die
 * (apoc-medical calls that death off).
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Revivals {
    private Revivals() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (RevivalFees.schedule().players() && player.gameMode.isSurvival()) charge(player);
    }

    private static void charge(ServerPlayer player) {
        long fee = RevivalFees.INSTANCE.fee(player);
        if (fee == 0) return;
        Accounts accounts = Accounts.get(player.server);
        int free = RevivalFees.schedule().free() - accounts.revived(player.getUUID());
        if (free >= 0) {
            player.sendSystemMessage(Component.translatable("apoc_trade.revival.free", free));
            return;
        }
        long paid = Math.min(fee, accounts.balance(player.getUUID()));
        accounts.adjust(player.getUUID(), -paid);
        if (paid == fee) {
            player.sendSystemMessage(Component.translatable("apoc_trade.revival.paid", Mailbox.money(fee)));
            return;
        }
        accounts.owe(player.getUUID(), fee - paid);
        player.sendSystemMessage(Component.translatable("apoc_trade.revival.owed", Mailbox.money(fee), Mailbox.money(paid),
                Mailbox.money(accounts.debt(player.getUUID()))).withStyle(ChatFormatting.RED));
    }
}
