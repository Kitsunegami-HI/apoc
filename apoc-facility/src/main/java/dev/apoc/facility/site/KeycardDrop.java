package dev.apoc.facility.site;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.lib.data.CodecJsonLoader;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * One way a keycard is come by: it lies in the containers of some sorts of building, each with the same chance, as their
 * loot is rolled. The files of {@code data/<namespace>/apoc_facility/keycard_drop/}; /reload reads them again. Unlike a
 * {@link SiteKeys key}, a keycard is no one building's own.
 *
 * @param structures the sorts of building, by the structures' ids
 * @param behind     the categories of which a lock must shut the container in; of none, nothing may; absent: wherever it is.
 *                   A card never lies behind a door it opens.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public record KeycardDrop(Item card, List<ResourceLocation> structures, Optional<List<ResourceLocation>> behind, double chance) {
    public static final Codec<KeycardDrop> CODEC = RecordCodecBuilder.create(i -> i.group(
            BuiltInRegistries.ITEM.byNameCodec().fieldOf("card").forGetter(KeycardDrop::card),
            ResourceLocation.CODEC.listOf().fieldOf("structures").forGetter(KeycardDrop::structures),
            ResourceLocation.CODEC.listOf().optionalFieldOf("behind").forGetter(KeycardDrop::behind),
            Codec.doubleRange(0, 1).fieldOf("chance").forGetter(KeycardDrop::chance)
    ).apply(i, KeycardDrop::new));
    public static final CodecJsonLoader<KeycardDrop> LOADER = new CodecJsonLoader<>("apoc_facility/keycard_drop", CODEC) {};

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Whether the card may lie in a container of {@code site} that {@code locks} shut in. */
    public boolean fits(Site site, Set<AccessLock> locks) {
        ItemStack stack = new ItemStack(card);
        if (locks.stream().anyMatch(lock -> lock.matchesStack(stack, Optional.of(site.id())))) return false;
        return behind.isEmpty() || (behind.get().isEmpty() ? locks.isEmpty()
                : locks.stream().anyMatch(lock -> lock.allowedCategories().stream().anyMatch(behind.get()::contains)));
    }

    /** Those by which a container at {@code pos} may hold a card. */
    public static List<KeycardDrop> at(ServerLevel level, BlockPos pos) {
        return at(level, pos, drop -> true);
    }

    /** The keycards a container at {@code pos} holds, as its loot is rolled. */
    public static List<ItemStack> inContainer(ServerLevel level, BlockPos pos, RandomSource random) {
        return at(level, pos, drop -> random.nextDouble() < drop.chance).stream().map(drop -> new ItemStack(drop.card)).toList();
    }

    private static List<KeycardDrop> at(ServerLevel level, BlockPos pos, Predicate<KeycardDrop> which) {
        Site site = Sites.at(level, pos).orElse(null);
        if (site == null) return List.of();
        List<KeycardDrop> drops = LOADER.entries().values().stream().filter(drop -> drop.structures.contains(site.kind()) && which.test(drop)).toList();
        if (drops.isEmpty()) return drops;
        Set<AccessLock> locks = SiteKeys.locksRound(level, site, pos); // a search through the room: only for a card there may be
        return drops.stream().filter(drop -> drop.fits(site, locks)).toList();
    }
}
