package dev.apoc.raid.gametest;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.noise.Gunshots;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with other mods installed (guns, instruments), a class for each. They are a group of their own ({@link #NAMESPACE}), which the
 * standalone check leaves out: {@code ./gradlew :apoc-raid:runGameTestServer -PcompatTests} runs them alone, with the
 * jars put in {@code run/compat/mods}.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class GunModTests {
    static final String NAMESPACE = "apoc_raid_compat";

    private GunModTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("tacz")) event.register(TaczGameTests.class);
        if (ModList.get().isLoaded("apoc_guns")) event.register(MagazineGameTests.class);
        if (ModList.get().isLoaded("apoc_guns")) event.register(SupplyGunGameTests.class);
        if (ModList.get().isLoaded("starbloom_orchestra")) event.register(OrchestraGameTests.class);
        if (ModList.get().isLoaded("superbwarfare")) event.register(SuperbWarfareGameTests.class);
        if (ModList.get().isLoaded("tacz") && ModList.get().isLoaded("touhou_little_maid")) event.register(MaidGameTests.class);
    }

    /** Someone of the players' side, who unlike the GameTests' players is ticked: a husk, as a familiar is. */
    static Husk gunner(GameTestHelper h) {
        Husk gunner = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        SpawnOrigin.mark(gunner, SpawnOrigin.of(SpawnOrigin.Kind.PLAYER, ApocRaid.id("gametest")));
        return gunner;
    }

    /** How loud each gunshot heard from {@code shooter} was, in order. */
    static List<Float> heard(Entity shooter) {
        return NoiseTestHooks.heard().stream().filter(n -> n.kind().equals(Gunshots.GUNSHOT) && n.source() == shooter).map(NoiseEvent::loudness).toList();
    }
}
