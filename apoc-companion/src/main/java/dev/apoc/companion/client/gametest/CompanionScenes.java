package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Outfit;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): companions in a flat world wearing what there is to wear, photographed
 * ({@code ./gradlew :apoc-companion:runClient -PcompanionScenes}, with {@code -PcompanionWith=apoc-guns} for the 3D
 * armour). Left to right: the field outfit bare, the shop outfit bare, vanilla iron armour, apoc-guns' armour (if it is
 * there), apoc-gear's rig, backpack, mask and goggles over a helmet and trousers, and a heavy set. Pictures go to
 * {@code screenshots/apoc-companion_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CompanionScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** {@code squad} is {@link SquadScenes}'. */
    private static final boolean ENABLED = System.getProperty("apoc.companion.scenes") != null && !"squad".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;
    private static final double SPACING = 3.0;
    /** The camera's height over the ground (her middle), and how far off it stands. */
    private static final double EYE = 0.85, OFF = 1.9;

    /** A picture: where the camera stands and looks, what to do first on the server, and on the client a little later. */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before, Runnable client) {
        Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before) {
            this(name, x, y, z, yaw, pitch, before, () -> {});
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final List<Integer> ROW = new ArrayList<>();
    private static int stage = -3, ticks;

    private CompanionScenes() {}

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
                String which = System.getProperty("apoc.companion.scenes");
                onServer("moves".equals(which) ? CompanionScenes::setUpMoves : "guard".equals(which) ? CompanionScenes::setUpGuard : CompanionScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    if (shot.name().equals("screen") || shot.name().equals("health")) MC.options.hideGui = false;
                    onServer(p -> {
                        // A spectator, so the camera may stand lower than a player's eyes over the ground.
                        p.setGameMode(shot.name().equals("screen") || shot.name().equals("health") ? GameType.CREATIVE : GameType.SPECTATOR);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        p.teleportTo(p.serverLevel(), shot.x(), shot.y() - p.getEyeHeight(), shot.z(), shot.yaw(), shot.pitch());
                        shot.before().accept(p);
                    });
                }
                if (ticks == 20) shot.client().run();
                if (ticks < (stage == 0 ? 100 : 40)) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("apoc-companion scenes: {}", m.getString()));
                if (MC.screen != null && MC.player != null) MC.player.closeContainer();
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

    /** The row of companions, and the shots of them. */
    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<Map<Object, String>> outfits = List.of(
                Map.of(),
                Map.of("outfit", "shop"),
                Map.of(EquipmentSlot.HEAD, "minecraft:iron_helmet", EquipmentSlot.CHEST, "minecraft:iron_chestplate",
                        EquipmentSlot.LEGS, "minecraft:iron_leggings", EquipmentSlot.FEET, "minecraft:iron_boots", EquipmentSlot.MAINHAND, "minecraft:iron_sword"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:6b47_helmet", EquipmentSlot.CHEST, "apoc_guns:plate_carrier",
                        EquipmentSlot.LEGS, "apoc_guns:combat_pants_black", EquipmentSlot.FEET, "apoc_guns:combat_boots_black"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:steel_helmet", EquipmentSlot.LEGS, "apoc_guns:gorka_pants", EquipmentSlot.FEET, "apoc_guns:jungle_boots",
                        GearSlot.RIG, "apoc_gear:d3crm_rig", GearSlot.BACKPACK, "apoc_gear:hiking_pack", GearSlot.FACE, "apoc_gear:half_respirator",
                        GearSlot.EYES, "apoc_gear:tactical_goggles"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:maska_helmet", EquipmentSlot.CHEST, "apoc_guns:heavy_armor",
                        EquipmentSlot.LEGS, "apoc_guns:juggernaut_plate_pants", EquipmentSlot.FEET, "apoc_guns:juggernaut_plate_boots",
                        GearSlot.RIG, "apoc_gear:alpha_rig"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:ushanka_hat", EquipmentSlot.CHEST, "apoc_guns:ghillie_jacket",
                        EquipmentSlot.LEGS, "apoc_guns:ghillie_pants", EquipmentSlot.FEET, "apoc_guns:ghillie_boots"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:press_helmet", EquipmentSlot.CHEST, "apoc_guns:press_vest",
                        EquipmentSlot.LEGS, "apoc_guns:combat_pants_emr"),
                Map.of(EquipmentSlot.HEAD, "apoc_guns:tactical_cap", EquipmentSlot.LEGS, "apoc_guns:gorka_pants",
                        GearSlot.BACKPACK, "apoc_gear:daypack"));
        double start = -(outfits.size() - 1) * SPACING / 2;
        for (int i = 0; i < outfits.size(); i++) {
            CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
            if (c == null) continue;
            double x = start + i * SPACING;
            c.moveTo(x, GROUND, 0, 180, 0);
            c.setYHeadRot(180);
            c.setYBodyRot(180);
            c.setNoAi(true);
            for (Map.Entry<Object, String> e : outfits.get(i).entrySet()) {
                if (e.getKey().equals("outfit")) {
                    c.setOutfit(Outfit.byName(e.getValue()));
                    continue;
                }
                Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(e.getValue())).orElse(null);
                if (item == null) {
                    LOG.info("apoc-companion scenes: no {} here", e.getValue());
                    continue;
                }
                if (e.getKey() instanceof EquipmentSlot slot) c.setItemSlot(slot, new ItemStack(item));
                else if (e.getKey() instanceof GearSlot slot) Gear.of(c).set(slot, new ItemStack(item));
            }
            level.addFreshEntity(c);
            ROW.add(c.getId());
        }
        double width = (outfits.size() - 1) * SPACING;
        SHOTS.add(new Shot("row_front", 0, GROUND + 1.2, -width * 0.62 - 2, 0, 8, p -> {}));
        SHOTS.add(new Shot("row_back", 0, GROUND + 1.2, width * 0.62 + 2, 180, 8, p -> {}));
        for (int i = 0; i < outfits.size(); i++) {
            double x = start + i * SPACING;
            SHOTS.add(new Shot("front_" + i, x, GROUND + EYE, -OFF, 0, 0, p -> {}));
            SHOTS.add(new Shot("side_" + i, x + OFF, GROUND + EYE, 0, 90, 0, p -> {}));
            SHOTS.add(new Shot("back_" + i, x, GROUND + EYE, OFF, 180, 0, p -> {}));
            SHOTS.add(new Shot("head_" + i, x + 0.45, GROUND + 1.35, -0.95, 25, 5, p -> {}));
        }
        // With apoc-medical: the first goes down (magic hurts the chest, as in medical's tests) and lies there; the health
        // screen opens on the second, as the medical key does on whoever is looked at.
        double x0 = start, x1 = start + SPACING;
        SHOTS.add(new Shot("downed", x0 + OFF, GROUND + EYE, 0, 90, 10, p -> {
            if (p.serverLevel().getEntity(ROW.get(0)) instanceof CompanionEntity c) c.hurt(p.serverLevel().damageSources().magic(), 100);
        }));
        SHOTS.add(new Shot("health", x1, GROUND + 1.62, -1.6, 0, 20, p -> {}, CompanionScenes::openHealth));
        int dressed = Math.min(4, outfits.size() - 1);
        double dx = start + dressed * SPACING;
        SHOTS.add(new Shot("screen", dx, GROUND + 1.62, -1.6, 0, 20, p -> {
            if (p.serverLevel().getEntity(ROW.get(dressed)) instanceof CompanionEntity c) c.interact(p, InteractionHand.MAIN_HAND);
        }));
    }

    /**
     * {@code -PcompanionScenes=moves} (with {@code -PcompanionWith=apoc-guns} for TaCZ's guns): a row of her doing what her
     * clips show, set as what drives her would ({@link Doing}): keeping shop, a rifle lowered, a rifle aimed, a pistol aimed
     * crouching, a rifle aimed lying, leaning out crouching, reloading, and using a first-aid kit. Front and side of each.
     */
    private static void setUpMoves(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        record Pose(String name, String gun, Doing.Stance stance, Doing.Gun hold, Doing.Lean lean, boolean shop) {}
        List<Pose> poses = List.of(
                new Pose("shop", null, Doing.Stance.STAND, Doing.Gun.LOWERED, Doing.Lean.NONE, true),
                new Pose("lowered", "tacz:ak47", Doing.Stance.STAND, Doing.Gun.LOWERED, Doing.Lean.NONE, false),
                new Pose("aim", "tacz:ak47", Doing.Stance.STAND, Doing.Gun.AIM, Doing.Lean.NONE, false),
                new Pose("crouch_pistol", "tacz:glock_17", Doing.Stance.CROUCH, Doing.Gun.AIM, Doing.Lean.NONE, false),
                new Pose("prone", "tacz:ak47", Doing.Stance.PRONE, Doing.Gun.AIM, Doing.Lean.NONE, false),
                new Pose("lean", "tacz:ak47", Doing.Stance.CROUCH, Doing.Gun.AIM, Doing.Lean.RIGHT, false),
                new Pose("reload", "tacz:ak47", Doing.Stance.STAND, Doing.Gun.HOLD, Doing.Lean.NONE, false),
                new Pose("medkit", null, Doing.Stance.STAND, Doing.Gun.LOWERED, Doing.Lean.NONE, false));
        double start = -(poses.size() - 1) * SPACING / 2;
        Item gunItem = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("tacz:modern_kinetic_gun")).orElse(null);
        for (int i = 0; i < poses.size(); i++) {
            Pose pose = poses.get(i);
            CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
            if (c == null) continue;
            double x = start + i * SPACING;
            c.moveTo(x, GROUND, 0, 180, 0);
            c.setYHeadRot(180);
            c.setYBodyRot(180);
            c.setNoAi(true);
            c.setOutfit(pose.shop() ? Outfit.SHOP : Outfit.FIELD);
            c.setKeepsShop(pose.shop());
            c.setStance(pose.stance());
            c.setGun(pose.hold());
            c.setLean(pose.lean());
            if (pose.gun() != null && gunItem != null) {
                ItemStack gun = new ItemStack(gunItem);
                net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, gun, t -> t.putString("GunId", pose.gun()));
                c.setItemSlot(EquipmentSlot.MAINHAND, gun);
            }
            level.addFreshEntity(c);
            ROW.add(c.getId());
            int at = i;
            Consumer<ServerPlayer> before = p -> {
                if (!(p.serverLevel().getEntity(ROW.get(at)) instanceof CompanionEntity e)) return;
                // Begun as the shot is set up, so the picture (40 ticks on) has them half done.
                if (pose.name().equals("reload")) e.reloading(80, false);
                if (pose.name().equals("medkit")) e.act("act_med_kit", 80);
            };
            SHOTS.add(new Shot("moves_" + pose.name() + "_front", x, GROUND + EYE, -OFF, 0, 0, before));
            SHOTS.add(new Shot("moves_" + pose.name() + "_side", x + OFF, GROUND + EYE, 0, 90, 0, before));
        }
    }

    /**
     * {@code -PcompanionScenes=guard} (with {@code -PcompanionWith=apoc-guns}): 千两 keeping shop, her own gun (TaCZ's MP5),
     * and one of the infected standing 10 blocks off: she aims and fires. From her side, behind her, and in front.
     */
    private static void setUpGuard(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.EASY, true); // the infected are monsters: not in peace
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        if (her == null) return;
        her.moveTo(0.5, GROUND, 0.5, 180, 0);
        her.openShop(net.minecraft.core.BlockPos.containing(her.position()));
        level.addFreshEntity(her);
        var shambler = dev.apoc.mobs.entity.InfectedTypes.SHAMBLER.get().create(level);
        if (shambler != null) {
            shambler.moveTo(0.5, GROUND, 10.5, 180, 0);
            shambler.setNoAi(true);
            shambler.setInvulnerable(true);
            shambler.setPersistenceRequired();
            level.addFreshEntity(shambler);
        }
        SHOTS.add(new Shot("guard_side", 2.6, GROUND + 1.1, 2.0, 90, 5, p -> {}));
        SHOTS.add(new Shot("guard_behind", 0.5, GROUND + 1.6, -2.6, 0, 10, p -> {}));
        SHOTS.add(new Shot("guard_front", 0.9, GROUND + 1.1, 3.4, 175, 0, p -> {}));
        SHOTS.add(new Shot("guard_after", 2.6, GROUND + 1.1, 2.0, 90, 5, p -> LOG.info("apoc-companion scenes: she fired {} rounds, reloaded {} times", her.shots(), her.reloads())));
    }

    /** apoc-medical's screen on the second companion, through the key's own (private) way of opening it, if medical is here. */
    private static void openHealth() {
        if (MC.level == null || ROW.size() < 2 || !(MC.level.getEntity(ROW.get(1)) instanceof CompanionEntity c)) return;
        try {
            var open = Class.forName("dev.apoc.medical.client.MedicalKeys").getDeclaredMethod("open", Minecraft.class, net.minecraft.world.entity.LivingEntity.class);
            open.setAccessible(true);
            open.invoke(null, MC, c);
        } catch (ReflectiveOperationException e) {
            LOG.info("apoc-companion scenes: no medical screen here ({})", e.toString());
        }
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion", "");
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
