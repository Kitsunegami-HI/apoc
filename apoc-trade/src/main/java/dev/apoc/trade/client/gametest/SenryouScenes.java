package dev.apoc.trade.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.senryou.SenryouBlocks;
import dev.apoc.trade.senryou.SenryouTruckBlock;
import java.io.IOException;
import java.nio.file.Path;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): 千両屋, the shopkeeper's truck with its stall open, photographed in a flat world
 * ({@code ./gradlew :apoc-trade:runClient -PtradeScenes=senryou}): from the front three-quarter, the shop side, the back
 * three-quarter, the counter close with the maneki-neko; the rear doors from behind on the shop side, shut and open, and
 * through them into the box; the front three-quarter and the shop side at night with the lanterns lit; last, the shop
 * side with a merchant standing in for the shopkeeper, for scale. Pictures go to
 * {@code screenshots/apoc-trade-senryou_<shot>.png}; then the client quits.
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class SenryouScenes {
    static final String MODE = "senryou";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.trade.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();

    /**
     * A picture: where the eye is and what it looks at, from the template's corner; whether it is night, whether the rear
     * doors are open, whether a merchant stands in for the shopkeeper.
     */
    private record Shot(String name, double ex, double ey, double ez, double tx, double ty, double tz, boolean night, boolean open,
                        boolean standIn) {}

    // The template: x 0 is the shop lane, the truck x 1..3, its nose to the north (z 0), its wheels at y 0.
    private static final Shot[] SHOTS = {
            new Shot("front", -2.4, 3.4, -2.8, 2.3, 2.1, 3.2, false, false, false),
            new Shot("side", -4.4, 2.3, 3.5, 2.0, 2.2, 3.5, false, false, false),
            new Shot("back", 7.0, 3.4, 9.7, 2.4, 2.1, 3.4, false, false, false),
            new Shot("counter", -0.9, 2.15, 2.55, 1.5, 1.8, 3.55, false, false, false),
            new Shot("rear_shut", -2.2, 3.0, 11.6, 2.2, 1.8, 5.6, false, false, false),
            new Shot("rear_open", -2.2, 3.0, 11.6, 2.2, 1.8, 5.6, false, true, false),
            new Shot("rear_inside", 2.5, 2.3, 10.2, 2.5, 1.6, 4.0, false, true, false),
            new Shot("night_front", -2.4, 3.4, -2.8, 2.3, 2.1, 3.2, true, false, false),
            new Shot("night_side", -4.4, 2.3, 3.5, 2.0, 2.2, 3.5, true, false, false),
            new Shot("stand_in", -3.6, 2.0, 4.6, 2.5, 1.9, 4.4, false, false, true),
    };
    private static final int SETTLE_TICKS = 80, SHOT_TICKS = 40, NIGHT_TICKS = 70;

    private enum Stage { TITLE, LOADING, BUILT, SHOOTING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static volatile @Nullable BlockPos origin;

    private SenryouScenes() {}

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
                } else if (MC.screen instanceof TitleScreen && ticks > 5 && MC.getOverlay() == null) {
                    MC.getWindow().setWindowed(1600, 900);
                    MC.resizeDisplay();
                    createWorld();
                    next(Stage.LOADING);
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(SenryouScenes::build);
                next(Stage.BUILT);
            }
            case BUILT -> {
                if (origin == null || ticks < SETTLE_TICKS) return;
                index = 0;
                onServer(p -> frame(p, SHOTS[0]));
                next(Stage.SHOOTING);
            }
            case SHOOTING -> {
                Shot shot = SHOTS[index];
                if (ticks < (shot.night() && (index == 0 || !SHOTS[index - 1].night()) ? NIGHT_TICKS : SHOT_TICKS)) return;
                grab(shot.name());
                if (++index < SHOTS.length) {
                    Shot then = SHOTS[index];
                    onServer(p -> frame(p, then));
                    next(Stage.SHOOTING);
                } else {
                    next(Stage.DONE);
                    MC.execute(() -> {
                        LOG.info("apoc-trade senryou scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                        MC.stop();
                    });
                }
            }
            default -> {}
        }
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
    }

    private static void grab(String shot) {
        String name = "apoc-trade-senryou_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-trade senryou scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** The time of day, the rear doors, the stand-in, and the eye where the shot wants it. */
    private static void frame(ServerPlayer p, Shot shot) {
        ServerLevel level = p.server.overworld();
        level.setDayTime(shot.night() ? 18000 : 6000);
        BlockPos o = origin;
        // The truck's nose-left-bottom cell is the template's (1, 0, 0).
        BlockState nose = level.getBlockState(o.offset(1, 0, 0));
        if (nose.is(SenryouBlocks.TRUCK.get())) SenryouTruckBlock.setOpen(level, o.offset(1, 0, 0), nose, shot.open(), null);
        level.getEntities(Merchant.TYPE.get(), m -> true).forEach(Merchant::discard);
        if (shot.standIn()) {
            // A merchant where the shopkeeper will stand: in the aisle, on the box's floor, facing the counter.
            Merchant m = new Merchant(Merchant.TYPE.get(), level);
            m.setMerchant(ApocTrade.id("scavengers"));
            m.setNoAi(true);
            m.moveTo(o.getX() + 2.5, o.getY() + 0.75, o.getZ() + 4.5, 90, 0);
            m.setYHeadRot(90);
            m.setYBodyRot(90);
            level.addFreshEntity(m);
        }
        double dx = shot.tx() - shot.ex(), dy = shot.ty() - shot.ey(), dz = shot.tz() - shot.ez();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.teleportTo(level, o.getX() + shot.ex(), o.getY() + shot.ey() - p.getEyeHeight(), o.getZ() + shot.ez(), yaw, pitch);
    }

    /** The shop on the flat ground, well off the spawn; noon, clear, flying. */
    private static void build(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        BlockPos o = p.blockPosition().offset(300, 0, 300);
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-12, 0, -12), o.offset(16, 10, 20))) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        StructureTemplate shop = level.getStructureManager().get(ApocTrade.id("senryou_ya"))
                .orElseThrow(() -> new IllegalStateException("no template apoc_trade:senryou_ya"));
        // Its shopkeeper's marker is apoc-ark's to put her in by; here it is left out.
        shop.placeInWorld(level, o, o, new StructurePlaceSettings().addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK), level.random, Block.UPDATE_ALL);
        origin = o;
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        frame(p, SHOTS[0]);
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-trade-senryou", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
