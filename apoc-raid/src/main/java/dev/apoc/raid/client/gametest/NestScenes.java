package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.nest.Nest;
import dev.apoc.raid.nest.NestMarkerBlockEntity;
import dev.apoc.raid.nest.Nests;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
 * Development only (not in the jar): photographs a nest that has grown in a ward, a corridor and a room of a building, lit
 * and dark, its core close to, and its end; and the wild ones, a mound and a pit. Runs with {@code ./gradlew :apoc-raid:runClient -PraidScenes=nest} (and {@code
 * -PfxSeed=<dir>}, README); saves {@code screenshots/apoc-raid-nest-<scene>.png} and quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class NestScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "nest".equals(System.getProperty("apoc.raid.scenes"));
    private static final int SETTLE_FRAMES = 20, WARM_UP_TICKS = 60, REDRAW_AFTER_TICKS = 40;
    private static final int X = 256, Y = -60, Z = 256;
    /** The core, at the ward's back. */
    private static final BlockPos CORE = new BlockPos(X, Y, Z - 8);

    private record Scene(String name, Consumer<MinecraftServer> start, int waitTicks) {}

    private enum Stage { TITLE, LOADING, BUILDING, GROWING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    /** Where the wild ones are put down: the mound's lowest layer is the ground, the pit's eleventh. */
    private static final BlockPos MOUND = new BlockPos(X + 50, Y - 1, Z + 10), PIT = new BlockPos(X - 80, Y, Z + 10);
    private static final int DEEP = 11;
    private static volatile Nest nest, mound, pit;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        scene("ward", s -> stand(s, X + 2.5, Z + 6.5, 172, 4), 40);
        scene("core", s -> stand(s, X - 1.5, Z - 3.5, -160, 12), 30);
        scene("beside", s -> stand(s, X + 5.5, Z - 6.5, 95, 10), 30);
        scene("room", s -> stand(s, X - 13.5, Z - 8.5, -40, 12), 30);
        scene("corridor", s -> stand(s, X + 15.5, Z + 11.5, 88, 6), 30);
        scene("dark", s -> {
            lamps(s.overworld(), false);
            stand(s, X + 2.5, Z + 6.5, 172, 4);
        }, 60);
        scene("dying", s -> s.overworld().getEntity(nest.core()).kill(), 9);
        scene("fading", s -> lamps(s.overworld(), true), 45);
        scene("over", s -> {}, 220);
        scene("mound", s -> {
            s.overworld().setDayTime(1000);
            stand(s, MOUND, 15.5, 1, 32.5, 164, 0);
        }, 80);
        scene("mound-in", s -> stand(s, MOUND, 9.5, 1, 14.5, 180, 0), 30);
        scene("mound-side", s -> stand(s, MOUND, 12.5, 1, 7.5, 80, 5), 30);
        scene("pit", s -> stand(s, PIT, 6.5, DEEP + 5, 31.5, 180, 38), 40);
        scene("pit-ledge", s -> stand(s, PIT, 4.5, DEEP - 1, 18.5, -120, 40), 30);
        scene("pit-foot", s -> stand(s, PIT, 8.5, 1, 17.5, -160, 0), 30);
        scene("pit-core", s -> stand(s, PIT, 11.2, 1, 8.6, -98, 2), 30);
        scene("pit-dead", s -> s.overworld().getEntity(pit.core()).kill(), 260);
    }

    private NestScenes() {}

    private static void scene(String name, Consumer<MinecraftServer> start, int waitTicks) {
        SCENES.add(new Scene(name, start, waitTicks));
    }

    private static void stand(MinecraftServer server, double x, double z, float yaw, float pitch) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) p.teleportTo(server.overworld(), x, Y, z, yaw, pitch);
    }

    private static void stand(MinecraftServer server, BlockPos in, double x, double y, double z, float yaw, float pitch) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(server.overworld(), in.getX() + x, in.getY() + y, in.getZ() + z, yaw, pitch);
        }
    }

    /** One of the wild ones, as apoc-ark puts it down, and its nest. */
    private static Nest wild(ServerLevel level, String kind, BlockPos at) {
        StructureTemplate template = level.getStructureManager().get(ApocRaid.id("nest/" + kind + "_0")).orElseThrow();
        template.placeInWorld(level, at, at, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_CLIENTS);
        for (BlockPos p : BlockPos.betweenClosed(at, at.offset(template.getSize()))) {
            if (level.getBlockEntity(p) instanceof NestMarkerBlockEntity) {
                BlockPos core = p.immutable();
                level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
                return Nests.get(level).come(level, ApocRaid.id(kind), core).orElseThrow();
            }
        }
        throw new IllegalStateException("no nest in " + kind);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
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
                    server.execute(() -> build(server));
                    stage = Stage.BUILDING;
                    ticks = 0;
                }
            }
            case BUILDING -> {
                if (++ticks == REDRAW_AFTER_TICKS) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        nest = Nests.get(level).come(level, NestMarkerBlockEntity.BUILDING, CORE).orElseThrow();
                        mound = wild(level, "mound", MOUND);
                        pit = wild(level, "pit", PIT);
                    });
                    stage = Stage.GROWING;
                    ticks = 0;
                }
            }
            case GROWING -> {
                Nest n = nest, last = pit;
                if (last == null || !n.grown() || !mound.grown() || !last.grown() || ++ticks < WARM_UP_TICKS) return;
                LOG.info("apoc-raid nest: {} veins, {} doors", n.size(), n.doors().size());
                mc.levelRenderer.allChanged();
                stage = Stage.SCENES;
                next();
            }
            case SCENES -> sceneTicks++;
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        Scene scene = SCENES.get(index);
        if (++frames < (scene.waitTicks() < SETTLE_FRAMES ? 1 : SETTLE_FRAMES) || sceneTicks < scene.waitTicks()) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-raid-nest-" + scene.name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> LOG.info("apoc-raid scene {} ({} fps): {}", name, mc.getFps(), message.getString()));
        next();
    }

    private static void next() {
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-raid scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            Minecraft.getInstance().stop();
            return;
        }
        Scene scene = SCENES.get(index);
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> scene.start().accept(server));
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-raid-scenes", "");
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

    /** A ward (the core at its back), a room west of it and a corridor along its front, doors between, under one roof; night outside. */
    private static void build(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(18000);
        stand(server, X + 0.5, Z + 50.5, 0, 0);
        box(level, X - 8, Z - 12, X + 8, Z + 8);
        box(level, X - 18, Z - 12, X - 8, Z + 8);
        box(level, X - 18, Z + 8, X + 18, Z + 14);
        door(level, X, Z + 8, Direction.SOUTH);
        door(level, X - 13, Z + 8, Direction.SOUTH);
        door(level, X - 8, Z - 2, Direction.EAST);
        for (int z : new int[] {Z - 6, Z + 2}) {
            for (int x : new int[] {X - 5, X + 5}) for (int y = Y; y < Y + 4; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        }
        lamps(level, true);
        for (BlockPos p : BlockPos.betweenClosed(PIT.offset(-12, 0, -12), PIT.offset(35, DEEP - 1, 38))) {
            level.setBlock(p, (p.getY() == PIT.getY() + DEEP - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void box(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean wall = x == x0 || x == x1 || z == z0 || z == z1;
            level.setBlockAndUpdate(new BlockPos(x, Y - 1, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
            for (int y = Y; y <= Y + 4; y++) {
                BlockPos p = new BlockPos(x, y, z);
                Block block = y == Y + 4 ? Blocks.WHITE_CONCRETE : wall ? y == Y ? Blocks.CYAN_TERRACOTTA : Blocks.WHITE_CONCRETE : Blocks.AIR;
                level.setBlockAndUpdate(p, block.defaultBlockState());
            }
        }
    }

    private static void door(ServerLevel level, int x, int z, Direction facing) {
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing);
        level.setBlock(new BlockPos(x, Y, z), door, Block.UPDATE_CLIENTS);
        level.setBlock(new BlockPos(x, Y + 1, z), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
    }

    private static void lamps(ServerLevel level, boolean on) {
        BlockState lamp = on ? Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.AIR.defaultBlockState();
        for (BlockPos p : List.of(new BlockPos(X - 3, Y + 3, Z - 3), new BlockPos(X + 4, Y + 3, Z + 4), new BlockPos(X - 13, Y + 3, Z), new BlockPos(X - 6, Y + 3, Z + 11),
                new BlockPos(X + 10, Y + 3, Z + 11))) level.setBlockAndUpdate(p, lamp);
    }
}
