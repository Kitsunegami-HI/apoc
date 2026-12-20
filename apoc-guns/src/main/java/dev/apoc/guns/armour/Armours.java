package dev.apoc.guns.armour;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.GunsConfig;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.body.BodyPart;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What protects which part against bullets (design doc, guns, M3.5 plan). Which pieces are armour against bullets, and
 * how good, is data, {@code data/<namespace>/apoc_guns/armor/<name>.json}:
 * {@code {"apoc_guns:plate_carrier": {"class": 4, "points": 65, "blunt": 0.25}}}, with {@code covers} to name other parts
 * than its slot's (only those its slot is asked of). Anything else worn that gives armour, vanilla's of any material,
 * counts as class 1, over the parts apoc-medical has it cover. Clients are sent the data, for tooltips.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class Armours {
    /** How much protection a class is worth, against a bullet's penetration. */
    public static final double PER_CLASS = 10;
    /** A bullet this much better than the armour always gets through; this much worse, never; between, as far as it goes. */
    public static final double MARGIN = 10;

    private static volatile Map<ResourceLocation, Protection> now = Map.of();

    /**
     * @param level  its class, 1–5 (more is allowed)
     * @param points how much it takes before it is worn through: the damage of the bullets it has taken, as {@link Ballistics} counts it
     * @param blunt  how much of a bullet it stops still hurts, as a blow
     * @param covers the parts it covers; by default those of its slot (head; chest and abdomen; legs)
     */
    public record Protection(int level, double points, double blunt, Optional<List<BodyPart>> covers) {
        private static final Codec<BodyPart> PART = Codec.STRING.comapFlatMap(name -> {
            for (BodyPart p : BodyPart.values()) if (p.name().toLowerCase(Locale.ROOT).equals(name)) return DataResult.success(p);
            return DataResult.error(() -> "No such part: " + name);
        }, p -> p.name().toLowerCase(Locale.ROOT));
        public static final Codec<Protection> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 100).fieldOf("class").forGetter(Protection::level),
                Codec.doubleRange(0, 100_000).optionalFieldOf("points", 0.0).forGetter(Protection::points),
                // More than nothing: a hit of none on a player is no hit, and its armour would never wear.
                Codec.doubleRange(0.01, 1).optionalFieldOf("blunt", 0.3).forGetter(Protection::blunt),
                PART.listOf().optionalFieldOf("covers").forGetter(Protection::covers)
        ).apply(i, Protection::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Protection> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Protection::level,
                ByteBufCodecs.DOUBLE, Protection::points,
                ByteBufCodecs.DOUBLE, Protection::blunt,
                ByteBufCodecs.optional(ByteBufCodecs.idMapper((int i) -> BodyPart.values()[i], BodyPart::ordinal).apply(ByteBufCodecs.list())), Protection::covers,
                Protection::new);

        /** The parts it covers, worn in {@code slot}. */
        public Set<BodyPart> covers(EquipmentSlot slot) {
            return covers.<Set<BodyPart>>map(parts -> parts.isEmpty() ? EnumSet.noneOf(BodyPart.class) : EnumSet.copyOf(parts)).orElseGet(() -> ofSlot(slot));
        }
    }

    /** What protects a part: the piece in {@code slot}, and how. */
    public record Cover(EquipmentSlot slot, ItemStack stack, Protection protection) {
        /** Whether it wears as guns do, rather than by vanilla durability. */
        public boolean wearsLikeGuns() {
            return !stack.isDamageableItem();
        }
    }

    static final CodecJsonLoader<Map<ResourceLocation, Protection>> LOADER = new CodecJsonLoader<>("apoc_guns/armor", Codec.unboundedMap(ResourceLocation.CODEC, Protection.CODEC)) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Map<ResourceLocation, Protection>> entries) {
            Map<ResourceLocation, Protection> all = new HashMap<>();
            entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> entry.getValue().forEach(all::putIfAbsent));
            now = Map.copyOf(all);
        }
    };

    private Armours() {}

    /** The slots asked of a hit on {@code part}. */
    public static EquipmentSlot[] slots(BodyPart part) {
        return switch (part) {
            case HEAD -> new EquipmentSlot[] {EquipmentSlot.HEAD};
            case CHEST, ABDOMEN, LEFT_ARM, RIGHT_ARM -> new EquipmentSlot[] {EquipmentSlot.CHEST};
            case LEFT_LEG, RIGHT_LEG -> new EquipmentSlot[] {EquipmentSlot.LEGS, EquipmentSlot.FEET};
        };
    }

    /** What a piece in the data covers by default, worn in {@code slot}. */
    static Set<BodyPart> ofSlot(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> EnumSet.of(BodyPart.HEAD);
            case CHEST -> EnumSet.of(BodyPart.CHEST, BodyPart.ABDOMEN);
            case LEGS, FEET -> EnumSet.of(BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG);
            default -> EnumSet.noneOf(BodyPart.class);
        };
    }

    /** What any other armour covers: as apoc-medical has it, a chestplate the arms too. */
    static Set<BodyPart> ofSlotPlain(EquipmentSlot slot) {
        Set<BodyPart> parts = ofSlot(slot);
        if (slot == EquipmentSlot.CHEST) parts.addAll(List.of(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM));
        return parts;
    }

    /** Its protection in the data, if it has some. */
    public static Optional<Protection> of(ItemStack stack) {
        return stack.isEmpty() ? Optional.empty() : Optional.ofNullable(now.get(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    /** What {@code stack} worn in {@code slot} does against bullets, if anything: its own, or class 1 if it is any other armour. */
    public static Optional<Protection> worn(ItemStack stack, EquipmentSlot slot) {
        Optional<Protection> own = of(stack);
        if (own.isPresent()) return own;
        return !(stack.getItem() instanceof ArmourItem) && armours(stack, slot) ? Optional.of(plain(slot)) : Optional.empty();
    }

    private static Protection plain(EquipmentSlot slot) {
        return new Protection(1, 0, GunsConfig.plainBlunt(), Optional.of(List.copyOf(ofSlotPlain(slot))));
    }

    /** Whether it gives any armour in {@code slot}. */
    static boolean armours(ItemStack stack, EquipmentSlot slot) {
        double[] armour = {0};
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ARMOR.value() && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) armour[0] += modifier.amount();
        });
        return armour[0] > 0;
    }

    /** The best of what covers {@code part} of {@code target} as it is now, if anything does that is not worn through. */
    public static Optional<Cover> covering(LivingEntity target, BodyPart part) {
        Cover best = null;
        for (EquipmentSlot slot : slots(part)) {
            ItemStack stack = target.getItemBySlot(slot);
            Optional<Protection> protection = worn(stack, slot);
            if (protection.isEmpty() || !protection.get().covers(slot).contains(part)) continue;
            Cover cover = new Cover(slot, stack, protection.get());
            if (effective(cover) > 0 && (best == null || effective(cover) > effective(best))) best = cover;
        }
        return Optional.ofNullable(best);
    }

    /**
     * How much of it is left, 0–1: as guns wear, or by vanilla durability. One at its last point is worn through: so are
     * pieces that stop there and are kept (apoc-medical's hazmat suit).
     */
    public static double left(ItemStack stack) {
        if (!stack.isDamageableItem()) return Wears.of(stack).left();
        int most = Math.max(1, stack.getMaxDamage());
        return most > 1 && stack.getDamageValue() >= most - 1 ? 0 : 1 - stack.getDamageValue() / (double) most;
    }

    /** What it is worth against a bullet's penetration now: less the more it is worn, nothing worn through. */
    public static double effective(Cover cover) {
        return effective(cover.protection().level(), left(cover.stack()));
    }

    public static double effective(int level, double left) {
        return left <= 0 ? 0 : PER_CLASS * level * (0.5 + 0.5 * left);
    }

    /** The chance a bullet of {@code penetration} gets through armour worth {@code effective}. */
    public static double chance(double penetration, double effective) {
        if (effective <= 0) return 1;
        return Math.clamp((penetration - effective + MARGIN) / (2 * MARGIN), 0, 1);
    }

    /** Whether it is a piece that wears as guns do: in the data, with no vanilla durability. */
    public static boolean wears(ItemStack stack) {
        return !stack.isDamageableItem() && of(stack).filter(p -> p.points() > 0).isPresent();
    }

    /**
     * Wears {@code cover} down for a bullet of {@code damage}, stopped or not. Creative players' does not wear. A piece of
     * vanilla armour a bullet got through wears as vanilla wears armour, by the hit itself; one that stopped it, here, as
     * vanilla would. A worn piece with durability that is no vanilla armour (a bowl on the head) vanilla never wears, so it
     * wears here either way.
     */
    static void wear(LivingEntity wearer, Cover cover, float damage, boolean stopped) {
        if (wearer instanceof Player player && player.hasInfiniteMaterials()) return;
        double much = damage * (stopped ? GunsConfig.stoppedWear() : GunsConfig.piercedWear());
        if (cover.wearsLikeGuns()) {
            if (cover.protection().points() > 0) Wears.wearDown(cover.stack(), much / cover.protection().points());
        } else if (stopped || !(cover.stack().getItem() instanceof ArmorItem)) {
            cover.stack().hurtAndBreak((int) Math.max(1, much / 4), wearer, cover.slot());
        }
    }

    /** The slot a piece is worn in, if it is worn. */
    public static @Nullable EquipmentSlot slotOf(ItemStack stack) {
        Equipable equipable = Equipable.get(stack);
        return equipable == null ? null : equipable.getEquipmentSlot();
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Payload payload = new Payload(now);
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
        });
    }

    public record Payload(Map<ResourceLocation, Protection> all) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("armor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, Protection.STREAM_CODEC), payload -> new HashMap<>(payload.all()),
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void received(Payload payload) {
            now = Map.copyOf(payload.all());
        }
    }
}
