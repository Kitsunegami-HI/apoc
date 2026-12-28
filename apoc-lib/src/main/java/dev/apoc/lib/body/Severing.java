package dev.apoc.lib.body;

import com.mojang.serialization.Codec;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ServiceKey;
import dev.apoc.lib.tag.ApocTags;
import java.util.OptionalDouble;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How well a blow takes a limb off for the damage it does, as a share of a sword's. Of what says nothing of itself, a blow struck
 * by hand is worth 1, and anything else 0: no arrow, blast, fall or spell of another mod takes a limb off unless somebody says so.
 * A limb comes off, or bursts, when one blow's damage times this comes to so many times the limb's own health; how many is
 * for each mod to say of the bodies it keeps (apoc-medical: players; apoc-mobs: the infected). So that a weapon cuts both alike, what it is worth is told
 * here once. Lib 1.54.0.
 *
 * <p>Asked in this order, and the first that has an answer has it:
 * <ol>
 *   <li>{@link Shot}, for a shot out of a gun: TaCZ's guns are all one item, and what counts is the round;</li>
 *   <li>the damage type, by the data map {@code data/apoc/data_maps/damage_type/severing.json};</li>
 *   <li>the weapon, by the data map {@code data/apoc/data_maps/item/severing.json}: what it was struck with, thrown, or fired from.</li>
 * </ol>
 * The weapon is asked of a blow by hand ({@link ApocTags.DamageTypes#MELEE}) and of what flew ({@code #minecraft:is_projectile}) alone.
 * The lib gives nothing a value: whoever has a weapon says what it is worth.
 */
public final class Severing {
    /** What a sword is worth, and any blow struck by hand that nobody has said anything of. */
    public static final float BY_HAND = 1;
    private static final Codec<Float> FACTOR = Codec.floatRange(0, 1000);

    public static final DataMapType<Item, Float> ITEMS = DataMapType.builder(ApocLib.id("severing"), Registries.ITEM, FACTOR).build();
    public static final DataMapType<DamageType, Float> DAMAGE_TYPES = DataMapType.builder(ApocLib.id("severing"), Registries.DAMAGE_TYPE, FACTOR).build();

    /** What a shot is worth, by its round. Provided by apoc-guns; without it no shot is known. On the server. */
    public interface Shot {
        /** Empty if {@code source} is no shot of its guns. */
        OptionalDouble of(DamageSource source);

        Shot ABSENT = source -> OptionalDouble.empty();
        ServiceKey<Shot> KEY = new ServiceKey<>(ApocLib.id("severing_shot"), Shot.class, ABSENT);
    }

    private Severing() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterDataMapTypesEvent event) -> {
            event.register(ITEMS);
            event.register(DAMAGE_TYPES);
        });
    }

    /** What the blow {@code source} is worth. On the server. */
    public static float of(DamageSource source) {
        OptionalDouble shot = ApocServices.get(Shot.KEY).of(source);
        if (shot.isPresent()) return (float) shot.getAsDouble();
        Float type = source.typeHolder().getData(DAMAGE_TYPES);
        if (type != null) return type;
        boolean byHand = source.is(ApocTags.DamageTypes.MELEE);
        // What somebody deals otherwise (thorns, a scream, the potion on an arrow) is not his weapon's doing.
        if (!byHand && !source.is(DamageTypeTags.IS_PROJECTILE)) return 0;
        ItemStack weapon = source.getWeaponItem();
        Float item = weapon == null || weapon.isEmpty() ? null : weapon.getItemHolder().getData(ITEMS);
        return item != null ? item : byHand ? BY_HAND : 0;
    }
}
