package dev.apoc.facility.client.radiation;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.ReactorPayloads;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * The flash of a reactor that blows up: white before the eyes. Near by, whichever way one looks, for as long as it takes to put up what is
 * left there; further off it is the light itself one sees ({@link Afterglow}), and this
 * the less, and less for who looks away or is under a roof. With the game's lightning flashes hidden it comes up
 * slowly and stays thin.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class Whiteout {
    /** Everybody is blinded so near; and nobody sees it from so far. In blocks. */
    private static final double BLINDS = 90, SEEN = 800;
    /** Told of a blast longer ago than this, in ticks, one has not seen it. */
    private static final int LATE = 40;

    private static long blown = Course.NEVER;
    private static float strong, age;
    private static int holds, fades;

    private Whiteout() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            blown = Course.NEVER;
            strong = 0;
            return;
        }
        if (mc.isPaused()) return;
        if (strong > 0 && ++age > holds + fades) strong = 0;
        for (ReactorPayloads.Known known : ReactorPayloads.known().values()) {
            long when = known.course().blown();
            if (!known.course().gone() || when <= blown || level.getGameTime() - when > LATE) continue;
            blown = when;
            begin(mc.gameRenderer.getMainCamera(), level, known.sight().pit());
        }
    }

    private static void begin(Camera camera, ClientLevel level, Vec3 pit) {
        Vec3 way = pit.add(0, 20, 0).subtract(camera.getPosition());
        double far = way.length();
        age = 0;
        if (far <= BLINDS) {
            strong = 1;
            holds = 34;
            fades = 70;
            return;
        }
        double looks = way.normalize().dot(new Vec3(camera.getLookVector()));
        float seen = (float) Mth.clampedMap(far, BLINDS, SEEN, 0.62, 0.05) * (float) Mth.clampedMap(looks, -0.2, 0.6, 0.3, 1);
        if (level.getBrightness(LightLayer.SKY, BlockPos.containing(camera.getPosition())) == 0) seen *= 0.3f;
        strong = seen;
        holds = 2;
        fades = 14;
    }

    /** How much of it there is now, 0 to 1. */
    private static float now(float partial, boolean gently) {
        float t = age + partial;
        float all = t < holds ? 1 : Mth.square(Mth.clamp(1 - (t - holds) / fades, 0, 1));
        return strong * all * (gently ? 0.45f * Mth.clamp(t / 12, 0, 1) : 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void render(RenderGuiEvent.Post event) {
        if (strong <= 0) return;
        int alpha = Math.round(255 * now(event.getPartialTick().getGameTimeDeltaPartialTick(false), Minecraft.getInstance().options.hideLightningFlash().get()));
        if (alpha > 0) event.getGuiGraphics().fill(0, 0, event.getGuiGraphics().guiWidth(), event.getGuiGraphics().guiHeight(), alpha << 24 | 0xFFFFFF);
    }
}
