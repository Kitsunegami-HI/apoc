package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): a mega mall where the ordinary world put it, on whatever ground it found, from the
 * air and from the ground on each of its four sides. Run with
 * {@code ./gradlew :apoc-facility:runClient -PfacilityScenes=mall_site:<seed>:<x>,<z>[;<x>,<z>...]}, the blocks a mall
 * stands on in the world of that seed (one cell of {@code apoc_facility:military}); the screenshots are
 * {@code apoc-facility-mall_site-<x>_<z>-<side>-<air|ground>.png} in run/screenshots.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class MallSiteScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String MODE = System.getProperty("apoc.facility.scenes");
    private static final boolean ON = MODE != null && MODE.startsWith("mall_site:");
    /** Ticks for the land round a site to be made and drawn before it is looked for. */
    private static final int GENERATE_TICKS = 1200;
    private static final int SETTLE_FRAMES = 60, SCENE_TICKS = 60;

    private record Shot(String filename, Vec3 eye, Vec3 look) {}

    private enum Stage { TITLE, LOADING, GENERATING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static long seed;
    private static final List<int[]> sites = new ArrayList<>();
    private static int site = 0, ticks = 0, frames = 0, sceneTicks = 0, index = -1;
    private static volatile List<Shot> shots = null;

    static {
        if (ON) {
            String[] parts = MODE.split(":");
            seed = Long.parseLong(parts[1]);
            for (String s : parts[2].split(";")) {
                String[] xz = s.split(",");
                sites.add(new int[] {Integer.parseInt(xz[0].trim()), Integer.parseInt(xz[1].trim())});
            }
        }
    }

    private MallSiteScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.guiScale().set(2);
                    mc.options.renderDistance().set(16);
                    mc.options.cloudStatus().set(CloudStatus.OFF);
                    mc.resizeDisplay();
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    goTo(mc, sites.get(site));
                    stage = Stage.GENERATING;
                    ticks = 0;
                }
            }
            case GENERATING -> {
                if (++ticks == GENERATE_TICKS) {
                    int[] at = sites.get(site);
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> shots = shotsOf(server.overworld(), at));
                }
                if (ticks > GENERATE_TICKS && shots != null) {
                    if (shots.isEmpty()) {
                        nextSite(mc);
                    } else {
                        mc.levelRenderer.allChanged();
                        stage = Stage.SHOOTING;
                        index = -1;
                        next(mc);
                    }
                }
            }
            case SHOOTING -> {
                if (index >= 0 && index < shots.size()) lockCamera(mc, shots.get(index));
                sceneTicks++;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ON || stage != Stage.SHOOTING) return;
        Minecraft mc = Minecraft.getInstance();
        if (index < 0 || index >= shots.size()) return;
        lockCamera(mc, shots.get(index));
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS) return;
        Shot shot = shots.get(index);
        Screenshot.grab(mc.gameDirectory, shot.filename(), mc.getMainRenderTarget(), msg -> LOG.info("apoc-facility mall site {}: {}", shot.filename(), msg.getString()));
        next(mc);
    }

    /** The mall that stands at {@code at}, and from where to look at it; none if there is none. */
    private static List<Shot> shotsOf(ServerLevel level, int[] at) {
        List<StructureStart> starts = level.structureManager().startsForStructure(new ChunkPos(at[0] >> 4, at[1] >> 4),
                s -> s instanceof LevelGroundStructure l && l.earthwork().isPresent());
        if (starts.isEmpty()) {
            LOG.warn("apoc-facility mall site: no mall at {} {}", at[0], at[1]);
            return List.of();
        }
        List<StructurePiece> pieces = starts.getFirst().getPieces();
        BoundingBox box = BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
        int ground = LevelGroundStructure.groundFloor(pieces);
        LOG.info("apoc-facility mall site {} {}: {} {}, ground floor at {}", at[0], at[1], level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getKey(starts.getFirst().getStructure()), box, ground);
        double cx = (box.minX() + box.maxX() + 1) / 2.0, cz = (box.minZ() + box.maxZ() + 1) / 2.0;
        double hx = (box.maxX() - box.minX() + 1) / 2.0, hz = (box.maxZ() - box.minZ() + 1) / 2.0;
        List<Shot> list = new ArrayList<>();
        String name = "apoc-facility-mall_site-" + at[0] + "_" + at[1] + "-";
        Vec3 middle = new Vec3(cx, ground, cz);
        // Straight down from high over it, to see the whole bank round it at once.
        list.add(new Shot(name + "top-air.png", new Vec3(cx, ground + 140, cz + 0.01), middle));
        for (String side : List.of("north", "east", "south", "west")) {
            double dx = side.equals("east") ? 1 : side.equals("west") ? -1 : 0, dz = side.equals("south") ? 1 : side.equals("north") ? -1 : 0;
            double reach = dx != 0 ? hx : hz;
            Vec3 edge = new Vec3(cx + dx * reach, ground + 2, cz + dz * reach);
            // From the air, across the bank to the roof; then from the ground, off the bank's foot, a little to one side.
            list.add(new Shot(name + side + "-air.png", new Vec3(cx + dx * (reach + 70) - dz * 30, ground + 50, cz + dz * (reach + 70) + dx * 30), middle));
            // A man's height over the land there, or over the ground floor if the land is lower.
            double ex = edge.x + dx * 30 - dz * 20, ez = edge.z + dz * 30 + dx * 20;
            double ey = Math.max(ground + 3, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(ex), Mth.floor(ez)) + 1.6);
            list.add(new Shot(name + side + "-ground.png", new Vec3(ex, ey, ez), edge.add(dz * 10, 1, -dx * 10)));
        }
        return list;
    }

    private static void goTo(Minecraft mc, int[] at) {
        MinecraftServer server = mc.getSingleplayerServer();
        shots = null;
        server.execute(() -> {
            ServerLevel overworld = server.overworld();
            overworld.setDayTime(6000L);
            overworld.setWeatherParameters(6000, 0, false, false);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.getAbilities().mayfly = true;
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(overworld, at[0] + 0.5, 200, at[1] + 0.5, 0, 90);
            }
        });
    }

    private static void next(Minecraft mc) {
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= shots.size()) {
            nextSite(mc);
            return;
        }
        Shot shot = shots.get(index);
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                player.teleportTo(server.overworld(), shot.eye().x, shot.eye().y - player.getEyeHeight(), shot.eye().z, 0, 0);
            }
        });
    }

    private static void nextSite(Minecraft mc) {
        if (++site >= sites.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility mall site scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        goTo(mc, sites.get(site));
        stage = Stage.GENERATING;
        ticks = 0;
    }

    private static void lockCamera(Minecraft mc, Shot shot) {
        if (mc.player == null) return;
        Vec3 d = shot.look().subtract(shot.eye());
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        mc.player.setPos(shot.eye().x, shot.eye().y - mc.player.getEyeHeight(), shot.eye().z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-facility-mall_site-" + seed, "");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot allocate world dir in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(seed, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),
                new TitleScreen());
    }
}
