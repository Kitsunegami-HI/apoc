package dev.apoc.ark.voyage;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.ark.ApocArk;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.slf4j.Logger;

/**
 * The ark's fuel. It has one tank, for everyone ({@link ArkVoyage#fuel}); a voyage burns {@code [voyage] fuelPerRegion}
 * for each region it crosses as it sets off ({@link #cost}). What is fuel is data: the items of the tag
 * {@code #apoc_ark:fuel}, each worth the {@code amount} the data map {@code apoc_ark:fuel} gives it (1 where it gives
 * none). They go into the tank by being used on the chart table, the whole stack in hand at once ({@link #refuel}); they
 * do not come out again.
 */
public final class Fuel {
    private static final Logger LOG = LogUtils.getLogger();
    public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM, ApocArk.id("fuel"));
    /** Putting fuel in the tank, for {@link PlayerActionEvent}. */
    public static final ResourceLocation REFUEL = ApocArk.id("refuel");

    /** How much fuel one item is. */
    public record Amount(int amount) {
        public static final Codec<Amount> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(Amount::amount)
        ).apply(i, Amount::new));
    }

    /** {@code data/<namespace>/data_maps/item/fuel.json}: how much each fuel item is. */
    public static final DataMapType<Item, Amount> AMOUNTS = DataMapType.builder(ApocArk.id("fuel"), Registries.ITEM, Amount.CODEC).build();

    private Fuel() {}

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(AMOUNTS);
    }

    /** How much fuel one of {@code stack}'s items is: 0 if it is not fuel. */
    public static int each(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(TAG)) return 0;
        Amount amount = stack.getItemHolder().getData(AMOUNTS);
        return amount == null ? 1 : amount.amount();
    }

    /**
     * How many regions a voyage of {@code blocks} crosses: a region's width ({@code regionBlocks}) of the way, or part of
     * one, each; at least one.
     */
    public static int regions(double blocks, int regionBlocks) {
        return Math.max(1, (int) Math.ceil(blocks / Math.max(1, regionBlocks) - 1e-6));
    }

    /** What a voyage of {@code blocks} burns at {@code perRegion} a region of {@code regionBlocks}. */
    public static int cost(double blocks, int regionBlocks, int perRegion) {
        return (int) Math.min(Integer.MAX_VALUE, (long) regions(blocks, regionBlocks) * Math.max(0, perRegion));
    }

    /**
     * {@code player} uses what is in {@code hand} on a chart table: if it is fuel, all of it goes into the tank, and they
     * are told how much there is now. False if it is not fuel, or putting it in was refused.
     */
    public static boolean refuel(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        int each = each(stack);
        if (each <= 0) return false;
        PlayerActionEvent check = PlayerActionEvent.check(player, REFUEL);
        if (check.isCanceled()) {
            if (check.reason() != null) player.displayClientMessage(check.reason(), true);
            return false;
        }
        int count = stack.getCount();
        Item item = stack.getItem();
        long amount = (long) each * count;
        int now = ArkVoyage.get(player.server).addFuel((int) Math.min(Integer.MAX_VALUE, amount));
        stack.shrink(count);
        LOG.info("{} put {} fuel in the ark's tank ({} of {}); it holds {}", player.getGameProfile().getName(), amount, count, item, now);
        player.displayClientMessage(Component.translatable("apoc_ark.fuel.added", amount, now), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.8f, 0.8f);
        return true;
    }
}
