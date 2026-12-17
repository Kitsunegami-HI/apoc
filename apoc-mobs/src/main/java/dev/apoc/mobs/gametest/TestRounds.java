package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.mobs.ApocMobs;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Special rounds for the GameTests, standing in for apoc-guns ({@link GunRounds}): a gun filled, or ammunition marked, is
 * noted on its stack, which {@link #of} reads back.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestRounds implements GunRounds {
    private static final String ROUND = "gametest_round";

    private TestRounds() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_guns")) ApocServices.provide(GunRounds.KEY, new TestRounds(), ApocMobs.MODID);
    }

    @Override
    public void fill(ItemStack gun, ResourceLocation round) {
        note(gun, round);
    }

    @Override
    public void mark(ItemStack ammo, ResourceLocation round) {
        note(ammo, round);
    }

    private static void note(ItemStack stack, ResourceLocation round) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(ROUND, round.toString()));
    }

    /** The round {@code stack} was last filled or marked with; null for none. */
    static @Nullable ResourceLocation of(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(ROUND) ? null : ResourceLocation.tryParse(data.copyTag().getString(ROUND));
    }

    /** Forgets what {@code stack} was filled with. */
    static void clear(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(ROUND));
    }
}
