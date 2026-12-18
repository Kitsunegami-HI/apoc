package dev.apoc.companion.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.gametest.TestMedical;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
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
 * Development only (not in the jar): the squad's casualties photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=casualty}). A captain (a stand-in player) with three companions behind low walls, a bandit beyond
 * (standing, not to be hurt), on his lead: one hurt with no bandage of her own, the medic goes and treats her while the
 * support gunner covers them; then the gunner hurt with a bandage of hers treats herself and asks the others to watch her
 * way (the subtitle). Elsewhere, free fire, one down in the bandit's sight in the open: the medic drags her behind a wall.
 * apoc-medical is stood in for by the GameTests' own ({@link TestMedical}: paper is the bandage). The camera is the
 * player, a spectator in the captain's squad (so he sees the subtitles). Pictures go to
 * {@code screenshots/apoc-companion_casualty_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class CasualtyScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "casualty".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /**
     * A picture: what is set up on the server, where the camera stands and looks, how long after the set up it is taken at
     * the least (ticks), and, if given, what it waits for after that (on the server).
     */
    private record Shot(String name, Consumer<ServerPlayer> setUp, java.util.function.Supplier<Vec3[]> frame, int after, @Nullable BooleanSupplier ready, boolean gui) {
        Shot(String name, Consumer<ServerPlayer> setUp, Vec3 eye, Vec3 look, int after, @Nullable BooleanSupplier ready, boolean gui) {
            this(name, setUp, () -> new Vec3[] {eye, look}, after, ready, gui);
        }
    }

    /** Where the camera stands and looks for the shot under way, as last worked out on the server. */
    private static volatile Vec3[] framed = {Vec3.ZERO, new Vec3(0, 0, 1)};

    /** A camera {@code off} from {@code e}, looking at its middle. */
    private static java.util.function.Supplier<Vec3[]> about(java.util.function.Supplier<CompanionEntity> e, Vec3 off) {
        return () -> {
            CompanionEntity c = e.get();
            Vec3 at = c == null ? Vec3.ZERO : c.position();
            return new Vec3[] {at.add(off), at.add(0, 0.6, 0)};
        };
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable PlayerTeam team;
    /** What the server has seen happen, for the shots that wait for it. */
    private static volatile boolean treating, coverMe, dragging, healing, covering;
    /** Whether the one being treated is hurt again as soon as she is treated (so the treatment and its cover go on). */
    private static volatile boolean keepHurt;
    private static int treatTicks, dragTicks;
    private static @Nullable CompanionEntity medic, gunner, hurt, dragger;

    private CasualtyScenes() {}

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
                onServer(CasualtyScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    MC.options.hideGui = !shot.gui();
                    onServer(p -> {
                        p.setGameMode(GameType.SPECTATOR);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        shot.setUp().accept(p);
                    });
                }
                if (ticks == 1 || ticks == 10) onServer(p -> {
                    Vec3[] f = shot.frame().get();
                    framed = f;
                    p.teleportTo(p.serverLevel(), f[0].x, f[0].y - p.getEyeHeight(), f[0].z, yaw(f), pitch(f));
                });
                if (ticks == 18) {
                    Vec3[] f = framed;
                    MC.player.setYRot(yaw(f));
                    MC.player.setXRot(pitch(f));
                    MC.player.yRotO = yaw(f);
                    MC.player.xRotO = pitch(f);
                    MC.gui.getChat().clearMessages(false);
                }
                if (ticks < (stage == 0 ? Math.max(100, shot.after()) : shot.after())) return;
                // What it waits for, a while at most.
                if (shot.ready() != null && !shot.ready().getAsBoolean() && ticks < shot.after() + 600) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_casualty_" + shot.name() + ".png", MC.getMainRenderTarget(), m -> LOG.info("casualty scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    /** The server notes what the shots wait for. */
    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        if (medic != null && hurt != null) {
            if (keepHurt && !TestMedical.hurt(hurt)) TestMedical.hurt(hurt, true);
            boolean at = medic.body().treating() == hurt;
            treatTicks = at ? treatTicks + 1 : 0;
            treating = treatTicks >= 3;
            covering = gunnerCovering();
        }
        if (dragger != null) {
            boolean at = dragger.body().fight().dragging() && dragger.getDeltaMovement().horizontalDistanceSqr() > 1e-4;
            dragTicks = at ? dragTicks + 1 : 0;
            dragging = dragTicks >= 12;
        }
    }

    @SubscribeEvent
    static void spoken(LineSpoken event) {
        if (!ENABLED) return;
        if (event.event().equals(Lines.COVER_ME)) coverMe = true;
        if (event.event().equals(Lines.HEALING_OTHER)) healing = true;
    }

    private static float yaw(Vec3[] f) {
        Vec3 d = f[1].subtract(f[0]);
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static float pitch(Vec3[] f) {
        Vec3 d = f[1].subtract(f[0]);
        return (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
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

    /** A stand-in captain at {@code x, z} facing {@code yaw}, in the player's team (so the player sees the subtitles). */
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
            team = player.getScoreboard().addPlayerTeam("casualty_scenes");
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
        return c;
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

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        // Not peaceful: bandits are monsters.
        level.getServer().setDifficulty(Difficulty.EASY, true);
        level.setDayTime(6000);

        // First, a look about while the world settles (the first picture's camera does not always take).
        SHOTS.add(new Shot("start", p -> {}, at(0.5, 10, -10), at(0.5, 0, 0), 60, null, false));

        // On his lead, behind low walls, a bandit beyond: one hurt with no bandage, the medic treats her, the gunner covers.
        SHOTS.add(new Shot("treat", p -> {
            fill(level, -8, 0, 10, 8, 0, 10, Blocks.STONE_BRICKS);
            ServerPlayer c = captain(p, 0.5, -2.5, 0);
            medic = companion(c, -3.5, 4.5, null, WeaponClass.RIFLE);
            Carried.put(medic, new ItemStack(Items.PAPER, 8));
            hurt = companion(c, 3.5, 6.5, "gametest/assault", WeaponClass.SMG);
            gunner = companion(c, 6.5, 5.5, "gametest/support", WeaponClass.MG);
            bandit(level, 0.5, 30.5);
            later(80, () -> {
                healing = false;
                keepHurt = true;
            });
        }, about(() -> hurt, new Vec3(-3, 2.2, -4)), 80, () -> treating && healing, true));
        SHOTS.add(new Shot("treat_cover", p -> {}, about(() -> hurt, new Vec3(4.5, 3.2, -4)), 25, () -> treating && covering, false));

        // The gunner hurt, a bandage of her own: she treats herself in cover and asks the others to watch her way.
        SHOTS.add(new Shot("cover_me", p -> {
            keepHurt = false;
            TestMedical.hurt(hurt, false);
            coverMe = false;
            Carried.put(gunner, new ItemStack(Items.PAPER, 2));
            TestMedical.hurt(gunner, true);
        }, about(() -> gunner, new Vec3(-3, 2.2, -4)), 25, () -> coverMe, true));

        // Free fire, in the open: one down where the bandit sees her, the medic drags her behind the wall aside.
        SHOTS.add(new Shot("drag", p -> {
            fill(level, 102, 0, 16, 105, 1, 16, Blocks.STONE_BRICKS);
            ServerPlayer c = captain(p, 100.5, 4.5, 0);
            dragger = companion(c, 96.5, 6.5, null, WeaponClass.RIFLE);
            CompanionEntity down = companion(c, 100.5, 14.5, "gametest/assault", WeaponClass.RIFLE);
            bandit(level, 100.5, 34.5);
            Squads.wheel(c, sky(), WheelEntry.FREE_FIRE);
            later(60, () -> {
                down.teleportTo(100.5, GROUND, 14.5);
                TestMedical.down(down, true);
            });
        }, at(97.5, 4.5, 9.5), at(102.5, 0.4, 14.5), 70, () -> dragging, false));
    }

    /** Whether the gunner is covering the one being treated, there and facing out. */
    private static boolean gunnerCovering() {
        if (gunner == null || hurt == null) return false;
        Job j = SquadBrains.job(gunner);
        return j.kind() == Job.Kind.COVER && hurt.getUUID().equals(j.about()) && gunner.getNavigation().isDone() && gunner.distanceTo(hurt) < 4;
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
            name = FileUtil.findAvailableName(saves, "apoc-companion-casualty", "");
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
