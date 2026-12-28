package dev.apoc.facility.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.radiation.Flare;
import dev.apoc.facility.radiation.RadiationSourceBlock;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.fx.client.veil.Veils;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only, with {@code -PfacilityScenes=flare}: a radiation source that shows its flares, under the open hatch of a mock
 * ship's deck on the ice (her measures are those of the icebreaker's waist; the core is sea lanterns). A round of it for each
 * view: quiet, rising, bright and falling, at noon and at night, in clear air and in that of the frozen sea; the log says what was
 * heard, and when.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class FlareScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = "flare".equals(System.getProperty("apoc.facility.scenes"));
    /** The layer of the ice and of the water's face; the deck's plate; and the source, amidships. */
    private static final int ICE = -55, DECK = ICE + 8;
    private static final BlockPos SOURCE = new BlockPos(0, ICE - 5, 0);
    private static final int QUIET = 220, RISE = 60, BRIGHT = 60, FALL = 60;
    private static final int SETTLE = 40;

    /** What the air is like: as it is without anything, or the frozen sea's (apoc-land's {@code ice_sea}, copied here for this). */
    private enum Air { CLEAR, SEA }

    private record View(String name, Vec3 eye, Vec3 at) {}

    private record Round(View view, long time, Air air) {
        String name() {
            return view.name + (time == 6000 ? "_noon" : "_night") + (air == Air.SEA ? "_sea" : "");
        }
    }

    private static final View DECK_VIEW = new View("deck", new Vec3(-15.5, DECK + 2.62, -9.5), new Vec3(2, DECK + 5, 1)),
            PLANK = new View("plank", new Vec3(-3.2, DECK + 2.62, 0.5), new Vec3(1, ICE + 1, 0.6)),
            HALL = new View("hall", new Vec3(-6.2, ICE + 5.62, -5.5), new Vec3(1.5, ICE + 1.5, 1)),
            AT_80 = new View("at80", new Vec3(34, ICE + 2.62, 72), new Vec3(0, ICE + 24, 0)),
            AT_128 = new View("at128", new Vec3(54, ICE + 2.62, 116), new Vec3(0, ICE + 24, 0)),
            BOW = new View("bow", new Vec3(-118, ICE + 2.62, 30), new Vec3(0, ICE + 28, 0));
    private static final List<Round> ROUNDS = rounds();

    private enum Stage { TITLE, LOADING, WARMING, ROUNDS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static boolean started;
    private static volatile boolean built;
    private static @Nullable String due;

    private FlareScenes() {}

    private static List<Round> rounds() {
        List<Round> out = new ArrayList<>();
        for (long time : new long[] {6000, 18000}) for (View view : List.of(DECK_VIEW, PLANK, HALL, AT_80, AT_128, BOW)) out.add(new Round(view, time, Air.SEA));
        for (View view : List.of(DECK_VIEW, AT_80, AT_128)) out.add(new Round(view, 6000, Air.CLEAR));
        out.add(new Round(AT_128, 18000, Air.CLEAR));
        return out;
    }

    private static Flare flare() {
        return new Flare(QUIET, RISE, BRIGHT, FALL, 24);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 720);
                    mc.options.renderDistance().set(12);
                    // Not to be heard, but not off: then the game would play none of it, and there would be nothing to log.
                    mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0005);
                    mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-flare");
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.showSubtitles().set(true);
                mc.getSoundManager().addListener((sound, events, range) -> {
                    if (!sound.getLocation().getNamespace().equals(ApocFacility.MODID)) return;
                    long now = mc.level.getGameTime();
                    LOG.info("apoc-facility flare: {} at {} of the round, share {}, loud {}, at {} {} {}", sound.getLocation().getPath(), Math.floorMod(now, flare().round()),
                            flare().share(now), sound.getVolume(), Mth.floor(sound.getX()), Mth.floor(sound.getY()), Mth.floor(sound.getZ()));
                });
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    build(server.overworld());
                    built = true;
                });
                stage = Stage.WARMING;
                ticks = 0;
            }
            case WARMING -> {
                if (!built) return;
                if (++ticks == 100) mc.levelRenderer.allChanged();
                if (ticks < 160) return;
                stage = Stage.ROUNDS;
                next(mc);
            }
            case ROUNDS -> {
                look(mc);
                int t = Math.floorMod(mc.level.getGameTime(), flare().round());
                if (!started) {
                    // Each view begins with a round of its own, once there has been time to draw what is there.
                    if (++ticks < SETTLE || t != 0) return;
                    started = true;
                }
                Round round = ROUNDS.get(index);
                boolean words = round.view == DECK_VIEW && round.air == Air.SEA;
                if (t == QUIET - Flare.WARNS - 20) due = "quiet";
                else if (t == QUIET - 12 && words) mc.options.hideGui = false;
                else if (t == QUIET - 5 && words) due = "knocks";
                else if (t == QUIET + RISE / 2) due = "rising";
                else if (t == QUIET + RISE + BRIGHT / 2) due = "bright";
                else if (t == QUIET + RISE + BRIGHT + FALL / 2) due = "falling";
                else if (t == QUIET + RISE + BRIGHT + FALL - 5) next(mc);
            }
            case DONE -> {
                if (++ticks == 20) mc.stop();
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ON || stage != Stage.ROUNDS) return;
        Minecraft mc = Minecraft.getInstance();
        look(mc);
        if (due == null) return;
        String name = "apoc-facility-flare-" + ROUNDS.get(index).name() + "-" + due + ".png";
        due = null;
        LOG.info("apoc-facility flare: {}: {} beams, {} veils, share {}", name, LightBeams.shown(), Veils.shown(), flare().share(mc.level.getGameTime()));
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-facility scene {}: {}", name, m.getString()));
        mc.options.hideGui = true;
    }

    private static void next(Minecraft mc) {
        ticks = 0;
        started = false;
        mc.options.hideGui = true;
        if (++index >= ROUNDS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-facility scenes done: screenshots at {}", mc.gameDirectory.toPath().resolve("screenshots"));
            return;
        }
        Round round = ROUNDS.get(index);
        if (round.air == Air.SEA) FxClient.atmosphere(ApocFacility.id("gametest"), ApocFacility.id("gametest/ice_sea"), 1, 0, 0, AtmosphereOptions.NONE);
        else FxClient.clearAtmosphere(ApocFacility.id("gametest"), 0);
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            server.overworld().setDayTime(round.time);
            Vec3 way = round.view.at.subtract(round.view.eye);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.getAbilities().mayfly = p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.teleportTo(server.overworld(), round.view.eye.x, round.view.eye.y - p.getEyeHeight(), round.view.eye.z, yaw(way), pitch(way));
            }
        });
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static float pitch(Vec3 way) {
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private static void look(Minecraft mc) {
        if (mc.player == null) return;
        View view = ROUNDS.get(index).view;
        Vec3 way = view.at.subtract(view.eye);
        mc.player.setPos(view.eye.x, view.eye.y - mc.player.getEyeHeight(), view.eye.z);
        mc.player.setYRot(yaw(way));
        mc.player.setXRot(pitch(way));
        mc.player.yRotO = yaw(way);
        mc.player.xRotO = pitch(way);
    }

    private static void fill(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) level.setBlock(p, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void build(ServerLevel level) {
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
        level.setWeatherParameters(12000, 0, false, false);
        // All of it is to be there, also what is further off than the player sees.
        for (int x = -160 >> 4; x <= 90 >> 4; x++) for (int z = -60 >> 4; z <= 150 >> 4; z++) level.setChunkForced(x, z, true);
        fill(level, -160, -60, -60, 90, ICE - 1, 150, Blocks.PACKED_ICE.defaultBlockState());
        fill(level, -160, ICE, -60, 90, ICE, 150, Blocks.SNOW_BLOCK.defaultBlockState());

        BlockState plate = Blocks.GRAY_CONCRETE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        // Her hull, twenty-nine wide, with nothing in it but the hall; the house before that, and the after house.
        fill(level, -83, ICE - 7, -19, 61, DECK, 9, plate);
        fill(level, -55, DECK + 1, -19, -19, DECK + 20, 9, Blocks.RED_TERRACOTTA.defaultBlockState());
        fill(level, -55, DECK + 17, -15, -55, DECK + 18, 5, Blocks.GRAY_STAINED_GLASS.defaultBlockState());
        fill(level, 19, DECK + 1, -19, 44, DECK + 6, 9, Blocks.RED_TERRACOTTA.defaultBlockState());
        // The hall, the sea in it, and the port hatch open over the pit.
        fill(level, -10, ICE - 6, -14, 13, DECK - 1, 4, air);
        fill(level, -10, ICE - 7, -14, 13, ICE - 7, 4, LandBlocks.SPRING_STONE.get().defaultBlockState());
        fill(level, -10, ICE - 6, -14, 13, ICE, 4, Blocks.WATER.defaultBlockState());
        fill(level, -10, ICE + 3, -14, -6, ICE + 3, 4, MilitaryBlocks.METAL_CATWALK.get().defaultBlockState());
        fill(level, -4, DECK, -4, 8, DECK, 4, air);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            double from = Math.sqrt(x * x + z * z);
            // The vessel's wall, gone on one side low down; and what shines in it.
            if (from > 3.3 && from < 4.4) fill(level, x, x > 1 ? ICE - 2 : ICE - 6, z, x, ICE - 1, z, plate);
            else if (from < 2.6) fill(level, x, ICE - 6, z, x, ICE - 4 + (x + z & 1), z, Blocks.SEA_LANTERN.defaultBlockState());
        }
        level.setBlock(SOURCE, FacilityBlocks.RADIATION_SOURCE.get().defaultBlockState().setValue(RadiationSourceBlock.WATERLOGGED, true), Block.UPDATE_ALL);
        if (level.getBlockEntity(SOURCE) instanceof RadiationSourceBlockEntity source) {
            source.loadWithComponents(data(), level.registryAccess());
            level.sendBlockUpdated(SOURCE, source.getBlockState(), source.getBlockState(), Block.UPDATE_CLIENTS);
        }
        // The frozen sea's water and cold: its chunks are all there by now.
        CommandSourceStack commands = level.getServer().createCommandSourceStack().withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(commands, "gamerule commandModificationBlockLimit 40000000");
        level.getServer().getCommands().performPrefixedCommand(commands, "fillbiome -160 -64 -60 90 40 150 " + Biomes.FROZEN_OCEAN.location());
    }

    private static CompoundTag data() {
        try {
            return TagParser.parseTag("{radius: 17, strength: 8, flare: {quiet: %d, rise: %d, bright: %d, fall: %d, strength: 24}, glow: {pit: [0.0d, 5.4d, 0.0d], wide: 3.5d, high: 96, pipes: [[0, 9, -5], [-40, 9, -5], [-83, 9, -5]], hull: [[-83, -3, -19], [61, 33, 9]]}}"
                    .formatted(QUIET, RISE, BRIGHT, FALL));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
