package dev.apoc.companion.reserve;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What a reserve operator one takes on comes with (the lead, 2027-01-01): {@code
 * data/<namespace>/apoc_companion/reserve_kit/<id>.json}.
 *
 * <pre>{@code
 * {
 *   "order": 3, "trust": 2, "magazines": 4,
 *   "guns": {"assault": {"id": "tacz:m4a1", "attachments": ["tacz:sight_t2"]}, ...},
 *   "items": [{"id": "apoc_guns:plate_carrier"}, {"id": "apoc_medical:bandage", "count": 4}],
 *   "also": {"breacher": [{"id": "apoc_gear:c2_charge"}]}
 * }
 * }</pre>
 *
 * What of it can be worn, she wears; the rest she carries. Things of mods that are not there are left out, and without
 * TaCZ a gun is a crossbow.
 *
 * @param order     where it stands among the others
 * @param trust     how far the reserve must trust one who asks for it
 * @param magazines how many magazines' worth of rounds for the gun
 * @param guns      the gun each trade has
 * @param items     what all of them have beside
 * @param also      what one trade has beside that
 */
public record Kit(int order, int trust, int magazines, Map<Specialty, Gun> guns, List<Piece> items, Map<Specialty, List<Piece>> also) {
    private static final Logger LOG = LoggerFactory.getLogger(Kit.class);

    /** A gun of TaCZ's by its id, and the attachments on it. */
    public record Gun(String id, List<String> attachments) {
        static final Codec<Gun> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Gun::id),
                Codec.STRING.listOf().optionalFieldOf("attachments", List.of()).forGetter(Gun::attachments)
        ).apply(i, Gun::new));

        ItemStack stack(HolderLookup.Provider registries) {
            ItemStack gun = ShopGear.gun(id);
            if (!ShopGear.armed()) return gun;
            try {
                for (String part : attachments) {
                    if (!dev.apoc.companion.compat.tacz.TaczGuns.attach(registries, gun, part)) LOG.warn("{} does not go on {}", part, id);
                }
            } catch (LinkageError e) {
                Firearms.unlinked(e);
            }
            return gun;
        }
    }

    public record Piece(ResourceLocation id, int count) {
        static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(Piece::id),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Piece::count)
        ).apply(i, Piece::new));

        private void into(List<ItemStack> out) {
            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item -> {
                int most = item.getDefaultMaxStackSize();
                for (int left = count; left > 0; left -= most) out.add(new ItemStack(item, Math.min(left, most)));
            });
        }
    }

    public static final Codec<Kit> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("order").forGetter(Kit::order),
            Codec.intRange(1, 10).optionalFieldOf("trust", 1).forGetter(Kit::trust),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("magazines", 3).forGetter(Kit::magazines),
            Codec.unboundedMap(Specialty.CODEC, Gun.CODEC).fieldOf("guns").forGetter(Kit::guns),
            Piece.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(Kit::items),
            Codec.unboundedMap(Specialty.CODEC, Piece.CODEC.listOf()).optionalFieldOf("also", Map.of()).forGetter(Kit::also)
    ).apply(i, Kit::new));
    public static final CodecJsonLoader<Kit> LOADER = new CodecJsonLoader<>("apoc_companion/reserve_kit", CODEC) {};

    /** All there are, in their order. */
    public static List<ResourceLocation> all() {
        return ordered(LOADER.entries(), Kit::order);
    }

    static <T> List<ResourceLocation> ordered(Map<ResourceLocation, T> all, ToIntFunction<T> order) {
        return all.entrySet().stream().sorted(Comparator.<Map.Entry<ResourceLocation, T>>comparingInt(e -> order.applyAsInt(e.getValue()))
                .thenComparing(Map.Entry::getKey)).map(Map.Entry::getKey).toList();
    }

    public static Component name(ResourceLocation id) {
        return Component.translatable(id.toLanguageKey("reserve_kit"));
    }

    public ItemStack gun(HolderLookup.Provider registries, Specialty role) {
        Gun gun = guns.get(role);
        return gun == null ? ItemStack.EMPTY : gun.stack(registries);
    }

    /** What she has beside her gun and its rounds. */
    List<ItemStack> pieces(Specialty role) {
        List<ItemStack> out = new ArrayList<>();
        items.forEach(p -> p.into(out));
        also.getOrDefault(role, List.of()).forEach(p -> p.into(out));
        return out;
    }

    /** The attachments on its gun, as things by themselves: a gun's worth is without them. */
    List<ItemStack> parts(Specialty role) {
        Gun gun = guns.get(role);
        if (gun == null || gun.attachments().isEmpty() || !ShopGear.armed()) return List.of();
        try {
            return gun.attachments().stream().map(dev.apoc.companion.compat.tacz.TaczGuns::attachment).toList();
        } catch (LinkageError e) {
            return List.of();
        }
    }

    /** The rounds for the gun in {@code her} hand. */
    List<ItemStack> rounds(CompanionEntity her) {
        Firearm gun = her.firearm();
        if (gun == null || magazines == 0) return List.of();
        try {
            return gun.ammo(her, magazines * gun.magazineRounds(her));
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            return List.of();
        }
    }

    /** All of it on {@code her}, who has nothing yet: the gun loaded in her hand, on her what can be worn, the rest in that. */
    public void issue(CompanionEntity her) {
        Specialty role = her.persona().specialty();
        her.setItemSlot(EquipmentSlot.MAINHAND, gun(her.registryAccess(), role));
        Firearm gun = her.firearm();
        if (gun != null) gun.load(her);
        Gear gear = Gear.of(her);
        List<ItemStack> carried = new ArrayList<>(rounds(her));
        for (ItemStack stack : pieces(role)) if (!wear(her, gear, stack)) carried.add(stack);
        for (ItemStack stack : carried) {
            ItemStack left = Carried.put(her, stack);
            if (!left.isEmpty()) LOG.info("No room on {} for {} of her kit", her.getUUID(), left);
        }
    }

    private static boolean wear(CompanionEntity her, Gear gear, ItemStack stack) {
        EquipmentSlot on = her.getEquipmentSlotForItem(stack);
        if (on.isArmor()) {
            if (!her.getItemBySlot(on).isEmpty()) return false;
            her.setItemSlot(on, stack);
            return true;
        }
        for (GearSlot slot : GearSlot.values()) {
            if (!slot.mayWear(her, stack) || !gear.get(slot).isEmpty()) continue;
            gear.set(slot, stack);
            return true;
        }
        return false;
    }
}
