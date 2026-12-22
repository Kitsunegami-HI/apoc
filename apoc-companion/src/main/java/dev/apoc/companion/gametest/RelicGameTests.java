package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.lib.service.RadiationQuery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * apoc-anomaly's relics on her (design doc: 遗物): one in her backpack does what it does in a player's. In {@link
 * CompatTests}' group, with apoc-anomaly.
 */
@PrefixGameTestTemplate(false)
public final class RelicGameTests {
    private RelicGameTests() {}

    /** 辉光二十面体 in her backpack gives off radiation about her, and none once it is taken out. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "relic", timeoutTicks = 200)
    public static void oneInHerBackpackWorks(GameTestHelper h) {
        CompanionEntity her = Squaddies.companion(h, 10, 10, null, "kotoba", WeaponClass.RIFLE);
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> h.assertTrue(dose(her) == 0, "radiation without it: " + dose(her)))
                .thenExecute(() -> h.assertTrue(Carried.put(her, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_anomaly", "glow_icosahedron")))).isEmpty(), "no room for it"))
                .thenWaitUntil(() -> h.assertTrue(dose(her) > 0, "no radiation about her"))
                .thenExecute(() -> {
                    var pack = Carried.of(her);
                    for (int slot = 0; slot < pack.getSlots(); slot++) pack.setStackInSlot(slot, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> h.assertTrue(dose(her) == 0, "radiation about her still: " + dose(her)))
                .thenExecute(her::discard)
                .thenSucceed();
    }

    private static double dose(CompanionEntity her) {
        return RadiationQuery.get().at((net.minecraft.server.level.ServerLevel) her.level(), her.position());
    }
}
