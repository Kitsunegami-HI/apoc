package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.hub.HubScreen;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.ui.client.UiButton;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the companions in their swimwear, photographed ({@code ./gradlew
 * :apoc-companion:runClient -PcompanionScenes=outfits -PcompanionWith=apoc-guns,apoc-medical}, for the guns and armour, and
 * for lying down). Each picture is the companions side by side in one outfit: bare, in armour, with a rig
 * and backpack, in all of it, holding, aiming and reloading a gun, bandaging, seated, swimming, walking, running and down;
 * then the list of outfits on her equipment screen and on the companions tab, before and after one is picked, and where it
 * opens in a small window and a large one ({@code -PcompanionScenes=outfit_list}: these alone). Pictures go to
 * {@code screenshots/apoc-companion_outfits_<shot>.png}; the client quits after the last. Use
 * {@code -PcompanionScenes=helmets -PcompanionWith=apoc-guns} to compare bangs with and without helmets.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class OutfitScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean WET = "wet".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean SURF = "haru_surf".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean RESERVES = "reserves".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean YUI = "yui".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean HARU = "haru".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean HELMETS = "helmets".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean ALL = "outfits".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean LIST = "outfit_list".equals(System.getProperty("apoc.companion.scenes")), ENABLED = LIST || ALL || WET || HELMETS || HARU || SURF || YUI || RESERVES;
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60, SPACING = 1.17, OFF = 5.75;
    /** Between two rows, and from a row to the wall behind it, which hides the next; and between the outfits' columns. */
    private static final int ROWS = 14, WALL = 7, COLUMNS = 24;
    private static final List<String> WHO = List.of("senryou", "nekoyashiki", "kotoba", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui");

    private static double offset(int index) {
        return (index - (WHO.size() - 1) / 2.0) * SPACING;
    }

    /** What the companions do in a row, its views ({@code front}, {@code side}, {@code back}, {@code top}), and what they wear. */
    private record Pose(String name, List<String> views, Map<Object, String> gear, Consumer<CompanionEntity> set) {}

    /**
     * A picture: the camera, what is done first on the server, and on the client {@code clientAt} ticks in; taken at
     * {@code at} ticks. {@code gui}: a screen's.
     */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before, Runnable client, int clientAt, int at,
                        boolean gui) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    /** Those that go towards the camera, each tick by so much. */
    private static final Map<CompanionEntity, Double> GOING = new java.util.concurrent.ConcurrentHashMap<>();
    private static int stage = -3, ticks;

    private OutfitScenes() {}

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
                if (MC.player == null || MC.getSingleplayerServer() == null || ticks < 20) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(OutfitScenes::setUp);
                next(0);
            }
            default -> {
                onServer(p -> GOING.forEach((c, by) -> c.setPos(c.getX(), c.getY(), c.getZ() - by)));
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    MC.options.hideGui = !shot.gui();
                    // Near enough to see a seam; a screen at the size it is laid out for.
                    MC.options.fov().set(shot.gui() ? 70 : 46);
                    int wide = shot.gui() ? 1280 : 1600;
                    if (MC.getWindow().getWidth() != wide) {
                        MC.getWindow().setWindowed(wide, wide * 5 / 8);
                        MC.resizeDisplay();
                    }
                    onServer(p -> {
                        p.setGameMode(shot.gui() ? GameType.CREATIVE : GameType.SPECTATOR);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        p.teleportTo(p.serverLevel(), shot.x(), shot.y() - p.getEyeHeight(), shot.z(), shot.yaw(), shot.pitch());
                        shot.before().accept(p);
                    });
                }
                if (ticks == shot.clientAt()) shot.client().run();
                if (ticks < shot.at()) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_outfits_" + shot.name() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("outfit scenes: {}", m.getString()));
                if (stage + 1 >= SHOTS.size() || !SHOTS.get(stage + 1).name().endsWith("_after")) {
                    if (MC.screen != null && MC.player != null) MC.player.closeContainer();
                    MC.setScreen(null);
                }
                next(stage + 1);
            }
        }
    }

    private static void next(int s) {
        GOING.clear();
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

    private static List<Pose> poses() {
        Map<Object, String> armour = Map.of(EquipmentSlot.HEAD, "apoc_guns:6b47_helmet", EquipmentSlot.CHEST, "apoc_guns:plate_carrier"),
                rig = Map.of(EquipmentSlot.HEAD, "apoc_guns:steel_helmet", GearSlot.RIG, "apoc_gear:d3crm_rig", GearSlot.BACKPACK, "apoc_gear:hiking_pack",
                        GearSlot.FACE, "apoc_gear:half_respirator", GearSlot.EYES, "apoc_gear:tactical_goggles"),
                iron = Map.of(EquipmentSlot.HEAD, "minecraft:iron_helmet", EquipmentSlot.CHEST, "minecraft:iron_chestplate",
                        EquipmentSlot.LEGS, "minecraft:iron_leggings", EquipmentSlot.FEET, "minecraft:iron_boots"),
                all = Map.of(EquipmentSlot.HEAD, "apoc_guns:6b47_helmet", EquipmentSlot.CHEST, "apoc_guns:plate_carrier",
                        EquipmentSlot.LEGS, "apoc_guns:combat_pants_black", EquipmentSlot.FEET, "apoc_guns:combat_boots_black",
                        GearSlot.RIG, "apoc_gear:d3crm_rig", GearSlot.BACKPACK, "apoc_gear:hiking_pack");
        List<String> round = List.of("front", "side", "back"), sides = List.of("front", "side");
        return List.of(
                new Pose("bare", round, Map.of(), c -> {}),
                new Pose("armour", round, armour, c -> {}),
                new Pose("rig", round, rig, c -> {}),
                new Pose("iron", sides, iron, c -> {}),
                new Pose("all", round, all, c -> gun(c, "tacz:ak47", Doing.Gun.LOWERED)),
                new Pose("aim", sides, Map.of(), c -> gun(c, "tacz:ak47", Doing.Gun.AIM)),
                new Pose("crouch", sides, Map.of(), c -> {
                    gun(c, "tacz:glock_17", Doing.Gun.AIM);
                    c.setStance(Doing.Stance.CROUCH);
                }),
                new Pose("prone", List.of("front", "top"), Map.of(), c -> {
                    gun(c, "tacz:ak47", Doing.Gun.AIM);
                    c.setStance(Doing.Stance.PRONE);
                }),
                new Pose("reload", sides, Map.of(), c -> gun(c, "tacz:ak47", Doing.Gun.HOLD)),
                new Pose("medkit", sides, Map.of(), c -> {}),
                new Pose("seated", sides, Map.of(), c -> {
                    // On something that has its rider sit as a ferry's bench does, and is not drawn.
                    Entity seat = EntityType.INTERACTION.create(c.level());
                    seat.moveTo(c.position());
                    c.level().addFreshEntity(seat);
                    c.startRiding(seat, true);
                }),
                new Pose("swimming", List.of("front", "side"), Map.of(), c -> {}),
                new Pose("walk", sides, Map.of(), c -> {}),
                new Pose("run", sides, Map.of(), c -> {}),
                new Pose("down", List.of("front", "top"), Map.of(), c -> {}));
    }

    private static void gun(CompanionEntity c, String id, Doing.Gun hold) {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("tacz:modern_kinetic_gun")).orElse(null);
        if (item == null) return;
        ItemStack gun = new ItemStack(item);
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("GunId", id));
        c.setItemSlot(EquipmentSlot.MAINHAND, gun);
        c.setGun(hold);
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000);
        SHOTS.add(new Shot("ready", 0, GROUND + 1, -OFF, 0, 0, p -> {}, () -> {}, 1, 60, false));
        if (RESERVES) {
            int row = 0;
            for (var role : dev.apoc.companion.character.Reserves.ROLES) {
                String who = dev.apoc.companion.character.Reserves.id(role).getPath();
                int z = 7 * row++;
                for (var wall : BlockPos.betweenClosed(new BlockPos(-6, -60, z + 3), new BlockPos(6, -54, z + 3)))
                    level.setBlockAndUpdate(wall, Blocks.GRAY_CONCRETE.defaultBlockState());
                var clerk = spawn(level, who, 1.14, GROUND, z, Outfit.SHOP);
                var runner = spawn(level, who, 0, GROUND, z, Outfit.FIELD);
                var iron = spawn(level, who, -1.14, GROUND, z, Outfit.FIELD);
                iron.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
                iron.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
                SHOTS.add(new Shot(who, 0, GROUND + .88, z - 2.68, 0, 0, p -> {}, () -> {}, 1, 32, false));
                if (row == 4) {
                    // Same view after a soak, before any other scene changes equipment.
                    for (var pos : BlockPos.betweenClosed(new BlockPos(-3, -63, 55), new BlockPos(3, -61, 57)))
                        level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                    SHOTS.add(new Shot("reserve_pool", 0, GROUND + .48, 54, 0, 20, p -> {
                        runner.setNoGravity(true);
                        runner.teleportTo(0, GROUND - 2.1, 56);
                    }, () -> {}, 1, 50, false));
                    SHOTS.add(new Shot("reserve_wet", 0, GROUND + .89, z - 2.68, 0, 0, p ->
                            runner.teleportTo(0, GROUND, z), () -> {}, 1, 23, false));
                }
                if (row == 1) {
                    SHOTS.add(new Shot("reserve_gear", 0, GROUND + .97, z - 2.68, 0, 0, p -> {
                        var items = BuiltInRegistries.ITEM;
                        items.getOptional(ResourceLocation.parse("apoc_gear:half_respirator"))
                                .ifPresent(item -> Gear.of(runner).set(GearSlot.FACE, new ItemStack(item)));
                        items.getOptional(ResourceLocation.parse("apoc_gear:d3crm_rig"))
                                .ifPresent(item -> Gear.of(runner).set(GearSlot.RIG, new ItemStack(item)));
                        items.getOptional(ResourceLocation.parse("apoc_guns:6b47_helmet"))
                                .ifPresent(item -> iron.setItemSlot(EquipmentSlot.HEAD, new ItemStack(item)));
                        items.getOptional(ResourceLocation.parse("apoc_guns:plate_carrier"))
                                .ifPresent(item -> iron.setItemSlot(EquipmentSlot.CHEST, new ItemStack(item)));
                        items.getOptional(ResourceLocation.parse("apoc_gear:hiking_pack"))
                                .ifPresent(item -> Gear.of(iron).set(GearSlot.BACKPACK, new ItemStack(item)));
                    }, () -> {}, 1, 24, false));
                    SHOTS.add(new Shot("reserve_mask_back", 0, GROUND + 1.17, z - 1.48, 0, 0, p ->
                            Gear.of(runner).set(GearSlot.FACE, ItemStack.EMPTY), () -> {}, 1, 20, false));
                    clerk.setCandidate(true);
                    SHOTS.add(new Shot("reserve_desk", 0, GROUND + 1.62, z - 2.68, 0, 0,
                            p -> dev.apoc.companion.recruit.Recruiting.open(p, clerk), () -> {}, 1, 32, true));
                    SHOTS.add(new Shot("reserve_desk_after", 0, GROUND + 1.62, z - 2.68, 0, 0, p -> {}, () -> {
                        for (Component label : List.of(Component.translatable("apoc_companion.reserve.role.reserve_medic"), Component.translatable("apoc_companion.reserve.swap"),
                                Component.translatable("reserve_kit.apoc_companion.elite"), Component.translatable("reserve_rank.apoc_companion.veteran"))) {
                            UiButton choice = MC.screen.children().stream().filter(UiButton.class::isInstance)
                                    .map(UiButton.class::cast).filter(b -> b.getMessage().equals(label)).findFirst().orElseThrow();
                            choice.onPress();
                        }
                    }, 6, 23, true));
                    // With apoc-trade there: the reserve's commissions and goods.
                    if (dev.apoc.companion.shop.Shopfront.get().present()) SHOTS.add(new Shot("reserve_errands", 0, GROUND + 1.62, z - 2.68, 0, 0, p -> {}, () -> {
                        var errands = Component.translatable("apoc_companion.reserve.errands");
                        MC.screen.children().stream().filter(UiButton.class::isInstance).map(UiButton.class::cast).filter(b -> b.getMessage().equals(errands)).findFirst().orElseThrow().onPress();
                    }, 1, 30, true));
                }
            }
            for (var wall : BlockPos.betweenClosed(new BlockPos(-6, -60, -11), new BlockPos(6, -54, -11)))
                level.setBlockAndUpdate(wall, Blocks.GRAY_CONCRETE.defaultBlockState());
            var casualty = spawn(level, "reserve_scout", 0, GROUND, -14, Outfit.FIELD);
            casualty.setCustomName(dev.apoc.companion.character.Reserves.name("reserve_scout", casualty.getUUID()));
            casualty.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
            SHOTS.add(new Shot("reserve_fallen", -2.71, GROUND + 1.86, -14.69, -76, 29, p -> {
                if (!dev.apoc.companion.rescue.Fallen.leave(casualty, p.getUUID())) throw new AssertionError("no remains");
                casualty.discard();
            }, () -> {}, 1, 62, false));
            return;
        }
        if (YUI) {
            String who = "haibara_yui";
            var shop = spawn(level, who, .96, GROUND, -13.5, Outfit.SHOP);
            var field = spawn(level, who, -.96, GROUND, -13.5, Outfit.FIELD);
            for (var pos : BlockPos.betweenClosed(new BlockPos(-6, -60, -10), new BlockPos(6, -54, -10)))
                level.setBlockAndUpdate(pos, Blocks.GRAY_CONCRETE.defaultBlockState());
            SHOTS.add(new Shot("yui_pair", 0, GROUND + .81, -16.12, 0, 0, p -> {}, () -> {}, 1, 28, false));
            SHOTS.add(new Shot("yui_wings", 0, GROUND + .85, -16.12, 0, 0, p -> {
                shop.act("act_welcome", 48);
                field.act("act_welcome", 48);
            }, () -> {}, 1, 20, false));
            SHOTS.add(new Shot("yui_back", 0, GROUND + .84, -10.81, 180, 0, p -> {}, () -> {}, 1, 40, false));
            SHOTS.add(new Shot("yui_hug", 0, GROUND + .57, -15.94, 0, 6, p -> {
                for (var c : List.of(shop, field)) {
                    c.setStance(Doing.Stance.SIT);
                    c.forceFace(dev.apoc.companion.face.Face.CONTENT);
                }
            }, () -> {
                // Ownerless mannequins have no downtime orders. Pose them locally once the server seat has arrived.
                for (var npc : List.of(shop, field)) {
                    var c = (CompanionEntity) MC.level.getEntity(npc.getId());
                    c.setRelaxed(true);
                    c.act("act_tail_hug", 100);
                }
            }, 6, 54, false));
            helmets(level, who, Outfit.FIELD, ROWS);
            surf(level, who);
            return;
        }
        if (SURF) {
            surf(level, "makino_haru");
            helmets(level, "makino_haru", Outfit.BEACH, ROWS * 2);
            helmets(level, "makino_haru", Outfit.SWIM, ROWS * 3);
            return;
        }
        if (HARU) {
            String who = "makino_haru";
            helmets(level, who, Outfit.FIELD, ROWS);
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(-6, -60, 4), new BlockPos(6, -54, 4)))
                level.setBlockAndUpdate(pos, Blocks.GRAY_CONCRETE.defaultBlockState());
            var shop = spawn(level, who, .94, GROUND, .5, Outfit.SHOP);
            var field = spawn(level, who, -.94, GROUND, .5, Outfit.FIELD);
            SHOTS.add(new Shot("haru_pair", 0, GROUND + .84, -1.96, 0, 0, p -> {}, () -> {}, 1, 28, false));
            SHOTS.add(new Shot("haru_listen", 0, GROUND + .84, -1.96, 0, 0, p -> {
                shop.act("act_listen", 52);
                field.act("act_welcome", 48);
            }, () -> {}, 1, 20, false));
            SHOTS.add(new Shot("haru_praise", 0, GROUND + .84, -1.96, 0, 0, p -> {
                shop.act("act_wait_captain", 64);
                field.act("act_thanks", 44);
            }, () -> {}, 1, 30, false));
            SHOTS.add(new Shot("haru_back", 0, GROUND + .84, 3.1, 180, 0, p -> {}, () -> {}, 1, 43, false));
            return;
        }
        if (HELMETS) {
            int z = 0;
            for (String who : WHO) {
                for (Outfit outfit : Outfit.values()) {
                    if (!outfit.showsGear()) continue;
                    helmets(level, who, outfit, z);
                    z += ROWS;
                }
            }
            return;
        }
        if (WET) {
            wetRow(level, Outfit.SWIM, 0);
            wetRow(level, Outfit.BEACH, COLUMNS);
            return;
        }
        List<Outfit> outfits = List.of(Outfit.BEACH, Outfit.SWIM);
        List<Pose> poses = poses();
        for (int o = 0; o < outfits.size() && ALL; o++) {
            for (int i = 0; i < poses.size(); i++) row(level, outfits.get(o), poses.get(i), COLUMNS * o, ROWS * i);
        }
        screens(level, -40);
    }

    /** Compare both kits under identical lighting and record the shake at the waterline. */
    private static void surf(ServerLevel level, String who) {
        int y = (int) GROUND;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(-7, y, 5), new BlockPos(7, y + 5, 5)))
            level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(-4, y - 3, 7), new BlockPos(4, y - 1, 12)))
            level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
        var pair = List.of(spawn(level, who, .96, GROUND, .5, Outfit.BEACH),
                spawn(level, who, -.96, GROUND, .5, Outfit.SWIM));
        pair.forEach(c -> c.setNoGravity(true));
        SHOTS.add(new Shot("surf_dry", 0, GROUND + .84, -2.03, 0, 0, p -> {}, () -> {}, 1, 28, false));
        SHOTS.add(new Shot("surf_pool", 0, GROUND + .55, 5, 0, 18,
                p -> pair.forEach(c -> c.teleportTo(c.getX(), GROUND - 2.2, 9)), () -> {}, 1, 48, false));
        SHOTS.add(new Shot("surf_out", 0, GROUND + .84, -2.03, 0, 0,
                p -> pair.forEach(c -> c.teleportTo(c.getX(), GROUND, .5)), () -> {}, 1, 11, false));
        for (int i = 1; i <= 9; i++)
            SHOTS.add(new Shot("surf_beat_" + i, 0, GROUND + .84, -2.03, 0, 0, p -> {}, () -> {}, 1, 7, false));
        SHOTS.add(new Shot("surf_wet", 0, GROUND + .84, -2.03, 0, 0, p -> {}, () -> {}, 1, 21, false));
        SHOTS.add(new Shot("surf_back", 0, GROUND + .84, 3.04, 180, 0, p -> {}, () -> {}, 1, 16, false));
        SHOTS.add(new Shot("surf_pack", 0, GROUND + .84, 3.04, 180, 0, p -> pair.forEach(c ->
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("apoc_gear:hiking_pack"))
                        .ifPresent(item -> Gear.of(c).set(GearSlot.BACKPACK, new ItemStack(item)))), () -> {}, 1, 18, false));
        SHOTS.add(new Shot("surf_rig", 0, GROUND + .84, -2.03, 0, 0, p -> pair.forEach(c ->
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("apoc_gear:d3crm_rig"))
                        .ifPresent(item -> Gear.of(c).set(GearSlot.RIG, new ItemStack(item)))), () -> {}, 1, 18, false));
        SHOTS.add(new Shot("surf_iron", 0, GROUND + .84, -2.03, 0, 0, p -> pair.forEach(c -> {
            Gear.of(c).set(GearSlot.RIG, ItemStack.EMPTY);
            Gear.of(c).set(GearSlot.BACKPACK, ItemStack.EMPTY);
            c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
            c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
            c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(net.minecraft.world.item.Items.IRON_LEGGINGS));
            c.setItemSlot(EquipmentSlot.FEET, new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS));
        }), () -> {}, 1, 22, false));
        SHOTS.add(new Shot("surf_iron_back", 0, GROUND + .84, 3.04, 180, 0, p -> {}, () -> {}, 1, 16, false));
    }

    private static void helmets(ServerLevel level, String who, Outfit outfit, int z) {
        int y = (int) GROUND;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(-13, y, z + 3), new BlockPos(6, y + 4, z + 3)))
            level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        spawn(level, who, .92, GROUND, z + .5, outfit);
        var iron = spawn(level, who, 0, GROUND, z + .5, outfit);
        iron.setCustomName(null);
        iron.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        iron.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("apoc_guns:6b47_helmet")).ifPresent(hat -> {
            var soldier = spawn(level, who, -.92, GROUND, z + .5, outfit);
            soldier.setCustomName(null);
            soldier.setItemSlot(EquipmentSlot.HEAD, new ItemStack(hat));
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("apoc_guns:plate_carrier"))
                    .ifPresent(vest -> soldier.setItemSlot(EquipmentSlot.CHEST, new ItemStack(vest)));
        });
        String name = "helmets_" + who + "_" + outfit.serialName();
        SHOTS.add(new Shot(name, 0, GROUND + .94, z - 1.78, 0, 0, p -> {}, () -> {}, 1, 25, false));
        SHOTS.add(new Shot(name + "_side", .78, GROUND + 1.27, z - 1.25, 36, 0, p -> {}, () -> {}, 1, 12, false));
    }

    /** The same companions before and after real immersion, with a close view of each on shore. */
    private static void wetRow(ServerLevel level, Outfit outfit, int x) {
        String prefix = "wet_" + outfit.serialName();
        int y = (int) GROUND;
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x - 10, y, WALL), new BlockPos(x + 10, y + 5, WALL)))
            level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x - 5, y - 3, 10), new BlockPos(x + 5, y - 1, 15)))
            level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
        List<CompanionEntity> group = new ArrayList<>();
        for (int i = 0; i < WHO.size(); i++) {
            CompanionEntity her = spawn(level, WHO.get(i), x + offset(i), GROUND, .5, outfit);
            her.setNoGravity(true);
            group.add(her);
        }
        SHOTS.add(new Shot(prefix + "_dry", x, GROUND + .85, .5 - OFF, 0, 0, p -> {}, () -> {}, 1, 25, false));
        SHOTS.add(new Shot(prefix + "_pool", x, GROUND + .55, 8, 0, 18,
                p -> group.forEach(c -> c.teleportTo(c.getX(), GROUND - 2.2, 12)), () -> {}, 1, 48, false));
        SHOTS.add(new Shot(prefix + "_shore", x, GROUND + .85, .5 - OFF, 0, 0,
                p -> group.forEach(c -> c.teleportTo(c.getX(), GROUND, .5)), () -> {}, 1, 18, false));
        for (int beat = 1; beat <= 6; beat++) {
            SHOTS.add(new Shot(prefix + "_beat_" + beat, x, GROUND + .85, .5 - OFF, 0, 0,
                    p -> {}, () -> {}, 1, 11, false));
        }
        for (int i = 0; i < WHO.size(); i++)
            SHOTS.add(new Shot(prefix + "_" + WHO.get(i), x + offset(i), GROUND + .84, -1.67,
                    0, 0, p -> {}, () -> {}, 1, 14, false));
        SHOTS.add(new Shot(prefix + "_back", x, GROUND + .85, .5 + OFF, 180, 0, p -> {}, () -> {}, 1, 15, false));
    }

    private static void row(ServerLevel level, Outfit outfit, Pose pose, int x, int z) {
        for (int wx = x - 8; wx <= x + 8; wx++) {
            for (int y = 0; y < 5; y++) level.setBlockAndUpdate(new BlockPos(wx, (int) GROUND + y, z + WALL), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
        boolean water = pose.name().equals("swimming"), goes = pose.name().equals("walk") || pose.name().equals("run");
        if (water) {
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x - 5, (int) GROUND - 2, z - 4), new BlockPos(x + 5, (int) GROUND - 1, z + 2))) {
                level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
            }
        }
        List<CompanionEntity> group = new ArrayList<>();
        for (int i = 0; i < WHO.size(); i++) {
            CompanionEntity c = spawn(level, WHO.get(i), x + offset(i), water ? GROUND - 1.3 : GROUND, z + 0.5, outfit);
            pose.gear().forEach((slot, id) -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).ifPresent(item -> {
                if (slot instanceof EquipmentSlot s) c.setItemSlot(s, new ItemStack(item));
                else Gear.of(c).set((GearSlot) slot, new ItemStack(item));
            }));
            pose.set().accept(c);
            group.add(c);
        }
        for (String view : pose.views()) {
            String name = outfit.serialName() + "_" + pose.name() + "_" + view;
            double y = GROUND + (water ? -0.7 : 0.75), mid = z + 0.5;
            Consumer<ServerPlayer> before = p -> {
                switch (pose.name()) {
                    case "reload" -> group.forEach(c -> c.reloading(40, false));
                    case "medkit" -> group.forEach(c -> c.act("act_med_kit", 40));
                    // Where the camera looks by the time it is taken.
                    case "walk", "run" -> group.forEach(c -> {
                        double by = pose.name().equals("walk") ? 0.11 : 0.24;
                        c.setPos(c.getX(), c.getY(), mid + by * 11);
                        GOING.put(c, by);
                    });
                    case "down" -> group.forEach(c -> c.hurt(p.serverLevel().damageSources().magic(), 100));
                    default -> {}
                }
            };
            int at = goes ? 13 : pose.name().equals("down") ? 120 : pose.name().equals("reload") || pose.name().equals("medkit") ? 20 : 14;
            SHOTS.add(switch (view) {
                case "front" -> new Shot(name, x, y, mid - OFF, 0, 4, before, () -> {}, 1, at, false);
                case "back" -> new Shot(name, x, y, mid + OFF, 180, 4, before, () -> {}, 1, at, false);
                // From ahead and to her side, so none hides the next.
                case "side" -> new Shot(name, x + 3.8, y + 0.4, mid - 3.6, 47, 10, before, () -> {}, 1, at, false);
                default -> new Shot(name, x, GROUND + OFF, mid - 0.6, 0, 80, before, () -> {}, 1, at, false);
            });
        }
    }

    private static CompanionEntity spawn(ServerLevel level, String who, double x, double y, double z, Outfit outfit) {
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        c.moveTo(x, y, z, 180, 0);
        c.setYHeadRot(180);
        c.setYBodyRot(180);
        c.setNoAi(true);
        c.setCharacter(ApocCompanion.id(who));
        c.setCustomName(Component.translatable("apoc_companion." + who));
        c.setOutfit(outfit);
        level.addFreshEntity(c);
        return c;
    }

    /** Her equipment screen and the companions tab: the list open, and once one of it is picked; for each companion. */
    private static void screens(ServerLevel level, int z) {
        List<CompanionEntity> his = new ArrayList<>();
        for (int i = 0; i < WHO.size(); i++) his.add(spawn(level, WHO.get(i), offset(i), GROUND, z + 0.5, Outfit.FIELD));
        // His client has yet to be sent them.
        SHOTS.add(new Shot("group", 0, GROUND + 0.75, z + 0.5 - OFF, 0, 4, p -> {}, () -> {}, 1, 40, false));
        for (int i = 0; i < WHO.size(); i++) {
            CompanionEntity her = his.get(i);
            String who = WHO.get(i);
            int picked = i % 2 == 0 ? 2 : 3;
            SHOTS.add(new Shot("screen_" + who, her.getX(), GROUND + 1.62, z - 1.5, 0, 20, p -> {
                if (her.getOwnerUUID() == null) Recruiting.join(her, p.getUUID());
                her.interact(p, InteractionHand.MAIN_HAND);
            }, () -> press(0, picked), 20, 32, true));
            SHOTS.add(new Shot("screen_" + who + "_after", her.getX(), GROUND + 1.62, z - 1.5, 0, 20, p -> {}, () -> click(0, picked), 2, 20, true));
        }
        SHOTS.add(new Shot("hub", 0, GROUND + 1.62, z - 2, 0, 20, p -> {}, () -> MC.setScreen(new HubScreen(HubScreen.Tab.COMPANIONS)), 5, 40, true));
        SHOTS.add(new Shot("hub_list_after", 0, GROUND + 1.62, z - 2, 0, 20, p -> {}, () -> press(100, 3), 2, 14, true));
        SHOTS.add(new Shot("hub_picked_after", 0, GROUND + 1.62, z - 2, 0, 20, p -> {}, () -> click(100, 3), 2, 30, true));
        // A small window: on her equipment screen it opens upwards, over her off hand's slot, whose count must not show through.
        SHOTS.add(new Shot("screen_small", his.get(2).getX(), GROUND + 1.62, z - 1.5, 0, 20, p -> {
            his.get(2).setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(net.minecraft.world.item.Items.TORCH, 64));
            his.get(2).interact(p, InteractionHand.MAIN_HAND);
        }, () -> {
            size(720, 3);
            press(30, 1);
        }, 20, 34, true));
        // A large one: on the tab it opens under its button.
        SHOTS.add(new Shot("hub_large", 0, GROUND + 1.62, z - 2, 0, 20, p -> {}, () -> {
            size(800, 2);
            MC.setScreen(new HubScreen(HubScreen.Tab.COMPANIONS));
        }, 5, 40, true));
        SHOTS.add(new Shot("hub_large_after", 0, GROUND + 1.62, z - 2, 0, 20, p -> {}, () -> press(0, 1), 2, 14, true));
    }

    private static void size(int high, int scale) {
        MC.getWindow().setWindowed(1280, high);
        MC.options.guiScale().set(scale);
        MC.resizeDisplay();
    }

    /** Presses the outfit button, and puts the pointer on the list's row {@code row}. */
    private static void press(int above, int row) {
        UiButton button = button();
        if (button == null) return;
        button.onPress();
        double[] at = at(button, above, row);
        double scale = MC.getWindow().getGuiScale();
        try {
            for (int i = 0; i < 2; i++) {
                java.lang.reflect.Field f = net.minecraft.client.MouseHandler.class.getDeclaredField(i == 0 ? "xpos" : "ypos");
                f.setAccessible(true);
                f.setDouble(MC.mouseHandler, at[i] * scale);
            }
        } catch (ReflectiveOperationException e) {
            LOG.warn("outfit scenes: could not move the pointer: {}", e.toString());
        }
    }

    private static void click(int above, int row) {
        UiButton button = button();
        if (button == null || MC.screen == null) return;
        double[] at = at(button, above, row);
        MC.screen.mouseClicked(at[0], at[1], 0);
        MC.screen.mouseReleased(at[0], at[1], 0);
    }

    /** On the list's row {@code row}: under the button, or over it, {@code above} from its left. */
    private static double[] at(UiButton button, int above, int row) {
        int top = above > 0 ? button.getY() - 4 * 14 - 4 : button.getBottom() + 4;
        return new double[] {button.getX() + (above > 0 ? above : 30), top + 14 * row + 7};
    }

    private static UiButton button() {
        if (MC.screen != null) {
            for (var child : MC.screen.children()) {
                if (child instanceof UiButton b && b.getMessage().equals(Component.translatable("apoc_companion.outfit"))) return b;
            }
        }
        LOG.warn("outfit scenes: no outfit button on {}", MC.screen);
        return null;
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-outfits", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
