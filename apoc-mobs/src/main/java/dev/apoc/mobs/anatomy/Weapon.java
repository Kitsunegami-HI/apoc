package dev.apoc.mobs.anatomy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.mobs.ApocMobs;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.datamaps.AdvancedDataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * What a weapon struck with by hand is besides its damage: the data map {@code data/apoc_mobs/data_maps/item/blow.json}, by
 * item or {@code #tag}; what a mod says of an item of its own is not undone by what this one says of a tag it is in. Whoever has a weapon
 * says so in a file of their own. Of one nobody says anything, twice and four blocks; what hits no harder than a bare hand
 * is no weapon.
 *
 * @param ambush how many times its damage a blow does to the head of one who has not noticed the striker ({@link Strikes});
 *               at 1 or less there is no such blow with it
 * @param noise  how far a blow that lands is heard, in blocks (sprinting 8, a suppressed shot 16)
 */
public record Weapon(float ambush, float noise) {
    private static final Weapon PLAIN = new Weapon(2, 4);

    public static final Codec<Weapon> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 100).optionalFieldOf("ambush", PLAIN.ambush).forGetter(Weapon::ambush),
            Codec.floatRange(0, 128).optionalFieldOf("noise", PLAIN.noise).forGetter(Weapon::noise)
    ).apply(i, Weapon::new));

    // The files come in the order the mods do: without this, what this mod says of all axes would undo what another says of its own.
    // NeoForge forgets whose the value was once it is kept: of a second tag that has the item, the later file's word counts.
    public static final DataMapType<Item, Weapon> ITEMS = AdvancedDataMapType.builder(ApocMobs.id("blow"), Registries.ITEM, CODEC)
            .merger((registry, first, was, second, now) -> first.right().isPresent() && second.left().isPresent() ? was : now).build();

    private static Function<ItemStack, Weapon> said = stack -> stack.getItemHolder().getData(ITEMS);

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(ITEMS);
    }

    /** What {@code stack} is struck with; null if it is no weapon. */
    public static @Nullable Weapon of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        Weapon its = said.apply(stack);
        if (its != null) return its;
        double[] more = {0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE)) more[0] += modifier.amount();
        });
        return more[0] > 0 ? PLAIN : null;
    }

    /** For tests: what is said of a weapon, in place of the data map. Returns what it replaced, to put back. */
    public static Function<ItemStack, Weapon> setSaidForTests(Function<ItemStack, Weapon> test) {
        Function<ItemStack, Weapon> was = said;
        said = test;
        return was;
    }
}
