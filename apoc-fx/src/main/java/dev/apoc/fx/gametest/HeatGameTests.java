package dev.apoc.fx.gametest;

import dev.apoc.fx.ApocFx;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The tags a client's thermal imager goes by; the rest of it is on the client. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class HeatGameTests {
    private static final String EMPTY = "gametest/empty";

    @GameTest(template = EMPTY)
    public static void theDeadAndTheMadeAreCold(GameTestHelper h) {
        TagKey<EntityType<?>> cold = TagKey.create(Registries.ENTITY_TYPE, ApocFx.id("cold"));
        for (EntityType<?> type : List.of(EntityType.ZOMBIE, EntityType.HUSK, EntityType.SKELETON, EntityType.IRON_GOLEM, EntityType.ARMOR_STAND)) {
            h.assertTrue(type.is(cold), type + " is to be cold");
        }
        for (EntityType<?> type : List.of(EntityType.PLAYER, EntityType.VILLAGER, EntityType.PILLAGER, EntityType.COW, EntityType.BLAZE, EntityType.MAGMA_CUBE)) {
            h.assertFalse(type.is(cold), type + " is to be warm");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void heatDoesNotGoThroughGlass(GameTestHelper h) {
        TagKey<Block> heatproof = TagKey.create(Registries.BLOCK, ApocFx.id("heatproof"));
        for (Block block : List.of(Blocks.GLASS, Blocks.GLASS_PANE, Blocks.RED_STAINED_GLASS, Blocks.TINTED_GLASS, Blocks.ICE)) {
            h.assertTrue(block.defaultBlockState().is(heatproof), block + " is to let no heat through");
        }
        h.assertFalse(Blocks.IRON_BARS.defaultBlockState().is(heatproof), "there is room between iron bars");
        h.succeed();
    }
}
