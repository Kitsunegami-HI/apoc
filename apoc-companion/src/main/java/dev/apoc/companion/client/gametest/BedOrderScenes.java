package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.squad.CommandKey;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Beds;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.Wheel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CameraType;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): 千两 sent to lie down on a surgery bed, photographed ({@code ./gradlew
 * :apoc-companion:runClient -PcompanionScenes=bedorder -PcompanionWith=apoc-medical}: medical has the surgery bed and lays
 * her on it). In a flat world the player has taken her on, and a fall has left her a part at zero (so the bed keeps her).
 * The order wheel open on the surgery bed, whom it is for the whole squad, then her (a notch of the mouse wheel); let go
 * on "lie down", she walks there and lies on it awake, photographed from the side, from above and close; then he picks
 * her up awake and lays her on it again. Pictures go to {@code screenshots/apoc-companion_bedorder_<shot>.png}; the
 * client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class BedOrderScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "bedorder".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int Y = -60;
    /** The surgery bed's foot and head, along +x. */
    private static final BlockPos FOOT = new BlockPos(4, Y, 6), HEAD = new BlockPos(5, Y, 6);
    /** Where the player stands for the wheel, and what he looks at. */
    private static final Vec3 STAND = new Vec3(0.5, Y, 1.5), BED = new Vec3(5.0, Y + 0.4, 6.5);

    /**
     * A step: what is done on the server first, and on the client a moment later; the camera (null: the player's own eyes,
     * the HUD showing; else an armour stand there, looking at {@code at}, no HUD); how long to wait; the picture (null: none).
     */
    private record Step(@Nullable String name, Consumer<ServerPlayer> server, Runnable client, @Nullable Vec3 eye, Vec3 at, int delay) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable java.util.UUID senryou;
    private static @Nullable ArmorStand camera;

    private BedOrderScenes() {}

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
                onServer(BedOrderScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= STEPS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Step step = STEPS.get(stage);
                if (ticks == 1) {
                    MC.setScreen(null);
                    onServer(step.server());
                }
                if (step.eye() == null) {
                    MC.options.hideGui = false;
                    view(STAND, step.at());
                } else {
                    MC.options.hideGui = true;
                    if (ticks >= 2) place(step.eye(), step.at());
                }
                if (ticks == 20) step.client().run();
                if (ticks < step.delay()) return;
                if (step.name() != null) {
                    Screenshot.grab(MC.gameDirectory, "apoc-companion_bedorder_" + step.name() + ".png", MC.getMainRenderTarget(),
                            m -> LOG.info("bed order scenes: {}", m.getString()));
                }
                if (CommandKey.stagedWheel()) CommandKey.stageClose(false);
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

    /** The player's own eyes at {@code feet}, looking at {@code at}: his camera, his view turned there on both sides. */
    private static void view(Vec3 feet, Vec3 at) {
        if (MC.player == null) return;
        MC.setCameraEntity(MC.player);
        Vec3 eye = feet.add(0, MC.player.getEyeHeight(), 0), d = at.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        if (ticks == 2 || ticks == 10) onServer(p -> p.teleportTo(p.serverLevel(), feet.x, feet.y, feet.z, yaw, pitch));
        if (ticks >= 12) {
            MC.player.setYRot(yaw);
            MC.player.setXRot(pitch);
            MC.player.yRotO = yaw;
            MC.player.xRotO = pitch;
        }
    }

    /** The camera at {@code eye}, looking at {@code at}: an armour stand of the client's, never in the world. */
    private static void place(Vec3 eye, Vec3 at) {
        if (MC.level == null) return;
        if (camera == null || camera.level() != MC.level) {
            camera = new ArmorStand(EntityType.ARMOR_STAND, MC.level);
            camera.setInvisible(true);
        }
        Vec3 look = at.subtract(eye);
        float yaw = (float) (Math.atan2(-look.x, look.z) * 180 / Math.PI);
        float pitch = (float) (-Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)) * 180 / Math.PI);
        double y = eye.y - camera.getEyeHeight();
        camera.moveTo(eye.x, y, eye.z, yaw, pitch);
        camera.xo = camera.xOld = eye.x;
        camera.yo = camera.yOld = y;
        camera.zo = camera.zOld = eye.z;
        camera.yRotO = yaw;
        camera.xRotO = pitch;
        camera.setYHeadRot(yaw);
        MC.options.setCameraType(CameraType.FIRST_PERSON);
        MC.setCameraEntity(camera);
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        server.setDifficulty(Difficulty.EASY, true);
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        player.onUpdateAbilities();
        player.teleportTo(level, STAND.x, Y, STAND.z, 0, 10);
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(-3.5, Y, 5.5, 180, 0);
        level.addFreshEntity(her);
        her.openShop(her.blockPosition());
        Recruiting.join(her, player.getUUID());
        senryou = her.getUUID();
        for (String cmd : List.of(
                "setblock " + FOOT.getX() + " " + Y + " " + FOOT.getZ() + " apoc_medical:surgery_bed[facing=east,part=foot]",
                "setblock " + HEAD.getX() + " " + Y + " " + HEAD.getZ() + " apoc_medical:surgery_bed[facing=east,part=head]")) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
        }
        // A fall: her legs at zero, a part for surgery to mend, so the bed keeps her.
        for (int i = 0; i < 8 && Beds.need(her) == 0 && !dev.apoc.lib.service.MedicalApi.get().isDowned(her); i++) {
            her.invulnerableTime = 0;
            her.hurt(her.damageSources().fall(), 3);
        }
        LOG.info("bed order scenes: she needs surgery {}, down {}", Beds.need(her), dev.apoc.lib.service.MedicalApi.get().isDowned(her));
        // She waits off to his left, out of the way of his view of the bed.
        Squads.orders(player).give(new dev.apoc.companion.squad.Order(dev.apoc.companion.squad.OrderKind.MOVE_TO,
                dev.apoc.companion.squad.Target.at(new Vec3(-3.5, Y, 5.5)), null, level.getGameTime()));

        Vec3 bed = new Vec3(5.0, Y + 0.6, 6.5);
        STEPS.add(new Step(null, p -> {}, () -> {}, null, BED, 80));
        STEPS.add(new Step("wheel_squad", p -> {}, () -> CommandKey.stageWheel(Wheel.MAIN), null, BED, 40));
        STEPS.add(new Step("wheel_senryou", p -> Squads.step(p, 1), () -> CommandKey.stageWheel(Wheel.MAIN), null, BED, 40));
        // Let go on "lie down": the order goes to her, as from the wheel.
        STEPS.add(new Step(null, p -> {}, () -> {
            CommandKey.stageWheel(Wheel.MAIN);
            CommandKey.stageClose(true);
        }, null, BED, 30));
        STEPS.add(new Step("walking", p -> {}, () -> {}, new Vec3(1.5, Y + 2.2, 8.5), new Vec3(3.5, Y + 0.6, 4.5), 30));
        STEPS.add(new Step("awake_side", p -> log(p), () -> {}, bed.add(0, 0.9, -2.6), bed, 160));
        STEPS.add(new Step("awake_top", p -> log(p), () -> {}, bed.add(0.2, 3.0, -1.2), bed, 30));
        STEPS.add(new Step("awake_face", p -> log(p), () -> {}, new Vec3(4.1, Y + 1.8, 6.5), new Vec3(5.3, Y + 0.8, 6.5), 60));
        // He picks her up awake (sneaking, empty-handed, the use key on her) and is photographed carrying her.
        STEPS.add(new Step("carried_awake", BedOrderScenes::pickUp, () -> {}, new Vec3(3.5, Y + 1.6, 0.5), new Vec3(1.5, Y + 1.2, 3.5), 40));
        STEPS.add(new Step("laid_awake", BedOrderScenes::lay, () -> {}, bed.add(0, 0.9, -2.6), bed, 60));
    }

    private static @Nullable CompanionEntity her(ServerPlayer player) {
        return senryou == null ? null : Whereabouts.find(player.server, senryou);
    }

    private static void log(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her != null) LOG.info("bed order scenes: in a bed {}, awake {}, face {}", her.bed(), her.lyingAwake(), her.face());
    }

    /** He goes to her on the bed and picks her up, sneaking, empty-handed, the use key on her. */
    private static void pickUp(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her == null) return;
        player.teleportTo(player.serverLevel(), her.getX() - 1.2, Y, her.getZ() - 1.2, -45, 20);
        player.setShiftKeyDown(true);
        player.interactOn(her, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        player.teleportTo(player.serverLevel(), 1.5, Y, 3.5, 200, 10);
        LOG.info("bed order scenes: picked up: she rides {}", her.getVehicle());
    }

    /** He lays her on the surgery bed again (the use key on it). */
    private static void lay(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), FOOT.getX() + 0.5, Y, FOOT.getZ() - 1.5, 0, 30);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(FOOT).add(0, 0.3, 0), Direction.UP, FOOT, false);
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        player.teleportTo(player.serverLevel(), 0.5, Y, -6.5, 0, 10);
        log(player);
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-bedorder", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_SENDCOMMANDFEEDBACK).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = WorldPresets.FLAT;
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }
}
