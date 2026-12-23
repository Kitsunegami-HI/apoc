package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.lib.service.RadiationQuery;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * apoc-anomaly's relics on her (design doc: 遗物): one in her backpack does what it does in a player's; and with
 * apoc-medical too, a Geiger counter beside it there reads it; and its anomalies on her way back to her player. In {@link CompatTests}' group, with apoc-anomaly.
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

    /**
     * She is not taken to her player into an anomaly that harms (a death zone's middle hangs over the only ground beside
     * him): she stays where she is while it is there, and is taken to him once it is gone.
     */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "rejoin", timeoutTicks = 100)
    public static void neverTakenIntoADeathZone(GameTestHelper h) {
        Squaddies.wall(h, 32, 36, 38, 36, 4);
        Squaddies.wall(h, 32, 38, 38, 38, 4);
        Squaddies.wall(h, 32, 37, 32, 37, 4);
        Squaddies.wall(h, 38, 37, 38, 37, 4);
        // She is shut in where she is: the only way to him is to be taken there.
        Squaddies.wall(h, 0, 0, 2, 0, 3);
        Squaddies.wall(h, 0, 2, 2, 2, 3);
        Squaddies.wall(h, 0, 1, 0, 1, 3);
        Squaddies.wall(h, 2, 1, 2, 1, 3);
        var level = h.getLevel();
        Vec3 over = h.absoluteVec(new Vec3(35.5, 2.2, 37.5));
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "apoc_anomaly:anomaly");
        tag.putString("Kind", "apoc_anomaly:crusher");
        Entity zone = EntityType.loadEntityRecursive(tag, level, e -> {
            e.moveTo(over);
            return e;
        });
        h.assertTrue(zone != null && level.addFreshEntity(zone), "no death zone");
        ServerPlayer owner = Squaddies.player(h, 37.5, 37.5, 90);
        CompanionEntity her = Squaddies.companion(h, 1.5, 1.5, owner, "kotoba", WeaponClass.RIFLE);
        h.startSequence()
                .thenExecuteFor(20, () -> h.assertTrue(her.isAlive() && her.distanceTo(owner) > 50, "taken into the death zone"))
                .thenExecute(zone::discard)
                .thenWaitUntil(() -> h.assertTrue(her.distanceTo(owner) < 6, "not taken to him though it is gone: " + her.distanceTo(owner)))
                .thenExecute(() -> {
                    Squaddies.leave(owner);
                    her.discard();
                })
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
