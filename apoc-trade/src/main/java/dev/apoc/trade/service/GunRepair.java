package dev.apoc.trade.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunWear;
import dev.apoc.trade.value.Values;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Repairing a gun that wears ({@link GunWear}) as far as it goes, among a merchant's services
 * {@code {"gun_repair": {"loss": 0.06, "price": 0.65}}}.
 *
 * @param loss how much of what it is given back it can never have again
 * @param rate what it would cost to give it back all that a new one has, as a share of what it is worth
 */
public record GunRepair(double loss, double rate) implements MerchantService {
    public static final Codec<GunRepair> CODEC = RecordCodecBuilder.<GunRepair>create(i -> i.group(
            Codec.doubleRange(0, 1000).fieldOf("loss").forGetter(GunRepair::loss),
            Codec.doubleRange(0, 1000).fieldOf("price").forGetter(GunRepair::rate)
    ).apply(i, GunRepair::new)).fieldOf("gun_repair").codec();

    @Override
    public String id() {
        return "gun_repair";
    }

    @Override
    public boolean available() {
        return ApocServices.present(GunWear.KEY);
    }

    @Override
    public boolean applies(ItemStack stack) {
        return repair(stack.copy()) > 0;
    }

    @Override
    public long price(ItemStack stack) {
        return Math.max(1, (long) Math.ceil(Values.each(stack) * rate * repair(stack.copy()) - 1e-6));
    }

    @Override
    public List<Component> outcome(ItemStack stack) {
        ItemStack after = stack.copy();
        repair(after);
        GunWear wear = GunWear.get();
        return List.of(
                Component.translatable("apoc_trade.service.gun_repair.left", percent(wear.left(stack)), percent(wear.left(after))),
                Component.translatable("apoc_trade.service.gun_repair.most", percent(wear.most(stack)), percent(wear.most(after))));
    }

    @Override
    public void apply(ServerPlayer player, ItemStack stack) {
        repair(stack);
    }

    /** Returns how much it gave back. */
    private double repair(ItemStack stack) {
        return GunWear.get().repair(stack, 1, loss);
    }

    private static String percent(double share) {
        return Math.round(share * 100) + "%";
    }
}
