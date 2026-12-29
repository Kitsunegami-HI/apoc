package dev.apoc.gear.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.Pattern;
import dev.apoc.gear.client.GroundBackpackScreen;
import dev.apoc.gear.client.LoadoutScreen;
import dev.apoc.gear.ground.GroundBackpackEntity;
import dev.apoc.gear.ground.GroundBackpackMenu;
import dev.apoc.gear.ground.GroundBackpacks;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): {@code ./gradlew :apoc-gear:runClient -PgearScenes=loadout}, in a flat world, in
 * Chinese. All 14 chest rigs in two rows (bare), a comparison row over iron chestplates (with rear close-up and night
 * glow shot), four more with the face and eye pieces and backpacks, every icon, then the inventory screen empty and full.
 * Pictures go to {@code screenshots/apoc-gear-loadout_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class LoadoutScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String SCENE = System.getProperty("apoc.gear.scenes", "");
    private static final boolean ENABLED = List.of("loadout", "faces", "faces_fit", "carriers", "carriers_fit").contains(SCENE);
    private static final Minecraft MC = Minecraft.getInstance();
    static final double GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING, FACES, CARRIERS,
        ROW1_FRONT, ROW1_BACK, ROW2_FRONT, ROW2_BACK, FIT_COMPARE, BACK_CLOSEUP, NIGHT_GLOW,
        WORN_FRONT, WORN_BACK, WORN_CLOSE, WORN_ROW2_FRONT, WORN_CLOSE_2,
        PACKS_TACTICAL_BACK, PACKS_TACTICAL_FRONT, PACKS_ANIME_BACK, PACKS_ANIME_CLOSE,
        GROUND_PACKS, ICONS, PACK_ICONS, SCREEN_EMPTY, SCREEN_FULL, SCREEN_GROUND_PACK, SCREEN_CHEST_DUMP,
        DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static GroundBackpackEntity showcaseGroundPack;

    private LoadoutScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(Stage.LANGUAGE);
                }
            }
            case LANGUAGE -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                MC.getWindow().setWindowed(1280, 800);
                MC.options.guiScale().set(3);
                MC.resizeDisplay();
                createWorld();
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                if (SCENE.startsWith("faces")) {
                    FacewearScenes.start(SCENE.equals("faces_fit"));
                    next(Stage.FACES);
                    return;
                }
                if (SCENE.startsWith("carriers")) {
                    CarrierScenes.start(SCENE.equals("carriers_fit"));
                    next(Stage.CARRIERS);
                    return;
                }
                onServer(LoadoutScenes::dress);
                for (var item : ApocGear.CARRIERS) {
                    List<Component> lines = item.toStack().getTooltipLines(Item.TooltipContext.EMPTY, MC.player, TooltipFlag.NORMAL);
                    LOG.info("apoc-gear carrier tooltip: {}", lines.stream().map(Component::getString).toList());
                }
                onServer(p -> stand(p, 0, -1.6, 0, 8));
                next(Stage.ROW1_FRONT);
            }
            case FACES -> FacewearScenes.tick();
            case CARRIERS -> CarrierScenes.tick();
            case ROW1_FRONT -> {
                if (ticks < 80) return;
                grab("row1_front");
                onServer(p -> standAt(p, 0, GROUND + 0.8, 6.8, 180, 12));
                next(Stage.ROW1_BACK);
            }
            case ROW1_BACK -> {
                if (ticks < 40) return;
                grab("row1_back");
                onServer(p -> standAt(p, 0, GROUND + 0.8, 4.6, 0, 12));
                next(Stage.ROW2_FRONT);
            }
            case ROW2_FRONT -> {
                if (ticks < 40) return;
                grab("row2_front");
                onServer(p -> standAt(p, 0, GROUND + 0.8, 13.8, 180, 12));
                next(Stage.ROW2_BACK);
            }
            case ROW2_BACK -> {
                if (ticks < 40) return;
                grab("row2_back");
                onServer(p -> standAt(p, -2.5, GROUND + 0.6, 12.0, -35, 10));
                next(Stage.FIT_COMPARE);
            }
            case FIT_COMPARE -> {
                if (ticks < 40) return;
                grab("fit_compare");
                onServer(p -> standAt(p, 0.0, GROUND + 2.1, 18.0, 180, 30));
                next(Stage.BACK_CLOSEUP);
            }
            case BACK_CLOSEUP -> {
                if (ticks < 40) return;
                grab("back_closeup");
                onServer(p -> {
                    p.serverLevel().setDayTime(18000);
                    standAt(p, 2.4, GROUND + 0.5, 12.0, 0, 8);
                });
                next(Stage.NIGHT_GLOW);
            }
            case NIGHT_GLOW -> {
                if (ticks < 40) return;
                grab("night_glow");
                onServer(p -> {
                    p.serverLevel().setDayTime(6000);
                    stand(p, 11.4, -2.6, 0, 12);
                });
                next(Stage.WORN_FRONT);
            }
            case WORN_FRONT -> {
                if (ticks < 40) return;
                grab("worn_front");
                onServer(p -> stand(p, 11.4, 8.8, 180, 10));
                next(Stage.WORN_BACK);
            }
            case WORN_BACK -> {
                if (ticks < 40) return;
                grab("worn_back");
                onServer(p -> stand(p, 9.2, 0.6, -12, 16));
                next(Stage.WORN_CLOSE);
            }
            case WORN_CLOSE -> {
                if (ticks < 40) return;
                grab("worn_close");
                onServer(p -> stand(p, 11.4, 3.8, 0, 12));
                next(Stage.WORN_ROW2_FRONT);
            }
            case WORN_ROW2_FRONT -> {
                if (ticks < 40) return;
                grab("worn_row2_front");
                onServer(p -> stand(p, 13.8, 6.4, -12, 14));
                next(Stage.WORN_CLOSE_2);
            }
            case WORN_CLOSE_2 -> {
                if (ticks < 40) return;
                grab("worn_close_2");
                onServer(p -> standAt(p, 0.0, GROUND + 0.7, 26.8, 180, 10));
                next(Stage.PACKS_TACTICAL_BACK);
            }
            case PACKS_TACTICAL_BACK -> {
                if (ticks < 40) return;
                grab("packs_tactical_back");
                onServer(p -> standAt(p, -1.5, GROUND + 0.6, 18.2, 0, 10));
                next(Stage.PACKS_TACTICAL_FRONT);
            }
            case PACKS_TACTICAL_FRONT -> {
                if (ticks < 40) return;
                grab("packs_tactical_front");
                onServer(p -> standAt(p, 0.0, GROUND + 0.7, 34.4, 180, 10));
                next(Stage.PACKS_ANIME_BACK);
            }
            case PACKS_ANIME_BACK -> {
                if (ticks < 40) return;
                grab("packs_anime_back");
                onServer(p -> standAt(p, -2.1, GROUND + 0.6, 32.0, 175, 11));
                next(Stage.PACKS_ANIME_CLOSE);
            }
            case PACKS_ANIME_CLOSE -> {
                if (ticks < 40) return;
                grab("packs_anime_close");
                onServer(p -> standAt(p, 0.0, GROUND + 0.55, 39.2, 180, 18));
                next(Stage.GROUND_PACKS);
            }
            case GROUND_PACKS -> {
                if (ticks < 40) return;
                grab("ground_packs");
                MC.options.hideGui = false;
                openIcons();
                next(Stage.ICONS);
            }
            case ICONS -> {
                if (ticks < 20) return;
                grab("icons");
                openPackIcons();
                next(Stage.PACK_ICONS);
            }
            case PACK_ICONS -> {
                if (ticks < 20) return;
                grab("pack_icons");
                MC.setScreen(null);
                onServer(p -> {
                    GearConfig.openRows(1);
                    p.setGameMode(GameType.SURVIVAL);
                    stand(p, 0, -8, 0, 0);
                });
                next(Stage.SCREEN_EMPTY);
            }
            case SCREEN_EMPTY -> {
                if (ticks == 20) MC.setScreen(new InventoryScreen(MC.player));
                if (ticks < 40 || !(MC.screen instanceof LoadoutScreen)) return;
                grab("screen_empty");
                MC.player.closeContainer();
                onServer(LoadoutScenes::fill);
                next(Stage.SCREEN_FULL);
            }
            case SCREEN_FULL -> {
                if (ticks == 20) MC.setScreen(new InventoryScreen(MC.player));
                if (ticks < 40 || !(MC.screen instanceof LoadoutScreen)) return;
                grab("screen_full");
                MC.player.closeContainer();
                onServer(p -> {
                    stand(p, 0, 35.0, 180, 0);
                    if (showcaseGroundPack != null && !showcaseGroundPack.isRemoved()) {
                        GroundBackpackMenu.open(p, showcaseGroundPack);
                    }
                });
                next(Stage.SCREEN_GROUND_PACK);
            }
            case SCREEN_GROUND_PACK -> {
                if (ticks < 30 || !(MC.screen instanceof GroundBackpackScreen)) return;
                GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
                grab("screen_ground_pack");
                MC.player.closeContainer();
                onServer(p -> {
                    net.minecraft.world.SimpleContainer stash = new net.minecraft.world.SimpleContainer(54);
                    stash.setItem(0, new ItemStack(Items.ARROW, 12));
                    stash.setItem(1, new ItemStack(Items.IRON_INGOT, 16));
                    stash.setItem(2, new ItemStack(Items.COOKED_BEEF, 6));
                    p.openMenu(new net.minecraft.world.SimpleMenuProvider(
                            (id, inv, pl) -> net.minecraft.world.inventory.ChestMenu.sixRows(id, inv, stash),
                            Component.literal("个人仓库 / 储物箱")));
                });
                next(Stage.SCREEN_CHEST_DUMP);
            }
            case SCREEN_CHEST_DUMP -> {
                if (ticks < 30 || !(MC.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen)) return;
                GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
                grab("screen_chest_dump");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-gear loadout scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    /** Noon; 2 rows of 7 chest rigs (bare), a comparison row over iron chestplates, and 4 worn-gear mannequins. */
    private static void dress(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(6000);
        Scoreboard board = level.getScoreboard();
        PlayerTeam team = board.getPlayerTeam("gear_scenes");
        if (team == null) team = board.addPlayerTeam("gear_scenes");
        team.setNameTagVisibility(Team.Visibility.NEVER);
        board.addPlayerToTeam(viewer.getScoreboardName(), team);
        for (int i = 0; i < 14; i++) {
            int row = i < 7 ? 0 : 1;
            int col = i < 7 ? i : i - 7;
            double x = -4.5 + col * 1.5;
            double z = row == 0 ? 3.5 : 9.5;
            ServerPlayer mannequin = mannequin(level, i, x, z, 180);
            board.addPlayerToTeam(mannequin.getScoreboardName(), team);
            Gear.of(mannequin).set(GearSlot.RIG, ApocGear.CARRIERS.get(i).toStack());
        }
        ItemStack[] compareRigs = {
                ApocGear.SCAV_VEST.toStack(), ApocGear.SCAV_VEST.toStack(),
                ApocGear.BANK_ROBBER_RIG.toStack(), ApocGear.D3CRM_RIG.toStack(),
                ApocGear.HIGH_VIS_VEST.toStack(), ApocGear.HIGH_VIS_VEST.toStack()
        };
        ItemStack[] compareChests = {
                ItemStack.EMPTY, new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_CHESTPLATE),
                ItemStack.EMPTY, new ItemStack(Items.IRON_CHESTPLATE)
        };
        for (int i = 0; i < compareRigs.length; i++) {
            ServerPlayer mannequin = mannequin(level, 14 + i, -3.5 + i * 1.4, 15.5, 180);
            board.addPlayerToTeam(mannequin.getScoreboardName(), team);
            wear(viewer, mannequin, EquipmentSlot.CHEST, compareChests[i]);
            Gear.of(mannequin).set(GearSlot.RIG, compareRigs[i]);
        }
        // 14 mannequins (2 rows of 7) showcasing all 16 face/eye pieces, key patterns, and helmet/rig/pack combos.
        ItemStack[][] worn = {
                // Row 1 (z = 3.5): light cloth, balaclavas, shemagh, neoprene & half-masks with eyewear
                {Pattern.in(ApocGear.FACE_CLOTH.toStack(), "skull"), ApocGear.SHOOTING_GLASSES.toStack(), ApocGear.DAYPACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.BALACLAVA.toStack(), "ghost"), ApocGear.BALLISTIC_SUNGLASSES.toStack(), ItemStack.EMPTY, ApocGear.BANK_ROBBER_RIG.toStack(), ItemStack.EMPTY, new ItemStack(Items.IRON_HELMET)},
                {Pattern.in(ApocGear.BALACLAVA.toStack(), "scav"), ApocGear.ROUND_GLASSES.toStack(), ApocGear.DAYPACK.toStack(), ApocGear.SCAV_VEST.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.BALACLAVA.toStack(), "olive"), Pattern.in(ApocGear.TACTICAL_GOGGLES.toStack(), "smoke"), ApocGear.HIKING_PACK.toStack(), ApocGear.D3CRM_RIG.toStack(), new ItemStack(Items.IRON_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.SHEMAGH.toStack(), Pattern.in(ApocGear.BALLISTIC_SUNGLASSES.toStack(), "tan"), ItemStack.EMPTY, ApocGear.RRV_RIG.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.NEOPRENE_MASK.toStack(), ApocGear.AVIATOR_GLASSES.toStack(), ItemStack.EMPTY, ApocGear.TARZAN_RIG.toStack(), new ItemStack(Items.DIAMOND_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.HALF_RESPIRATOR.toStack(), ApocGear.TACTICAL_GOGGLES.toStack(), ApocGear.HIKING_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY},
                // Row 2 (z = 9.5): spec-ops respirator, hockey masks, GP-5/M50/standard gas masks & additional eyewear
                {ApocGear.TACTICAL_RESPIRATOR.toStack(), ApocGear.WELDING_GOGGLES.toStack(), ApocGear.DAYPACK.toStack(), ApocGear.LBT1961_RIG.toStack(), new ItemStack(Items.IRON_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.HOCKEY_MASK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY, ApocGear.IDEA_RIG.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.HOCKEY_MASK.toStack(), "rust"), ApocGear.ROUND_GLASSES.toStack(), ItemStack.EMPTY, ApocGear.SMERSH_RIG.toStack(), new ItemStack(Items.DIAMOND_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.GAS_MASK.toStack(), ApocGear.SHOOTING_GLASSES.toStack(), ApocGear.HIKING_PACK.toStack(), ApocGear.TYPE56_RIG.toStack(), new ItemStack(Items.IRON_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.GP5_GAS_MASK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY, ApocGear.LIFCHIK_RIG.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.GP5_GAS_MASK.toStack(), "black"), ItemStack.EMPTY, ItemStack.EMPTY, ApocGear.RIG_6SH117.toStack(), new ItemStack(Items.IRON_CHESTPLATE), ItemStack.EMPTY},
                {ApocGear.M50_GAS_MASK.toStack(), ItemStack.EMPTY, ApocGear.DAYPACK.toStack(), ApocGear.ALPHA_RIG.toStack(), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.NETHERITE_HELMET)}};
        for (int i = 0; i < worn.length; i++) {
            int row = i < 7 ? 0 : 1;
            int col = i % 7;
            ServerPlayer mannequin = mannequin(level, 20 + i, 7.5 + col * 1.3, row == 0 ? 3.5 : 9.5, 180);
            board.addPlayerToTeam(mannequin.getScoreboardName(), team);
            wear(viewer, mannequin, EquipmentSlot.CHEST, worn[i][4]);
            wear(viewer, mannequin, EquipmentSlot.HEAD, worn[i][5]);
            Gear gear = Gear.of(mannequin);
            gear.set(GearSlot.FACE, worn[i][0]);
            gear.set(GearSlot.EYES, worn[i][1]);
            gear.set(GearSlot.BACKPACK, worn[i][2]);
            gear.set(GearSlot.RIG, worn[i][3]);
        }
        // Pack Row 1 (z = 22.0): 9 mannequins showcasing tactical, scav & expedition backpacks (bare and over rigs/armour).
        ItemStack[][] tacticalPacks = {
                {ApocGear.VESHMESHOK_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.SLING_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.MBSS_PACK.toStack(), ItemStack.EMPTY, new ItemStack(Items.IRON_CHESTPLATE)},
                {ApocGear.MED_ASSAULT_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.TRIZIP_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.TRIZIP_PACK.toStack(), "black"), ApocGear.TARZAN_RIG.toStack(), new ItemStack(Items.IRON_CHESTPLATE)},
                {Pattern.in(ApocGear.TRIZIP_PACK.toStack(), "camo"), ApocGear.D3CRM_RIG.toStack(), ItemStack.EMPTY},
                {ApocGear.PILGRIM_PACK.toStack(), ApocGear.SMERSH_RIG.toStack(), ItemStack.EMPTY},
                {ApocGear.RAID_PACK.toStack(), ApocGear.SMERSH_RIG.toStack(), new ItemStack(Items.DIAMOND_CHESTPLATE)},
        };
        for (int i = 0; i < tacticalPacks.length; i++) {
            ServerPlayer mannequin = mannequin(level, 34 + i, -5.6 + i * 1.4, 22.0, 180);
            board.addPlayerToTeam(mannequin.getScoreboardName(), team);
            wear(viewer, mannequin, EquipmentSlot.CHEST, tacticalPacks[i][2]);
            Gear gear = Gear.of(mannequin);
            gear.set(GearSlot.BACKPACK, tacticalPacks[i][0]);
            gear.set(GearSlot.RIG, tacticalPacks[i][1]);
        }
        // Pack Row 2 (z = 28.5): 11 mannequins showcasing all 5 Randoseru colors, plush bear, ita-bags, camper & delivery boxes.
        ItemStack[][] animePacks = {
                {ApocGear.RANDOSERU_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "black"), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "pink"), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "sky"), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "yellow_cover"), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.PLUSH_BEAR_PACK.toStack(), ItemStack.EMPTY, new ItemStack(Items.DIAMOND_CHESTPLATE)},
                {ApocGear.ITA_BAG.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {Pattern.in(ApocGear.ITA_BAG.toStack(), "pink"), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.CAMPER_PACK.toStack(), ItemStack.EMPTY, ItemStack.EMPTY},
                {ApocGear.DELIVERY_PACK.toStack(), ApocGear.HIGH_VIS_VEST.toStack(), ItemStack.EMPTY},
                {Pattern.in(ApocGear.DELIVERY_PACK.toStack(), "blue"), ApocGear.IDEA_RIG.toStack(), ItemStack.EMPTY},
        };
        for (int i = 0; i < animePacks.length; i++) {
            ServerPlayer mannequin = mannequin(level, 43 + i, -6.5 + i * 1.3, 28.5, 180);
            board.addPlayerToTeam(mannequin.getScoreboardName(), team);
            wear(viewer, mannequin, EquipmentSlot.CHEST, animePacks[i][2]);
            Gear gear = Gear.of(mannequin);
            gear.set(GearSlot.BACKPACK, animePacks[i][0]);
            gear.set(GearSlot.RIG, animePacks[i][1]);
        }
        // Row of 8 3D GroundBackpackEntities sitting directly on the grass (z = 35.0, facing South toward the camera).
        ItemStack[] groundRow = {
                ApocGear.RANDOSERU_PACK.toStack(),
                Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "yellow_cover"),
                ApocGear.PLUSH_BEAR_PACK.toStack(),
                Pattern.in(ApocGear.ITA_BAG.toStack(), "pink"),
                Pattern.in(ApocGear.TRIZIP_PACK.toStack(), "camo"),
                ApocGear.DELIVERY_PACK.toStack(),
                ApocGear.PILGRIM_PACK.toStack(),
                ApocGear.RAID_PACK.toStack(),
        };
        showcaseGroundPack = null;
        for (int i = 0; i < groundRow.length; i++) {
            GroundBackpackEntity gp = new GroundBackpackEntity(GroundBackpacks.TYPE.get(), level);
            gp.moveTo(-3.5 + i * 1.0, GROUND, 35.0, 180.0F, 0.0F);
            gp.setBackpack(groundRow[i]);
            if (i == 1) {
                gp.inventory().setStackInSlot(0, new ItemStack(Items.GOLDEN_APPLE, 3));
                gp.inventory().setStackInSlot(1, new ItemStack(Items.DIAMOND, 5));
                gp.inventory().setStackInSlot(2, new ItemStack(Items.BREAD, 16));
                gp.inventory().setStackInSlot(5, new ItemStack(Items.EMERALD, 8));
                showcaseGroundPack = gp;
            }
            level.addFreshEntity(gp);
        }
    }

    /** The mannequins' own connections send nothing: the viewer is told what they wear. */
    static void wear(ServerPlayer viewer, ServerPlayer mannequin, EquipmentSlot slot, ItemStack stack) {
        mannequin.setItemSlot(slot, stack);
        viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), List.of(Pair.of(slot, stack.copy()))));
    }

    /** Chest rigs and face/eye wearable icons (with patterns) in a 6-row chest. */
    private static void openIcons() {
        net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(54);
        int i = 0;
        for (int r = 0; r < 14; r++) box.setItem(i++, ApocGear.CARRIERS.get(r).toStack());
        for (var stack : ApocGear.allWearableStacks()) box.setItem(i++, stack);
        net.minecraft.world.inventory.ChestMenu menu = net.minecraft.world.inventory.ChestMenu.sixRows(1010, MC.player.getInventory(), box);
        MC.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, MC.player.getInventory(), net.minecraft.network.chat.Component.literal("胸挂与面眼装备图标")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    /** Every backpack and pattern variant icon in a 3-row chest. */
    private static void openPackIcons() {
        net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(27);
        int i = 0;
        for (ItemStack stack : ApocGear.allCarrierStacks()) {
            if (Carrier.is(stack, Carrier.Kind.BACKPACK)) box.setItem(i++, stack);
        }
        net.minecraft.world.inventory.ChestMenu menu = net.minecraft.world.inventory.ChestMenu.threeRows(1011, MC.player.getInventory(), box);
        MC.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, MC.player.getInventory(), net.minecraft.network.chat.Component.literal("背包与涂装变体图标")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    /** What the viewer wears and carries for the full screen. */
    private static void fill(ServerPlayer viewer) {
        Gear gear = Gear.of(viewer);
        gear.set(GearSlot.RIG, ApocGear.SMERSH_RIG.toStack());
        gear.set(GearSlot.BACKPACK, ApocGear.HIKING_PACK.toStack());
        gear.set(GearSlot.FACE, Pattern.in(ApocGear.FACE_CLOTH.toStack(), "skull"));
        gear.set(GearSlot.EYES, ApocGear.SHOOTING_GLASSES.toStack());
        CarrierInventory rig = gear.carrier(Carrier.Kind.RIG);
        rig.setStackInSlot(0, new ItemStack(Items.ARROW, 32));
        rig.setStackInSlot(1, new ItemStack(Items.ARROW, 32));
        rig.setStackInSlot(4, new ItemStack(Items.GOLDEN_APPLE, 2));
        CarrierInventory pack = gear.carrier(Carrier.Kind.BACKPACK);
        pack.setStackInSlot(0, new ItemStack(Items.BREAD, 12));
        pack.setStackInSlot(1, new ItemStack(Items.TORCH, 40));
        pack.setStackInSlot(9, new ItemStack(Items.IRON_INGOT, 7));
        viewer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        viewer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        viewer.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
        viewer.getInventory().setItem(1, new ItemStack(Items.BOW));
        viewer.getInventory().setItem(9, new ItemStack(Items.COOKED_BEEF, 8));
    }

    static ServerPlayer mannequin(ServerLevel level, int index, double x, double z, float yaw) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("gear_scene_" + index).getBytes()), "gear_" + index);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, skin);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, skin, false));
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, x, GROUND, z, yaw, 0);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        return player;
    }

    private static void stand(ServerPlayer player, double x, double z, float yaw, float pitch) {
        standAt(player, x, GROUND + 0.5, z, yaw, pitch);
    }

    static void standAt(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-gear loadout scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-gear-loadout_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-gear loadout scene {}: {}", name, m.getString()));
    }

    static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-gear-loadout", "");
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
