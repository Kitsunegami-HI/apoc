package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * Development only (not in the jar): 千两 carried on the shoulder, photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=carry -PcompanionWith=apoc-medical}: medical holds her and does the carrying). In a flat world the player
 * has taken her on; she falls and waits to be rescued; he picks her up sneaking with the use key (medical's own way in)
 * and is photographed from his left, front-left, back-left and right, in her field clothes, her trader's and
 * her swimwear; then he
 * lays her on a surgery bed (medical's block, set by command) and puts her down. The camera is an armour stand of the
 * client's own (he is drawn, as when spectating another). Pictures go to {@code screenshots/apoc-companion_carry_<shot>.png};
 * the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CarryScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "carry".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;
    /** Where the bed stands: head and foot, along +x. */
    private static final BlockPos BED_HEAD = new BlockPos(5, -60, 3), BED_FOOT = new BlockPos(4, -60, 3);

    /** A picture: what is done on the server first; where the camera stands against the player (null: his own eyes); how long to wait. */
    private record Shot(String name, Consumer<ServerPlayer> server, @Nullable View view, int delay) {}

    /** The camera, from the player's feet: this far to his right, up, ahead (by his facing), looking at a point as far from them (his chest by default). */
    private record View(double right, double up, double ahead, double lookRight, double lookUp, double lookAhead) {
        View(double right, double up, double ahead) {
            this(right, up, ahead, 0, 1.25, 0);
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable java.util.UUID senryou;
    private static @Nullable ArmorStand camera;

    private CarryScenes() {}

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
                MC.options.hideGui = true;
                onServer(CarryScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    MC.setScreen(null);
                    onServer(shot.server());
                }
                if (ticks >= 2) place(shot.view());
                if (shot.name().equals("put_down")) pressPutDown(ticks);
                if (ticks < shot.delay()) return;
                logClient(shot.name());
                Screenshot.grab(MC.gameDirectory, "apoc-companion_carry_" + shot.name() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("carry scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    /** What this client has of her as a shot is taken. */
    private static void logClient(String shot) {
        if (MC.level == null || senryou == null) return;
        for (net.minecraft.world.entity.Entity e : MC.level.entitiesForRendering()) {
            if (e instanceof CompanionEntity her && senryou.equals(her.getUUID())) {
                LOG.info("carry scenes: {}: on this client she is at {}, riding {}, limp {}, ragdoll {}, carried {}", shot, her.position(), her.getVehicle(),
                        her.limp(), dev.apoc.companion.client.ragdoll.Ragdolls.limp(her), dev.apoc.companion.client.ragdoll.Ragdolls.carried(her));
                return;
            }
        }
        LOG.info("carry scenes: {}: she is not on this client", shot);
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

    /** The camera to {@code view} of the player, each tick (he may turn): an armour stand of the client's, never in the world. */
    private static void place(@Nullable View view) {
        if (MC.player == null || MC.level == null) return;
        if (view == null) {
            MC.setCameraEntity(MC.player);
            MC.options.setCameraType(CameraType.FIRST_PERSON);
            return;
        }
        if (camera == null || camera.level() != MC.level) {
            camera = new ArmorStand(EntityType.ARMOR_STAND, MC.level);
            camera.setInvisible(true);
        }
        float yaw = MC.player.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
        Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 feet = MC.player.position();
        Vec3 eye = feet.add(right.scale(view.right())).add(ahead.scale(view.ahead())).add(0, view.up(), 0);
        Vec3 look = feet.add(right.scale(view.lookRight())).add(ahead.scale(view.lookAhead())).add(0, view.lookUp(), 0).subtract(eye);
        float camYaw = (float) (Math.atan2(-look.x, look.z) * 180 / Math.PI);
        float camPitch = (float) (-Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)) * 180 / Math.PI);
        double y = eye.y - camera.getEyeHeight();
        camera.moveTo(eye.x, y, eye.z, camYaw, camPitch);
        camera.xo = camera.xOld = eye.x;
        camera.yo = camera.yOld = y;
        camera.zo = camera.zOld = eye.z;
        camera.yRotO = camYaw;
        camera.xRotO = camPitch;
        camera.setYHeadRot(camYaw);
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
        player.teleportTo(level, 0.5, GROUND, 0.5, 0, 10);
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(0.5, GROUND, 2.0, 180, 0);
        level.addFreshEntity(her);
        her.openShop(her.blockPosition());
        Recruiting.join(her, player.getUUID());
        her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        senryou = her.getUUID();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "setblock " + BED_FOOT.getX() + " " + BED_FOOT.getY() + " " + BED_FOOT.getZ()
                + " apoc_medical:surgery_bed[facing=east,part=foot]");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "setblock " + BED_HEAD.getX() + " " + BED_HEAD.getY() + " " + BED_HEAD.getZ()
                + " apoc_medical:surgery_bed[facing=east,part=head]");

        SHOTS.add(new Shot("ready", p -> {}, null, 60));
        SHOTS.add(new Shot("fallen", CarryScenes::fall, new View(-2.2, 1.4, 3.0), 120));
        SHOTS.add(new Shot("field_left", CarryScenes::pickUp, new View(-2.4, 1.5, 0.0), 60));
        SHOTS.add(new Shot("field_front", p -> {}, new View(-1.2, 1.5, 2.1), 30));
        SHOTS.add(new Shot("field_back", p -> {}, new View(-1.2, 1.7, -2.1), 30));
        SHOTS.add(new Shot("field_right", p -> {}, new View(2.4, 1.5, 0.0), 30));
        SHOTS.add(new Shot("shop_left", p -> outfit(p, Outfit.SHOP), new View(-2.4, 1.5, 0.0), 40));
        SHOTS.add(new Shot("shop_front", p -> {}, new View(-1.2, 1.5, 2.1), 30));
        SHOTS.add(new Shot("shop_back", p -> {}, new View(-1.2, 1.7, -2.1), 30));
        SHOTS.add(new Shot("shop_right", p -> {}, new View(2.4, 1.5, 0.0), 30));
        SHOTS.add(new Shot("beach_left", p -> outfit(p, Outfit.BEACH), new View(-2.4, 1.5, 0.0), 40));
        SHOTS.add(new Shot("beach_front", p -> {}, new View(-1.2, 1.5, 2.1), 30));
        SHOTS.add(new Shot("swim_left", p -> outfit(p, Outfit.SWIM), new View(-2.4, 1.5, 0.0), 40));
        SHOTS.add(new Shot("swim_back", p -> {}, new View(-1.2, 1.7, -2.1), 30));
        SHOTS.add(new Shot("first_person", p -> outfit(p, Outfit.FIELD), null, 30));
        SHOTS.add(new Shot("on_bed", CarryScenes::lay, new View(1.6, 2.3, -0.4, 0, 0.6, 1.5), 100));
        SHOTS.add(new Shot("put_down", CarryScenes::pickUpAgain, new View(-1.4, 2.2, 2.2, -0.8, 0.3, 0), 140));
    }

    private static @Nullable CompanionEntity her(ServerPlayer player) {
        return senryou == null ? null : Whereabouts.find(player.server, senryou);
    }

    /** A blow from ahead, then her death, called off (apoc-medical asks first; she is held). */
    private static void fall(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her == null) return;
        her.hurt(her.damageSources().playerAttack(player), 4);
        if (ApocServices.present(MedicalApi.KEY) && !(MedicalApi.get() instanceof dev.apoc.companion.gametest.TestMedical)) {
            her.invulnerableTime = 0;
            her.hurt(her.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        } else {
            Rescues.spare(her, her.damageSources().generic());
        }
        LOG.info("carry scenes: she is {}, held {}", Hires.of(player.server).plight(her.getUUID()), MedicalApi.get().isHeld(her));
    }

    /** He picks her up: sneaking, the use key on her (apoc-medical's way in). */
    private static void pickUp(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her == null) return;
        player.setShiftKeyDown(true);
        player.interactOn(her, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.yBodyRot = 0;
        LOG.info("carry scenes: she rides {}", her.getVehicle());
    }

    private static void outfit(ServerPlayer player, Outfit outfit) {
        CompanionEntity her = her(player);
        if (her != null) her.setOutfit(outfit);
    }

    /** He stands by the bed and uses it: she is laid on it. */
    private static void lay(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), BED_HEAD.getX() - 0.5, GROUND, BED_HEAD.getZ() + 1.8, 180, 30);
        player.setYRot(180);
        player.yBodyRot = 180;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(BED_HEAD).add(0, 0.3, 0), Direction.UP, BED_HEAD, false);
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        CompanionEntity her = her(player);
        LOG.info("carry scenes: on the bed she rides {}", her == null ? null : her.getVehicle());
    }

    /** Picked up from the bed again (sneaking, the use key on her); the client then puts her down ({@link #pressPutDown}). */
    private static void pickUpAgain(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her == null) return;
        player.teleportTo(player.serverLevel(), BED_HEAD.getX() - 1.5, GROUND, BED_HEAD.getZ() + 0.5, 270, 10);
        player.setShiftKeyDown(true);
        player.interactOn(her, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        player.setYRot(270);
        player.yBodyRot = 270;
        LOG.info("carry scenes: picked up off the bed, she rides {}", her.getVehicle());
    }

    /**
     * The client sneaks and presses the use key at nothing, as a player puts down whom he carries: apoc-medical's own key
     * handler sends it ({@code tick} is the shot's tick).
     */
    private static void pressPutDown(int tick) {
        if (tick == 20) MC.options.keyShift.setDown(true);
        if (tick == 23) net.minecraft.client.KeyMapping.click(MC.options.keyUse.getKey());
        if (tick == 28) MC.options.keyShift.setDown(false);
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-carry", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = WorldPresets.FLAT;
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }
}
