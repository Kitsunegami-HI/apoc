package dev.apoc.companion.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the squad brain photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=brain}). A captain (a stand-in player the server moves) walks with his companions: a wedge on open
 * ground, a file down a corridor, close behind him in a room under a glass roof; halted, each watching her side at 3
 * seconds, a crouched ring at 8, and at 30 under a shelter one on watch and the rest at rest; last, the player's own
 * companion answering his orders as subtitles, aloud and (holding fire) quietly. The camera is the player, a spectator in
 * the captain's squad until the subtitles. Pictures go to {@code screenshots/apoc-companion_brain_<shot>.png}; the client
 * quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class BrainScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "brain".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /**
     * A picture: what is set up on the server, where the camera stands and looks from the start, how long after the set up
     * it is taken (ticks), whether the screen's GUI shows, and the player's game mode.
     */
    private record Shot(String name, Consumer<ServerPlayer> setUp, Vec3 eye, Vec3 look, int after, boolean gui, GameType mode) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    /** The captain the server walks now, which way, how far a tick, and for how many ticks more. */
    private static @Nullable ServerPlayer walking;
    private static Vec3 way = Vec3.ZERO;
    private static double pace;
    private static int steps;
    private static @Nullable PlayerTeam team;

    private BrainScenes() {}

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
                onServer(BrainScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                Vec3 d = shot.look().subtract(shot.eye());
                float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
                if (ticks == 1) {
                    MC.options.hideGui = !shot.gui();
                    onServer(p -> {
                        p.setGameMode(shot.mode());
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        shot.setUp().accept(p);
                    });
                }
                if (ticks == 1 || ticks == 10) onServer(p -> p.teleportTo(p.serverLevel(), shot.eye().x, shot.eye().y - p.getEyeHeight(), shot.eye().z, yaw, pitch));
                if (ticks == 18) {
                    MC.player.setYRot(yaw);
                    MC.player.setXRot(pitch);
                    MC.player.yRotO = yaw;
                    MC.player.xRotO = pitch;
                }
                if (ticks < (stage == 0 ? Math.max(100, shot.after()) : shot.after())) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_brain_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("brain scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    /** What the server is to do a number of ticks from now. */
    private static final List<Object[]> LATER = new ArrayList<>();

    private static void later(int ticks, Runnable task) {
        LATER.add(new Object[] {ticks, task});
    }

    /** The server walks the captain, a step a tick, and does what it was to do later. */
    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        for (Object[] l : List.copyOf(LATER)) {
            int left = (Integer) l[0] - 1;
            l[0] = left;
            if (left <= 0) {
                LATER.remove(l);
                ((Runnable) l[1]).run();
            }
        }
        if (walking == null || steps <= 0) return;
        steps--;
        float yaw = Formation.yaw(way);
        walking.teleportTo(walking.getX() + way.x * pace, walking.getY(), walking.getZ() + way.z * pace);
        walking.setYRot(yaw);
        walking.setYHeadRot(yaw);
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

    private static Vec3 at(double x, double y, double z) {
        return new Vec3(x, GROUND + y, z);
    }

    // --- the set ups

    /** A stand-in captain at {@code x, z} facing {@code yaw}, in the player's team (so the player hears the squad). */
    private static ServerPlayer captain(ServerPlayer player, double x, double z, float yaw) {
        MinecraftServer server = player.server;
        UUID id = UUID.randomUUID();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Captain"), false);
        ServerPlayer captain = new ServerPlayer(server, player.serverLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, captain, cookie);
        captain.teleportTo(player.serverLevel(), x, GROUND, z, yaw, 0);
        captain.setGameMode(GameType.SURVIVAL);
        if (team == null) {
            team = player.getScoreboard().addPlayerTeam("brain_scenes");
            player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        player.getScoreboard().addPlayerToTeam(captain.getScoreboardName(), team);
        return captain;
    }

    /** A companion of {@code owner}'s at {@code x, z}: {@code character} (null for 千两) with a weapon of {@code kind}. */
    private static CompanionEntity companion(ServerPlayer owner, double x, double z, @Nullable String character, WeaponClass kind) {
        ServerLevel level = owner.serverLevel();
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        c.moveTo(x, GROUND, z, 0, 0);
        c.setOwnerUUID(owner.getUUID());
        c.setOutfit(Outfit.FIELD);
        c.setCustomName(net.minecraft.network.chat.Component.translatable("apoc_companion.senryou"));
        if (character != null) c.setCharacter(ApocCompanion.id(character));
        if (kind != WeaponClass.NONE) {
            ItemStack gun = new ItemStack(Items.CROSSBOW);
            CompoundTag tag = new CompoundTag();
            tag.putString("apoc_companion_test_weapon", kind.key());
            gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            c.setItemSlot(EquipmentSlot.MAINHAND, gun);
        }
        level.addFreshEntity(c);
        return c;
    }

    private static void walk(ServerPlayer captain, Vec3 dir, double perTick, int ticks) {
        walking = captain;
        way = dir;
        pace = perTick;
        steps = ticks;
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(x0, (int) GROUND + y0, z0, x1, (int) GROUND + y1, z1)) level.setBlock(p, block.defaultBlockState(), 3);
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        level.setDayTime(6000);
        Vec3 south = new Vec3(0, 0, 1);

        // First, a look about while the world settles (the first picture's camera does not always take).
        SHOTS.add(new Shot("start", p -> {}, at(0.5, 10, -10), at(0.5, 0, 0), 60, false, GameType.SPECTATOR));
        // Open ground: a wedge as he walks.
        SHOTS.add(new Shot("wedge", p -> {
            ServerPlayer c = captain(p, 0.5, 0.5, 0);
            companion(c, -1.5, -2.5, null, WeaponClass.SMG);
            companion(c, 0.5, -3.5, "gametest/assault", WeaponClass.SHOTGUN);
            companion(c, 2.5, -2.5, "gametest/support", WeaponClass.MG);
            companion(c, 0.5, -5.5, "gametest/marksman", WeaponClass.MARKSMAN);
            walk(c, south, 0.15, 200);
        }, at(0.5, 11, 11), at(0.5, 0, 21), 150, false, GameType.SPECTATOR));

        // A corridor: a file.
        SHOTS.add(new Shot("file", p -> {
            fill(level, 98, 0, -6, 98, 2, 40, Blocks.STONE_BRICKS);
            fill(level, 102, 0, -6, 102, 2, 40, Blocks.STONE_BRICKS);
            ServerPlayer c = captain(p, 100.5, 0.5, 0);
            companion(c, 100.5, -2.5, null, WeaponClass.SMG);
            companion(c, 99.5, -4.5, "gametest/assault", WeaponClass.SHOTGUN);
            companion(c, 101.5, -5.5, "gametest/breacher", WeaponClass.RIFLE);
            walk(c, south, 0.15, 200);
        }, at(104.5, 14, 13), at(100.5, 0, 22), 150, false, GameType.SPECTATOR));

        // A room under a glass roof: close behind him, one on the rear.
        SHOTS.add(new Shot("indoor", p -> {
            fill(level, 190, 0, -4, 210, 3, -4, Blocks.STONE_BRICKS);
            fill(level, 190, 0, 26, 210, 3, 26, Blocks.STONE_BRICKS);
            fill(level, 190, 0, -4, 190, 3, 26, Blocks.STONE_BRICKS);
            fill(level, 210, 0, -4, 210, 3, 26, Blocks.STONE_BRICKS);
            fill(level, 190, 4, -4, 210, 4, 26, Blocks.GLASS);
            ServerPlayer c = captain(p, 200.5, 2.5, 0);
            companion(c, 199.5, 0.5, null, WeaponClass.SMG);
            companion(c, 201.5, -0.5, "gametest/breacher", WeaponClass.RIFLE);
            walk(c, south, 0.12, 100);
        }, at(200.5, 13, 6), at(200.5, 0, 14), 130, false, GameType.SPECTATOR));

        // Halted: at 3 seconds each watches her side, at 8 a crouched ring.
        Vec3[] halted = new Vec3[1];
        SHOTS.add(new Shot("halt_watch", p -> {
            ServerPlayer c = captain(p, 300.5, 0.5, 0);
            companion(c, 298.5, -2.5, null, WeaponClass.SMG);
            companion(c, 300.5, -3.5, "gametest/assault", WeaponClass.SHOTGUN);
            companion(c, 302.5, -2.5, "gametest/support", WeaponClass.MG);
            walk(c, south, 0.15, 60);
        }, at(300.5, 6, 3), at(300.5, 0, 9.5), 150, false, GameType.SPECTATOR));
        SHOTS.add(new Shot("halt_ring", p -> {}, at(300.5, 6, 3), at(300.5, 0, 9.5), 100, false, GameType.SPECTATOR));

        // Rested 30 seconds under a shelter: one on watch, the others at rest.
        SHOTS.add(new Shot("rest", p -> {
            fill(level, 393, 0, 3, 393, 3, 3, Blocks.OAK_LOG);
            fill(level, 408, 0, 3, 408, 3, 3, Blocks.OAK_LOG);
            fill(level, 393, 0, 17, 393, 3, 17, Blocks.OAK_LOG);
            fill(level, 408, 0, 17, 408, 3, 17, Blocks.OAK_LOG);
            fill(level, 393, 4, 3, 408, 4, 17, Blocks.GLASS);
            ServerPlayer c = captain(p, 400.5, 2.5, 0);
            companion(c, 398.5, 0.5, null, WeaponClass.SMG);
            companion(c, 400.5, -0.5, "gametest/assault", WeaponClass.SHOTGUN);
            companion(c, 402.5, 0.5, "gametest/support", WeaponClass.MG);
            walk(c, south, 0.12, 60);
        }, at(404.5, 3.3, 5), at(400.5, 0, 10), 760, true, GameType.SPECTATOR));

        // His own companion answers his orders, as subtitles: aloud, and holding fire, quietly.
        SHOTS.add(new Shot("subtitle", p -> {
            if (team != null) p.getScoreboard().removePlayerFromTeam(p.getScoreboardName(), team);
            CompanionEntity her = companion(p, 500.5, 4.5, null, WeaponClass.SMG);
            her.setYRot(180);
            her.setYBodyRot(180);
            // Once her squad's brain has her (a round or two), the order.
            later(15, () -> Squads.wheel(p, dev.apoc.companion.squad.Aim.nothing(new Vec3(0, 1, 0)), WheelEntry.HOLD_HERE));
        }, at(500.5, 1.62, 0.5), at(500.5, 1.0, 4.5), 40, true, GameType.CREATIVE));
        SHOTS.add(new Shot("subtitle_quiet", p -> Squads.wheel(p, dev.apoc.companion.squad.Aim.nothing(new Vec3(0, 1, 0)), WheelEntry.HOLD_FIRE),
                at(500.5, 1.62, 0.5), at(500.5, 1.0, 4.5), 30, true, GameType.CREATIVE));
        SHOTS.add(new Shot("subtitle_line", p -> {
            for (CompanionEntity c : p.serverLevel().getEntitiesOfClass(CompanionEntity.class, p.getBoundingBox().inflate(8))) c.say(Lines.RECRUITED);
        }, at(500.5, 1.62, 0.5), at(500.5, 1.0, 4.5), 25, true, GameType.CREATIVE));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-brain", "");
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
