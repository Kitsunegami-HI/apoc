package dev.apoc.trade.recycler;

import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.wallet.Accounts;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;

/**
 * What a recycler's screen shows one player, worked out on the server: what each of their 36 inventory slots would fetch
 * per item (or why the recycler does not take it), today's cap and what is left of it, and their balance. The screen
 * keeps the player's picks itself and works out the total with {@link Recycling#allocate}, as the server will.
 *
 * @param missing the trade point names a recycler profile the data packs do not have
 */
public record RecyclerView(Component title, boolean missing, long balance, long cap, long capLeft, List<SlotQuote> slots) {
    /** One inventory slot: its price per item, or why it is not taken. */
    public record SlotQuote(long unit, RecyclerProfile.Refusal refusal) {}

    public static RecyclerView build(ServerPlayer player, ResourceLocation profileId, @Nullable RecyclerProfile profile) {
        long balance = Accounts.get(player.server).total(player.getUUID());
        long cap = TradeConfig.rules().recyclerDailyCap();
        long capLeft = Recycling.capLeft(player);
        List<SlotQuote> slots = new ArrayList<>(PointMenu.INVENTORY_SLOTS);
        Inventory inv = player.getInventory();
        for (int i = 0; i < PointMenu.INVENTORY_SLOTS; i++) {
            if (profile == null) {
                slots.add(new SlotQuote(0, inv.getItem(i).isEmpty() ? RecyclerProfile.Refusal.EMPTY : RecyclerProfile.Refusal.NOT_TAKEN));
            } else {
                RecyclerProfile.Appraisal a = profile.appraise(inv.getItem(i));
                slots.add(new SlotQuote(a.unit(), a.refusal()));
            }
        }
        Component title = profile == null ? Component.translatable("apoc_trade.recycler.missing", profileId.toString())
                : Component.translatable("apoc_trade.recycler.title");
        return new RecyclerView(title, profile == null, balance, cap, capLeft, slots);
    }

    /** The quote for inventory slot {@code slot}. */
    public SlotQuote slot(int slot) {
        return slot >= 0 && slot < slots.size() ? slots.get(slot) : new SlotQuote(0, RecyclerProfile.Refusal.EMPTY);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RecyclerView> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, v.title());
                buf.writeBoolean(v.missing());
                buf.writeVarLong(v.balance());
                buf.writeVarLong(v.cap());
                buf.writeVarLong(v.capLeft());
                buf.writeVarInt(v.slots().size());
                for (SlotQuote q : v.slots()) {
                    buf.writeVarLong(q.unit());
                    buf.writeEnum(q.refusal());
                }
            },
            buf -> {
                Component title = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
                boolean missing = buf.readBoolean();
                long balance = buf.readVarLong();
                long cap = buf.readVarLong();
                long capLeft = buf.readVarLong();
                int n = buf.readVarInt();
                if (n < 0 || n > PointMenu.INVENTORY_SLOTS) throw new IllegalArgumentException("not an inventory: " + n + " slots");
                List<SlotQuote> slots = new ArrayList<>(n);
                for (int i = 0; i < n; i++) slots.add(new SlotQuote(buf.readVarLong(), buf.readEnum(RecyclerProfile.Refusal.class)));
                return new RecyclerView(title, missing, balance, cap, capLeft, slots);
            });
}
