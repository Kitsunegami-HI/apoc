package dev.apoc.meme;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = ApocMeme.MODID)
public final class BathBottle extends PotionItem {
    private static final String UNTIL = "apoc_meme:pink_until";
    private static final int PINK_TICKS = 100;
    static final int CAT_COLOR = 0xffdb97;

    static final int COMPANION_COLOR = 0xffaec6;

    static Properties specialProperties(int color) {
        return new Properties().stacksTo(1).component(DataComponents.POTION_CONTENTS,
                new PotionContents(Optional.empty(), Optional.of(color), List.of()));
    }

    private static List<MobEffectInstance> specialEffects() {
        return List.of(new MobEffectInstance(MobEffects.SATURATION, 600),
                new MobEffectInstance(MobEffects.REGENERATION, 600, 1));
    }

    public BathBottle(Properties properties) { super(properties); }

    @Override
    public ItemStack getDefaultInstance() { return new ItemStack(this); }

    @Override
    public String getDescriptionId(ItemStack stack) { return getDescriptionId(); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        contents.customColor().ifPresent(rgb -> {
            String key = special(stack) ? getDescriptionId()
                    : "item.apoc_meme.bathwater." + WaterColor.of(rgb).name().toLowerCase(Locale.ROOT);
            // Mix the batch colour with white so even very dark samples stay readable.
            int pastel = 0x808080 + ((rgb & 0xfefefe) >>> 1);
            lines.add(Component.translatable(key + ".taste").withStyle(style -> style.withColor(pastel)));
            lines.add(Component.translatable(key + ".note").withStyle(ChatFormatting.GRAY));
            lines.add(Component.empty());
        });
        if (special(stack))
            PotionContents.addPotionTooltip(specialEffects(), lines::add, 1.0f, context.tickRate());
        else super.appendHoverText(stack, context, lines, flag);
    }

    private static boolean special(ItemStack stack) {
        return stack.is(ApocMeme.CAT_BOTTLE.get()) || stack.is(ApocMeme.COMPANION_BOTTLE.get());
    }

    static ItemStack companion(Component name) {
        ItemStack stack = ApocMeme.COMPANION_BOTTLE.toStack();
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.apoc_meme.bathwater.named", name));
        return stack;
    }

    static ItemStack make(String owner, int rgb) {
        WaterColor band = WaterColor.of(rgb);
        Holder<MobEffect> effect = switch (band) {
            case PINK -> MobEffects.LEVITATION;
            case RED -> MobEffects.DAMAGE_BOOST;
            case AMBER -> MobEffects.DIG_SPEED;
            case GREEN -> MobEffects.JUMP;
            case BLUE -> MobEffects.WATER_BREATHING;
            case PURPLE -> MobEffects.NIGHT_VISION;
            case GREY -> MobEffects.MOVEMENT_SPEED;
        };
        boolean pink = band == WaterColor.PINK;
        MobEffectInstance dose = new MobEffectInstance(effect, pink ? PINK_TICKS : 600, 0, false, !pink, true);
        ItemStack stack = new ItemStack(ApocMeme.BOTTLE.get());
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.apoc_meme.bathwater.named", owner));
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(rgb), List.of(dose)));
        return stack;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity drinker) {
        if (special(stack)) {
            // PotionItem treats saturation as instant. Add timed instances so it lasts the full 600 ticks.
            if (!level.isClientSide) specialEffects().forEach(drinker::addEffect);
            return super.finishUsingItem(stack, level, drinker);
        }
        var contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        ItemStack result = super.finishUsingItem(stack, level, drinker);
        if (!level.isClientSide && drinker instanceof Player && drinker.hasEffect(MobEffects.LEVITATION)
                && WaterColor.of(contents.getColor()) == WaterColor.PINK) {
            drinker.getPersistentData().putLong(UNTIL, level.getGameTime() + PINK_TICKS);
        }
        return result;
    }

    @SubscribeEvent
    static void bubbles(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level) || player.tickCount % 3 != 0) return;
        var data = player.getPersistentData();
        if (!data.contains(UNTIL)) return;
        if (!player.hasEffect(MobEffects.LEVITATION) || data.getLong(UNTIL) <= level.getGameTime()) {
            data.remove(UNTIL);
            return;
        }
        level.sendParticles(ApocMeme.BUBBLE.get(), player.getX(), player.getY() + .35,
                player.getZ(), 3, .36, .42, .36, .01);
    }
}
