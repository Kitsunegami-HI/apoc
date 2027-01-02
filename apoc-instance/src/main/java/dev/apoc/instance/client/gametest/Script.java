package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.Instances;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;

/**
 * Development only: a script gone through in the client, step by step, in a world of its own. Each step waits for what should
 * come of it, says so in the log, and is photographed; when one does not come about, the rest is left.
 */
final class Script {
    private static final Logger LOG = LogUtils.getLogger();
    private final int giveUp;
    private static final Minecraft MC = Minecraft.getInstance();

    /**
     * @param act    what is done, on the server
     * @param client and on the client, right after
     * @param until  when it has come about, as the client sees it
     * @param settle ticks to wait then, before the picture
     */
    record Step(String name, Consumer<ServerPlayer> act, Runnable client, BooleanSupplier until, int settle) {}

    private enum Stage { TITLE, LOADING, STEPS, DONE }

    private final String name;
    private final List<Step> steps;
    private final Consumer<MinecraftServer> look;
    private final Runnable world;
    private Stage stage = Stage.TITLE;
    private int ticks, waited, index;
    private boolean begun, happened;

    /** @param look what is looked at on the server each tick, for {@code until} to go by */
    Script(String name, List<Step> steps, Consumer<MinecraftServer> look) {
        this(name, steps, look, 600);
    }

    /** @param giveUp how many ticks a step is waited for */
    Script(String name, List<Step> steps, Consumer<MinecraftServer> look, int giveUp) {
        this(name, steps, look, giveUp, () -> InstanceScenes.createWorld(MC));
    }

    /** @param world makes the world it is gone through in, if not the flat one */
    Script(String name, List<Step> steps, Consumer<MinecraftServer> look, int giveUp, Runnable world) {
        this.world = world;
        this.giveUp = giveUp;
        this.name = name;
        this.steps = steps;
        this.look = look;
    }

    /** Each tick of the client. */
    void tick() {
        MinecraftServer server = MC.getSingleplayerServer();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    world.run();
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || server == null || ++ticks < 100) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                stage = Stage.STEPS;
            }
            case STEPS -> step(server, steps.get(index));
            default -> {}
        }
    }

    private void step(MinecraftServer server, Step step) {
        if (MC.player == null || MC.level == null) return;
        server.execute(() -> look.accept(server));
        if (!begun) {
            begun = true;
            happened = false;
            ticks = waited = 0;
            server.execute(() -> {
                step.act.accept(player(server));
                MC.execute(step.client);
            });
            return;
        }
        // Some ticks for it to get to the server and back before looking whether it has come about.
        if (!happened && ++waited > 4 && (step.until.getAsBoolean() || waited > giveUp)) {
            happened = true;
            LOG.info("{} {} {} after {} ticks", name.toUpperCase(java.util.Locale.ROOT), step.name, waited > giveUp ? "DID NOT HAPPEN" : "happened", waited);
        }
        if (!happened || ++ticks < step.settle) return;
        LOG.info("{} {} is drawn at {} frames a second", name.toUpperCase(java.util.Locale.ROOT), step.name, MC.getFps());
        Screenshot.grab(MC.gameDirectory, String.format("%s-%02d-%s.png", name, index, step.name), MC.getMainRenderTarget(), said -> {});
        server.execute(() -> {
            ServerPlayer p = player(server);
            LOG.info("{} {}: he is in {} at {}, with {}; instances {}", name.toUpperCase(java.util.Locale.ROOT), step.name, p.level().dimension().location(), p.blockPosition().toShortString(),
                    p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(12), e -> e != p && EntityType.getKey(e.getType()).getNamespace().equals("apoc_companion"))
                            .stream().map(e -> e.getName().getString()).toList(),
                    Instances.of(server).all().stream().map(i -> i + " " + i.phase().getSerializedName() + " " + i.active()).toList());
        });
        begun = false;
        // What has not come about would only have the rest wait for it in vain.
        boolean lost = waited > giveUp;
        if (++index < steps.size() && !lost) return;
        stage = Stage.DONE;
        LOG.info("{} {}", name.toUpperCase(java.util.Locale.ROOT), lost ? "BROKEN OFF" : "done");
        server.execute(() -> MC.execute(MC::stop));
    }

    static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }
}
