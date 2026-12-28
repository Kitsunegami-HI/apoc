package dev.apoc.companion.bond;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Bond.Event;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together.Pose;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

/** No benefit to selling, consuming, or repeatedly asking for a keepsake. */
public final class Memento extends Item {
    public Memento(Properties properties) { super(properties); }

    public record Profile(String id, Item snack, Event favourite, Event alternative) {
        public Event occasion(Bond bond) {
            if (bond.memories().containsKey(favourite)) return favourite;
            if (bond.memories().containsKey(alternative)) return alternative;
            var shared = bond.recent().stream().filter(m -> m.event() != Event.HIT).toList();
            return shared.size() >= 4 ? shared.getFirst().event() : null;
        }
        public ItemStack display(boolean unique) {
            return unique ? ApocCompanion.MEMENTOS.get(id).get().getDefaultInstance() : snack.getDefaultInstance();
        }
    }

    private static final Map<String, Profile> PROFILES = Map.of(
            "senryou", new Profile("shop_pass", Items.COOKIE, Event.MEAL, Event.FOOD),
            "nekoyashiki", new Profile("shadow_charm", Items.DRIED_KELP, Event.COMPANY, Event.COVER),
            "kotoba", new Profile("snow_prescription", Items.APPLE, Event.AID, Event.RESCUE),
            "kosaka_akane", new Profile("moon_bell", Items.SWEET_BERRIES, Event.COVER, Event.COMPANY),
            "uzuki_akari", new Profile("paused_watch", Items.BAKED_POTATO, Event.BREACH, Event.COVER),
            "makino_haru", new Profile("rescue_tags", Items.BREAD, Event.JOINT_RESCUE, Event.RESCUE),
            "haibara_yui", new Profile("star_wrapper", Items.PUMPKIN_PIE, Event.SHARED_FIND, Event.POINT));

    public static Profile of(CompanionEntity c) {
        String role = c.character().getPath();
        return ApocCompanion.id(role).equals(c.character()) ? PROFILES.get(role) : null;
    }

    public static final int PASS = 16, RELEASE = 38;
    public static boolean handing(CompanionEntity c) {
        var reply = Together.reply(c.reaction());
        return c.togetherPose() == Pose.OFFER && (reply == Reply.TOKEN || reply == Reply.SNACK);
    }

    public static boolean wantsSnack(ServerPlayer p) {
        return p.getFoodData().getFoodLevel() <= 12 || p.getHealth() < p.getMaxHealth() * .85f;
    }

    public static Reply choose(Profile profile, Bond b, long now, boolean given, boolean hungry, boolean snackReady) {
        if (profile == null || b.rapport() != Bond.Rapport.TRUSTED || b.mood(now) < 0
                || b.recent(Event.HIT, now, 2400)) return Reply.NONE;
        if (!given && b.affection() >= 28 && b.trust() >= 22 && profile.occasion(b) != null) return Reply.TOKEN;
        return hungry && snackReady ? Reply.SNACK : Reply.NONE;
    }

    public static ItemStack signed(Profile profile, ServerPlayer player, CompanionEntity giver, Event occasion) {
        var stack = profile.display(true);
        long day = Math.max(0, player.serverLevel().getDayTime() / 24000) + 1;
        var tag = new CompoundTag();
        tag.putUUID("giver", giver.getUUID());
        tag.putUUID("recipient", player.getUUID());
        tag.putString("occasion", occasion.key());
        tag.putLong("day", day);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.translatable("apoc_companion.gift.from", giver.getName(), player.getName(), day).withStyle(ChatFormatting.GOLD),
                Component.translatable("apoc_companion.gift.reason", Component.translatable("apoc_companion.bond.event." + occasion.key())).withStyle(ChatFormatting.AQUA),
                Component.translatable(stack.getDescriptionId() + ".note").withStyle(ChatFormatting.GRAY))));
        return stack;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            if (!dev.apoc.lib.event.PlayerActionEvent.allowed(p, ApocCompanion.id("read_memento")))
                return InteractionResultHolder.fail(stack);
            var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (data.hasUUID("recipient") && p.getUUID().equals(data.getUUID("recipient")) && data.hasUUID("giver")
                    && p.serverLevel().getEntity(data.getUUID("giver")) instanceof CompanionEntity c
                    && p.getUUID().equals(c.getOwnerUUID()) && c.isAlive() && c.relaxed() && !c.downed() && !c.limp()
                    && c.distanceToSqr(p) <= 16 && p.hasLineOfSight(c) && !c.together().engaged()
                    && !dev.apoc.companion.squad.Squads.orders(p).engagement().quiet()
                    && of(c) != null && of(c).display(true).is(this)) {
                p.displayClientMessage(Component.translatable("apoc_companion.together.says", c.getName(),
                        Component.translatable(stack.getDescriptionId() + ".recall")), true);
            } else p.displayClientMessage(Component.translatable(stack.getDescriptionId() + ".note"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
