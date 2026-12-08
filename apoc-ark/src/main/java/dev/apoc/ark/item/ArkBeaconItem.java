package dev.apoc.ark.item;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.ArkQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * The beacon (in the pack, the ark beacon), for M1's internal tests: use it anywhere off the ark to come aboard at the
 * arrivals hall. Not consumed; operators get it from the operator items tab or {@code /give}. The standalone mod's
 * beacon that wakes a ruined fortress comes in M3a.
 */
public final class ArkBeaconItem extends Item {
    public static final ResourceLocation ISSUER = ApocArk.id("beacon");
    static final int COOLDOWN_TICKS = 100;

    public ArkBeaconItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        if (level.dimension().equals(ArkDimension.key())) {
            player.displayClientMessage(Component.translatable("apoc_ark.beacon.aboard"), true);
            return InteractionResultHolder.fail(stack);
        }
        Optional<ArkState.Spot> arrivals = ArkQueryImpl.spot(sp.server, ArkQuery.Return.EXTRACTED);
        if (arrivals.isEmpty() || !ArkTravel.bringAboard(sp, arrivals.get(), ISSUER)) {
            player.displayClientMessage(Component.translatable("apoc_ark.beacon.no_ark"), true);
            return InteractionResultHolder.fail(stack);
        }
        sp.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_ark.ark_beacon.desc").withStyle(ChatFormatting.GRAY));
    }
}
