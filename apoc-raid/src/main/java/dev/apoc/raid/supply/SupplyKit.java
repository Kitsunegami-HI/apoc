package dev.apoc.raid.supply;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * What the ark sends to one of its supply flares, from {@code data/<namespace>/apoc_raid/supply_kit/}: named
 * {@code supply_kit.<namespace>.<path>} in the language files. There is so much ammunition, medicine and so on in one
 * however many there are to share it; only what is for each of them ({@code person}) grows with their number. An item
 * whose mod is missing is left out.
 *
 * @param colour the smoke of its flare, and the band round its pod
 * @param crate  what is in it whoever it is for
 * @param person what is in it for each of them
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public record SupplyKit(TextColor colour, Ammo ammo, List<Line> crate, List<Line> person) {
    /**
     * Its ammunition: shared evenly among those who carry a gun, and each one's share among their guns.
     *
     * @param worth     what all of it is worth
     * @param magazines at most so many full magazines for each gun; the rest is loose
     * @param special   the share of its worth that is in special rounds
     * @param rounds    those there may be: for each gun one of them, that is made in its calibre
     */
    public record Ammo(double worth, int magazines, double special, List<ResourceLocation> rounds) {
        static final Codec<Ammo> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(0, 1e6).fieldOf("worth").forGetter(Ammo::worth),
                Codec.intRange(0, 16).optionalFieldOf("magazines", 2).forGetter(Ammo::magazines),
                Codec.doubleRange(0, 1).optionalFieldOf("special", 0.0).forGetter(Ammo::special),
                ResourceLocation.CODEC.listOf().optionalFieldOf("rounds", List.of()).forGetter(Ammo::rounds)
        ).apply(i, Ammo::new));
    }

    public record Line(ResourceLocation item, int count) {
        static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("item").forGetter(Line::item),
                Codec.intRange(1, 256).optionalFieldOf("count", 1).forGetter(Line::count)
        ).apply(i, Line::new));
    }

    public static final Codec<SupplyKit> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.fieldOf("colour").forGetter(SupplyKit::colour),
            Ammo.CODEC.fieldOf("ammo").forGetter(SupplyKit::ammo),
            Line.CODEC.listOf().fieldOf("crate").forGetter(SupplyKit::crate),
            Line.CODEC.listOf().optionalFieldOf("person", List.of()).forGetter(SupplyKit::person)
    ).apply(i, SupplyKit::new));

    public static final CodecJsonLoader<SupplyKit> LOADER = new CodecJsonLoader<>("apoc_raid/supply_kit", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** What the kit {@code id} is called. */
    public static Component name(ResourceLocation id) {
        return Component.translatable("supply_kit." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
    }

    /**
     * All that is in one for {@code squad}, by what they carry now: ammunition first, each thing in as few stacks as it goes.
     * If there are so many guns that it would not all go in, there are fewer magazines, and more loose rounds for them.
     *
     * @param spread how much more or less of each thing there may be, as a share of it; what is for each of them is exact
     */
    public List<ItemStack> fill(List<? extends LivingEntity> squad, double spread, RandomSource random) {
        return pack(squad, spread, random, new PodManifest());
    }

    List<ItemStack> pack(List<? extends LivingEntity> squad, double spread, RandomSource random, PodManifest manifest) {
        List<List<ItemStack>> armed = squad.stream().map(SupplyAmmo::guns).filter(guns -> !guns.isEmpty()).toList();
        double share = armed.isEmpty() ? 0 : ammo.worth * about(spread, random) / armed.size();
        manifest.recipients(squad);
        List<ItemStack> rest = new ArrayList<>();
        for (Line line : crate) {
            double count = line.count * about(spread, random);
            int whole = (int) count;
            int amount = Math.max(1, whole + (random.nextDouble() < count - whole ? 1 : 0));
            var stacks = stacks(line.item, amount);
            rest.addAll(stacks);
            if (!stacks.isEmpty()) manifest.add(SupplyPod.Kind.SHARED, stacks.getFirst(), ItemStack.EMPTY, amount);
        }
        for (Line line : person) {
            var stacks = stacks(line.item, line.count * squad.size());
            rest.addAll(stacks);
            if (!stacks.isEmpty()) manifest.add(SupplyPod.Kind.PERSONAL, stacks.getFirst(), ItemStack.EMPTY, line.count * squad.size());
        }
        for (int magazines = ammo.magazines; ; magazines--) {
            // Only the last packing attempt is shipped. Keep quotas separate from merged stacks.
            manifest.resetAmmo();
            List<ItemStack> all = new ArrayList<>();
            for (List<ItemStack> guns : armed) for (ItemStack gun : guns) {
                var bought = SupplyAmmo.buy(gun, share / guns.size(), magazines, ammo, random);
                manifest.ammo(gun, bought);
                all.addAll(bought);
            }
            rest.forEach(stack -> all.add(stack.copy()));
            List<ItemStack> packed = together(all);
            if (packed.size() <= SearchState.MAX_SLOTS || magazines == 0) return packed;
        }
    }

    private static double about(double spread, RandomSource random) {
        return 1 + spread * (2 * random.nextDouble() - 1);
    }

    private static List<ItemStack> stacks(ResourceLocation item, int count) {
        return BuiltInRegistries.ITEM.getOptional(item).map(of -> split(new ItemStack(of), count)).orElse(List.of());
    }

    /** {@code count} of {@code one}, in full stacks and a last one. */
    static List<ItemStack> split(ItemStack one, int count) {
        int most = one.getMaxStackSize();
        return Stream.iterate(count, left -> left > 0, left -> left - most).map(left -> one.copyWithCount(Math.min(left, most))).toList();
    }

    /** The same things, those of a kind put together. */
    private static List<ItemStack> together(List<ItemStack> all) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : all) {
            for (ItemStack there : out) {
                if (stack.isEmpty()) break;
                if (!ItemStack.isSameItemSameComponents(there, stack)) continue;
                int moved = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
                there.grow(moved);
                stack.shrink(moved);
            }
            if (!stack.isEmpty()) out.add(stack);
        }
        return out;
    }
}
