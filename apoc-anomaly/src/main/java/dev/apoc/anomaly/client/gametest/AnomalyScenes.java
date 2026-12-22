package dev.apoc.anomaly.client.gametest;

import com.google.common.collect.Lists;
import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.ApocAnomaly;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs what the anomalies and the relics look like, and quits. Runs with {@code
 * ./gradlew :apoc-anomaly:runClient -PanomalyScenes=<group>[,<group>…]} (and {@code -PfxSeed=<dir>}, README); saves {@code
 * screenshots/apoc-anomaly-<group>-<scene>.png}. A group is a list of {@link Scene}s in a class of its own, named in
 * {@link #GROUPS}; all are taken in one yard ({@link #X}, {@link #Y}, {@link #Z} is its middle, on its ground).
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
public final class AnomalyScenes {
    /**
     * @param start     what is done for it, on the server; what an earlier one of its group did is still there
     * @param waitTicks the picture is taken this long after: 1 catches a moment
     */
    record Scene(String name, Consumer<ServerLevel> start, int waitTicks) {}

    private static final Map<String, Supplier<List<Scene>>> GROUPS = new LinkedHashMap<>();

    static {
        GROUPS.put("crusher", CrusherScenes::all);
        GROUPS.put("relics", RelicScenes::all);
        GROUPS.put("relic_effects", RelicEffectScenes::all);
        GROUPS.put("spot", SpotScenes::all);
        GROUPS.put("column", ColumnScenes::all);
        GROUPS.put("bubble", BubbleScenes::all);
        GROUPS.put("clouds", CloudScenes::all);
        GROUPS.put("corridor", CorridorScenes::all);
        GROUPS.put("lightning", LightningScenes::all);
        GROUPS.put("echo", EchoScenes::all);
        GROUPS.put("black_well", WellScenes::all);
        GROUPS.put("corridor_hut", HutScenes::all);
        GROUPS.put("floating_tower", TowerScenes::all);
        GROUPS.put("still_street", StreetScenes::all);
    }

    static final int X = 256, Y = -60, Z = 256;
    private static final Logger LOG = LogUtils.getLogger();
    private static final String WANTED = System.getProperty("apoc.anomaly.scenes", "");
    private static final int WARM_UP_TICKS = 60;

    private enum Stage { TITLE, LOADING, BUILDING, SCENES, DONE }

    private record Shot(String group, Scene scene) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static volatile boolean started;

    private AnomalyScenes() {}

    /** Puts whoever is there at {@code x}, {@code z} from the yard's middle, with their feet {@code y} over its ground. */
    static void stand(ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            p.getAbilities().flying = y > 0;
            p.onUpdateAbilities();
            p.teleportTo(level, X + x, Y + y, Z + z, yaw, pitch);
        }
    }

    /**
     * Puts a structure into the ground of the yard, its middle in the yard's, with {@code depth} of its layers under it; its
     * markers have drawn already, whoever is near.
     */
    static void place(ServerLevel level, ResourceLocation id, int depth) {
        StructureTemplate template = level.getStructureManager().get(id).orElseThrow(() -> new IllegalStateException("no structure " + id));
        BlockPos at = new BlockPos(X - template.getSize().getX() / 2, Y - depth, Z - template.getSize().getZ() / 2);
        template.placeInWorld(level, at, at, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_ALL);
    }

    /** Whether the hand, the hotbar and what is over them is in the pictures from now on. */
    static void hud(boolean shown) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.options.hideGui = !shown);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (WANTED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    for (String group : Arrays.stream(WANTED.split(",")).map(String::trim).toList()) {
                        Supplier<List<Scene>> scenes = GROUPS.get(group);
                        if (scenes == null) throw new IllegalArgumentException("no scenes \"" + group + "\": there are " + GROUPS.keySet());
                        scenes.get().forEach(s -> SHOTS.add(new Shot(group, s)));
                    }
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.hideGui = true;
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> build(server.overworld()));
                    stage = Stage.BUILDING;
                }
            }
            case BUILDING -> {
                if (++ticks < WARM_UP_TICKS) return;
                stage = Stage.SCENES;
                next();
            }
            case SCENES -> {
                if (started) sceneTicks++;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (stage != Stage.SCENES || !started) return;
        Shot shot = SHOTS.get(index);
        // Enough frames for what is drawn over several of them, unless it is of a moment.
        if (++frames < (shot.scene().waitTicks() < 20 ? 1 : 20) || sceneTicks < shot.scene().waitTicks()) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-anomaly-" + shot.group() + "-" + shot.scene().name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-anomaly scene {} ({} fps): {}", name, mc.getFps(), message.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        sceneTicks = 0;
        started = false;
        if (++index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-anomaly scenes done: {} pictures", SHOTS.size());
            Minecraft.getInstance().stop();
            return;
        }
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> {
            if (index > 0 && !SHOTS.get(index).group().equals(SHOTS.get(index - 1).group())) clear(server.overworld());
            SHOTS.get(index).scene().start().accept(server.overworld());
            started = true;
        });
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-anomaly-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** The yard as it was at first: between groups, or for a scene that wants it empty. */
    static void clear(ServerLevel level) {
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(X - 10, Y, Z - 10), new BlockPos(X + 10, Y + 24, Z + 10))) if (!level.getBlockState(p).isAir()) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        // After the blocks, some of which drop; and listed first: some would be passed over, or it would fail, as they go while it is gone through.
        for (Entity e : Lists.newArrayList(level.getAllEntities())) if (e != null && !(e instanceof ServerPlayer)) e.discard();
        level.getServer().getPlayerList().getPlayers().forEach(p -> p.getInventory().clearContent());
        hud(false);
        build(level);
    }

    /** A yard 21 blocks across, open to the south, with a broken wall round it: lines for what bends them to be seen by. */
    private static void build(ServerLevel level) {
        level.setDayTime(6000);
        stand(level, 0.5, 0, 9.5, 180, 0);
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
            for (int down = 2; down <= 3; down++) level.setBlockAndUpdate(new BlockPos(X + x, Y - down, Z + z), Blocks.DIRT.defaultBlockState());
            boolean paved = Math.floorMod(x * 7 + z * 13, 11) > 2;
            level.setBlockAndUpdate(new BlockPos(X + x, Y - 1, Z + z), (paved ? (x + z) % 2 == 0 ? Blocks.STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS : Blocks.COARSE_DIRT).defaultBlockState());
            if (z != -10 && Math.abs(x) != 10 || z == 10) continue;
            int high = 5 - Math.floorMod(x * 5 + z * 3, 4);
            for (int y = 0; y < high; y++) {
                boolean window = y >= 1 && y <= 2 && Math.floorMod(x + z, 4) == 0;
                Block of = window ? Blocks.AIR : y == 0 ? Blocks.POLISHED_ANDESITE : Math.floorMod(y, 2) == 0 ? Blocks.BRICKS : Blocks.LIGHT_GRAY_CONCRETE;
                level.setBlockAndUpdate(new BlockPos(X + x, Y + y, Z + z), of.defaultBlockState());
            }
        }
    }
}
