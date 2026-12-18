package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.hub.HubScreen;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.Wallet;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.Difficulty;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): a companion's fall, rescue and revival photographed ({@code ./gradlew
 * :apoc-companion:runClient -PcompanionScenes=rescue -PcompanionWith=apoc-medical,apoc-raid,apoc-trade,apoc-ark,apoc-map}: medical holds her
 * and gives her a body, raid's surge moves the map's epoch on and leaves her corpse, trade sets her fee; with apoc-ark too,
 * the infirmary is the ark's, else the world's spawn). In a flat world the player has taken 千两 on and has money. Shots:
 * she lies limp where she fell, waiting to be rescued (a blow from his side, then a death called off); his screen's
 * companions tab and squad tab with her so (give up live, the fee not); the surge run on until the map refreshes where she
 * lies: her corpse where she fell, she lying in the infirmary, his screen with her fee (pay live); then her fee paid, his
 * screen with her rest. Pictures go to {@code screenshots/apoc-companion_rescue_<shot>.png}; the client quits after the
 * last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class RescueScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "rescue".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /**
     * A picture: what is done on the server first; where the camera then stands and looks (null: it stays), or the screen's
     * tab to open (null: the world, the GUI hidden); how long to wait for it.
     */
    private record Shot(String name, Consumer<ServerPlayer> server, @Nullable View view, @Nullable HubScreen.Tab tab, int delay) {}

    /** Where the camera stands, relative to her (or to what {@code at} names), and which way it looks. */
    private record View(Target at, double dx, double dy, double dz, float yaw, float pitch) {}

    private enum Target { HER, CORPSE }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable java.util.UUID senryou;
    private static @Nullable BlockPos fell;

    private RescueScenes() {}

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
                onServer(RescueScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    if (MC.player != null && MC.player.containerMenu != MC.player.inventoryMenu) MC.player.closeContainer();
                    MC.setScreen(null);
                    MC.options.hideGui = shot.tab() == null;
                    onServer(shot.server());
                }
                if (ticks == 20 && shot.view() != null) onServer(p -> look(p, shot.view()));
                if (ticks == shot.delay() - 30 && shot.tab() != null) MC.setScreen(new HubScreen(shot.tab()));
                if (ticks < shot.delay()) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_rescue_" + shot.name() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("rescue scenes: {}", m.getString()));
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

    /** The camera to {@code view}: the player (a spectator, flying) brought there, into her world if need be (with a permit). */
    private static void look(ServerPlayer player, View view) {
        MinecraftServer server = player.server;
        CompanionEntity her = senryou == null ? null : Whereabouts.find(server, senryou);
        ServerLevel level;
        Vec3 at;
        if (view.at() == Target.CORPSE && fell != null) {
            level = server.overworld();
            at = Vec3.atBottomCenterOf(fell);
        } else if (her != null) {
            level = (ServerLevel) her.level();
            at = her.position();
        } else {
            // Not loaded (brought aboard, her arrival's chunk let go): where she was last seen; the camera loads it.
            java.util.Optional<net.minecraft.core.GlobalPos> seen = senryou == null ? java.util.Optional.empty()
                    : Hires.of(server).of(senryou).flatMap(Hires.Hire::seen);
            level = seen.map(g -> server.getLevel(g.dimension())).orElse(null);
            if (level == null) {
                LOG.warn("rescue scenes: she is nowhere to be seen");
                return;
            }
            at = Vec3.atBottomCenterOf(seen.get().pos());
        }
        player.setGameMode(GameType.SPECTATOR);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        if (level != player.level()) TravelPermit.grant(player, level.dimension(), 40, ApocCompanion.id("scenes"));
        player.teleportTo(level, at.x + view.dx(), at.y + view.dy(), at.z + view.dz(), view.yaw(), view.pitch());
        LOG.info("rescue scenes: camera in {} at {}, she {}", level.dimension().location(), player.blockPosition(), her == null ? "-" : her.blockPosition());
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        server.setDifficulty(Difficulty.EASY, true);
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 0.5, GROUND, 0.5, 0, 10);
        Wallet.get().deposit(player.getUUID(), 52300, ApocCompanion.id("scene"));
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(0.5, GROUND, 4.5, 180, 0);
        level.addFreshEntity(her);
        her.openShop(her.blockPosition());
        Recruiting.join(her, player.getUUID());
        her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        senryou = her.getUUID();

        SHOTS.add(new Shot("ready", p -> {}, null, null, 80));
        // A blow from his side, then her death called off: she lies limp where she fell.
        SHOTS.add(new Shot("awaiting", p -> fall(p, true), new View(Target.HER, -1.6, 1.4, -1.6, -45, 35), null, 160));
        SHOTS.add(new Shot("hub_awaiting", p -> {}, null, HubScreen.Tab.COMPANIONS, 80));
        SHOTS.add(new Shot("squad_awaiting", p -> {}, null, HubScreen.Tab.SQUAD, 80));
        // The surge run on until the map refreshes where she lies: she counts as dead, her things left where she fell.
        SHOTS.add(new Shot("corpse", RescueScenes::refresh, new View(Target.CORPSE, -2.2, 1.6, -2.2, -45, 35), null, 120));
        SHOTS.add(new Shot("infirmary", p -> {}, new View(Target.HER, -1.8, 1.4, -1.8, -45, 35), null, 160));
        SHOTS.add(new Shot("hub_infirmary", p -> {}, null, HubScreen.Tab.COMPANIONS, 80));
        SHOTS.add(new Shot("hub_resting", p -> LOG.info("rescue scenes: paid: {}", Rescues.pay(p, senryou).message().getString()),
                new View(Target.HER, -2.5, 1.0, -2.5, -45, 15), HubScreen.Tab.COMPANIONS, 100));
    }

    /** {@code her} falls: a blow from his side (her ragdoll falls away from it), then her death, called off. */
    private static void fall(ServerPlayer player, boolean blow) {
        CompanionEntity her = senryou == null ? null : Whereabouts.find(player.server, senryou);
        if (her == null) return;
        if (blow) her.hurt(her.damageSources().playerAttack(player), 4);
        if (ApocServices.present(MedicalApi.KEY) && !(MedicalApi.get() instanceof dev.apoc.companion.gametest.TestMedical)) {
            // apoc-medical lets the death go ahead and asks first: hers is called off, and it holds her.
            her.invulnerableTime = 0;
            her.hurt(her.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
        } else {
            Rescues.spare(her, her.damageSources().generic());
        }
        fell = her.blockPosition();
        LOG.info("rescue scenes: she is {}, held {}, at {}", Hires.of(player.server).plight(her.getUUID()), MedicalApi.get().isHeld(her), fell);
    }

    /** The surge run on, a phase at a time, until the region's epoch moves on where she lies (apoc-raid's command). */
    private static void refresh(ServerPlayer player) {
        MinecraftServer server = player.server;
        if (fell == null) return;
        long before = RegionQuery.get().at(server.overworld(), fell).epoch();
        for (int i = 0; i < 8 && RegionQuery.get().at(server.overworld(), fell).epoch() == before; i++) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_raid surge next");
        }
        LOG.info("rescue scenes: the epoch where she fell went from {} to {}; she is {}", before, RegionQuery.get().at(server.overworld(), fell).epoch(),
                senryou == null ? "-" : Hires.of(server).plight(senryou));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-rescue", "");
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
