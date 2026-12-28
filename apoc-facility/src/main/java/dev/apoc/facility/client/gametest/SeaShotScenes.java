package dev.apoc.facility.client.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.worldgen.SeaStructure;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CloudStatus;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.slf4j.Logger;

/**
 * Development only (excluded from jar): photographs a building of the large sea set where the ordinary world puts it, from places given in the building's own numbers,
 * however it is turned there. {@code -PfacilityScenes=sea_shots:<file.json>}:
 *
 * <pre>{@code
 * {"seed": 1, "structure": "icebreaker", "root": [76, -11, -17], "wait": 900, "nth": 0,
 *  "shots": [{"out": "C:/.../bow.png", "eye": [-4, 2.62, 30], "look": [28, 8, 6], "fov": 74, "time": 6000, "round": 190, "settle": 60}]}
 * }</pre>
 *
 * {@code root}: the north-west lower corner of the piece it starts with, in its script's numbers. {@code round}: how many seconds into a round of the game time's 240 (that
 * of the icebreaker's reactor) the picture is taken. {@code nth}: not the nearest of them, but one after it. {@code "search": true}: if an iceberg is in the way, from the
 * nearest place as far off from which one does see what is looked at. {@code "lamps": [[x, y, z], ...]}: light in these cells while the picture is taken, as if somebody stood
 * there with a lamp: below her deck it is black. The animals there are taken away. {@code "run": "apoc_facility reactor blast"}: a command, as the shot is set up, by
 * whoever looks; what it does shows once {@code settle} ticks have gone by. {@code "gui": true}: with what is drawn over the picture, such as a flash. With
 * {@code "spectator": true} in the job nobody is there to be hurt.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class SeaShotScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String JOB = System.getProperty("apoc.facility.scenes", "");
    private static final boolean ON = JOB.startsWith("sea_shots:");
    private static final int ROUND = 240 * 20;

    private record Shot(Vec3 eye, Vec3 look, double fov, long time, int round, int settle, boolean search, List<Vec3> lamps, String run, boolean gui, Path out) {}

    private enum Stage { TITLE, LOADING, FINDING, GENERATING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static JsonObject job;
    private static final List<Shot> shots = new ArrayList<>();
    private static int t, shot;
    private static volatile boolean found;
    private static volatile Vec3 corner;
    private static volatile Rotation turned = Rotation.NONE;
    /** From where the shot is taken, in the world. */
    private static volatile Vec3 eye = Vec3.ZERO;
    /** Where there is a lamp for the picture that is being taken. */
    private static final List<BlockPos> lit = new ArrayList<>();

    private SeaShotScenes() {}

    private static Vec3 vec(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }

    private static void read() {
        try {
            job = JsonParser.parseString(Files.readString(Path.of(JOB.substring(10)))).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("No job at " + JOB, e);
        }
        for (JsonElement e : job.getAsJsonArray("shots")) {
            JsonObject o = e.getAsJsonObject();
            shots.add(new Shot(vec(o.get("eye")), vec(o.get("look")), o.has("fov") ? o.get("fov").getAsDouble() : 70, o.has("time") ? o.get("time").getAsLong() : 6000,
                    o.has("round") ? 20 * o.get("round").getAsInt() : 0, o.has("settle") ? o.get("settle").getAsInt() : 60, o.has("search"),
                    o.has("lamps") ? o.getAsJsonArray("lamps").asList().stream().map(SeaShotScenes::vec).toList() : List.of(),
                    o.has("run") ? o.get("run").getAsString() : "", o.has("gui"), Path.of(o.get("out").getAsString())));
        }
    }

    /** From the building's numbers to the world's. */
    private static Vec3 there(Vec3 at) {
        return StructureTemplate.transform(at.subtract(vec(job.get("root"))), Mirror.NONE, turned, BlockPos.ZERO).add(corner);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        t++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    read();
                    mc.getWindow().setWindowed(1600, 900);
                    mc.options.renderDistance().set(20);
                    mc.options.cloudStatus().set(CloudStatus.OFF);
                    mc.resizeDisplay();
                    MallSiteScenes.createWorld(mc, "apoc-facility-sea-shots", job.get("seed").getAsLong());
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || server == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                server.execute(() -> {
                    find(server.overworld());
                    go(server, shots.getFirst());
                    found = true;
                });
                stage = Stage.FINDING;
            }
            case FINDING -> {
                if (!found) return;
                stage = Stage.GENERATING;
                t = 0;
            }
            case GENERATING -> {
                look(mc, shots.getFirst());
                if (t < (job.has("wait") ? job.get("wait").getAsInt() : 900)) return;
                mc.levelRenderer.allChanged();
                stage = Stage.SHOTS;
                turn(server, 0);
            }
            case SHOTS -> {
                Shot s = shots.get(shot);
                look(mc, s);
                mc.options.hideGui = !s.gui;
                if (mc.getWindow().getWidth() < 2) {                // somebody has minimized the window: the picture is taken all the same
                    mc.getWindow().setWidth(1600);
                    mc.getWindow().setHeight(900);
                    mc.resizeDisplay();
                    t = 0;
                }
                if (t < s.settle + (shot == 0 ? 100 : 0)) return;
                try {
                    Files.createDirectories(s.out.toAbsolutePath().getParent());
                    try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        image.writeToFile(s.out);
                    }
                    LOG.info("apoc-facility sea shots: wrote {}, {} fps, {} s into the round", s.out, mc.getFps(), mc.level.getGameTime() % ROUND / 20);
                } catch (IOException e) {
                    LOG.error("apoc-facility sea shots: {} cannot be written", s.out, e);
                }
                if (shot + 1 < shots.size()) turn(server, shot + 1);
                else {
                    stage = Stage.DONE;
                    t = 0;
                }
            }
            case DONE -> {
                if (t == 20) mc.stop();
            }
        }
    }

    private static void find(ServerLevel level) {
        Structure what = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id(job.get("structure").getAsString())));
        RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, ApocFacility.id("sea"))).placement();
        var land = level.getChunkSource().getGenerator();
        int nth = job.has("nth") ? job.get("nth").getAsInt() : 0;
        for (int ring = 0; ring < 80; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    ChunkPos at = grid.getPotentialStructureChunk(level.getSeed(), x * grid.spacing(), z * grid.spacing());
                    if (!grid.applyAdditionalChunkRestrictions(at.x, at.z, level.getSeed())) continue;
                    StructureStart start = what.generate(level.registryAccess(), land, land.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0,
                            LevelHeightAccessor.create(-64, 384), what.biomes()::contains);
                    if (!start.isValid() || nth-- > 0) continue;
                    PoolElementStructurePiece root = (PoolElementStructurePiece) start.getPieces().getFirst();
                    corner = Vec3.atLowerCornerOf(root.getPosition());
                    turned = root.getRotation();
                    LOG.info("apoc-facility sea shots: {} in {}, turned {}", start.getBoundingBox(), at, turned);
                    if (what instanceof SeaStructure) return;
                }
            }
        }
        throw new IllegalStateException("None of them anywhere near");
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        if (ON && stage == Stage.SHOTS) look(Minecraft.getInstance(), shots.get(shot));
    }

    @SubscribeEvent
    static void angle(ViewportEvent.ComputeFov event) {
        if (ON && stage == Stage.SHOTS) event.setFOV(shots.get(shot).fov);
    }

    private static void turn(MinecraftServer server, int to) {
        shot = to;
        t = 0;
        server.execute(() -> go(server, shots.get(to)));
    }

    private static void go(MinecraftServer server, Shot s) {
        ServerLevel level = server.overworld();
        // So that the picture is taken at that moment of a round.
        if (s.round > 0) ((ServerLevelData) level.getLevelData()).setGameTime((level.getGameTime() / ROUND + 1) * ROUND + s.round - s.settle);
        level.setDayTime(s.time);
        level.setWeatherParameters(100000, 0, false, false);
        lit.forEach(p -> level.removeBlock(p, false));
        lit.clear();
        for (Vec3 lamp : s.lamps) {
            BlockPos at = BlockPos.containing(there(lamp.add(0.5, 0.5, 0.5)));
            if (level.getBlockState(at).isAir() && level.setBlockAndUpdate(at, Blocks.LIGHT.defaultBlockState())) lit.add(at);
        }
        eye = s.search ? open(level, there(s.eye), there(s.look)) : there(s.eye);
        Vec3 way = there(s.look).subtract(eye);
        level.getEntitiesOfClass(Animal.class, new AABB(eye, eye).inflate(120)).forEach(Animal::discard);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.getAbilities().mayfly = p.getAbilities().flying = p.getAbilities().invulnerable = true;
            p.onUpdateAbilities();
            if (job.has("spectator")) p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(level, eye.x, eye.y - p.getEyeHeight(), eye.z, yaw(way), pitch(way));
            if (!s.run.isEmpty()) server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), s.run);
        }
    }

    /** Round what is looked at, from {@code from} a few degrees at a time to either side: the first place on open ice with nothing before it. */
    private static Vec3 open(ServerLevel level, Vec3 from, Vec3 look) {
        for (int k = 0; k < 120; k++) {
            Vec3 at = look.add(from.subtract(look).yRot((k + 1) / 2 * (k % 2 == 0 ? 3 : -3) * Mth.DEG_TO_RAD));
            BlockPos feet = BlockPos.containing(at.x, at.y - 1.6, at.z);
            if (BlockPos.betweenClosedStream(feet.offset(-3, 0, -3), feet.offset(3, 3, 3)).anyMatch(p -> level.getBlockState(p).blocksMotion()) || !level.getBlockState(feet.below()).blocksMotion()) continue;
            var hit = level.clip(new ClipContext(at, look, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(look) < 30) return at;
        }
        LOG.warn("apoc-facility sea shots: there is an iceberg wherever one looks from");
        return from;
    }

    private static void look(Minecraft mc, Shot s) {
        if (mc.player == null || corner == null) return;
        Vec3 way = there(s.look).subtract(eye);
        mc.player.setPos(eye.x, eye.y - mc.player.getEyeHeight(), eye.z);
        mc.player.setYRot(mc.player.yRotO = yaw(way));
        mc.player.setXRot(mc.player.xRotO = pitch(way));
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static float pitch(Vec3 way) {
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }
}
