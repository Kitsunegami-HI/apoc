package dev.apoc.companion.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ordnance.Ordnance;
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
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
 * Development only (not in the jar): going in through doors photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=breach}). A captain (a stand-in player the server moves) and three companions at a room: stacked on its
 * door waiting for his word; the word, the countdown, the door opened and in; the corners taken. Then, at a second room, a
 * flashbang going in; at a third, a C2 on the door, all backed off, the blast, and in through the hole; last, two rooms and a
 * doorway between: through it after him one at a time, the first slicing the pie. The camera is the
 * player, a spectator in the captain's squad (so the subtitles show). Pictures go to
 * {@code screenshots/apoc-companion_breach_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class BreachScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "breach".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    private record Shot(String name, Consumer<ServerPlayer> setUp, Vec3 eye, Vec3 look, int after, boolean gui, GameType mode) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable PlayerTeam team;
    /** The captain of each room, by the room's x. */
    private static final java.util.Map<Integer, ServerPlayer> CAPTAINS = new java.util.HashMap<>();

    private BreachScenes() {}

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
                onServer(BreachScenes::setUp);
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
                Screenshot.grab(MC.gameDirectory, "apoc-companion_breach_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("breach scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    private static final List<Object[]> LATER = new ArrayList<>();

    private static void later(int ticks, Runnable task) {
        LATER.add(new Object[] {ticks, task});
    }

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
            team = player.getScoreboard().addPlayerTeam("breach_scenes");
            player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        player.getScoreboard().addPlayerToTeam(captain.getScoreboardName(), team);
        return captain;
    }

    private static CompanionEntity companion(ServerPlayer owner, double x, double z, @Nullable String character, WeaponClass kind) {
        ServerLevel level = owner.serverLevel();
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        c.moveTo(x, GROUND, z, 0, 0);
        c.setOwnerUUID(owner.getUUID());
        c.setOutfit(Outfit.FIELD);
        c.setCustomName(net.minecraft.network.chat.Component.translatable("apoc_companion.senryou"));
        if (character != null) c.setCharacter(ApocCompanion.id(character));
        ItemStack gun = new ItemStack(Items.CROSSBOW);
        CompoundTag tag = new CompoundTag();
        tag.putString("apoc_companion_test_weapon", kind.key());
        gun.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        c.setItemSlot(EquipmentSlot.MAINHAND, gun);
        Gear.of(c).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        Carried.put(c, new ItemStack(Items.ARROW, 16));
        level.addFreshEntity(c);
        return c;
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(x0, (int) GROUND + y0, z0, x1, (int) GROUND + y1, z1)) level.setBlock(p, block.defaultBlockState(), 3);
    }

    /** A room of stone bricks round x - 6 .. x + 6, z 10 .. 20 (inside: 11 by 9), an oak door in its north wall at x. */
    private static BlockPos room(ServerLevel level, int x) {
        fill(level, x - 6, 0, 10, x + 6, 2, 10, Blocks.STONE_BRICKS);
        fill(level, x - 6, 0, 20, x + 6, 2, 20, Blocks.STONE_BRICKS);
        fill(level, x - 6, 0, 10, x - 6, 2, 20, Blocks.STONE_BRICKS);
        fill(level, x + 6, 0, 10, x + 6, 2, 20, Blocks.STONE_BRICKS);
        BlockPos door = new BlockPos(x, (int) GROUND, 10);
        BlockState state = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        level.setBlock(door, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(door.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        return door;
    }

    /** The captain of the room at {@code x} and his three: an assault, a breacher, 千两. */
    private static List<CompanionEntity> squad(ServerPlayer p, int x, double captainX) {
        ServerPlayer c = captain(p, captainX, 3.5, 0);
        CAPTAINS.put(x, c);
        return List.of(companion(c, x - 2.5, 1.5, "gametest/assault", WeaponClass.SMG), companion(c, x + 0.5, 0.5, "gametest/breacher", WeaponClass.RIFLE),
                companion(c, x + 3.5, 1.5, null, WeaponClass.RIFLE));
    }

    private static Aim door(BlockPos door) {
        return Aim.block(Vec3.atCenterOf(door.above()).add(0, 0, -0.5), door.above(), Direction.NORTH, new Vec3(0, 0, 1));
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        level.setDayTime(6000);

        SHOTS.add(new Shot("start", p -> {}, at(0.5, 12, -6), at(0.5, 0, 10), 60, false, GameType.SPECTATOR));
        // Stacked on the door, waiting for the word.
        SHOTS.add(new Shot("stack", p -> {
            BlockPos door = room(level, 0);
            squad(p, 0, 0.5);
            later(10, () -> Squads.wheel(CAPTAINS.get(0), door(door), WheelEntry.OPEN_GO));
        }, at(6.5, 7, 3.5), at(0.5, 0, 9), 220, true, GameType.SPECTATOR));
        // The word: the countdown on the screen.
        SHOTS.add(new Shot("countdown", p -> Squads.ping(CAPTAINS.get(0), door(new BlockPos(0, (int) GROUND, 10))),
                at(6.5, 7, 3.5), at(0.5, 0, 9), 20, true, GameType.SPECTATOR));
        // The go: the door open, the first going in.
        SHOTS.add(new Shot("open_go", p -> {}, at(6.5, 9, 5.5), at(0.5, 0, 12), 38, true, GameType.SPECTATOR));
        // In: the corners along the door's wall taken, the third straight ahead.
        SHOTS.add(new Shot("corners", p -> {}, at(0.5, 16, 13), at(0.5, 0, 15), 140, false, GameType.SPECTATOR));
        // The room called clear (its sides first).
        SHOTS.add(new Shot("room_clear", p -> {}, at(0.5, 16, 13), at(0.5, 0, 15), 30, true, GameType.SPECTATOR));

        // A flashbang going in through the opened door.
        SHOTS.add(new Shot("flash_stack", p -> {
            BlockPos door = room(level, 100);
            List<CompanionEntity> s = squad(p, 100, 97.5);
            Carried.put(s.getFirst(), new ItemStack(Ordnance.M84_FLASHBANG.get()));
            later(10, () -> Squads.wheel(CAPTAINS.get(100), door(door), WheelEntry.FLASH_GO));
            later(200, () -> Squads.ping(CAPTAINS.get(100), door(door)));
        }, at(106.5, 8, 4.5), at(100.5, 0, 11), 200, true, GameType.SPECTATOR));
        SHOTS.add(new Shot("flash_out", p -> {}, at(106.5, 8, 4.5), at(100.5, 0, 11), 66, true, GameType.SPECTATOR));
        SHOTS.add(new Shot("flash_in", p -> {}, at(100.5, 16, 13), at(100.5, 0, 15), 90, false, GameType.SPECTATOR));

        // A C2 on the door, all backed off; the blast; in through the hole.
        SHOTS.add(new Shot("charge_set", p -> {
            BlockPos door = room(level, 200);
            List<CompanionEntity> s = squad(p, 200, 196.5);
            Carried.put(s.get(1), new ItemStack(Ordnance.C2_CHARGE.get()));
            Carried.put(s.get(1), new ItemStack(Ordnance.M57_DETONATOR.get()));
            later(10, () -> Squads.wheel(CAPTAINS.get(200), door(door), WheelEntry.CHARGE_GO));
            later(260, () -> Squads.ping(CAPTAINS.get(200), door(door)));
        }, at(207.5, 7, 3.5), at(200.5, 0, 9), 250, true, GameType.SPECTATOR));
        SHOTS.add(new Shot("charge_blast", p -> {}, at(207.5, 7, 3.5), at(200.5, 0, 9), 63, true, GameType.SPECTATOR));
        SHOTS.add(new Shot("charge_in", p -> {}, at(200.5, 16, 13), at(200.5, 0, 15), 120, false, GameType.SPECTATOR));

        // Into the next room: he walks through a doorway one wide; the first after him slices the pie.
        SHOTS.add(new Shot("pie", p -> {
            fill(level, 292, 0, 0, 308, 2, 0, Blocks.STONE_BRICKS);
            fill(level, 292, 0, 20, 308, 2, 20, Blocks.STONE_BRICKS);
            fill(level, 292, 0, 0, 292, 2, 20, Blocks.STONE_BRICKS);
            fill(level, 308, 0, 0, 308, 2, 20, Blocks.STONE_BRICKS);
            fill(level, 292, 0, 10, 308, 2, 10, Blocks.STONE_BRICKS);
            fill(level, 300, 0, 10, 300, 1, 10, Blocks.AIR);
            ServerPlayer c = captain(p, 300.5, 5.5, 0);
            companion(c, 298.5, 2.5, "gametest/assault", WeaponClass.SMG);
            companion(c, 300.5, 1.5, "gametest/breacher", WeaponClass.RIFLE);
            companion(c, 302.5, 2.5, null, WeaponClass.RIFLE);
            later(40, () -> {
                walking = c;
                way = new Vec3(0, 0, 1);
                pace = 0.15;
                steps = 70;
            });
        }, at(300.5, 13, 5.5), at(300.5, 0, 9.5), 100, false, GameType.SPECTATOR));
        SHOTS.add(new Shot("pie_2", p -> {}, at(300.5, 13, 5.5), at(300.5, 0, 9.5), 12, false, GameType.SPECTATOR));
        SHOTS.add(new Shot("pie_3", p -> {}, at(300.5, 13, 5.5), at(300.5, 0, 9.5), 12, false, GameType.SPECTATOR));
        SHOTS.add(new Shot("pie_through", p -> {}, at(300.5, 16, 10.5), at(300.5, 0, 11), 80, false, GameType.SPECTATOR));
    }

    /** The captain the server walks, which way, how far a tick, and for how many ticks more. */
    private static @Nullable ServerPlayer walking;
    private static Vec3 way = Vec3.ZERO;
    private static double pace;
    private static int steps;

    @SubscribeEvent
    static void walk(ServerTickEvent.Post event) {
        if (!ENABLED || walking == null || steps <= 0) return;
        steps--;
        float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
        walking.teleportTo(walking.getX() + way.x * pace, walking.getY(), walking.getZ() + way.z * pace);
        walking.setYRot(yaw);
        walking.setYHeadRot(yaw);
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-breach", "");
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
