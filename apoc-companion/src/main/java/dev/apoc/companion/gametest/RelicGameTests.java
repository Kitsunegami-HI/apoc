package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.lib.service.RadiationQuery;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * apoc-anomaly's relics on her (design doc: 遗物): one in her backpack does what it does in a player's; and with
 * apoc-medical too, a Geiger counter beside it there reads it. In {@link CompatTests}' group, with apoc-anomaly.
 */
@PrefixGameTestTemplate(false)
public final class RelicGameTests {
    private RelicGameTests() {}

    /** 辉光二十面体 in her backpack gives off radiation about her, and none once it is taken out. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "relic", timeoutTicks = 200)
    public static void oneInHerBackpackWorks(GameTestHelper h) {
        CompanionEntity her = Squaddies.companion(h, 10, 10, null, "kotoba", WeaponClass.RIFLE);
        boolean counts = ModList.get().isLoaded("apoc_medical");
        if (counts) h.assertTrue(Carried.put(her, counter()).isEmpty(), "no room for the counter");
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> h.assertTrue(dose(her) == 0, "radiation without it: " + dose(her)))
                .thenExecute(() -> h.assertTrue(Carried.put(her, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_anomaly", "glow_icosahedron")))).isEmpty(), "no room for it"))
                .thenWaitUntil(() -> h.assertTrue(dose(her) > 0, "no radiation about her"))
                .thenWaitUntil(() -> h.assertTrue(!counts || reading(her) > 0, "her counter reads nothing"))
                .thenExecute(() -> {
                    var pack = Carried.of(her);
                    for (int slot = 0; slot < pack.getSlots(); slot++) pack.setStackInSlot(slot, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> h.assertTrue(dose(her) == 0, "radiation about her still: " + dose(her)))
                .thenExecute(her::discard)
                .thenSucceed();
    }

    /** apoc-medical's Geiger counter, switched on. By name: she is not built against apoc-medical. */
    @SuppressWarnings("unchecked")
    private static ItemStack counter() {
        ItemStack counter = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "geiger_counter")));
        counter.set((DataComponentType<Boolean>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "geiger_on")), true);
        return counter;
    }

    private static float reading(CompanionEntity her) {
        Object reading = her.getExistingDataOrNull(NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "geiger_reading")));
        return reading == null ? 0 : (float) reading;
    }

    private static double dose(CompanionEntity her) {
        return RadiationQuery.get().at((net.minecraft.server.level.ServerLevel) her.level(), her.position());
    }
}
