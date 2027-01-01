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
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): companions in a flat world wearing what there is to wear, photographed
 * ({@code ./gradlew :apoc-companion:runClient -PcompanionScenes}, with {@code -PcompanionWith=apoc-guns} for the 3D
 * armour). Left to right: the field outfit bare, the shop outfit bare, vanilla iron armour, apoc-guns' armour (if it is
 * there), apoc-gear's rig, backpack, mask and goggles over a helmet and trousers, and a heavy set. Other sets of shots:
 * {@code moves}, {@code guard}, {@code recruit}, {@code ragdoll}, {@code shop}, {@code faces}, {@code sidearm} (each its own {@code setUp…}). Pictures go to
 * {@code screenshots/apoc-companion_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CompanionScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** {@code squad} is {@link SquadScenes}', {@code hub} {@link HubScenes}', {@code casualty} {@link CasualtyScenes}', {@code rescue} {@link RescueScenes}', {@code outfits} {@link OutfitScenes}'. */
    private static final boolean ENABLED = System.getProperty("apoc.companion.scenes") != null
            && !java.util.Set.of("music", "squad", "hub", "skills", "bonds", "casualty", "rescue", "carry", "bed", "voice", "outfits", "outfit_list", "wet", "helmets", "haru", "haru_surf", "yui", "reserves", "hitboxes", "downtime").contains(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;
    private static final double SPACING = 3.0;
    /** The camera's height over the ground (her middle), and how far off it stands. */
    private static final double EYE = 0.85, OFF = 1.9;

    /** A picture: where the camera stands and looks, what to do first on the server, and on the client a little later. */
    private record Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before, Runnable client, int delay) {
        Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before, Runnable client) {
            this(name, x, y, z, yaw, pitch, before, client, 0);
        }

        Shot(String name, double x, double y, double z, float yaw, float pitch, Consumer<ServerPlayer> before) {
            this(name, x, y, z, yaw, pitch, before, () -> {});
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    /** The shots of a screen (the GUI shown), and those where she follows the player (not a spectator). */
    private static final java.util.Set<String> SCREENS = java.util.Set.of("screen", "health", "recruit_screen", "pack_screen", "pack_screen_empty",
                    "ask_screen", "ask_joined"),
            FOLLOWED = java.util.Set.of("follow_run", "follow_near", "follow_fight", "follow_fight_after", "follow_fight_log", "ask_joined", "ask_all");
    /** Shots taken later than the 40th tick, by name. */
    private static final Map<String, Integer> WAITS = Map.of("follow_fight_after", 360, "ask_joined", 70, "ask_all", 160);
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
                if ("tender".equals(which) || "gifts".equals(which) || "closeups".equals(which) || "visits".equals(which)) {
                    onServer(p -> {
                        p.setGameMode(GameType.CREATIVE);
                        p.serverLevel().setDayTime(1000);
                        p.teleportTo(p.serverLevel(), .5, GROUND, -1.5, 0, 30);
                    });
                    next(0);
                    return;
                }
                if ("together".equals(which)) {
                    onServer(p -> {
                        p.setGameMode(GameType.SPECTATOR);
                        p.serverLevel().setDayTime(1000);
                        p.teleportTo(p.serverLevel(), .5, GROUND - .52, -1.65, 0, 2);
                    });
                    next(0);
                    return;
                }
                onServer("moves".equals(which) ? CompanionScenes::setUpMoves : "guard".equals(which) ? CompanionScenes::setUpGuard
                        : "recruit".equals(which) ? CompanionScenes::setUpRecruit : "ragdoll".equals(which) ? CompanionScenes::setUpRagdoll
                        : "shop".equals(which) ? CompanionScenes::setUpShop : "fixes".equals(which) ? CompanionScenes::setUpFixes
                        : "faces".equals(which) ? CompanionScenes::setUpFaces : "sidearm".equals(which) ? CompanionScenes::setUpSidearm
                        : "ask".equals(which) ? CompanionScenes::setUpAsk : CompanionScenes::setUp);
                next(0);
            }
            default -> {
                if ("tender".equals(System.getProperty("apoc.companion.scenes")) || "gifts".equals(System.getProperty("apoc.companion.scenes")) || "closeups".equals(System.getProperty("apoc.companion.scenes"))
                        || "visits".equals(System.getProperty("apoc.companion.scenes"))) {
                    closeups();
                    return;
                }
                if ("together".equals(System.getProperty("apoc.companion.scenes"))) {
                    togetherShots();
                    return;
                }
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    boolean screen = SCREENS.contains(shot.name()) || shot.name().startsWith("shop_");
                    MC.options.hideGui = !screen;
                    onServer(p -> {
                        // A spectator, so the camera may stand lower than a player's eyes over the ground; one she follows
                        // or whose screen opens is in creative.
                        p.setGameMode(screen || FOLLOWED.contains(shot.name()) ? GameType.CREATIVE : GameType.SPECTATOR);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        p.teleportTo(p.serverLevel(), shot.x(), shot.y() - p.getEyeHeight(), shot.z(), shot.yaw(), shot.pitch());
                        shot.before().accept(p);
                    });
                }
                if (ticks == 20) shot.client().run();
                if (ticks < (shot.delay() > 0 ? shot.delay() : stage == 0 ? 100 : WAITS.getOrDefault(shot.name(), 40))) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("apoc-companion scenes: {}", m.getString()));
                if (MC.screen != null && MC.player != null) MC.player.closeContainer();
                next(stage + 1);
            }
        }
    }

    private static net.minecraft.client.player.RemotePlayer guide;
    private static CompanionEntity guest;

    private static void togetherShots() {
        if (stage == 45) { if (ticks > 25) MC.stop(); return; }
        if (stage >= 17) { reachShots(); return; }
        if (stage >= 15) { pickShots(); return; }
        if (MC.level == null || MC.player == null || MC.screen != null) return;
        if (guide == null) {
            guide = new net.minecraft.client.player.RemotePlayer(MC.level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.fromString("ce5a107b-5892-4e5f-9af8-19fa4b443120"), "Guide"));
            guide.setId(-801);
            guide.setNoGravity(true);
            MC.level.addEntity(guide);
            guest = ApocCompanion.COMPANION.get().create(MC.level);
            guest.setId(-802);
            guest.setOwnerUUID(guide.getUUID());
            guest.setNoGravity(true);
            MC.level.addEntity(guest);
        }
        float yaw = switch (stage) { case 1 -> 139; case 2 -> 240; case 3 -> 135; default -> 180; };
        if (stage >= 6) {
            yaw = switch ((stage - 6) % 3) { case 0 -> 269; case 1 -> 105; default -> 155; };
            String[] cast = {"senryou", "makino_haru", "nekoyashiki", "uzuki_akari", "kosaka_akane", "kotoba",
                    "haibara_yui", "haibara_yui", "haibara_yui"};
            guest.setCharacter(ApocCompanion.id(cast[stage - 6]));
        }
        guide.moveTo(.5, GROUND, .5, yaw, 0);
        guide.yBodyRot = guide.yBodyRotO = guide.yHeadRot = guide.yHeadRotO = yaw;
        var pose = dev.apoc.companion.bond.Together.Pose.values()[stage < 6 ? Math.max(1, stage) : 6 + (stage - 6) % 3];
        if (stage < 2 && !guest.isPassenger()) guest.startRiding(guide, true);
        if (stage >= 2 && guest.isPassenger()) guest.stopRiding();
        guest.setTogether(pose);
        if (stage >= 6 && ticks == 1) {
            var reaction = pose == dev.apoc.companion.bond.Together.Pose.OFFER
                    ? dev.apoc.companion.bond.Closeness.Reply.INVITE : dev.apoc.companion.bond.Closeness.Reply.PLAYFUL;
            guest.setReaction(dev.apoc.companion.bond.Together.stamp(MC.level.getGameTime(), pose, reaction));
            guest.forceFace(dev.apoc.companion.bond.Closeness.of(guest.character().getPath()).pleased);
        }
        Vec3 at = pose.spot(guide.position(), yaw);
        guest.moveTo(at.x, at.y, at.z, yaw, 0);
        if (ticks < (stage == 0 ? 140 : stage >= 6 ? 23 : 45)) return;
        Screenshot.grab(MC.gameDirectory, "pair_" + stage + ".png", MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
        next(stage + 1);
    }

    /** Aim across the visible model, including the tail outside the entity collision box. */
    private static void pickShots() {
        if (ticks == 1 && stage == 15) {
            guide.discard();
            MC.options.hideGui = false;
            onServer(p -> {
                p.setGameMode(GameType.CREATIVE);
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                p.teleportTo(p.serverLevel(), .5, GROUND, -1.5, 0, 0);
            });
            guest.setTogether(dev.apoc.companion.bond.Together.Pose.NONE);
            guest.setReaction(0);
            guest.setCharacter(ApocCompanion.id("senryou"));
            guest.setOwnerUUID(MC.player.getUUID());
        }
        boolean ear = stage == 15;
        float yaw = ear ? 180 : 0;
        guest.moveTo(.5, GROUND, .5, yaw, 0);
        guest.yBodyRotO = guest.yBodyRot = guest.yHeadRotO = guest.yHeadRot = yaw;
        guest.setRelaxed(true);
        MC.options.keySprint.setDown(true);
        dev.apoc.companion.client.squad.SquadClient.state(new dev.apoc.companion.squad.SquadPayloads.StatePayload(
                dev.apoc.companion.squad.Engagement.DEFAULT, -1, java.util.Optional.empty(), true, 0, 0));
        var hit = dev.apoc.companion.client.squad.TouchPick.hovered();
        if (ticks > 12 && (hit == (ear ? dev.apoc.companion.squad.WheelEntry.EAR : dev.apoc.companion.squad.WheelEntry.TAIL)
                || ticks >= 245)) {
            LOG.info("Touch pick stage {} hit {}", stage, hit);
            Screenshot.grab(MC.gameDirectory, "pair_" + stage + ".png", MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
            next(stage + 1);
            return;
        }
        int i = Math.max(0, ticks - 12);
        MC.player.setYRot(ear ? 2 + (i % 10) * .65f : -23 + (i % 20) * 2.3f);
        MC.player.setXRot(ear ? -2 + (i / 10) * .65f : 9 + (i / 20) * 2.4f);
    }

    private static void reachShots() {
        int i = (stage - 17) % 14;
        boolean first = stage < 31, ear = i % 2 == 0;
        String[] cast = {"senryou", "nekoyashiki", "kotoba", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui"};
        String role = cast[i / 2];
        if (ticks == 1) {
            MC.options.keySprint.setDown(false);
            MC.options.hideGui = !first;
            if (stage == 31) {
                onServer(p -> {
                    p.setGameMode(GameType.SPECTATOR);
                    p.teleportTo(p.serverLevel(), .5, GROUND - .52, -1.95, 0, 2);
                });
                guide = new net.minecraft.client.player.RemotePlayer(MC.level,
                        new com.mojang.authlib.GameProfile(java.util.UUID.fromString("ce5a107b-5892-4e5f-9af8-19fa4b443120"), "Guide"));
                guide.setId(-803);
                guide.setNoGravity(true);
                MC.level.addEntity(guide);
            }
            guest.setCharacter(ApocCompanion.id(role));
            guest.setRelaxed(false);
            guest.forceFace(dev.apoc.companion.face.Face.CONTENT);
        }
        if (first) {
            MC.player.setYRot(0);
            MC.player.setXRot(ear ? 18 : 52);
        } else {
            float yaw = ear ? 249 : 104;
            guide.moveTo(.5, GROUND, .5, yaw, 0);
            guide.yBodyRotO = guide.yBodyRot = guide.yHeadRotO = guide.yHeadRot = yaw;
        }
        var owner = first ? MC.player : guide;
        guest.setOwnerUUID(owner.getUUID());
        var pose = ear ? dev.apoc.companion.bond.Together.Pose.EAR : dev.apoc.companion.bond.Together.Pose.TAIL;
        guest.setTogether(pose);
        if (ticks == 1) guest.setReaction(dev.apoc.companion.bond.Together.stamp(
                MC.level.getGameTime(), pose, dev.apoc.companion.bond.Closeness.Reply.PLAYFUL)
                | (ear && i % 4 == 2 ? 256L : 0L));
        guest.moveTo(pose.spot(owner.position(), owner.yBodyRot));
        if (ticks == 22 || ticks == 33) {
            String file = "reach_" + role + (first ? "_first_" : "_side_") + (ear ? "ear_" : "tail_") + ticks + ".png";
            Screenshot.grab(MC.gameDirectory, file, MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
        }
        if (ticks >= 34) next(stage + 1);
    }

    /** Simulate emergence on the same dry stage so before/after screenshots have identical lighting. */
    @SuppressWarnings("unchecked")
    private static void wetSample(CompanionEntity c) {
        try {
            var type = dev.apoc.companion.client.wet.WetWorld.class;
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            var wet = constructor.newInstance();
            for (int i = 0; i < 17; i++) wet.state.tick(2, false, false);
            var tracked = type.getDeclaredField("TRACKED");
            tracked.setAccessible(true);
            ((java.util.Map<CompanionEntity, dev.apoc.companion.client.wet.WetWorld>) tracked.get(null)).put(c, wet);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void closeups() {
        boolean visits = "visits".equals(System.getProperty("apoc.companion.scenes"));
        boolean tender = "tender".equals(System.getProperty("apoc.companion.scenes"));
        boolean gifts = "gifts".equals(System.getProperty("apoc.companion.scenes"));
        int count = gifts ? 7 : visits ? 35 : 21;
        if (stage == count * 2) { if (ticks > 22) MC.stop(); return; }
        if (MC.level == null || MC.player == null || MC.screen != null || stage == 0 && ticks < 90) return;
        int i = stage % count;
        String[] roles = {"senryou","nekoyashiki","kotoba","kosaka_akane","uzuki_akari","makino_haru","haibara_yui"};
        String role = roles[gifts ? i : i / (visits ? 5 : 3)];
        var pose = tender ? switch (i % 3) {
            case 0 -> dev.apoc.companion.bond.Together.Pose.PILLOW;
            case 1 -> dev.apoc.companion.bond.Together.Pose.RUB;
            default -> dev.apoc.companion.bond.Together.Pose.CURL;
        } : gifts ? dev.apoc.companion.bond.Together.Pose.OFFER : visits ? switch (i % 5) {
            case 0 -> dev.apoc.companion.bond.Together.Pose.LAP;
            case 1 -> dev.apoc.companion.bond.Together.Pose.LINGER;
            case 2, 3 -> dev.apoc.companion.bond.Together.Pose.BRUSH;
            default -> dev.apoc.companion.bond.Together.Pose.PARADE;
        } : switch (i % 3) {
            case 0 -> dev.apoc.companion.bond.Together.Pose.CHEEK;
            case 1 -> dev.apoc.companion.bond.Together.Pose.CUP;
            default -> dev.apoc.companion.bond.Together.Pose.NEST;
        };
        boolean first = stage < count;
        int step = ticks - (stage == 0 ? 89 : 0);
        if (step == 1) {
            MC.options.hideGui = !first;
            if (stage == count) {
                onServer(p -> {
                    p.setGameMode(GameType.SPECTATOR);
                    p.teleportTo(p.serverLevel(), gifts ? .02 : .5, GROUND - .47, tender ? -2.2 : gifts ? -1.98 : -1.65, 0, tender ? 12 : 5);
                });
                guide = new net.minecraft.client.player.RemotePlayer(MC.level,
                        new com.mojang.authlib.GameProfile(java.util.UUID.fromString("ce5a107b-5892-4e5f-9af8-19fa4b443120"), "Guide"));
                guide.setId(-803);
                guide.setNoGravity(true);
                MC.level.addEntity(guide);
            }
            if (guest != null) guest.discard();
            guest = ApocCompanion.COMPANION.get().create(MC.level);
            guest.setId(-900-stage);
            guest.setOwnerUUID(first ? MC.player.getUUID() : guide.getUUID());
            guest.setCharacter(ApocCompanion.id(role));
            guest.setNoGravity(true);
            guest.setOnGround(true);
            guest.setTogether(pose);
            guest.forceFace(dev.apoc.companion.bond.Closeness.of(role).pleased);
            guest.setReaction(dev.apoc.companion.bond.Together.stamp(MC.level.getGameTime() - (visits ? 14 : 8),
                    pose, dev.apoc.companion.bond.Closeness.Reply.PLAYFUL) | (visits && i % 5 == 3 ? 256 : 0));
            if (gifts) guest.setReaction(dev.apoc.companion.bond.Together.stamp(MC.level.getGameTime(),
                    dev.apoc.companion.bond.Together.Pose.NONE, dev.apoc.companion.bond.Closeness.Reply.TOKEN));
            MC.level.addEntity(guest);
        }
        if (first) {
            MC.player.setYRot(0);
            MC.player.setXRot(tender ? i % 3 == 2 ? 41 : 26 : gifts ? 26 : visits ? i % 5 == 4 ? 24 : 34 : i % 3 == 2 ? 37 : 33);
        } else {
            float yaw = tender ? i % 3 == 0 ? -20 : 105 : gifts ? 99 : visits ? i % 5 == 0 ? 164 : i % 5 == 1 ? 134 : 103 : i % 3 == 2 ? 134 : i % 3 == 1 ? 110 : 62;
            guide.moveTo(.5, GROUND, .5, yaw, 0);
            guide.yBodyRotO = guide.yBodyRot = guide.yHeadRotO = guide.yHeadRot = yaw;
        }
        var owner = first ? MC.player : guide;
        guest.moveTo(pose.spot(owner.position(), owner.yBodyRot));
        if (tender) {
            if (step == 21 || step == 33) Screenshot.grab(MC.gameDirectory,
                    "tender_" + role + (first ? "_first_" : "_side_") + pose.name().toLowerCase(java.util.Locale.ROOT) + "_" + step + ".png",
                    MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
            if (first && i % 3 == 0) {
                if (step == 34) {
                    MC.options.hideGui = true;
                    MC.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                }
                if (step == 43) Screenshot.grab(MC.gameDirectory, "tender_" + role + "_f5.png",
                        MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
                if (step < 45) return;
                MC.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            }
            if (step >= 34) next(stage + 1);
            return;
        }
        if (gifts) {
            if (first) MC.player.setYRot(-20);
            MC.options.hideGui = true;
            if (step == 14) Screenshot.grab(MC.gameDirectory, "gift_" + role + (first ? "_first.png" : "_side.png"),
                    MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
            if (step >= 24) next(stage + 1);
            return;
        }
        if (visits && step == 14 && pose == dev.apoc.companion.bond.Together.Pose.BRUSH) wetSample(guest);
        if (visits ? step == 12 || step == 21 : step == 23 || step == 34) {
            String file = (visits ? i % 5 == 3 ? "tailcare_" : "visit_" : "pairing_") + role + (first ? "_first_" : "_side_")
                    + pose.name().toLowerCase(java.util.Locale.ROOT) + "_" + step + ".png";
            Screenshot.grab(MC.gameDirectory, file, MC.getMainRenderTarget(), m -> LOG.info("{}", m.getString()));
        }
        if (step >= (visits ? 22 : 35)) next(stage + 1);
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

    /**
     * {@code -PcompanionScenes=shop}, with {@code -PcompanionWith=apoc-trade,apoc-medical,apoc-raid,apoc-guns,apoc-facility,apoc-optics}
     * (her shop, and the mods her goods are of): 千两 at her post in 千両屋; her screen with its two buttons; her shop opened
     * by its "trade" at tier one, its intel at tier one (most of it greyed for her trust) and at tier four; at tier four with
     * her rare lines in stock, armour and night sights; and selling her loot. Her shelf, priced, goes to the log first
     * ({@link ShopScenes}).
     */
    private static void setUpShop(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ShopScenes.stall(level, net.minecraft.core.BlockPos.containing(0, GROUND, 0));
        ShopScenes.audit(player);
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        if (her == null) return;
        her.moveTo(2.5, GROUND + 0.75, 4.5, 90, 0);
        her.setYHeadRot(90);
        her.setYBodyRot(90);
        her.openShop(net.minecraft.core.BlockPos.containing(her.position()));
        level.addFreshEntity(her);
        int id = her.getId();
        java.util.function.Consumer<ServerPlayer> ask = p -> {
            if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) c.interact(p, InteractionHand.MAIN_HAND);
        };
        java.util.function.Consumer<ServerPlayer> shop = p -> {
            if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) ShopScenes.trade(p, c);
        };
        double x = 0.5, y = GROUND + 1.62, z = 4.5;
        // First, for the camera to settle (the first shot's does not always take).
        SHOTS.add(new Shot("shop_warm_up", x, y, z, -90, 10, p -> {}));
        SHOTS.add(new Shot("shop_screen", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 5000, 0, false);
            ask.accept(p);
        }));
        SHOTS.add(new Shot("shop_tier1", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 5000, 0, false);
            ask.accept(p);
        }, () -> {
            if (MC.player != null && MC.gameMode != null) MC.gameMode.handleInventoryButtonClick(MC.player.containerMenu.containerId, dev.apoc.companion.recruit.RecruitMenu.TRADE);
        }));
        SHOTS.add(new Shot("shop_tier1_intel", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 5000, 0, false);
            shop.accept(p);
        }, () -> {
            ShopScenes.tab(4);
            MC.tell(() -> ShopScenes.row(1));
        }));
        SHOTS.add(new Shot("shop_tier4_intel", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 20000, 12000, true);
            shop.accept(p);
        }, () -> {
            ShopScenes.tab(4);
            MC.tell(() -> ShopScenes.row(7));
        }));
        SHOTS.add(new Shot("shop_tier4_ammo", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 20000, 12000, true);
            shop.accept(p);
        }, () -> {
            ShopScenes.tab(6);
            MC.tell(() -> ShopScenes.row(4));
        }));
        SHOTS.add(new Shot("shop_tier4_rare_armour", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 20000, 12000, true);
            shop.accept(p);
        }, () -> {
            ShopScenes.tab(8);
            MC.tell(() -> ShopScenes.row(0));
        }));
        SHOTS.add(new Shot("shop_tier4_rare_sights", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 20000, 12000, true);
            shop.accept(p);
        }, () -> {
            ShopScenes.tab(9);
            MC.tell(() -> ShopScenes.row(1));
        }));
        SHOTS.add(new Shot("shop_sell", x, y, z, -90, 10, p -> {
            ShopScenes.customer(p, 500, 0, false);
            ShopScenes.loot(p);
            shop.accept(p);
        }, () -> {
            MC.getToasts().clear();
            ShopScenes.tab(8);
            MC.tell(() -> {
                ShopScenes.pick(9);
                ShopScenes.pick(10);
                ShopScenes.pick(11);
            });
        }));
    }

    /**
     * {@code -PcompanionScenes=ask} (with {@code -PcompanionWith=apoc-ark}, aboard about the arrivals point; without, about
     * the field's middle): those who join when asked stand where they wait ({@link dev.apoc.companion.recruit.Candidates}),
     * seen from above and each from in front; 琴葉's screen when the player talks to her; asked along (its button), she
     * changes into her field clothes and says so; the other two asked too, the three of them by the player.
     */
    private static void setUpAsk(ServerPlayer player) {
        MinecraftServer server = player.server;
        java.util.Optional<net.minecraft.core.GlobalPos> ark = dev.apoc.lib.service.ArkQuery.get().returnPoint(server, dev.apoc.lib.service.ArkQuery.Return.EXTRACTED);
        ServerLevel level = ark.map(a -> server.getLevel(a.dimension())).orElse(player.serverLevel());
        if (level == null) level = player.serverLevel();
        net.minecraft.core.BlockPos at = ark.map(net.minecraft.core.GlobalPos::pos).orElse(net.minecraft.core.BlockPos.containing(0.5, GROUND, 0.5));
        LOG.info("apoc-companion scenes: those who join when asked stand about {} in {}", at, level.dimension().location());
        if (level != player.serverLevel()) {
            // Aboard as a player is taken: with a permit the ark lets in (lib's TravelPermit), else its gate turns him back.
            dev.apoc.lib.attach.TravelPermit.grant(player, level.dimension(), 40, ApocCompanion.id("scenes"));
            player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        }
        double ax = at.getX() + 0.5, ay = at.getY(), az = at.getZ() + 0.5;
        SHOTS.add(new Shot("ask_wait", ax, ay + 1.62, az, 0, 0, p -> {}));
        SHOTS.add(new Shot("ask_top", ax, ay + 12, az, 0, 90, p -> {
            dev.apoc.companion.recruit.Candidates.stand(p.serverLevel(), at);
            for (CompanionEntity c : p.serverLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(at).inflate(24), CompanionEntity::candidate)) {
                LOG.info("apoc-companion scenes: {} stands at {} in {}", c.character(), c.blockPosition(), p.serverLevel().dimension().location());
            }
        }));
        for (String who : List.of("kotoba", "nekoyashiki", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui")) {
            SHOTS.add(new Shot("ask_" + who, ax, ay + 1.62, az, 0, 0, p -> facing(p, at, who, OFF, EYE)));
        }
        SHOTS.add(new Shot("ask_screen", ax, ay + 1.62, az, 0, 0, p -> {
            CompanionEntity c = facing(p, at, "kotoba", 2.6, 1.62);
            if (c != null) c.interact(p, InteractionHand.MAIN_HAND);
        }));
        // Asked along as the screen's button does: she joins, changes into her field clothes and says so.
        SHOTS.add(new Shot("ask_joined", ax, ay + 1.62, az, 0, 0, p -> {
            CompanionEntity c = facing(p, at, "kotoba", 3.5, 1.62);
            if (c != null) c.interact(p, InteractionHand.MAIN_HAND);
        }, () -> {
            if (MC.player != null && MC.gameMode != null && MC.player.containerMenu instanceof dev.apoc.companion.recruit.RecruitMenu m && m.ask()) {
                MC.gameMode.handleInventoryButtonClick(m.containerId, dev.apoc.companion.recruit.RecruitMenu.JOIN);
            }
        }));
        SHOTS.add(new Shot("ask_all", ax, ay + 1.62, az, 0, 30, p -> {
            for (CompanionEntity c : p.serverLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(at).inflate(24),
                    c -> c.candidate() && c.getOwnerUUID() == null)) {
                LOG.info("apoc-companion scenes: asked {} along: {}", c.character(), dev.apoc.companion.recruit.Recruiting.enlist(p, c));
            }
        }));
        SHOTS.add(new Shot("ask_all_view", ax, ay + 1.62, az, 0, 0, p -> {
            List<CompanionEntity> his = p.serverLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(at).inflate(24),
                    c -> p.getUUID().equals(c.getOwnerUUID()));
            if (his.isEmpty()) return;
            net.minecraft.world.phys.Vec3 mid = net.minecraft.world.phys.Vec3.ZERO;
            for (CompanionEntity c : his) mid = mid.add(c.position());
            mid = mid.scale(1.0 / his.size());
            // From where players come aboard, looking at them: room for the camera in a hall as on a field.
            net.minecraft.world.phys.Vec3 eye = net.minecraft.world.phys.Vec3.atBottomCenterOf(at).add(0, 1.62, 0);
            float yaw = (float) (Math.atan2(mid.z - eye.z, mid.x - eye.x) * 180 / Math.PI) - 90;
            p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, yaw, 12);
            for (CompanionEntity c : his) LOG.info("apoc-companion scenes: {} is his, in her {} clothes, {} blocks from him", c.character(), c.outfit().serialName(),
                    String.format("%.1f", c.distanceTo(p)));
        }));
    }

    /** Puts the camera {@code off} blocks in front of {@code who} (standing about {@code at}), at {@code eye} over her feet, looking at her; her, or null. */
    private static @org.jetbrains.annotations.Nullable CompanionEntity facing(ServerPlayer p, net.minecraft.core.BlockPos at, String who, double off, double eye) {
        for (CompanionEntity c : p.serverLevel().getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(at).inflate(24),
                c -> c.character().getPath().equals(who))) {
            net.minecraft.world.phys.Vec3 look = net.minecraft.world.phys.Vec3.directionFromRotation(0, c.yBodyRot);
            net.minecraft.world.phys.Vec3 cam = c.position().add(look.scale(off)).add(0, eye, 0);
            p.teleportTo(p.serverLevel(), cam.x, cam.y - p.getEyeHeight(), cam.z, c.yBodyRot + 180, eye > 1.2 ? 10 : 0);
            return c;
        }
        return null;
    }

    /**
     * {@code -PcompanionScenes=recruit} (with {@code -PcompanionWith=apoc-guns,apoc-trade}, for her MP5 and a wallet): 千两
     * keeping shop and her screen to take her on, the player with 45,000 to pay; then taken on, she runs after him from
     * across the field in her field clothes and her kit's daypack, and stands by him. Beside, a companion in her trader's
     * clothes with a helmet and chestplate on, none of it drawn.
     */
    private static void setUpRecruit(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        dev.apoc.lib.service.Wallet.get().deposit(player.getUUID(), 45000, ApocCompanion.id("scenes"));
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        if (her == null) return;
        her.moveTo(0.5, GROUND, 3.5, 180, 0);
        her.setYHeadRot(180);
        her.setYBodyRot(180);
        her.openShop(net.minecraft.core.BlockPos.containing(her.position()));
        level.addFreshEntity(her);
        CompanionEntity dressed = ApocCompanion.COMPANION.get().create(level);
        if (dressed != null) {
            dressed.moveTo(-5.5, GROUND, 3.5, 180, 0);
            dressed.setYHeadRot(180);
            dressed.setYBodyRot(180);
            dressed.setNoAi(true);
            dressed.setOutfit(Outfit.SHOP);
            dressed.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
            dressed.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
            level.addFreshEntity(dressed);
        }
        int id = her.getId();
        // First (the first shot's camera does not always take): her at her stall, from in front.
        SHOTS.add(new Shot("recruit_shop", 0.5, GROUND + EYE, 3.5 - OFF, 0, 0, p -> {}));
        SHOTS.add(new Shot("recruit_screen", 0.5, GROUND + 1.62, 0.3, 0, 12, p -> {
            if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) c.interact(p, InteractionHand.MAIN_HAND);
        }));
        SHOTS.add(new Shot("recruit_shop_look", -5.5, GROUND + EYE, 3.5 - OFF, 0, 0, p -> {}));
        // Taken on (as the hire button does once paid), she is put 22 blocks off: she runs to catch up.
        SHOTS.add(new Shot("follow_run", 0.5, GROUND + 1.62, 0.5, 0, 6, p -> {
            if (!(p.serverLevel().getEntity(id) instanceof CompanionEntity c)) return;
            dev.apoc.companion.recruit.Recruiting.join(c, p.getUUID());
            c.moveTo(0.5, GROUND, 22.5, 180, 0);
        }));
        SHOTS.add(new Shot("follow_near", 0.5, GROUND + 1.62, 0.5, 0, 10, p -> {}));
        SHOTS.add(new Shot("follow_side", 4.5, GROUND + 1.1, 2.5, 90, 5, p -> LOG.info("apoc-companion scenes: she is {} blocks from the player, outfit {}",
                p.serverLevel().getEntity(id) == null ? -1 : p.serverLevel().getEntity(id).distanceTo(p), her.outfit())));
        // One of the infected (unhurt by her rounds) 14 blocks off: she shoots it from where she stands, and reloads from
        // her pack. The log says what she had and has: what she fired and what is left in her gun and pack add up.
        SHOTS.add(new Shot("follow_fight", 0.5, GROUND + 1.62, 0.5, 0, 6, p -> {
            p.serverLevel().getServer().setDifficulty(Difficulty.EASY, true); // the infected are monsters: not in peace
            var shambler = dev.apoc.mobs.entity.InfectedTypes.SHAMBLER.get().create(p.serverLevel());
            if (shambler != null) {
                shambler.moveTo(0.5, GROUND, 14.5, 180, 0);
                shambler.setNoAi(true);
                shambler.setInvulnerable(true);
                shambler.setPersistenceRequired();
                p.serverLevel().addFreshEntity(shambler);
            }
            if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) logRounds("before", c);
        }));
        SHOTS.add(new Shot("follow_fight_after", 3.5, GROUND + 1.62, -1.5, 30, 12, p -> {}));
        SHOTS.add(new Shot("follow_fight_log", 3.5, GROUND + 1.62, -1.5, 30, 12, p -> {
            if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) logRounds("after", c);
        }));
    }

    /**
     * {@code -PcompanionScenes=ragdoll}, with {@code -PcompanionWith=apoc-medical} (without it, what her clients are told of
     * her being down but awake does not reach them, so that part shows nothing): her ragdoll (the companion spec, section
     * 12). Five rows 128 blocks apart, far beyond a ragdoll's range, so each row has this client's ragdolls to itself: flat
     * ground, a step down behind her, a slope down behind her, a half-slab drop to her right, a chest behind her left. In
     * each, both outfits hit from the front, back, left and right (as hard as 2.3, the lead's usual) and knocked out cold;
     * each shot from the side and from above once still, and one with F3+B. Then two down but awake (her tail on its own),
     * and two coming to (from the ragdoll into {@code act_get_up}, her tail back after).
     */
    private static void setUpRagdoll(ServerPlayer player) {
        String[] grounds = {"flat", "step", "slope", "slab", "box"}, from = {"front", "back", "left", "right"};
        Vec3[] pushes = {new Vec3(0, 0, 1), new Vec3(0, 0, -1), new Vec3(1, 0, 0), new Vec3(-1, 0, 0)};
        // First, nothing: the first shot's work on the server does not always take (the player may not be there yet).
        SHOTS.add(new Shot("ragdoll_ready", 0, GROUND + 6, 16, 180, 22, p -> {}, () -> {}, 40));
        for (int r = 0; r < grounds.length; r++) {
            int row = r;
            double rowX = r * 128;
            List<Vec3> feet = new ArrayList<>();
            for (int j = 0; j < 8; j++) {
                int bx = (int) Math.floor(rowX + (j - 3.5) * 5);
                feet.add(switch (row) {
                    case 1 -> new Vec3(bx + 0.5, GROUND + 1, 0.6875);
                    case 2 -> new Vec3(bx + 0.5, GROUND + 2, 0.5);
                    case 3 -> new Vec3(bx + 0.75, GROUND + 1, 0.5);
                    case 4 -> new Vec3(bx + 0.0625, GROUND, 0.75);
                    default -> new Vec3(bx + 0.5, GROUND, 0.5);
                });
            }
            List<Integer> ids = new ArrayList<>();
            SHOTS.add(new Shot("ragdoll_" + grounds[r] + "_row", rowX, GROUND + 6, 16, 180, 22, p -> {
                ServerLevel level = p.serverLevel();
                for (int j = 0; j < 8; j++) {
                    Vec3 at = feet.get(j);
                    ground(level, row, BlockPos.containing(at.x, GROUND, at.z));
                    CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
                    if (c == null) continue;
                    c.moveTo(at.x, at.y, at.z, 180, 0);
                    c.setYHeadRot(180);
                    c.setYBodyRot(180);
                    c.setNoAi(true);
                    c.setOutfit(j < 4 ? Outfit.FIELD : Outfit.SHOP);
                    level.addFreshEntity(c);
                    ids.add(c.getId());
                }
            }, () -> {
                MC.getEntityRenderDispatcher().setRenderHitBoxes(false);
                onServer(p -> {
                    for (int j = 0; j < ids.size(); j++) {
                        if (p.serverLevel().getEntity(ids.get(j)) instanceof CompanionEntity c) knockOut(c, pushes[j % 4], 2.3F);
                    }
                });
            }, 240));
            for (int j = 0; j < 8; j++) {
                Vec3 at = feet.get(j);
                String name = "ragdoll_" + grounds[r] + "_" + (j < 4 ? "field" : "shop") + "_" + from[j % 4];
                // The first, after the row has settled, says how many ragdolls run here and how many sleep.
                Runnable count = j > 0 ? () -> {} : () -> {
                    int asleep = 0, limp = 0;
                    for (int id : ids) {
                        if (MC.level != null && MC.level.getEntity(id) instanceof CompanionEntity c) {
                            if (dev.apoc.companion.client.ragdoll.Ragdolls.limp(c)) limp++;
                            if (dev.apoc.companion.client.ragdoll.Ragdolls.asleep(c)) asleep++;
                        }
                    }
                    LOG.info("apoc-companion scenes: ragdoll row {}: {} ragdolls running, {} of {} here limp, {} asleep", grounds[row],
                            dev.apoc.companion.client.ragdoll.Ragdolls.running(), limp, ids.size(), asleep);
                };
                SHOTS.add(new Shot(name + "_side", at.x + 2.3, at.y + 0.6, at.z, 90, 14, p -> {}, count, j == 0 ? 21 : 12));
                SHOTS.add(new Shot(name + "_top", at.x, at.y + 3.2, at.z, 180, 90, p -> {}, () -> {}, 12));
            }
            if (row == 2) {
                // The row's last: its first with F3+B (the next row's knock-out turns it off again).
                Vec3 at = feet.get(0);
                SHOTS.add(new Shot("ragdoll_" + grounds[r] + "_field_front_debug", at.x + 2.3, at.y + 0.9, at.z + 0.8, 70, 25, p -> {},
                        () -> MC.getEntityRenderDispatcher().setRenderHitBoxes(true), 24));
            }
        }

        // Down but awake: her body plays downed, her tail moves on its own. Side by side along z, seen from her tail's side
        // (west) as it goes, then from above, and with F3+B.
        double tx = 5 * 128 + 0.5;
        List<Integer> tail = new ArrayList<>();
        Runnable report = () -> {
            for (int id : tail) {
                if (MC.level != null && MC.level.getEntity(id) instanceof CompanionEntity c) {
                    LOG.info("apoc-companion scenes: down but awake {}: down {}, limp {}, her tail on its own {}", c.outfit().serialName(), c.downed(), c.limp(),
                            dev.apoc.companion.client.ragdoll.Ragdolls.tailOnly(c));
                }
            }
        };
        SHOTS.add(new Shot("ragdoll_tail_0", tx - 3, GROUND + 0.8, 2.5, -90, 12, p -> {
            for (int k = 0; k < 2; k++) tail.add(stand(p.serverLevel(), new Vec3(tx, GROUND, 0.5 + 4 * k), k == 0 ? Outfit.FIELD : Outfit.SHOP));
        }, () -> {
            MC.getEntityRenderDispatcher().setRenderHitBoxes(false);
            onServer(p -> {
                for (int id : tail) if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) medical(c, "down");
            });
        }, 22));
        SHOTS.add(new Shot("ragdoll_tail_1", tx - 3, GROUND + 0.8, 2.5, -90, 12, p -> {}, () -> {}, 4));
        SHOTS.add(new Shot("ragdoll_tail_2", tx - 3, GROUND + 0.8, 2.5, -90, 12, p -> {}, () -> {}, 6));
        SHOTS.add(new Shot("ragdoll_tail_3", tx - 3, GROUND + 0.8, 2.5, -90, 12, p -> {}, report, 24));
        SHOTS.add(new Shot("ragdoll_tail_top", tx, GROUND + 3.6, 2.5, 180, 90, p -> {}, () -> {}, 12));
        SHOTS.add(new Shot("ragdoll_tail_debug", tx, GROUND + 3.6, 2.5, 180, 90, p -> {},
                () -> MC.getEntityRenderDispatcher().setRenderHitBoxes(true), 24));

        // Coming to: knocked out from the front, still; then woken: from the ragdoll into act_get_up over 0.4 s, her tail back after.
        double gx = 5 * 128 + 12.5;
        List<Integer> rise = new ArrayList<>();
        SHOTS.add(new Shot("ragdoll_getup_0_lying", gx + 3.2, GROUND + 0.8, 2.5, 90, 10, p -> {
            for (int k = 0; k < 2; k++) rise.add(stand(p.serverLevel(), new Vec3(gx, GROUND, 0.5 + 4 * k), k == 0 ? Outfit.FIELD : Outfit.SHOP));
        }, () -> {
            MC.getEntityRenderDispatcher().setRenderHitBoxes(false);
            onServer(p -> {
                for (int id : rise) if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) knockOut(c, pushes[0], 2.3F);
            });
        }, 200));
        SHOTS.add(new Shot("ragdoll_getup_1_0.2s", gx + 3.2, GROUND + 0.8, 2.5, 90, 10, p -> {
            for (int id : rise) if (p.serverLevel().getEntity(id) instanceof CompanionEntity c) medical(c, "wake");
        }, () -> {}, 5));
        SHOTS.add(new Shot("ragdoll_getup_2_0.4s", gx + 3.2, GROUND + 0.8, 2.5, 90, 10, p -> {}, () -> {}, 4));
        SHOTS.add(new Shot("ragdoll_getup_3_1s", gx + 3.2, GROUND + 0.8, 2.5, 90, 10, p -> {}, () -> {}, 12));
        SHOTS.add(new Shot("ragdoll_getup_4_3s", gx + 3.2, GROUND + 0.8, 2.5, 90, 10, p -> {}, () -> {}, 40));
    }

    /**
     * {@code -PcompanionScenes=faces}: each of her faces (the companion spec, 表情) in each outfit, held (and no blinking),
     * from the front close up and from five blocks off; for the contact sheets
     * ({@code tools/art/apoc_art/companion_faces.py --sheet}).
     */
    private static void setUpFaces(ServerPlayer player) {
        dev.apoc.companion.client.render.CompanionRenderer.blinks = false;
        Outfit[] outfits = {Outfit.FIELD, Outfit.SHOP};
        dev.apoc.companion.face.Face[] faces = dev.apoc.companion.face.Face.values();
        // The middle of her face over her feet, in blocks (the trader's head is bigger); the close-up: its camera's height,
        // a little higher (to have the marks over her head in), and how far off it stands.
        double[] face = {1.14, 1.25}, nearY = {1.26, 1.40}, near = {0.65, 0.70};
        // Two rows facing away from each other (field to the north, shop to the south), so neither is behind the other's shots.
        double[] rowZ = {0.5, -23.5};
        float[] facing = {180, 0};
        SHOTS.add(new Shot("face_ready", 0, GROUND + 8, -11.5, 0, 30, p -> {
            for (int o = 0; o < outfits.length; o++) {
                for (int i = 0; i < faces.length; i++) {
                    CompanionEntity c = ApocCompanion.COMPANION.get().create(p.serverLevel());
                    if (c == null) continue;
                    c.moveTo(i * 4 + 0.5, GROUND, rowZ[o], facing[o], 0);
                    c.setYHeadRot(facing[o]);
                    c.setYBodyRot(facing[o]);
                    c.setNoAi(true);
                    c.setOutfit(outfits[o]);
                    p.serverLevel().addFreshEntity(c);
                    c.forceFace(faces[i]);
                }
            }
            // Under a helmet: the faces with brows over her fringe, and the marks.
            for (int k = 0; k < HELMETED.length; k++) {
                CompanionEntity c = ApocCompanion.COMPANION.get().create(p.serverLevel());
                if (c == null) continue;
                c.moveTo(80 + k * 4 + 0.5, GROUND, rowZ[0], facing[0], 0);
                c.setYHeadRot(facing[0]);
                c.setYBodyRot(facing[0]);
                c.setNoAi(true);
                c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
                p.serverLevel().addFreshEntity(c);
                c.forceFace(HELMETED[k]);
            }
        }, () -> {}, 60));
        for (int o = 0; o < outfits.length; o++) {
            // The camera on her front: north of the field row looking south, south of the shop row looking north.
            double toward = o == 0 ? -1 : 1;
            for (int i = 0; i < faces.length; i++) {
                double x = i * 4 + 0.5;
                String name = "face_" + outfits[o].serialName() + "_" + faces[i].name().toLowerCase(java.util.Locale.ROOT);
                SHOTS.add(new Shot(name + "_near", x, GROUND + nearY[o], rowZ[o] + toward * near[o], 180 - facing[o], 0, p -> {}, () -> {}, 16));
                SHOTS.add(new Shot(name + "_far", x, GROUND + face[o], rowZ[o] + toward * 5, 180 - facing[o], 0, p -> {}, () -> {}, 16));
            }
        }
        for (int k = 0; k < HELMETED.length; k++) {
            SHOTS.add(new Shot("face_helmet_" + HELMETED[k].name().toLowerCase(java.util.Locale.ROOT), 80 + k * 4 + 0.5, GROUND + nearY[0],
                    rowZ[0] - near[0] - 0.1, 0, 0, p -> {}, () -> {}, 16));
        }
    }

    /**
     * {@code -PcompanionScenes=sidearm} (with {@code -PcompanionWith=apoc-guns}: TaCZ's guns): 千两 with an empty AK in her
     * hands and a loaded Glock in her rig draws it as she does in a fight ({@code body.Holster#draw}: the Glock to her hand,
     * the AK to the Glock's slot, her draw clip of a pistol), caught halfway, from the front and from her front right; then up
     * and aiming it; then putting it away (her holster clip of a pistol), halfway. Three of her side by side, one for each angle
     * of a clip caught halfway.
     */
    private static void setUpSidearm(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Item gunItem = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("tacz:modern_kinetic_gun")).orElse(null);
        Item rig = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("apoc_gear:d3crm_rig")).orElse(null);
        if (gunItem == null || rig == null) {
            LOG.info("apoc-companion scenes: no TaCZ or no rig here, no sidearm shots");
            return;
        }
        double[] xs = {-SPACING, 0, SPACING};
        for (double x : xs) {
            CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
            if (c == null) continue;
            c.moveTo(x, GROUND, 0, 180, 0);
            c.setYHeadRot(180);
            c.setYBodyRot(180);
            c.setNoAi(true);
            c.setOutfit(Outfit.FIELD);
            c.setGun(Doing.Gun.HOLD);
            c.setItemSlot(EquipmentSlot.MAINHAND, taczGun(gunItem, "tacz:ak47", 0));
            Gear.of(c).set(GearSlot.RIG, new ItemStack(rig));
            dev.apoc.companion.Carried.put(c, taczGun(gunItem, "tacz:glock_17", 17));
            level.addFreshEntity(c);
            ROW.add(c.getId());
        }
        // Drawn on the server as the shot is set up; the picture a few ticks on has her clip of 10 ticks half done.
        java.util.function.IntFunction<Consumer<ServerPlayer>> draw = i -> p -> {
            if (!(p.serverLevel().getEntity(ROW.get(i)) instanceof CompanionEntity e)) return;
            boolean drew = e.body().holster().draw(p.serverLevel().getGameTime());
            LOG.info("apoc-companion scenes: she drew her sidearm: {}, now {}", drew, e.getMainHandItem());
        };
        // The three of them first, from further off (the first shot of a run has nothing in it till the world is drawn).
        SHOTS.add(new Shot("sidearm_ready", 0, GROUND + 1.6, -6, 0, 10, p -> {}));
        SHOTS.add(new Shot("sidearm_rifle_front", xs[0], GROUND + EYE, -OFF, 0, 0, p -> {}));
        SHOTS.add(new Shot("sidearm_draw_front", xs[0], GROUND + EYE, -OFF, 0, 0, draw.apply(0), () -> {}, 6));
        // From her front right, three quarters on.
        double q = OFF * 0.75;
        SHOTS.add(new Shot("sidearm_draw_quarter", xs[1] + q, GROUND + EYE, -q, 45, 0, draw.apply(1), () -> {}, 6));
        SHOTS.add(new Shot("sidearm_aim_front", xs[0], GROUND + EYE, -OFF, 0, 0, p -> {
            if (p.serverLevel().getEntity(ROW.get(0)) instanceof CompanionEntity e) e.setGun(Doing.Gun.AIM);
        }));
        SHOTS.add(new Shot("sidearm_aim_quarter", xs[1] + q, GROUND + EYE, -q, 45, 0, p -> {
            if (p.serverLevel().getEntity(ROW.get(1)) instanceof CompanionEntity e) e.setGun(Doing.Gun.AIM);
        }));
        SHOTS.add(new Shot("sidearm_holster_quarter", xs[2] + q, GROUND + EYE, -q, 45, 0, p -> {
            if (!(p.serverLevel().getEntity(ROW.get(2)) instanceof CompanionEntity e)) return;
            // On her pistol, putting it away: the Glock to her hand at once, then her holster clip of a pistol.
            e.body().holster().draw(p.serverLevel().getGameTime());
            e.act(dev.apoc.companion.brain.Sidearms.HOLSTER + "pistol", dev.apoc.companion.brain.Sidearms.PISTOL_TICKS);
        }, () -> {}, 6));
    }

    /** A TaCZ gun of {@code id} with {@code rounds} in it. */
    private static ItemStack taczGun(Item gunItem, String id, int rounds) {
        ItemStack gun = new ItemStack(gunItem);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, gun, t -> {
            t.putString("GunId", id);
            t.putInt("GunCurrentAmmoCount", rounds);
        });
        return gun;
    }

    /** The faces the faces scene shows under a helmet as well. */
    private static final dev.apoc.companion.face.Face[] HELMETED = {dev.apoc.companion.face.Face.ANGRY, dev.apoc.companion.face.Face.ALERT,
            dev.apoc.companion.face.Face.WORRIED};

    /**
     * {@code -PcompanionScenes=fixes} (with {@code -PcompanionWith=apoc-optics,apoc-guns} for the devices and the guns'
     * helmets): her equipment screen with what she carries in her rig and backpack, and with neither on; a night-vision
     * device mounted on each helmet that takes one, down and flipped up, from the front and the side, and with her head
     * turned and nodding; and backpacks and rigs on her field clothes, alone and together, from behind, the side and the
     * front, to see that a backpack hides none of her top.
     */
    private static void setUpFixes(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // Her screen: a helmet, a rig and a hiking pack, her rounds and medicine in them.
        CompanionEntity packed = dressed(level, -6, 6, Map.of(EquipmentSlot.HEAD, "minecraft:iron_helmet", EquipmentSlot.MAINHAND, "minecraft:crossbow",
                GearSlot.RIG, "apoc_gear:d3crm_rig", GearSlot.BACKPACK, "apoc_gear:hiking_pack"));
        CompanionEntity bare = dressed(level, 6, 6, Map.of(EquipmentSlot.MAINHAND, "minecraft:crossbow"));
        if (packed != null) {
            packed.setOwnerUUID(player.getUUID());
            for (String item : List.of("minecraft:arrow 64", "minecraft:arrow 64", "minecraft:arrow 20", "minecraft:bread 16", "minecraft:golden_apple 3",
                    "minecraft:potion 1", "minecraft:torch 32", "minecraft:arrow 40", "minecraft:cooked_beef 12", "minecraft:paper 5", "minecraft:string 9")) {
                String[] parts = item.split(" ");
                Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(parts[0]));
                dev.apoc.companion.Carried.put(packed, new ItemStack(it, Integer.parseInt(parts[1])));
            }
        }
        if (bare != null) bare.setOwnerUUID(player.getUUID());
        int packedId = packed == null ? -1 : packed.getId(), bareId = bare == null ? -1 : bare.getId();
        SHOTS.add(new Shot("fixes_ready", -6, GROUND + 1.62, 3.5, 0, 12, p -> {}));
        SHOTS.add(new Shot("pack_screen", -6, GROUND + 1.62, 3.8, 0, 12, p -> {
            p.getInventory().setItem(9, new ItemStack(net.minecraft.world.item.Items.ARROW, 32));
            p.getInventory().setItem(10, new ItemStack(net.minecraft.world.item.Items.BREAD, 8));
            if (p.serverLevel().getEntity(packedId) instanceof CompanionEntity c) c.interact(p, InteractionHand.MAIN_HAND);
        }));
        SHOTS.add(new Shot("pack_screen_empty", 6, GROUND + 1.62, 3.8, 0, 12, p -> {
            if (p.serverLevel().getEntity(bareId) instanceof CompanionEntity c) c.interact(p, InteractionHand.MAIN_HAND);
        }));

        // A device on each helmet that takes one (any helmet does): down, then flipped up.
        List<String> helmets = List.of("minecraft:iron_helmet", "minecraft:leather_helmet", "minecraft:turtle_helmet", "apoc_guns:6b47_helmet",
                "apoc_guns:steel_helmet", "apoc_guns:maska_helmet", "apoc_guns:press_helmet", "apoc_guns:tactical_cap");
        double start = -(helmets.size() - 1) * SPACING / 2;
        int[] first = {-1};
        for (int i = 0; i < helmets.size(); i++) {
            double x = start + i * SPACING;
            String helmet = helmets.get(i);
            CompanionEntity c = dressed(level, x, 0, Map.of(EquipmentSlot.HEAD, mount(helmet, "quad", true)));
            if (c == null) continue;
            int id = c.getId();
            if (first[0] < 0) first[0] = id;
            String name = helmet.substring(helmet.indexOf(':') + 1);
            SHOTS.add(new Shot("nvg_" + name + "_down_front", x, GROUND + 1.2, -1.6, 0, 5, p -> {}));
            SHOTS.add(new Shot("nvg_" + name + "_down_side", x + 1.6, GROUND + 1.2, 0, 90, 5, p -> {}));
            SHOTS.add(new Shot("nvg_" + name + "_up_front", x, GROUND + 1.2, -1.6, 0, 5, p -> {
                if (p.serverLevel().getEntity(id) instanceof CompanionEntity e) e.setItemSlot(EquipmentSlot.HEAD, stack(p.serverLevel(), mount(helmet, "quad", false)));
            }));
            SHOTS.add(new Shot("nvg_" + name + "_up_side", x + 1.6, GROUND + 1.2, 0, 90, 5, p -> {}));
        }
        // Her head turned and nodding: the device goes with it. Other devices, and one worn without a helmet.
        double x0 = start;
        int turnId = first[0];
        SHOTS.add(new Shot("nvg_turned_side", x0 + 1.6, GROUND + 1.2, 0, 90, 5, p -> {
            if (p.serverLevel().getEntity(turnId) instanceof CompanionEntity e) {
                e.setItemSlot(EquipmentSlot.HEAD, stack(p.serverLevel(), mount("minecraft:iron_helmet", "quad", true)));
                e.setYHeadRot(180 + 50);
                e.setXRot(25);
            }
        }));
        SHOTS.add(new Shot("nvg_turned_front", x0, GROUND + 1.2, -1.6, 0, 5, p -> {
            if (p.serverLevel().getEntity(turnId) instanceof CompanionEntity e) {
                e.setYHeadRot(180 - 40);
                e.setXRot(-30);
            }
        }));
        List<String> devices = List.of("old_monocular", "old_binocular", "new_binocular", "white_phosphor", "thermal", "headlamp");
        for (int i = 0; i < devices.size(); i++) {
            double x = start + i * SPACING;
            String device = devices.get(i);
            CompanionEntity c = dressed(level, x, -8, Map.of(EquipmentSlot.HEAD, mount("apoc_guns:6b47_helmet", device, true)));
            if (c == null) continue;
            SHOTS.add(new Shot("nvg_device_" + device, x + 0.6, GROUND + 1.3, -8 - 1.0, 30, 8, p -> {}));
        }
        CompanionEntity alone = dressed(level, start + devices.size() * SPACING, -8, Map.of(EquipmentSlot.HEAD, "apoc_optics:quad[apoc_optics:on=true]"));
        if (alone != null) SHOTS.add(new Shot("nvg_worn_alone", start + devices.size() * SPACING + 0.6, GROUND + 1.3, -9, 30, 8, p -> {}));

        // Backpacks and rigs on her field clothes: a backpack hides none of her top; a rig, only what pokes through it.
        List<Map<Object, String>> packs = List.of(
                Map.of(GearSlot.BACKPACK, "apoc_gear:daypack"),
                Map.of(GearSlot.BACKPACK, "apoc_gear:hiking_pack"),
                Map.of(GearSlot.RIG, "apoc_gear:d3crm_rig"),
                Map.of(GearSlot.RIG, "apoc_gear:smersh_rig"),
                Map.of(GearSlot.RIG, "apoc_gear:d3crm_rig", GearSlot.BACKPACK, "apoc_gear:hiking_pack"),
                Map.of(EquipmentSlot.CHEST, "minecraft:iron_chestplate", GearSlot.BACKPACK, "apoc_gear:hiking_pack"),
                Map.of());
        double packStart = -(packs.size() - 1) * SPACING / 2;
        for (int i = 0; i < packs.size(); i++) {
            double x = packStart + i * SPACING;
            if (dressed(level, x, -16, packs.get(i)) == null) continue;
            SHOTS.add(new Shot("pack_" + i + "_back", x, GROUND + EYE, -16 + OFF, 180, 0, p -> {}));
            SHOTS.add(new Shot("pack_" + i + "_side", x + OFF, GROUND + EYE, -16, 90, 0, p -> {}));
            SHOTS.add(new Shot("pack_" + i + "_front", x, GROUND + EYE, -16 - OFF, 0, 0, p -> {}));
        }
    }

    /** {@code helmet} (an item id) with {@code device} of apoc-optics mounted on it, down ({@code on}) or flipped up. */
    private static String mount(String helmet, String device, boolean on) {
        return helmet + "[apoc_optics:mounted={id:\"apoc_optics:" + device + "\",components:{\"apoc_optics:on\":" + on + "}}]";
    }

    /** The stack an item string ({@code id[components]}) names; empty if it names nothing here. */
    private static ItemStack stack(ServerLevel level, String text) {
        try {
            var read = new net.minecraft.commands.arguments.item.ItemParser(level.registryAccess()).parse(new com.mojang.brigadier.StringReader(text));
            return new ItemStack(read.item(), 1, read.components());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            LOG.info("apoc-companion scenes: no {} here ({})", text, e.getMessage());
            return ItemStack.EMPTY;
        }
    }

    /** One of her in her field clothes at {@code x, z}, facing north, standing still, wearing {@code what} (item strings by slot); added to {@link #ROW}. */
    private static @org.jetbrains.annotations.Nullable CompanionEntity dressed(ServerLevel level, double x, double z, Map<Object, String> what) {
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        if (c == null) return null;
        c.moveTo(x, GROUND, z, 180, 0);
        c.setYHeadRot(180);
        c.setYBodyRot(180);
        c.setNoAi(true);
        c.setOutfit(Outfit.FIELD);
        for (Map.Entry<Object, String> e : what.entrySet()) {
            ItemStack stack = stack(level, e.getValue());
            if (stack.isEmpty()) continue;
            if (e.getKey() instanceof EquipmentSlot slot) c.setItemSlot(slot, stack);
            else if (e.getKey() instanceof GearSlot slot) Gear.of(c).set(slot, stack);
        }
        level.addFreshEntity(c);
        ROW.add(c.getId());
        return c;
    }

    /** One of her standing still where put, facing north. */
    private static int stand(ServerLevel level, Vec3 at, Outfit outfit) {
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        if (c == null) return -1;
        c.moveTo(at.x, at.y, at.z, 180, 0);
        c.setYHeadRot(180);
        c.setYBodyRot(180);
        c.setNoAi(true);
        c.setOutfit(outfit);
        level.addFreshEntity(c);
        return c.getId();
    }

    /** The ground of a ragdoll row about a companion's block ({@code at}, at ground level): as the lead's five test grounds, in blocks. */
    private static void ground(ServerLevel level, int row, BlockPos at) {
        net.minecraft.world.level.block.state.BlockState stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        net.minecraft.world.level.block.state.BlockState slab = net.minecraft.world.level.block.Blocks.STONE_SLAB.defaultBlockState();
        switch (row) {
            case 1 -> {
                // A step down behind her (south), a third of a block back: a half step, then the ground a block down.
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -4; dz <= 0; dz++) level.setBlockAndUpdate(at.offset(dx, 0, dz), stone);
                    level.setBlockAndUpdate(at.offset(dx, 0, 1), slab);
                }
            }
            case 2 -> {
                // A slope down behind her, half a block each block (as the lead's, in coarser steps).
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -3; dz <= 4; dz++) {
                        double h = 2 - 0.5 * dz;
                        int full = (int) Math.floor(h);
                        for (int y = 0; y < full; y++) level.setBlockAndUpdate(at.offset(dx, y, dz), stone);
                        if (h - full > 0.25) level.setBlockAndUpdate(at.offset(dx, full, dz), slab);
                    }
                }
            }
            case 3 -> {
                // A half-block drop to her right (east), a quarter block off.
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dx = -1; dx <= 0; dx++) level.setBlockAndUpdate(at.offset(dx, 0, dz), stone);
                    level.setBlockAndUpdate(at.offset(1, 0, dz), slab);
                }
            }
            case 4 -> level.setBlockAndUpdate(at.offset(-1, 0, 1), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            default -> {}
        }
    }

    /** Hit from where {@code push} comes from, as hard as {@code power}, and knocked out cold. */
    private static void knockOut(CompanionEntity c, Vec3 push, float power) {
        var type = c.level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.GENERIC);
        c.hurt(new net.minecraft.world.damagesource.DamageSource(type, c.position().subtract(push.scale(2))), power);
        medical(c, "out");
    }

    /**
     * Out cold ({@code out}), come to ({@code wake}) or down but awake ({@code down}), by apoc-medical's own calls when it is
     * here; else, out cold and come to, by its stand-in.
     */
    private static void medical(CompanionEntity c, String what) {
        try {
            Class<?> downed = Class.forName("dev.apoc.medical.downed.Downed"), bodies = Class.forName("dev.apoc.medical.body.Bodies"),
                    body = Class.forName("dev.apoc.medical.body.Body");
            Object b = bodies.getMethod("of", net.minecraft.world.entity.LivingEntity.class).invoke(null, c);
            switch (what) {
                case "out" -> downed.getMethod("faint", net.minecraft.world.entity.LivingEntity.class, body, int.class).invoke(null, c, b, 20 * 600);
                case "wake" -> downed.getMethod("wake", net.minecraft.world.entity.LivingEntity.class, body).invoke(null, c, b);
                default -> {
                    downed.getMethod("enter", net.minecraft.world.entity.LivingEntity.class, body, net.minecraft.world.damagesource.DamageSource.class,
                            boolean.class).invoke(null, c, b, c.damageSources().generic(), false);
                    bodies.getMethod("apply", net.minecraft.world.entity.LivingEntity.class, body).invoke(null, c, b);
                }
            }
        } catch (ClassNotFoundException e) {
            if (!what.equals("down")) dev.apoc.companion.gametest.TestMedical.out(c, what.equals("out"));
        } catch (ReflectiveOperationException e) {
            LOG.info("apoc-companion scenes: medical {} failed ({})", what, e.toString());
        }
    }

    /** What she has fired, her gun's own data (its rounds), and the rounds in what she carries. */
    private static void logRounds(String when, CompanionEntity c) {
        var gun = c.firearm();
        ItemStack round = gun == null ? ItemStack.EMPTY : gun.ammo(c, 1).stream().findFirst().orElse(ItemStack.EMPTY);
        LOG.info("apoc-companion scenes: {}: fired {}, reloaded {} times, gun {}, {} rounds carried, said {}", when, c.shots(), c.reloads(),
                c.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_DATA), round.isEmpty() ? -1 : dev.apoc.companion.Carried.count(c, round), c.lastLine());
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

    static void createWorld() {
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
