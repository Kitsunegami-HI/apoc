package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.speech.Voices;
import dev.apoc.companion.gametest.TestMedical;
import dev.apoc.companion.speech.Speech;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
 * The voice scene, for the dev client only ({@code -PcompanionScenes=voice}): 千两, the player's, in front of him in a
 * flat world, says her recorded lines and makes her sounds one after another, and for each the client checks it is
 * heard: that her voice plays the sound it should, from her ({@code voice scenes: heard ...} or {@code NOT HEARD} in the
 * log), and photographs the subtitle as it shows, {@code screenshots/apoc-companion_voice_<step>.png}. Then it quits.
 * apoc-medical stood in for by {@link TestMedical}.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class VoiceScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "voice".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /** One step: what the server does to her, how long after to listen, and what should be heard (a sound's path's end). */
    record Step(String name, Consumer<CompanionEntity> act, int listenAfter, String heard, int next) {}

    private static final List<Step> STEPS = List.of(
            new Step("recruited", her -> Speech.say(her, Lines.RECRUITED, Map.of()), 20, ".recruited.1", 230),
            new Step("frag_out", her -> Speech.say(her, Lines.FRAG_OUT, Map.of()), 10, ".frag_out.1", 80),
            new Step("hurt", her -> {
                her.invulnerableTime = 0;
                her.hurt(her.damageSources().generic(), 1);
            }, 3, ".react.hurt.", 60),
            new Step("hurt_hard", her -> {
                her.invulnerableTime = 0;
                her.hurt(her.damageSources().generic(), 5);
            }, 3, ".react.hurt_hard.", 80),
            new Step("fall", her -> TestMedical.down(her, true), 5, ".react.fall.", 0),
            // Down, she says so (the squad brain, a round later), once her groan is over.
            new Step("downed_line", her -> {}, 60, ".downed.", 260),
            new Step("got_up", her -> TestMedical.down(her, false), 5, ".react.got_up.", 120),
            new Step("flashed", her -> her.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60)), 5, ".react.flashed.", 80),
            new Step("ack_follow", her -> Speech.say(her, Lines.ACK_FOLLOW, Map.of()), 10, ".ack_follow.4", 100),
            new Step("out", her -> {
                TestMedical.down(her, true);
                TestMedical.out(her, true);
            }, 5, ".react.out.", 60));

    private static int stage = -3, ticks, passed;
    private static final List<String> FAILED = new ArrayList<>();
    private static volatile @Nullable CompanionEntity her;

    private VoiceScenes() {}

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
                onServer(VoiceScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= STEPS.size()) {
                    if (ticks == 1) LOG.info("voice scenes: {} of {} heard{}", passed, STEPS.size(), FAILED.isEmpty() ? "" : "; not: " + FAILED);
                    if (ticks > 40) MC.stop();
                    return;
                }
                Step step = STEPS.get(stage);
                CompanionEntity c = her;
                if (c == null || ticks < (stage == 0 ? 100 : 1)) return;
                int start = stage == 0 ? 100 : 1;
                if (ticks == start) onServer(p -> step.act().accept(c));
                if (ticks == start + step.listenAfter()) {
                    ResourceLocation heard = Voices.hearing(c.getId());
                    boolean ok = heard != null && heard.getPath().contains(step.heard());
                    if (ok) passed++;
                    else FAILED.add(step.name());
                    LOG.info("voice scenes: {} {}: {}", ok ? "heard" : "NOT HEARD", step.name(), heard);
                    Screenshot.grab(MC.gameDirectory, "apoc-companion_voice_" + step.name() + ".png", MC.getMainRenderTarget(), m -> {});
                }
                if (ticks >= start + Math.max(step.listenAfter() + 1, step.next())) next(stage + 1);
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

    /** The player on the flat ground, looking at 千两, his, four blocks ahead. */
    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 0.5, GROUND, 0.5, 0, 5);
        CompanionEntity c = ApocCompanion.COMPANION.get().create(level);
        c.moveTo(0.5, GROUND, 4.5, 180, 0);
        c.setYHeadRot(180);
        c.setOwnerUUID(player.getUUID());
        c.setOutfit(Outfit.FIELD);
        c.setCustomName(net.minecraft.network.chat.Component.translatable("apoc_companion.senryou"));
        level.addFreshEntity(c);
        her = c;
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-voice", "");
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
