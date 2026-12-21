package dev.apoc.meme.gametest;

import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.TubBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with -PcompatTests and the TaCZ jar in run/compat/mods. */
@GameTestHolder("apoc_meme_compat")
@PrefixGameTestTemplate(false)
public final class TaczBathTests {
    @GameTest(template = "gametest/empty")
    public static void kinetic_bullet_breaks_either_side(GameTestHelper h) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("tacz", "bullet"))
                .orElseThrow(() -> new IllegalStateException("Install TaCZ in apoc-meme/run/compat/mods"));
        BlockPos head = new BlockPos(1, 1, 1);
        BlockPos foot = head.south();
        for (var part : new BlockPos[]{head, foot}) {
            var tub = ApocMeme.TUB.get().defaultBlockState();
            h.setBlock(foot, tub);
            h.setBlock(head, tub.setValue(TubBlock.PART, BedPart.HEAD));
            var bullet = type.create(h.getLevel());
            bullet.moveTo(h.absolutePos(part).getCenter().add(1, 0, 0));
            bullet.setDeltaMovement(-1, 0, 0);
            bullet.tick();
            h.assertTrue(h.getBlockState(head).isAir() && h.getBlockState(foot).isAir(), "bullet did not break tub");
            h.assertTrue(h.getEntities(EntityType.ITEM).isEmpty(), "bullet dropped loot");
        }
        h.succeed();
    }
}
