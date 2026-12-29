package dev.apoc.facility.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.facility.ApocFacility;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.commands.PlaceCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The wrecked cabin boat at the fishing pier, which is apoc-ark's: {@code ./gradlew :apoc-facility:runGameTestServer -PcompatTests
 * -PfacilityWith=apoc-ark}.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class PierWithArkTests {
    private static final BlockPos AT = new BlockPos(5800, -60, 5200);
    private static final int REACH = 64;

    private PierWithArkTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("apoc_ark")) event.register(PierWithArkTests.class);
    }

    /** She lies in the water beside the end of the pier, along it, with nothing of the pier in her. */
    @GameTest(templateNamespace = ReactorWithOthersTests.NAMESPACE, template = "gametest/empty", batch = "pier_wreck", timeoutTicks = 400)
    public static void theWreckLiesAlongThePier(GameTestHelper h) throws CommandSyntaxException {
        ServerLevel level = h.getLevel();
        for (int x = AT.getX() - REACH >> 4; x <= AT.getX() + REACH >> 4; x++) for (int z = AT.getZ() - REACH >> 4; z <= AT.getZ() + REACH >> 4; z++) level.getChunk(x, z);
        AABB about = new AABB(AT).inflate(REACH);
        List<Entity> before = boats(level, about);
        PlaceCommand.placeStructure(level.getServer().createCommandSourceStack().withLevel(level),
                level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("fishing_pier"))), AT);
        try {
            List<Entity> boats = boats(level, about);
            h.assertTrue(before.isEmpty() && boats.size() == 1, boats.size() + " boats at the pier");
            Entity boat = boats.getFirst();
            CompoundTag tag = boat.saveWithoutId(new CompoundTag());
            h.assertTrue(tag.getBoolean("derelict") && tag.getFloat("hull") == 11 && tag.getFloat("chance") == 0.5f, "not as she was left: " + tag);
            // Nothing where she lies.
            double yaw = Math.toRadians(boat.getYRot());
            h.assertTrue(Math.abs(Mth.wrapDegrees(tag.getDouble("heading") - boat.getYRot())) < 0.01, "she faces " + tag.getDouble("heading") + ", put " + boat.getYRot());
            for (int along = -6; along <= 6; along++) {
                for (int abeam = -2; abeam <= 2; abeam++) {
                    BlockPos p = BlockPos.containing(boat.getX() - Math.sin(yaw) * along + Math.cos(yaw) * abeam, boat.getY() + 0.3, boat.getZ() + Math.cos(yaw) * along + Math.sin(yaw) * abeam);
                    for (int up = 0; up < 3; up++) {
                        BlockState state = level.getBlockState(p.above(up));
                        h.assertTrue(state.getCollisionShape(level, p.above(up)).isEmpty(), "in her at " + along + ", " + abeam + ": " + state);
                    }
                }
            }
        } finally {
            boats(level, about).forEach(Entity::discard);
            for (BlockPos p : BlockPos.betweenClosed(AT.offset(-REACH, -3, -REACH), AT.offset(REACH, 41, REACH))) if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        h.succeed();
    }

    private static List<Entity> boats(ServerLevel level, AABB about) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("apoc_ark", "cabin_boat"));
        return level.getEntities((Entity) null, about, e -> e.getType() == type);
    }
}
