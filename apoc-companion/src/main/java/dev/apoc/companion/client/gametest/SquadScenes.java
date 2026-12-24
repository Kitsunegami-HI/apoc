package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Carried;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.companion.client.squad.CommandKey;
import dev.apoc.companion.client.squad.SquadClient;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.PingKind;
import dev.apoc.companion.squad.SquadPayloads;
import dev.apoc.companion.squad.Wheel;
import dev.apoc.mobs.entity.InfectedTypes;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the squad command key photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=squad -PcompanionWith=apoc-medical}, medical for someone down). In a flat world: a ping on the
 * ground, an enemy, a door, an item, a companion down, someone else's companion; one's own selected; a mark seen through a
 * wall and one off the screen; a line for follow; the wheel open on the ground, a door, an enemy and one's own companion;
 * a change of rule and its line. Pictures go to {@code screenshots/apoc-companion_squad_<shot>.png}; the client quits
 * after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class SquadScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean DINING = "downtime".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean ENABLED = DINING || "squad".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /**
     * A picture: where the player stands and what he looks at; what is done on the server as it is set up, and on the
     * client a moment later (a tap, the wheel); and whether the wheel is let go of after it, giving what it points at.
     */
    private record Shot(String name, Vec3 feet, Vec3 look, Consumer<ServerPlayer> server, Runnable client, boolean give) {
        Shot(String name, Vec3 feet, Vec3 look, Runnable client) {
            this(name, feet, look, p -> {}, client, false);
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;

    private SquadScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case -3 -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(-2);
                }
            }
            case -2 -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                MC.getWindow().setWindowed(1280, 800);
                MC.options.guiScale().set(3);
                MC.resizeDisplay();
                createWorld();
                next(-1);
            }
            case -1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = false;
                onServer(SquadScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (DINING) {
                    MC.options.hideGui = shot.name().startsWith("bite");
                    MC.options.fov().set(shot.name().startsWith("bite") ? 55 : 70);
                }
                Vec3 eye = shot.feet().add(0, MC.player.getEyeHeight(), 0), d = shot.look().subtract(eye);
                float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
                // Put there twice (the first shot's may be lost while the world settles), and turned on the client too, the camera's.
                boolean first = ticks == 1;
                if (first || ticks == 10) onServer(p -> {
                    p.teleportTo(p.serverLevel(), shot.feet().x, shot.feet().y, shot.feet().z, yaw, pitch);
                    if (first) shot.server().accept(p);
                });
                if (ticks == 18) {
                    MC.player.setYRot(yaw);
                    MC.player.setXRot(pitch);
                    MC.player.yRotO = yaw;
                    MC.player.xRotO = pitch;
                }
                if (ticks == 20) shot.client().run();
                if (ticks < (stage == 0 ? 100 : DINING && shot.name().startsWith("bite") ? 12 : 40)) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_squad_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("squad scenes: {}", m.getString()));
                if (CommandKey.stagedWheel()) CommandKey.stageClose(shot.give());
                next(stage + 1);
            }
        }
    }

    private static void next(int s) {
        stage = s;
        ticks = 0;
    }

    private static void onServer(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null) return;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(MC.player.getUUID());
            if (player != null) task.accept(player);
        });
    }

    /** Presses {@code keys} in order and lets them go in reverse, all at once, as the keyboard would tell the game. */
    private static void keys(int... keys) {
        long window = MC.getWindow().getWindow();
        for (int i = 0; i < keys.length; i++) {
            MC.keyboardHandler.keyPress(window, keys[i], GLFW.glfwGetKeyScancode(keys[i]), GLFW.GLFW_PRESS, i == 0 ? 0 : GLFW.GLFW_MOD_ALT);
        }
        for (int i = keys.length - 1; i >= 0; i--) {
            MC.keyboardHandler.keyPress(window, keys[i], GLFW.glfwGetKeyScancode(keys[i]), GLFW.GLFW_RELEASE, i == 0 ? 0 : GLFW.GLFW_MOD_ALT);
        }
        LOG.info("squad scenes: pressed {} (window active: {})", java.util.Arrays.toString(keys), MC.isWindowActive());
    }

    private static Vec3 at(double x, double y, double z) {
        return new Vec3(x, GROUND + y, z);
    }

    /** The props, and the shots of them. */
    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getServer().setDifficulty(Difficulty.EASY, true); // the infected are monsters: not in peace
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        // One of the infected, standing still.
        if (DINING) {
            dinner(player);
            return;
        }
        Monster shambler = InfectedTypes.SHAMBLER.get().create(level);
        shambler.moveTo(4.5, GROUND, 14.5, 180, 0);
        shambler.setNoAi(true);
        shambler.setInvulnerable(true);
        shambler.setPersistenceRequired();
        level.addFreshEntity(shambler);
        // A door in a wall.
        for (int x = -7; x <= -3; x++) for (int y = 0; y < 3; y++) level.setBlock(BlockPos.containing(x, GROUND + y, 10), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        BlockPos door = BlockPos.containing(-5, GROUND, 10);
        level.setBlock(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        // A wall to see a mark through.
        for (int x = 8; x <= 12; x++) for (int y = 0; y < 4; y++) level.setBlock(BlockPos.containing(x, GROUND + y, 6), Blocks.STONE.defaultBlockState(), 3);
        // Bread on the ground.
        ItemEntity bread = new ItemEntity(level, 3.5, GROUND, 5.5, new ItemStack(Items.BREAD), 0, 0, 0);
        bread.setNoGravity(true);
        bread.setUnlimitedLifetime();
        level.addFreshEntity(bread);
        // A companion down (with apoc-medical), someone else's wolf, and one's own.
        CompanionEntity down = ApocCompanion.COMPANION.get().create(level);
        down.moveTo(-1.5, GROUND, 6.5, 200, 0);
        down.setNoAi(true);
        level.addFreshEntity(down);
        down.hurt(level.damageSources().magic(), 100);
        Wolf theirs = EntityType.WOLF.create(level);
        theirs.moveTo(6.5, GROUND, 5.5, 220, 0);
        theirs.setNoAi(true);
        theirs.setTame(true, true);
        theirs.setOwnerUUID(UUID.randomUUID());
        level.addFreshEntity(theirs);
        Wolf mine = EntityType.WOLF.create(level);
        mine.moveTo(-3.5, GROUND, 4.5, 150, 0);
        mine.setNoAi(true);
        mine.setTame(true, true);
        mine.setOwnerUUID(player.getUUID());
        level.addFreshEntity(mine);

        Vec3 stand = at(0.5, 0, 0.5);
        SHOTS.add(new Shot("ground", stand, at(-0.5, 0, 9.5), CommandKey::stageTap));
        SHOTS.add(new Shot("enemy", stand, at(4.5, 1.2, 14.5), CommandKey::stageTap));
        SHOTS.add(new Shot("door", stand, at(-4.5, 1.2, 10), CommandKey::stageTap));
        SHOTS.add(new Shot("item", stand, at(3.5, 0.1, 5.5), CommandKey::stageTap));
        SHOTS.add(new Shot("downed", stand, at(-1.5, 0.25, 6.5), CommandKey::stageTap));
        SHOTS.add(new Shot("friend", stand, at(6.5, 0.4, 5.5), CommandKey::stageTap));
        SHOTS.add(new Shot("selected", stand, at(-3.5, 0.4, 4.5), CommandKey::stageTap));
        // The enemy's mark, from behind the wall; then from looking away.
        SHOTS.add(new Shot("enemy_again", stand, at(4.5, 1.2, 14.5), CommandKey::stageTap));
        SHOTS.add(new Shot("through_wall", at(10.5, 0, 3.5), at(6.5, 1.5, 14.5), () -> {}));
        SHOTS.add(new Shot("off_screen", stand, at(-10, 1.6, -4), () -> {}));
        // A squad mate's mark beside one's own: one each.
        SHOTS.add(new Shot("squad_mate", stand, at(1.5, 0.6, 8), () -> SquadClient.mark(new SquadPayloads.MarkPayload(UUID.randomUUID(), "Kitsune",
                PingKind.GROUND, at(6.5, 0, 12.5), -1, Optional.of(OrderKind.MOVE_TO), Optional.empty(), 200))));
        // A line: the sky, follow; and the selection let go of.
        SHOTS.add(new Shot("follow_line", stand, at(0.5, 30, 12), CommandKey::stageTap));
        // The wheel.
        SHOTS.add(new Shot("wheel_ground", stand, at(-0.5, 0, 9.5), () -> CommandKey.stageWheel(Wheel.MAIN)));
        SHOTS.add(new Shot("wheel_door", stand, at(-4.5, 1.2, 10), () -> CommandKey.stageWheel(Wheel.MAIN)));
        SHOTS.add(new Shot("wheel_door_breach", stand, at(-4.5, 1.2, 10), () -> CommandKey.stageWheel(Wheel.THIRD)));
        SHOTS.add(new Shot("wheel_enemy", stand, at(4.5, 1.2, 14.5), () -> CommandKey.stageWheel(Wheel.MAIN)));
        SHOTS.add(new Shot("wheel_mine", stand, at(-3.5, 0.4, 4.5), () -> CommandKey.stageWheel(Wheel.MAIN)));
        SHOTS.add(new Shot("wheel_sky_center", stand, at(0.5, 30, 12), p -> {}, () -> CommandKey.stageWheel(-1), false));
        SHOTS.add(new Shot("wheel_free_fire", stand, at(-0.5, 0, 9.5), p -> {}, () -> CommandKey.stageWheel(9), true));
        SHOTS.add(new Shot("rule_line", stand, at(-0.5, 0, 9.5), () -> {}));
        // The key itself, through the keyboard's own way in: a tap on Alt marks the ground; then Alt held with R pressed
        // (TaCZ's Alt+R) marks nothing, so the mark stays where the tap put it.
        SHOTS.add(new Shot("key_tap", stand, at(2.5, 0, 11.5), () -> keys(GLFW.GLFW_KEY_LEFT_ALT)));
        SHOTS.add(new Shot("key_alt_r", stand, at(-2.5, 0, 12.5), () -> keys(GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_R)));
    }

    private static void dinner(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000);
        List<String> cast = List.of("kotoba", "senryou", "kosaka_akane", "nekoyashiki");
        Vec3 stand = at(.5, 0, .5), centre = at(.5, 0, 5.5);
        // Picnic clearing. Keep the path across the centre level and leave all seats to the AI.
        for (int x = -9; x <= 9; x++) {
            for (int z = -1; z <= 12; z++) {
                var surface = Math.abs(x) < 2 && Math.abs(z - 5) < 2
                        ? ((x + z) % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL)
                        : Blocks.GRASS_BLOCK;
                level.setBlock(new BlockPos(x, (int) GROUND - 1, z), surface.defaultBlockState(), 3);
            }
            for (int h = 0; h < 2; h++)
                level.setBlock(new BlockPos(x, (int) GROUND + h, 11), Blocks.SPRUCE_PLANKS.defaultBlockState(), 3);
        }
        for (int x : new int[] {-7, -4, 4, 7}) {
            for (int h = 0; h < 6; h++)
                level.setBlock(new BlockPos(x, (int) GROUND + h, 10), Blocks.SPRUCE_LOG.defaultBlockState(), 3);
            for (int h = 3; h < 8; h++) {
                int radius = (8 - h) / 2;
                for (int i = -radius; i <= radius; i++) for (int k = -radius; k <= radius; k++)
                    if (i != 0 || k != 0 || h > 5)
                        level.setBlock(new BlockPos(x + i, (int) GROUND + h, 10 + k), Blocks.SPRUCE_LEAVES.defaultBlockState(), 3);
            }
            var barrel = new BlockPos(x, (int) GROUND, 8);
            level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
            level.setBlock(barrel.above(), Blocks.LANTERN.defaultBlockState(), 3);
        }
        for (int i = 0; i < cast.size(); i++) {
            var c = ApocCompanion.COMPANION.get().create(level);
            c.moveTo(at((i - 1.5) * 1.9, 0, 4.5));
            c.setCharacter(ApocCompanion.id(cast.get(i)));
            c.setCustomName(net.minecraft.network.chat.Component.translatable("apoc_companion." + cast.get(i)));
            level.addFreshEntity(c);
            Recruiting.join(c, player.getUUID());
            c.setOutfit(Outfit.SHOP);
            c.setSatiety(55);
            Carried.put(c, new ItemStack(i % 2 == 0 ? Items.BREAD : Items.COOKED_BEEF, 2));
        }
        SHOTS.add(new Shot("ready", stand, centre, () -> {}));
        SHOTS.add(new Shot("daily", stand, centre, () -> CommandKey.stageWheel(Wheel.FIFTH)));
        SHOTS.add(new Shot("at_ease", stand, centre, p -> Squads.wheel(p, Aim.nothing(p.getLookAngle()), WheelEntry.DOWNTIME),
                () -> {}, false));
        SHOTS.add(new Shot("meal", stand, centre, () -> CommandKey.stageWheel(Wheel.THIRD)));
        SHOTS.add(new Shot("gather", stand, centre,
                p -> Squads.wheel(p, Aim.block(centre, BlockPos.containing(centre).below(), Direction.UP, p.getLookAngle()), WheelEntry.MEAL),
                () -> {}, false));
        for (int i = 0; i < 10; i++) SHOTS.add(new Shot("bite_" + i, stand, centre, () -> {}));
        SHOTS.add(new Shot("done", stand, centre, () -> {}));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-squad", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = WorldPresets.FLAT;
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }
}
