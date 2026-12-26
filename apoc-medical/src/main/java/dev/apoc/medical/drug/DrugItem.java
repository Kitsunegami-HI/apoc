package dev.apoc.medical.drug;

import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.radiation.Radiation;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A medical item: what it does is its drug data ({@link Drug}), found by the item. Used on oneself by holding the use key
 * for the drug's use time (longer while downed); the server then picks the part it goes on ({@link Drugs#choose}). If
 * there is nothing to use it on, the use does not start and the item is kept. An item that has uses (a field kit) loses
 * one per use instead of going.
 *
 * <p>Whether a use is surgery (a surgery kit on oneself, on a surgery bed or off one, {@link Surgery}) is decided as it
 * begins, with the part and where, and kept: it ends as that surgery or, if a bed it began on has been left or the part
 * no longer needs it, as nothing, nothing spent. Any other use is a plain one to the end, its part picked when it is done.
 */
public class DrugItem extends Item {
    /** The surgery each player's use in hand began as, by the item: server side, until the use is done or another begins. */
    private static final Map<Player, Operation> OPERATIONS = Collections.synchronizedMap(new WeakHashMap<>());

    private record Operation(Item item, Part part, Surgery.Site site) {}

    public DrugItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        DrugSync.Info info = DrugSync.info(this);
        if (info == null) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer server) {
            OPERATIONS.remove(server);
            ResourceLocation id = Drugs.idOf(this);
            Drug drug = id == null ? null : Drugs.get(id);
            if (drug == null) return InteractionResultHolder.pass(stack);
            Drugs.Choice choice = Drugs.choose(Bodies.of(server), id, drug, Surgery.Site.of(Lying.is(server)));
            if (choice instanceof Drugs.Nothing nothing) {
                server.displayClientMessage(nothing.reason(), true);
                return InteractionResultHolder.fail(stack);
            }
            if (Radiation.needsBed(server, drug)) {
                server.displayClientMessage(Component.translatable("apoc_medical.drug.needs_bed"), true);
                return InteractionResultHolder.fail(stack);
            }
            Component lacks = drug.lacks(server, stack);
            if (lacks != null) {
                server.displayClientMessage(lacks, true);
                return InteractionResultHolder.fail(stack);
            }
            if (choice instanceof Drugs.On on && on.surgery()) OPERATIONS.put(server, new Operation(this, on.part(), on.site()));
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        DrugSync.Info info = DrugSync.info(this);
        if (info == null) return 0;
        return Drugs.useTicks(Math.max(1, info.useTicks()), entity instanceof Player p && Downed.is(p));
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        DrugSync.Info info = DrugSync.info(this);
        return info == null ? UseAnim.NONE : info.animation().anim;
    }

    /**
     * Each beat of the motion's sound (#132), from the server so everyone near hears it, the user too. Timed by the use's
     * progress ({@link DrugMotion}) over the length it started with ({@link UseClock}, wound here on both sides), as the
     * motion is drawn.
     */
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        int length = UseClock.tick(entity, remaining);
        if (level.isClientSide) return;
        DrugSync.Info info = DrugSync.info(this);
        if (info == null || !DrugMotion.soundsNow(info.animation(), length, remaining - 1)) return;
        SoundEvent sound = DrugSounds.of(info.animation());
        if (sound != null) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), sound, entity.getSoundSource(), 0.8f,
                    0.95f + level.random.nextFloat() * 0.1f);
        }
    }

    /** The drink motion's own sound event, vanilla's drinking for now. */
    @Override
    public SoundEvent getDrinkingSound() {
        return DrugSounds.DRINK.get();
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return stack;
        ResourceLocation id = Drugs.idOf(this);
        Drug drug = id == null ? null : Drugs.get(id);
        if (drug == null) return stack;
        Operation operation = OPERATIONS.remove(player);
        Drugs.Result result = operation != null && operation.item() == this ? Drugs.operate(player, player, id, operation.part(), operation.site())
                : Drugs.administer(player, id);
        if (result == Drugs.Result.USED && !player.getAbilities().instabuild) {
            if (stack.isDamageableItem()) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
            else stack.shrink(drug.count());
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        DrugSync.Info info = DrugSync.info(this);
        if (info == null) return;
        tooltip.add(Component.translatable("apoc_medical.drug.tier." + info.tier().getSerializedName()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(info.rule().prosthetic() ? "apoc_medical.drug.target.prosthetic"
                : "apoc_medical.drug.target." + info.target().getSerializedName()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_medical.drug.use_time", String.format(java.util.Locale.ROOT, "%.1f", info.useTicks() / 20f))
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
