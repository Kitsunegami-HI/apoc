package dev.apoc.fx.client;

import dev.apoc.fx.ApocFx;
import dev.apoc.fx.FxConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * After a change of dimension or world, draws once more the chunk sections whose blocks changed in its first seconds
 * (#150). Sodium leaves out a request to rebuild a section whose first build is not done: a block that changes after
 * that build read the section stays unseen until something else has the section rebuilt. Just after a change of level
 * every section is in its first build, and with a shader pack Iris has them all built a second time.
 *
 * <p>Vanilla only: {@code LevelRendererMixin} reports block changes from vanilla's {@code LevelRenderer.blockChanged}
 * (not the methods that mark sections dirty: those run for every chunk that loads, too), and the redraw goes through
 * vanilla's {@code LevelRenderer.setSectionDirty}, which Sodium hands to its own chunk builder. The time runs only while
 * the world shows, not behind the loading screen. Off with the client setting {@code redrawAfterLevelChange}.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class SectionRedraw {
    /** Ticks for which changes are noted, and ticks after that before the sections are drawn again. */
    public static final int NOTING = 40, AFTER = 20;

    private static final RedrawWindow WINDOW = new RedrawWindow(NOTING, AFTER);

    private SectionRedraw() {}

    /** The renderer moved to another level ({@code any}), or to none. */
    public static void levelChanged(boolean any) {
        if (any && FxConfig.redrawAfterLevelChange()) WINDOW.open();
        else WINDOW.close();
    }

    /** Every chunk is being rebuilt. */
    public static void allChanged() {
        if (FxConfig.redrawAfterLevelChange()) WINDOW.restart();
    }

    /** A block changed: its section, and those it touches, as vanilla marks them. */
    public static void blockChanged(BlockPos pos) {
        if (!WINDOW.noting()) return;
        int maxX = SectionPos.blockToSectionCoord(pos.getX() + 1), maxY = SectionPos.blockToSectionCoord(pos.getY() + 1),
                maxZ = SectionPos.blockToSectionCoord(pos.getZ() + 1);
        for (int x = SectionPos.blockToSectionCoord(pos.getX() - 1); x <= maxX; x++) {
            for (int y = SectionPos.blockToSectionCoord(pos.getY() - 1); y <= maxY; y++) {
                for (int z = SectionPos.blockToSectionCoord(pos.getZ() - 1); z <= maxZ; z++) WINDOW.note(SectionPos.asLong(x, y, z));
            }
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen instanceof ReceivingLevelScreen) return;
        for (long s : WINDOW.tick()) mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s));
    }
}
