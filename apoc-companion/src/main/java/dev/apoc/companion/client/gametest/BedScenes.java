package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Recruiting;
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
 * Development only (not in the jar): 千两 laid in beds, photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=bed -PcompanionWith=apoc-medical}: medical holds her and does the carrying and the laying). In a flat
 * world the player has taken her on; she falls and waits to be rescued; he picks her up and lays her in an ordinary bed,
 * then on a surgery bed, each photographed from above and from the side, in her field clothes and then her trader's; the
 * bed she is on is broken and she is photographed falling as a ragdoll, and lying where she fell. The camera is an armour
 * stand of the client's own. Pictures go to {@code screenshots/apoc-companion_bed_<shot>.png}; the client quits after the
 * last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class BedScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean WARD = "ward".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean ENABLED = WARD || "bed".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int Y = -60;
    /** The ordinary bed's foot and head, and the surgery bed's: both along +x. */
    private static final BlockPos BED_FOOT = new BlockPos(3, Y, 0), BED_HEAD = new BlockPos(4, Y, 0),
            SURGERY_FOOT = new BlockPos(3, Y, 5), SURGERY_HEAD = new BlockPos(4, Y, 5);

    /** A picture: what is done on the server first; where the camera is and what it looks at (absolute); how long to wait. */
    private record Shot(String name, Consumer<ServerPlayer> server, Vec3 eye, Vec3 at, int delay) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable java.util.UUID senryou;
    private static @Nullable ArmorStand camera;

    private BedScenes() {}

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
                if (WARD) onServer(WardScenes::setUp);
                else onServer(BedScenes::setUp);
                next(0);
            }
            default -> {
                if (WARD) {
                    WardScenes.run(ticks);
                    return;
                }
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    MC.setScreen(null);
                    onServer(shot.server());
                }
                if (ticks >= 2) place(shot.eye(), shot.at());
                if (ticks < shot.delay()) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_bed_" + shot.name() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("bed scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    private static void next(int s) {
        stage = s;
        ticks = 0;
    }

    static void onServer(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null) return;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(MC.player.getUUID());
            if (player != null) task.accept(player);
        });
    }

    /** The camera at {@code eye}, looking at {@code at}: an armour stand of the client's, never in the world. */
    static void place(Vec3 eye, Vec3 at) {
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

    private static Vec3 middle(BlockPos foot, BlockPos head) {
        return new Vec3((foot.getX() + head.getX()) / 2.0 + 0.5, Y + 0.6, (foot.getZ() + head.getZ()) / 2.0 + 0.5);
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        server.setDifficulty(Difficulty.EASY, true);
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 0.5, Y, 2.5, 0, 10);
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(1.5, Y, 2.5, 180, 0);
        level.addFreshEntity(her);
        her.openShop(her.blockPosition());
        Recruiting.join(her, player.getUUID());
        her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        senryou = her.getUUID();
        beds(server);

        Vec3 bed = middle(BED_FOOT, BED_HEAD), surgery = middle(SURGERY_FOOT, SURGERY_HEAD);
        Vec3 bedTop = bed.add(0, 3.0, 0.01), bedSide = bed.add(0, 1.0, -2.6), surgeryTop = surgery.add(0.2, 3.0, -1.3), surgerySide = surgery.add(0, 1.0, -2.6);
        SHOTS.add(new Shot("ready", p -> {}, new Vec3(1.5, Y + 2, -1.5), new Vec3(2.5, Y + 0.5, 2.5), 60));
        SHOTS.add(new Shot("fallen", BedScenes::fall, new Vec3(1.5, Y + 2.2, -0.5), new Vec3(1.5, Y + 0.3, 2.5), 100));
        for (Outfit outfit : List.of(Outfit.FIELD, Outfit.SHOP)) {
            String o = outfit == Outfit.FIELD ? "field" : "shop";
            SHOTS.add(new Shot(o + "_bed_top", p -> {
                outfit(p, outfit);
                carryTo(p, BED_FOOT);
            }, bedTop, bed, 60));
            SHOTS.add(new Shot(o + "_bed_side", p -> {}, bedSide, bed, 20));
            SHOTS.add(new Shot(o + "_surgery_top", p -> carryTo(p, SURGERY_FOOT), surgeryTop, surgery, 60));
            SHOTS.add(new Shot(o + "_surgery_side", p -> {}, surgerySide, surgery, 20));
            // The bed she lies on broken: she falls as a ragdoll, then lies where she fell.
            BlockPos foot = outfit == Outfit.FIELD ? SURGERY_FOOT : BED_FOOT, head = outfit == Outfit.FIELD ? SURGERY_HEAD : BED_HEAD;
            if (outfit == Outfit.SHOP) SHOTS.add(new Shot("shop_bed_again", p -> carryTo(p, BED_FOOT), bedSide, bed, 40));
            Vec3 broken = middle(foot, head);
            SHOTS.add(new Shot(o + "_broken_falling", p -> breakBed(p, foot, head), broken.add(0, 1.0, -2.6), broken.add(0, -0.3, 0), 5));
            SHOTS.add(new Shot(o + "_broken_fallen", p -> {}, broken.add(0, 1.6, -2.4), broken.add(0, -0.5, 0), 60));
            SHOTS.add(new Shot(o + "_beds_back", p -> beds(p.server), new Vec3(1.5, Y + 2, -1.5), new Vec3(2.5, Y + 0.5, 2.5), 20));
        }
    }

    /** The two beds (again), along +x. */
    private static void beds(MinecraftServer server) {
        for (String cmd : List.of(
                "setblock " + BED_FOOT.getX() + " " + Y + " " + BED_FOOT.getZ() + " minecraft:white_bed[facing=east,part=foot]",
                "setblock " + BED_HEAD.getX() + " " + Y + " " + BED_HEAD.getZ() + " minecraft:white_bed[facing=east,part=head]",
                "setblock " + SURGERY_FOOT.getX() + " " + Y + " " + SURGERY_FOOT.getZ() + " apoc_medical:surgery_bed[facing=east,part=foot]",
                "setblock " + SURGERY_HEAD.getX() + " " + Y + " " + SURGERY_HEAD.getZ() + " apoc_medical:surgery_bed[facing=east,part=head]")) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
        }
    }

    private static @Nullable CompanionEntity her(ServerPlayer player) {
        return senryou == null ? null : Whereabouts.find(player.server, senryou);
    }

    /** A blow, then her death, called off (apoc-medical asks first; she is held). */
    private static void fall(ServerPlayer player) {
        CompanionEntity her = her(player);
        if (her == null) return;
        her.hurt(her.damageSources().playerAttack(player), 4);
        her.invulnerableTime = 0;
        her.hurt(her.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
    }

    private static void outfit(ServerPlayer player, Outfit outfit) {
        CompanionEntity her = her(player);
        if (her != null) her.setOutfit(outfit);
    }

    /** He goes to her, picks her up (sneaking, empty-handed, the use key on her), and uses the bed at {@code foot}: she is laid there. */
    private static void carryTo(ServerPlayer player, BlockPos foot) {
        CompanionEntity her = her(player);
        if (her == null) return;
        player.teleportTo(player.serverLevel(), her.getX() - 1, Y, her.getZ(), 0, 10);
        player.setShiftKeyDown(true);
        player.interactOn(her, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        player.teleportTo(player.serverLevel(), foot.getX() + 0.5, Y, foot.getZ() + 1.8, 180, 30);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(foot).add(0, 0.3, 0), Direction.UP, foot, false);
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        // Out of the pictures.
        player.teleportTo(player.serverLevel(), 0.5, Y, -6.5, 0, 10);
        LOG.info("bed scenes: laid at {}: she sleeps {}, rides {}", foot, her.isSleeping(), her.getVehicle());
    }

    private static void breakBed(ServerPlayer player, BlockPos foot, BlockPos head) {
        MinecraftServer server = player.server;
        for (BlockPos p : List.of(head, foot)) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "setblock " + p.getX() + " " + p.getY() + " " + p.getZ() + " minecraft:air");
        }
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-bed", "");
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
