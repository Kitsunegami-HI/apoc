package dev.apoc.mobs.gametest;

import dev.apoc.lib.body.Severing;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.mobs.ApocMobs;
import java.util.OptionalDouble;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * What weapons are worth against a limb, for the GameTests, standing in for those who say so ({@link Severing}): a round is
 * worth what it was marked with ({@link #worth}), a mace half a sword. All else is as the lib has it: a blow by hand 1,
 * a shot nothing.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSevering implements Severing.Shot {
    private static final String WORTH = "apoc_mobs.gametest_severing=";

    private TestSevering() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_guns")) ApocServices.provide(Severing.Shot.KEY, new TestSevering(), ApocMobs.MODID);
    }

    /** Makes {@code round} worth {@code factor}. */
    public static void worth(Entity round, float factor) {
        round.addTag(WORTH + factor);
    }

    @Override
    public OptionalDouble of(DamageSource source) {
        if (source.getDirectEntity() != null) {
            for (String tag : source.getDirectEntity().getTags()) {
                if (tag.startsWith(WORTH)) return OptionalDouble.of(Double.parseDouble(tag.substring(WORTH.length())));
            }
        }
        ItemStack weapon = source.getWeaponItem();
        return weapon != null && weapon.is(Items.MACE) ? OptionalDouble.of(0.5) : OptionalDouble.empty();
    }
}
