package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): captures day, night, interior, and desert biome showcase screenshots.
 * Run with {@code ./gradlew :apoc-facility:runClient -PfacilityScenes=all}.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class FacilityScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String MODE = System.getProperty("apoc.facility.scenes");
    private static final int SETTLE_FRAMES = 60;
    private static final int WARM_UP_TICKS = 100;
    private static final int SCENE_TICKS = 60;

    private static final BlockPos ORIGIN_WATCH_WOOD = new BlockPos(0, -61, 0);
    private static final BlockPos ORIGIN_ROAD_WOOD = new BlockPos(50, -61, 0);
    private static final BlockPos ORIGIN_SAFE_WOOD = new BlockPos(100, -61, 0);
    private static final BlockPos ORIGIN_CAMP_WOOD = new BlockPos(150, -61, 0);
    private static final BlockPos ORIGIN_STRONG_WOOD = new BlockPos(200, -61, 0);
    private static final BlockPos ORIGIN_BASE_WOOD = new BlockPos(300, -44, 0);
    private static final BlockPos ORIGIN_WATCH_DESERT = new BlockPos(0, -61, 60);
    private static final BlockPos ORIGIN_ROAD_DESERT = new BlockPos(50, -61, 60);
    private static final BlockPos ORIGIN_SAFE_DESERT = new BlockPos(100, -61, 60);
    private static final BlockPos ORIGIN_CAMP_DESERT = new BlockPos(150, -61, 60);
    private static final BlockPos ORIGIN_STRONG_DESERT = new BlockPos(200, -61, 70);
    private static final BlockPos ORIGIN_BASE_DESERT = new BlockPos(300, -44, 130);
    private static final BlockPos ORIGIN_BUNKER_WOOD = new BlockPos(500, -10, 0);
    private static final BlockPos ORIGIN_BUNKER_DESERT = new BlockPos(500, -10, 100);
    private static final BlockPos ORIGIN_BUNKER_RUINED = new BlockPos(600, -10, 0);
    // In the bunker's own frame, ground level 0: the entrance from the front left, and on each level a corridor or room.
    private static final Vec3 BUNKER_SURFACE_EYE = new Vec3(2.5, 6.5, -5.5), BUNKER_SURFACE_LOOK = new Vec3(15.5, 2.0, 9.0);
    private static final Vec3 BUNKER_B1_EYE = new Vec3(7.5, -6.4, 32.5), BUNKER_B1_LOOK = new Vec3(25.0, -7.0, 32.0);
    private static final Vec3 BUNKER_B2_EYE = new Vec3(6.6, -13.4, 34.6), BUNKER_B2_LOOK = new Vec3(18.0, -14.6, 42.0);
    private static final Vec3 BUNKER_B3_EYE = new Vec3(24.5, -20.4, 22.8), BUNKER_B3_LOOK = new Vec3(21.5, -21.4, 11.0);
    private static final Vec3 BUNKER_B4_EYE = new Vec3(20.0, -26.8, 49.0), BUNKER_B4_LOOK = new Vec3(8.0, -29.0, 38.0);
    private static final Vec3 BUNKER_B5_EYE = new Vec3(53.5, -38.4, 25.5), BUNKER_B5_LOOK = new Vec3(35.0, -39.5, 11.0);

    private record Shot(String filename, BlockPos origin, long dayTime, Vec3 eyeOffset, Vec3 lookOffset) {}

    private enum Stage { TITLE, LOADING, PLACING, WARMING, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static volatile boolean placed;
    private static final List<Shot> ALL_SHOTS = List.of(
            // Watch Outpost (Woodland + Desert)
            new Shot("apoc-facility-watch_outpost-day.png", ORIGIN_WATCH_WOOD, 6000L,
                    new Vec3(-4.5, 11.0, -5.5), new Vec3(9.5, 5.0, 9.5)),
            new Shot("apoc-facility-watch_outpost-night.png", ORIGIN_WATCH_WOOD, 18000L,
                    new Vec3(-4.5, 11.0, -5.5), new Vec3(9.5, 5.0, 9.5)),
            new Shot("apoc-facility-watch_outpost-interior.png", ORIGIN_WATCH_WOOD, 6000L,
                    new Vec3(5.6, 2.3, 8.7), new Vec3(3.9, 1.4, 7.6)),
            new Shot("apoc-facility-watch_outpost-desert.png", ORIGIN_WATCH_DESERT, 6000L,
                    new Vec3(-4.5, 11.0, -5.5), new Vec3(9.5, 5.0, 9.5)),

            // Road Outpost (Woodland + Desert)
            new Shot("apoc-facility-road_outpost-day.png", ORIGIN_ROAD_WOOD, 6000L,
                    new Vec3(-3.5, 11.5, -7.0), new Vec3(14.5, 4.0, 9.5)),
            new Shot("apoc-facility-road_outpost-night.png", ORIGIN_ROAD_WOOD, 18000L,
                    new Vec3(-3.5, 11.5, -7.0), new Vec3(14.5, 4.0, 9.5)),
            new Shot("apoc-facility-road_outpost-interior.png", ORIGIN_ROAD_WOOD, 6000L,
                    new Vec3(10.2, 3.8, 14.5), new Vec3(15.5, 2.7, 11.2)),
            new Shot("apoc-facility-road_outpost-desert.png", ORIGIN_ROAD_DESERT, 6000L,
                    new Vec3(-3.5, 11.5, -7.0), new Vec3(14.5, 4.0, 9.5)),

            // Safehouse (Woodland + Desert, showing low-light silent rooftop landmarks + far view)
            new Shot("apoc-facility-safehouse-far.png", ORIGIN_SAFE_WOOD, 6000L,
                    new Vec3(54.0, 16.0, -38.0), new Vec3(12.0, 12.0, 10.0)),
            new Shot("apoc-facility-safehouse-day.png", ORIGIN_SAFE_WOOD, 6000L,
                    new Vec3(-10.0, 17.5, -11.0), new Vec3(11.5, 9.5, 10.5)),
            new Shot("apoc-facility-safehouse-night.png", ORIGIN_SAFE_WOOD, 18000L,
                    new Vec3(-10.0, 17.5, -11.0), new Vec3(11.5, 9.5, 10.5)),
            new Shot("apoc-facility-safehouse-interior.png", ORIGIN_SAFE_WOOD, 6000L,
                    new Vec3(5.2, 2.8, 14.2), new Vec3(9.2, 1.7, 10.0)),
            new Shot("apoc-facility-safehouse-desert.png", ORIGIN_SAFE_DESERT, 6000L,
                    new Vec3(-10.0, 17.5, -11.0), new Vec3(11.5, 9.5, 10.5)),

            // Small Camp (Woodland + Desert)
            new Shot("apoc-facility-small_camp-day.png", ORIGIN_CAMP_WOOD, 6000L,
                    new Vec3(-7.5, 14.0, -7.5), new Vec3(13.0, 2.0, 12.5)),
            new Shot("apoc-facility-small_camp-night.png", ORIGIN_CAMP_WOOD, 18000L,
                    new Vec3(-7.5, 14.0, -7.5), new Vec3(13.0, 2.0, 12.5)),
            new Shot("apoc-facility-small_camp-interior.png", ORIGIN_CAMP_WOOD, 6000L,
                    new Vec3(12.8, 2.5, 15.8), new Vec3(9.5, 1.6, 8.2)),
            new Shot("apoc-facility-small_camp-desert.png", ORIGIN_CAMP_DESERT, 6000L,
                    new Vec3(-7.5, 14.0, -7.5), new Vec3(13.0, 2.0, 12.5)),

            // Strongpoint (Woodland + Desert, expanded setbacks & open courtyard)
            new Shot("apoc-facility-strongpoint-day.png", ORIGIN_STRONG_WOOD, 6000L,
                    new Vec3(-12.0, 22.0, -12.0), new Vec3(23.0, 4.5, 21.0)),
            new Shot("apoc-facility-strongpoint-night.png", ORIGIN_STRONG_WOOD, 18000L,
                    new Vec3(-12.0, 22.0, -12.0), new Vec3(23.0, 4.5, 21.0)),
            new Shot("apoc-facility-strongpoint-interior.png", ORIGIN_STRONG_WOOD, 6000L,
                    new Vec3(16.5, 2.7, 17.2), new Vec3(8.5, 1.5, 14.5)),
            new Shot("apoc-facility-strongpoint-courtyard.png", ORIGIN_STRONG_WOOD, 6000L,
                    new Vec3(23.5, 3.2, 8.5), new Vec3(23.5, 2.2, 28.0)),
            new Shot("apoc-facility-strongpoint-yard_night.png", ORIGIN_STRONG_WOOD, 18000L,
                    new Vec3(22.5, 9.0, 3.5), new Vec3(25.0, 4.0, 24.0)),
            new Shot("apoc-facility-strongpoint-desert.png", ORIGIN_STRONG_DESERT, 6000L,
                    new Vec3(-12.0, 22.0, -12.0), new Vec3(23.0, 4.5, 21.0)),

            // Military Base (Woodland + Desert, 96x48x96 multi-tile Jigsaw + ground/underground blast complexes)
            new Shot("apoc-facility-military_base-day.png", ORIGIN_BASE_WOOD, 6000L,
                    new Vec3(-18.0, 44.0, -18.0), new Vec3(48.0, 4.0, 48.0)),
            new Shot("apoc-facility-military_base-night.png", ORIGIN_BASE_WOOD, 18000L,
                    new Vec3(-18.0, 44.0, -18.0), new Vec3(48.0, 4.0, 48.0)),
            new Shot("apoc-facility-military_base-courtyard.png", ORIGIN_BASE_WOOD, 6000L,
                    new Vec3(48.0, 5.5, 16.0), new Vec3(48.0, 3.0, 52.0)),
            new Shot("apoc-facility-military_base-yard_night.png", ORIGIN_BASE_WOOD, 18000L,
                    new Vec3(24.0, 22.0, 6.0), new Vec3(50.0, 2.0, 34.0)),
            new Shot("apoc-facility-military_base-ground_bunker.png", ORIGIN_BASE_WOOD, 6000L,
                    new Vec3(60.0, 5.0, 86.0), new Vec3(71.5, 2.5, 76.0)),
            new Shot("apoc-facility-military_base-underground.png", ORIGIN_BASE_WOOD, 6000L,
                    new Vec3(41.5, -9.2, 51.0), new Vec3(58.0, -10.8, 41.0)),
            new Shot("apoc-facility-military_base-desert.png", ORIGIN_BASE_DESERT, 6000L,
                    new Vec3(-18.0, 44.0, -18.0), new Vec3(48.0, 4.0, 48.0)),

            // Underground Bunker (64x59x64, 13 tiles): a whole one and a ruined one from the same spots, level by level
            new Shot("apoc-facility-bunker-whole_surface.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_SURFACE_EYE, BUNKER_SURFACE_LOOK),
            new Shot("apoc-facility-bunker-ruined_surface.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_SURFACE_EYE, BUNKER_SURFACE_LOOK),
            new Shot("apoc-facility-bunker-desert_surface.png", ORIGIN_BUNKER_DESERT, 6000L, BUNKER_SURFACE_EYE, BUNKER_SURFACE_LOOK),
            new Shot("apoc-facility-bunker-whole_b1.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_B1_EYE, BUNKER_B1_LOOK),
            new Shot("apoc-facility-bunker-ruined_b1.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_B1_EYE, BUNKER_B1_LOOK),
            new Shot("apoc-facility-bunker-whole_b2.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_B2_EYE, BUNKER_B2_LOOK),
            new Shot("apoc-facility-bunker-ruined_b2.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_B2_EYE, BUNKER_B2_LOOK),
            new Shot("apoc-facility-bunker-whole_b3.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_B3_EYE, BUNKER_B3_LOOK),
            new Shot("apoc-facility-bunker-ruined_b3.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_B3_EYE, BUNKER_B3_LOOK),
            new Shot("apoc-facility-bunker-whole_b4.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_B4_EYE, BUNKER_B4_LOOK),
            new Shot("apoc-facility-bunker-ruined_b4.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_B4_EYE, BUNKER_B4_LOOK),
            new Shot("apoc-facility-bunker-whole_b5.png", ORIGIN_BUNKER_WOOD, 6000L, BUNKER_B5_EYE, BUNKER_B5_LOOK),
            new Shot("apoc-facility-bunker-ruined_b5.png", ORIGIN_BUNKER_RUINED, 6000L, BUNKER_B5_EYE, BUNKER_B5_LOOK),
            // Locked doors from the corridors to them, the storeroom's on B1 and the red card core's on B4: a ruin leaves
            // locked rooms as they are.
            new Shot("apoc-facility-bunker-ruined_storeroom_door.png", ORIGIN_BUNKER_RUINED, 6000L,
                    new Vec3(14.5, -6.4, 40.5), new Vec3(14.5, -7.4, 47.5)),
            new Shot("apoc-facility-bunker-ruined_red_door.png", ORIGIN_BUNKER_RUINED, 6000L,
                    new Vec3(32.5, -28.6, 12.2), new Vec3(37.6, -29.6, 13.5))
    );
    private static List<Shot> shots = List.of();

    static {
        if ("all".equals(MODE)) {
            shots = ALL_SHOTS;
        } else if (MODE != null && !MODE.isBlank()) {
            shots = ALL_SHOTS.stream()
                    .filter(s -> s.filename().contains("-" + MODE + "-"))
                    .toList();
        }
    }

    private FacilityScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (MODE == null || shots.isEmpty()) return;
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
                    mc.resizeDisplay();
                    createFlatWorld(mc, "apoc-facility-" + MODE);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    placed = false;
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        placeAllShowcaseStructures(server);
                        teleportToShot(server, shots.getFirst());
                        placed = true;
                    });
                    stage = Stage.PLACING;
                    ticks = 0;
                }
            }
            case PLACING -> {
                if (!placed) return;
                if (++ticks >= 40) {
                    mc.levelRenderer.allChanged();
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                lockClientCamera(mc, shots.getFirst());
                if (++ticks >= WARM_UP_TICKS) {
                    stage = Stage.SHOOTING;
                    next(mc);
                }
            }
            case SHOOTING -> {
                if (index >= 0 && index < shots.size()) {
                    lockClientCamera(mc, shots.get(index));
                }
                sceneTicks++;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (MODE == null || stage != Stage.SHOOTING) return;
        Minecraft mc = Minecraft.getInstance();
        if (index >= 0 && index < shots.size()) {
            lockClientCamera(mc, shots.get(index));
        }
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENE_TICKS) return;
        Shot shot = shots.get(index);
        Screenshot.grab(mc.gameDirectory, shot.filename(), mc.getMainRenderTarget(),
                msg -> LOG.info("apoc-facility scene {}: {}", shot.filename(), msg.getString()));
        next(mc);
    }

    private static void lockClientCamera(Minecraft mc, Shot shot) {
        if (mc.player == null) return;
        Vec3 eye = Vec3.atLowerCornerOf(shot.origin()).add(shot.eyeOffset());
        Vec3 target = Vec3.atLowerCornerOf(shot.origin()).add(shot.lookOffset());
        Vec3 d = target.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        mc.player.setPos(eye.x, eye.y - mc.player.getEyeHeight(), eye.z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void next(Minecraft mc) {
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= shots.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = shots.get(index);
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> teleportToShot(server, shot));
    }

    private static void teleportToShot(MinecraftServer server, Shot shot) {
        ServerLevel overworld = server.overworld();
        overworld.setDayTime(shot.dayTime());
        Vec3 eye = Vec3.atLowerCornerOf(shot.origin()).add(shot.eyeOffset());
        Vec3 target = Vec3.atLowerCornerOf(shot.origin()).add(shot.lookOffset());
        Vec3 d = target.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        // Underground, by its lamps alone, a ruined bunker is too dark to see what became of it: under the ground the
        // bunker is seen with night vision, the whole one and the ruined one alike.
        boolean dark = shot.filename().contains("-bunker-") && !shot.filename().contains("surface");
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (dark) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 600, 0, false, false));
            else player.removeEffect(MobEffects.NIGHT_VISION);
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(overworld, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        }
    }

    private static void placeAllShowcaseStructures(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        overworld.setDayTime(6000L);
        overworld.setWeatherParameters(6000, 0, false, false);

        // Pre-fill a continuous desert biome ground zone for the southern row (Z=48..135) before placing desert variants
        for (int z = 48; z <= 135; z++) {
            for (int x = -30; x <= 280; x++) {
                overworld.setBlock(new BlockPos(x, -62, z), Blocks.SANDSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                overworld.setBlock(new BlockPos(x, -61, z), Blocks.SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        placeTemplate(overworld, "watch_outpost/woodland", ORIGIN_WATCH_WOOD);
        placeTemplate(overworld, "road_outpost/woodland", ORIGIN_ROAD_WOOD);
        placeTemplate(overworld, "safehouse/woodland", ORIGIN_SAFE_WOOD);
        placeTemplate(overworld, "small_camp/woodland", ORIGIN_CAMP_WOOD);
        placeTemplate(overworld, "watch_outpost/desert", ORIGIN_WATCH_DESERT);
        placeTemplate(overworld, "road_outpost/desert", ORIGIN_ROAD_DESERT);
        placeTemplate(overworld, "safehouse/desert", ORIGIN_SAFE_DESERT);
        placeTemplate(overworld, "small_camp/desert", ORIGIN_CAMP_DESERT);
        placeTemplate(overworld, "strongpoint/woodland", ORIGIN_STRONG_WOOD);
        placeTemplate(overworld, "strongpoint/desert", ORIGIN_STRONG_DESERT);

        if ("military_base".equals(MODE) || "all".equals(MODE)) {
            for (int z = -20; z <= 115; z++) {
                for (int x = 281; x <= 416; x++) {
                    for (int y = -61; y <= -45; y++) {
                        overworld.setBlock(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    overworld.setBlock(new BlockPos(x, -44, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            for (int z = 116; z <= 246; z++) {
                for (int x = 281; x <= 416; x++) {
                    for (int y = -61; y <= -45; y++) {
                        overworld.setBlock(new BlockPos(x, y, z), Blocks.SANDSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    overworld.setBlock(new BlockPos(x, -44, z), Blocks.SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            placeMultiTileBase(overworld, "woodland", ORIGIN_BASE_WOOD);
            placeMultiTileBase(overworld, "desert", ORIGIN_BASE_DESERT);
        }
        if ("bunker".equals(MODE) || "all".equals(MODE)) {
            for (int z = -20; z <= 180; z++) {
                for (int x = 481; x <= 680; x++) {
                    boolean desert = z > 80;
                    // Stone where the bunker goes down, so that a hole in its walls shows the ground, not the void.
                    for (int y = -60; y <= -14; y++) overworld.setBlock(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = -13; y <= -11; y++) {
                        overworld.setBlock(new BlockPos(x, y, z), (desert ? Blocks.SANDSTONE : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    overworld.setBlock(new BlockPos(x, -10, z), (desert ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            placeMultiTileBunker(overworld, "woodland", ORIGIN_BUNKER_WOOD, false);
            placeMultiTileBunker(overworld, "desert", ORIGIN_BUNKER_DESERT, false);
            placeMultiTileBunker(overworld, "woodland", ORIGIN_BUNKER_RUINED, true);
        }
    }

    /** As the world's generation does, tile by tile from the bunker's pools: as built, or those a ruined bunker uses. */
    private static void placeMultiTileBunker(ServerLevel level, String variant, BlockPos origin, boolean ruined) {
        List<int[]> tiles = List.of(
                new int[]{0, 3, 0},
                new int[]{0, 2, 0}, new int[]{1, 2, 0}, new int[]{0, 2, 1}, new int[]{1, 2, 1},
                new int[]{0, 1, 0}, new int[]{1, 1, 0}, new int[]{0, 1, 1}, new int[]{1, 1, 1},
                new int[]{0, 0, 0}, new int[]{1, 0, 0}, new int[]{0, 0, 1}, new int[]{1, 0, 1});
        Registry<StructureTemplatePool> pools = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        for (int[] t : tiles) {
            ResourceLocation id = ApocFacility.id("bunker/" + variant + "/" + (ruined ? "ruined/" : "") + "tile_" + t[0] + "_" + t[1] + "_" + t[2]);
            StructureTemplatePool pool = pools.getOptional(id).orElseThrow(() -> new IllegalStateException("Missing bunker pool: " + id));
            int dy = switch (t[1]) {
                case 3 -> -2;
                case 2 -> -17;
                case 1 -> -32;
                default -> -43;
            };
            BlockPos at = origin.offset(t[0] * 32, dy, t[2] * 32);
            pool.getShuffledTemplates(level.random).getFirst().place(level.getStructureManager(), level, level.structureManager(),
                    level.getChunkSource().getGenerator(), at, at, Rotation.NONE, BoundingBox.infinite(), level.random, LiquidSettings.IGNORE_WATERLOGGING, false);
        }
    }

    private static void placeMultiTileBase(ServerLevel level, String variant, BlockPos origin) {
        List<int[]> tiles = List.of(
                new int[]{0, 1, 0}, new int[]{1, 1, 0}, new int[]{2, 1, 0},
                new int[]{0, 1, 1}, new int[]{1, 1, 1}, new int[]{2, 1, 1},
                new int[]{0, 1, 2}, new int[]{1, 1, 2}, new int[]{2, 1, 2},
                new int[]{1, 0, 1}, new int[]{2, 0, 1});
        StructurePlaceSettings settings = new StructurePlaceSettings().addProcessor(JigsawReplacementProcessor.INSTANCE);
        for (int[] t : tiles) {
            ResourceLocation id = ApocFacility.id("military_base/" + variant + "/tile_" + t[0] + "_" + t[1] + "_" + t[2]);
            StructureTemplate tpl = level.getStructureManager().get(id)
                    .orElseThrow(() -> new IllegalStateException("Missing base jigsaw tile: " + id));
            int dy = t[1] == 1 ? -4 : -16;
            BlockPos at = origin.offset(t[0] * 32, dy, t[2] * 32);
            tpl.placeInWorld(level, at, at, settings, level.random, Block.UPDATE_CLIENTS);
        }
    }

    private static void placeTemplate(ServerLevel level, String path, BlockPos origin) {
        ResourceLocation id = ApocFacility.id(path);
        StructureTemplate tpl = level.getStructureManager().get(id)
                .orElseThrow(() -> new IllegalStateException("Missing scene structure template: " + id));
        tpl.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, Block.UPDATE_ALL);
    }

    static void createFlatWorld(Minecraft mc, String folder) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, folder, "");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot allocate world dir in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(
                name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(
                name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
