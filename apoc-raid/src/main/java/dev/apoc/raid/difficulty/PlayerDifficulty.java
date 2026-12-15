package dev.apoc.raid.difficulty;

import com.mojang.serialization.Codec;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.Sorties;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Each player's own difficulty D, 0-100 (decided item 39): days played, extractions and gear, weighted by
 * {@link DifficultyRules}. Death resets none of it; the gear part drops by itself when a player goes out with less.
 * <ul>
 * <li>days: vanilla's play time statistic over 24000;
 * <li>extractions: counted here ({@link #EXTRACTIONS}), kept through death; while the extraction layer is off their
 *     weight goes to days;
 * <li>gear: half armor (armor plus toughness), half the best weapon (its attack damage, or its tier in
 *     {@code #apoc_raid:loadout/tier_1}-{@code tier_5}, which comes first: guns and staves). On a sortie it is everything
 *     the player took out ({@link #loadout}: worn or not, hotbar or not, so moving gear about before setting out changes
 *     nothing), fixed for the sortie ({@code Sortie.gear}); otherwise what they wear and hold ({@link #gear}), averaged
 *     over the last ten minutes or so (smoothed every second, kept with the player: {@link #RECENT_GEAR}).
 * </ul>
 * An admin can fix a player's D ({@link #OVERRIDE}, {@code /apoc_raid difficulty set}).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class PlayerDifficulty {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On players: how many times they extracted. Kept through death. */
    public static final Supplier<AttachmentType<Integer>> EXTRACTIONS = ATTACHMENTS.register("extractions",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT, n -> n != 0).copyOnDeath().build());

    /** On players: a D an admin fixed, or negative for worked out. Kept through death. */
    public static final Supplier<AttachmentType<Float>> OVERRIDE = ATTACHMENTS.register("difficulty_override",
            () -> AttachmentType.builder(() -> -1f).serialize(Codec.FLOAT, d -> d >= 0).copyOnDeath().build());

    /**
     * On players: their gear part averaged over the last ten minutes or so, or negative before the first sample. Saved,
     * so logging out does not reset it, and kept through death, from which it falls by itself. Not sent to clients.
     */
    public static final Supplier<AttachmentType<Float>> RECENT_GEAR = ATTACHMENTS.register("recent_gear",
            () -> AttachmentType.builder(() -> -1f).serialize(Codec.FLOAT, g -> g >= 0).copyOnDeath().build());

    /** The weapon tiers a pack gives guns and staves, 1 to 5: tier n counts as n/5 of a full weapon. */
    public static final List<TagKey<Item>> TIERS = List.of(tier(1), tier(2), tier(3), tier(4), tier(5));

    /** How often the live gear average takes a sample, in ticks. */
    static final int SAMPLE_TICKS = 20;
    /** The live gear average's span: about the last ten minutes. */
    static final double AVERAGE_TICKS = 10 * 60 * 20;

    private PlayerDifficulty() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    private static TagKey<Item> tier(int n) {
        return TagKey.create(Registries.ITEM, ApocRaid.id("loadout/tier_" + n));
    }

    /**
     * What a player's D is made of.
     *
     * @param days        days played
     * @param extractions times extracted
     * @param gear        the gear part, 0-1 (taken out on the sortie, or the recent average)
     * @param fromSortie  whether the gear is what the player took out on their sortie
     * @param worked      D worked out from those
     * @param fixed       the D an admin fixed, if any
     */
    public record Breakdown(double days, int extractions, double gear, boolean fromSortie, double worked, OptionalDouble fixed) {
        /** The D that counts. */
        public double d() {
            return fixed.orElse(worked);
        }
    }

    /** A player's D, by the running config. */
    public static double of(ServerPlayer player) {
        return breakdown(player, RaidConfig.difficulty()).d();
    }

    public static Breakdown breakdown(ServerPlayer player, DifficultyRules rules) {
        double days = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 24000.0;
        int extractions = player.getData(EXTRACTIONS);
        Sortie sortie = Sorties.current(player);
        boolean fromSortie = sortie.active() && sortie.gear() >= 0;
        double gear;
        if (fromSortie) {
            gear = sortie.gear();
        } else {
            float recent = player.getData(RECENT_GEAR);
            gear = recent >= 0 ? recent : gear(player, rules); // worked out only before the first sample
        }
        double worked = rules.difficulty(rules.daysPart(days), rules.extractionsPart(extractions), gear, RaidConfig.sortieEnabled());
        float fixed = player.getData(OVERRIDE);
        return new Breakdown(days, extractions, gear, fromSortie, worked, fixed >= 0 ? OptionalDouble.of(Math.min(100, fixed)) : OptionalDouble.empty());
    }

    /** Fixes a player's D (0-100), or with empty lets it be worked out again. */
    public static void fix(ServerPlayer player, OptionalDouble d) {
        if (d.isPresent()) player.setData(OVERRIDE, (float) Math.max(0, Math.min(100, d.getAsDouble())));
        else player.removeData(OVERRIDE);
    }

    /** Counts an extraction towards the player's D. */
    public static void extracted(ServerPlayer player) {
        player.setData(EXTRACTIONS, player.getData(EXTRACTIONS) + 1);
    }

    /**
     * The gear part of what the player wears and holds now, 0-1: the armor worn, and the best weapon on the hotbar or in
     * the off hand. Armor is read off the pieces (what each gives in its slot), not the player's attributes, so potions
     * and the like do not count.
     */
    public static double gear(Player player, DifficultyRules rules) {
        double armor = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) armor += armor(player.getItemBySlot(slot), slot);
        double weapon = weapon(player.getOffhandItem(), rules);
        for (int slot = 0; slot < 9; slot++) weapon = Math.max(weapon, weapon(player.getInventory().getItem(slot), rules));
        return rules.gearPart(armor, weapon);
    }

    /**
     * The gear part of everything the player takes out, 0-1, as a sortie sets out: for each armor slot the best piece for
     * it, worn or anywhere in the inventory, and the best weapon anywhere in the inventory or the off hand. Moving gear
     * off the body or the hotbar before setting out, to put it back on after, changes nothing (#87); nor does putting it in
     * the chest rig or the backpack (apoc-gear). What is in the secure box does not count.
     */
    public static double loadout(Player player, DifficultyRules rules) {
        List<ItemStack> carried = new java.util.ArrayList<>(player.getInventory().items);
        IItemHandlerModifiable inside = Worn.query().carried(player);
        for (int i = 0; i < inside.getSlots(); i++) carried.add(inside.getStackInSlot(i));
        double armor = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            double best = armor(player.getItemBySlot(slot), slot);
            for (ItemStack stack : carried) {
                if (!stack.isEmpty() && player.getEquipmentSlotForItem(stack) == slot) best = Math.max(best, armor(stack, slot));
            }
            armor += best;
        }
        double weapon = weapon(player.getOffhandItem(), rules);
        for (ItemStack stack : carried) weapon = Math.max(weapon, weapon(stack, rules));
        return rules.gearPart(armor, weapon);
    }

    private static final List<EquipmentSlot> ARMOR_SLOTS = Arrays.stream(EquipmentSlot.values())
            .filter(s -> s.getType() == EquipmentSlot.Type.HUMANOID_ARMOR).toList();

    /** What one piece gives in {@code slot}: armor plus toughness. */
    static double armor(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) return 0;
        double[] sum = {0};
        stack.forEachModifier(slot, (attribute, modifier) -> {
            boolean counts = attribute.value() == Attributes.ARMOR.value() || attribute.value() == Attributes.ARMOR_TOUGHNESS.value();
            if (counts && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += modifier.amount();
        });
        return sum[0];
    }

    /** One item's weapon part, 0-1: its loadout tier if it has one, else by its attack damage in the main hand. */
    static double weapon(ItemStack stack, DifficultyRules rules) {
        if (stack.isEmpty()) return 0;
        for (int n = TIERS.size(); n >= 1; n--) if (stack.is(TIERS.get(n - 1))) return n / (double) TIERS.size();
        double[] damage = {1}; // a player's own base attack damage
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ATTACK_DAMAGE.value() && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                damage[0] += modifier.amount();
            }
        });
        return rules.weaponPart(damage[0]);
    }

    /** Takes a sample of each player's gear for the recent average, every second. */
    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % SAMPLE_TICKS != 0) return;
        sample(player, RaidConfig.difficulty());
    }

    /** Takes one sample of the player's gear into their recent average (the first sample starts it). */
    public static void sample(ServerPlayer player, DifficultyRules rules) {
        double now = gear(player, rules);
        float old = player.getData(RECENT_GEAR);
        double alpha = SAMPLE_TICKS / AVERAGE_TICKS;
        player.setData(RECENT_GEAR, (float) (old < 0 ? now : old + (now - old) * alpha));
    }
}
