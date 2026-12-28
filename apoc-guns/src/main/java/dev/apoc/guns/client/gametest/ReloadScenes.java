package dev.apoc.guns.client.gametest;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.client.sound.GunSoundInstance;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.gametest.TestSkills;
import dev.apoc.guns.skill.GunSkills;
import dev.apoc.lib.service.Skills;
import java.io.IOException;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): reloads by one who has not practised it and by one who has all there is to have
 * ({@code ./gradlew :apoc-guns:runClient -PgunsScenes=reload}), with a gun whose animation has the sounds in it, one with a
 * single sound for all of it, and one loaded shell by shell. The log has when each sound began, and when the hands and the
 * server were done, in milliseconds from the key; the pictures ({@code screenshots/apoc-guns-reload_<gun>_<times>_<part>.png})
 * the same moments of each. The client is silent, and quits after the last.
 */
@EventBusSubscriber(modid = ApocGuns.MODID, value = Dist.CLIENT)
public final class ReloadScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "reload".equals(System.getProperty("apoc.guns.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final List<String> GUNS = List.of("m4a1", "ump45", "m870");
    private static final double[] TIMES = {1, 0.8};
    private static final double[] PARTS = {0.3, 0.6};

    private static int stage = -3, ticks, part;
    private static long began;
    private static boolean hands, server;

    private ReloadScenes() {}

    private static String gun() {
        return GUNS.get(stage / TIMES.length);
    }

    private static double times() {
        return TIMES[stage % TIMES.length];
    }

    private static void next(int s) {
        stage = s;
        ticks = 0;
        began = 0;
        part = 0;
        hands = server = false;
    }

    private static long ms() {
        return (System.nanoTime() - began) / 1_000_000;
    }

    private static void say(String what) {
        LOG.info("reload scenes: {} x{}: {} at {} ms", gun(), times(), what, ms());
    }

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
                } else if (MC.screen instanceof TitleScreen) next(-2);
            }
            case -2 -> {
                if (ticks < 5 || MC.getOverlay() != null) return;
                MC.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
                MC.getWindow().setWindowed(1280, 800);
                MC.resizeDisplay();
                createWorld();
                next(-1);
            }
            case -1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null || ticks < 100) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                next(0);
            }
            default -> {
                if (stage >= GUNS.size() * TIMES.length) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                reload();
            }
        }
    }

    private static void reload() {
        if (ticks == 1) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("tacz", gun());
            double times = times();
            MC.getSingleplayerServer().execute(() -> {
                ServerPlayer player = MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.CREATIVE);
                ItemStack stack = GunItemBuilder.create().setId(id).setAmmoCount(3).setAmmoInBarrel(true).build(player.registryAccess());
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                TestSkills.give(player, GunSkills.of(id), Skills.RELOAD_TIME, times);
            });
            TestSkills.give(MC.player, GunSkills.of(id), Skills.RELOAD_TIME, times);
        }
        if (ticks == 60) {
            began = System.nanoTime();
            IClientPlayerGunOperator.fromLocalPlayer(MC.player).reload();
        }
        if (ticks < 66) return;
        if (!server && !IGunOperator.fromLivingEntity(MC.player).getSynReloadState().getStateType().isReloading()) {
            server = true;
            say("the server is done");
        }
        if (server && hands || ticks > 400) next(stage + 1);
    }

    /** The reload the hands are at, of the animations going on; null for none. */
    private static @Nullable ObjectAnimationRunner runner() {
        AnimationController all = TimelessAPI.getGunDisplay(MC.player.getMainHandItem()).map(display -> display.getAnimationStateMachine().getAnimationController()).orElse(null);
        for (int track = 0; all != null && track < 16; track++) {
            ObjectAnimationRunner runner = all.getAnimation(track);
            if (runner != null && runner.getTransitionTo() != null) runner = runner.getTransitionTo();
            if (runner != null && runner.getAnimation().name.startsWith("reload") && runner.isRunning()) return runner;
        }
        return null;
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage < 0 || began == 0 || hands || MC.player == null) return;
        ObjectAnimationRunner runner = runner();
        if (runner == null) {
            // Between one step and the next (a shell and the next one) there may be none for a frame.
            if (ms() > 300 && !IGunOperator.fromLivingEntity(MC.player).getSynReloadState().getStateType().isReloading()) {
                hands = true;
                say("the hands are done");
            }
            return;
        }
        double at = runner.getProgressNs() / 1e9 / runner.getAnimation().getMaxEndTimeS();
        if (part < PARTS.length && at >= PARTS[part]) {
            say(runner.getAnimation().name + " " + Math.round(at * 100) + "% through");
            Screenshot.grab(MC.gameDirectory, "apoc-guns-reload_" + gun() + "_" + times() + "_" + part++ + ".png", MC.getMainRenderTarget(), m -> {});
        }
    }

    @SubscribeEvent
    static void sound(PlaySoundEvent event) {
        if (ENABLED && stage >= 0 && began != 0 && event.getOriginalSound() instanceof GunSoundInstance sound) {
            Float pitch = ObfuscationReflectionHelper.getPrivateValue(AbstractSoundInstance.class, sound, "pitch");
            say("sound " + sound.getRegistryName() + ", pitch " + pitch);
        }
    }

    private static void createWorld() {
        String name;
        try {
            name = FileUtil.findAvailableName(MC.getLevelSource().getBaseDir(), "apoc-guns-reload", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        MC.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }
}
