package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.Adrift;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.TornCloud;
import dev.apoc.lib.service.ArkQuery;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * 瓶中黑云: held in hand and used for a second it takes whoever holds it where a torn cloud would, by the same numbers
 * ({@code apoc_anomaly:torn_cloud}), them alone, and is gone. It is a way out, to nobody knows where.
 */
public class BottledCloudItem extends RelicItem {
    /** How long it is held for, in ticks. */
    public static final int HOLD = 20;
    private static final ResourceLocation TORN = ApocAnomaly.id("torn_cloud");

    public BottledCloudItem(Properties properties) {
        super(properties);
    }

    /** Aboard the ark it will not open: nobody leaves it that way. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (ArkQuery.get().aboard(level)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.apoc_anomaly.bottled_cloud.aboard"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity who) {
        return HOLD;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        if (!(level instanceof ServerLevel server)) return stack;
        AnomalyKind torn = server.registryAccess().registryOrThrow(AnomalyKind.KEY).get(TORN);
        if (torn == null || !(torn.behaviour() instanceof TornCloud(Adrift adrift))) return stack;
        double x = who.getX(), y = who.getY(0.6), z = who.getZ();
        if (!adrift.send(server, who)) return stack;
        // And where they were: a wisp, and the sound of it.
        server.sendParticles(ParticleTypes.SQUID_INK, x, y, z, 24, 0.3, 0.5, 0.3, 0.06);
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(TORN.withSuffix(".goes_off"));
        if (sound != null) server.playSound(null, x, y, z, sound, SoundSource.PLAYERS, 1, 1.1f);
        stack.consume(1, who);
        return stack;
    }
}
