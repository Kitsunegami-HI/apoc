package dev.apoc.companion.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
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
 * Development only (not in the jar): the squad in a fight photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=combat}). A captain (a stand-in player) with his companions: one of the infected comes into sight and
 * the contact is called out; behind low walls and a pillar, bandits beyond (standing, not to be hurt), they take cover and
 * one peeks over hers while another is down; a reload called; a retreat by bounds, one moving back under smoke while the
 * other keeps them down. The camera is the player, a spectator in the captain's squad (so he sees the subtitles). Pictures
 * go to {@code screenshots/apoc-companion_combat_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CombatScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "combat".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /**
     * A picture: what is set up on the server, where the camera stands and looks, how long after the set up it is taken at
     * the least (ticks), and, if given, what it waits for after that (on the server: a line said, someone up to fire).
     */
    private record Shot(String name, Consumer<ServerPlayer> setUp, Vec3 eye, Vec3 look, int after, @Nullable BooleanSupplier ready, boolean gui) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable PlayerTeam team;
    /** What the server has seen happen, for the shots that wait for it. */
    private static volatile boolean contact, reloading, peeking, down, smoke;
    private static volatile long smokeAt;
    private static int upTicks, downTicks;
    private static final List<CompanionEntity> WATCHED = new ArrayList<>();
    /** The one by the pillar, whose peek is photographed. */
    private static @Nullable CompanionEntity byPillar;

    private CombatScenes() {}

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
                onServer(CombatScenes::setUp);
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
                        p.setGameMode(GameType.SPECTATOR);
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
                // What it waits for, a while at most.
                if (shot.ready() != null && !shot.ready().getAsBoolean() && ticks < shot.after() + 600) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_combat_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("combat scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    /** The server notes what the shots wait for. */
    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        if (byPillar != null && byPillar.isAlive()) {
            // A while in either, so that what the client draws (a tick or two behind) shows it too.
            boolean up = byPillar.body().fight().up() && byPillar.lean() != dev.apoc.companion.Doing.Lean.NONE && byPillar.getDeltaMovement().horizontalDistanceSqr() < 1e-4;
            boolean in = !byPillar.body().fight().up() && byPillar.body().fight().pick() != null && byPillar.getNavigation().isDone();
            upTicks = up ? upTicks + 1 : 0;
            downTicks = in ? downTicks + 1 : 0;
            peeking = upTicks >= 4;
            down = downTicks >= 10;
        }
    }

    @SubscribeEvent
    static void spoken(LineSpoken event) {
        if (!ENABLED) return;
        switch (event.event()) {
            case Lines.CONTACT -> contact = true;
            case Lines.RELOADING -> reloading = true;
            case Lines.SMOKE_OUT -> {
                smoke = true;
                smokeAt = event.at();
            }
            default -> {}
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
        captain.setYHeadRot(yaw);
        captain.setGameMode(GameType.SURVIVAL);
        if (team == null) {
            team = player.getScoreboard().addPlayerTeam("combat_scenes");
            player.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
        }
        player.getScoreboard().addPlayerToTeam(captain.getScoreboardName(), team);
        return captain;
    }

    /** A companion of {@code owner}'s at {@code x, z}: {@code character} (null for 千两) with a weapon of {@code kind}, bolts in a daypack. */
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
        level.addFreshEntity(c);
        Gear.of(c).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        Carried.put(c, new ItemStack(Items.ARROW, 64));
        WATCHED.add(c);
        return c;
    }

    private static Infected infected(ServerLevel level, double x, double z) {
        Infected i = InfectedTypes.SHAMBLER.get().create(level);
        i.moveTo(x, GROUND, z, 180, 0);
        i.setNoAi(true);
        i.setInvulnerable(true);
        i.setPersistenceRequired();
        i.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        level.addFreshEntity(i);
        return i;
    }

    private static Bandit bandit(ServerLevel level, double x, double z) {
        Bandit b = Bandits.BANDIT.get().create(level);
        b.moveTo(x, GROUND, z, 180, 0);
        level.addFreshEntity(b);
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        b.setNoAi(true);
        b.setInvulnerable(true);
        b.setPersistenceRequired();
        b.setYHeadRot(180);
        return b;
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(x0, (int) GROUND + y0, z0, x1, (int) GROUND + y1, z1)) level.setBlock(p, block.defaultBlockState(), 3);
    }

    private static Aim sky() {
        return Aim.nothing(new Vec3(0, 1, 0));
    }

    private static Aim ground(ServerLevel level, double x, double z) {
        BlockPos pos = BlockPos.containing(x, GROUND - 1, z);
        return Aim.block(Vec3.atCenterOf(pos).add(0, 0.5, 0), pos, Direction.UP, new Vec3(0, 1, 0));
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // Not peaceful: the infected and bandits are monsters.
        level.getServer().setDifficulty(Difficulty.EASY, true);
        level.setDayTime(6000);

        // First, a look about while the world settles (the first picture's camera does not always take).
        SHOTS.add(new Shot("start", p -> {}, at(0.5, 10, -10), at(0.5, 0, 0), 60, null, false));

        // A contact: one of the infected at his eleven o'clock, 20 metres; one calls it out, the other answers.
        SHOTS.add(new Shot("contact", p -> {
            ServerPlayer c = captain(p, 0.5, 0.5, 0);
            companion(c, -1.5, -1.5, "gametest/marksman", WeaponClass.RIFLE);
            companion(c, 2.5, -1.5, null, WeaponClass.SMG);
            infected(level, 10.5, 17.8);
        }, at(0.5, 3.2, -5), at(4.5, 0.5, 12), 40, () -> contact, true));

        // Cover and a peek: low walls and a pillar, two bandits beyond, free fire; the one by the pillar down, then leaning out.
        SHOTS.add(new Shot("cover", p -> {
            fill(level, 92, 0, 10, 99, 0, 10, Blocks.STONE_BRICKS);
            fill(level, 104, 0, 10, 104, 2, 10, Blocks.STONE_BRICKS);
            fill(level, 108, 0, 10, 112, 0, 10, Blocks.STONE_BRICKS);
            ServerPlayer c = captain(p, 102.5, 2.5, 0);
            companion(c, 99.5, 4.5, null, WeaponClass.RIFLE);
            byPillar = companion(c, 104.5, 4.5, "gametest/assault", WeaponClass.RIFLE);
            companion(c, 109.5, 4.5, "gametest/support", WeaponClass.MG);
            bandit(level, 100.5, 28.5);
            bandit(level, 106.5, 29.5);
            Squads.wheel(c, sky(), WheelEntry.FREE_FIRE);
        }, at(108.5, 3.2, 3.5), at(103.5, 0.8, 10), 120, () -> down, false));
        SHOTS.add(new Shot("peek", p -> {}, at(108.5, 3.2, 3.5), at(103.5, 0.8, 10), 1, () -> peeking, false));

        // A reload called (the subtitle).
        // (After the camera has moved: the line waited for is one said since.)
        SHOTS.add(new Shot("reload", p -> reloading = false, at(102.5, 2.2, -1), at(102.5, 0.8, 9), 25, () -> reloading, true));

        // A retreat under fire by bounds: one moves back while the other keeps them down; smoke first.
        SHOTS.add(new Shot("retreat", p -> {
            ServerPlayer c = captain(p, 200.5, 20.5, 0);
            CompanionEntity mg = companion(c, 198.5, 21.5, "gametest/support", WeaponClass.MG);
            companion(c, 202.5, 21.5, "gametest/assault", WeaponClass.SMG);
            Carried.put(mg, new ItemStack(Ordnance.M18_SMOKE.get(), 1));
            infected(level, 194.5, 38.5);
            infected(level, 206.5, 39.5);
            Squads.wheel(c, sky(), WheelEntry.FREE_FIRE);
            smoke = false;
            // Once they are fighting, the retreat toward the point he aims at, behind him; and he steps aside.
            later(60, () -> {
                Squads.wheel(c, ground(level, 200.5, 1.5), WheelEntry.RETREAT);
                later(5, () -> c.teleportTo(level, 214.5, GROUND, 4.5, 0, 0));
            });
        }, at(211.5, 9, 4), at(200.5, 0, 16), 110, () -> smoke && MC.level != null && MC.level.getGameTime() - smokeAt > 50, false));
        SHOTS.add(new Shot("retreat_bound", p -> {}, at(211.5, 9, 4), at(200.5, 0, 12), 70, null, false));

        // Falling back as she fires, turned at it: backwards, then sideways.
        SHOTS.add(new Shot("backing", p -> {
            ServerPlayer c = captain(p, 296.5, 20.5, 0);
            CompanionEntity her = companion(c, 300.5, 26.5, null, WeaponClass.RIFLE);
            her.setItemSlot(EquipmentSlot.MAINHAND, dev.apoc.companion.gametest.TestMagazine.loaded(WeaponClass.RIFLE));
            Bandit foe = bandit(level, 300.5, 40.5);
            Squads.wheel(c, sky(), WheelEntry.FREE_FIRE);
            later(50, () -> fallBack(her, foe, new BlockPos(300, (int) GROUND, 9)));
            later(110, () -> {
                // A full magazine: reloading, she turns and runs.
                her.setItemSlot(EquipmentSlot.MAINHAND, dev.apoc.companion.gametest.TestMagazine.loaded(WeaponClass.RIFLE));
                fallBack(her, foe, new BlockPos(288, (int) GROUND, 12));
            });
        }, at(306, 1.8, 16.5), at(300.5, 0.8, 17.5), 52, () -> going("walk_back", at(300.5, 0, 17.5)), false));
        SHOTS.add(new Shot("backing_side", p -> {}, at(296, 1.8, 6), at(294.5, 0.8, 11), 20, () -> going("strafe", at(294.5, 0, 11)), false));
    }

    /** Tells her to fall back to {@code to}, firing at {@code foe} as she goes. */
    private static void fallBack(CompanionEntity her, Bandit foe, BlockPos to) {
        dev.apoc.companion.brain.TacticalDirective.put(her.getUUID(), new dev.apoc.companion.brain.TacticalDirective(
                dev.apoc.companion.brain.TacticalDirective.MacroAction.NONE, new dev.apoc.companion.brain.Positions.Pick(to,
                dev.apoc.companion.brain.Stances.Cover.NONE, dev.apoc.companion.Doing.Lean.NONE, null, true, 0), foe.getUUID(),
                dev.apoc.companion.Doing.Stance.STAND, dev.apoc.companion.brain.TacticalDirective.Move.RETREAT, true, true, true,
                her.level().getGameTime() + 60));
    }

    /** Whether one goes at a run about {@code there} now, aiming down the field, by the clip {@code clip} (its start), as this client sees her. */
    private static boolean going(String clip, Vec3 there) {
        if (MC.level == null) return false;
        for (CompanionEntity c : MC.level.getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(there, there).inflate(4))) {
            double dx = c.getX() - c.xo, dz = c.getZ() - c.zo, yaw = Math.toRadians(c.yBodyRot);
            double forward = -dx * Math.sin(yaw) + dz * Math.cos(yaw), sideways = dx * Math.cos(yaw) + dz * Math.sin(yaw);
            if (Math.hypot(dx, dz) < 0.2 || c.gun() != dev.apoc.companion.Doing.Gun.AIM || Math.abs(net.minecraft.util.Mth.wrapDegrees(c.yBodyRot)) > 30) continue;
            if (clip.equals("walk_back") ? forward < -0.2 : Math.abs(sideways) > 0.2) return true;
        }
        return false;
    }

    /** What the server is to do a number of ticks from now. */
    private static final List<Object[]> LATER = new ArrayList<>();

    private static void later(int ticks, Runnable task) {
        LATER.add(new Object[] {ticks, task});
    }

    @SubscribeEvent
    static void laterTick(ServerTickEvent.Pre event) {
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

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-combat", "");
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
