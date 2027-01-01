package dev.apoc.facility.client.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.slf4j.Logger;

/**
 * Development only: photographs what a job file of tools/preview puts up, in the game itself, with
 * {@code -PfacilityScenes=job:<file.json>}. Of its {@code scene} it takes block, fill, blocks and template; of its
 * {@code shots} those with an eye, a look and an out. A shot may say its {@code time} of day (6000), and {@code settle}
 * ticks to wait before it is taken; with {@code items}, up to 54 ids, those are shown in a chest's screen. y = 0 of the
 * job is the first block above the ground.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class JobScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String JOB = System.getProperty("apoc.facility.scenes", "");
    private static final boolean ENABLED = JOB.startsWith("job:");
    private static final int GROUND = -60;

    private record Shot(Vec3 eye, Vec3 look, double fov, long time, int settle, List<ItemStack> items, Path out) {}

    private enum Stage { TITLE, LOADING, BUILDING, SHOTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static JsonObject job;
    private static final List<Shot> shots = new ArrayList<>();
    private static int t, shot;
    private static volatile boolean built;

    private JobScenes() {}

    private static Vec3 vec(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble() + GROUND, a.get(2).getAsDouble());
    }

    private static BlockPos pos(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt() + GROUND, a.get(2).getAsInt());
    }

    private static void read() {
        try {
            job = JsonParser.parseString(Files.readString(Path.of(JOB.substring(4)))).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("No job at " + JOB, e);
        }
        for (JsonElement e : job.getAsJsonArray("shots")) {
            JsonObject o = e.getAsJsonObject();
            if (!o.has("eye") || !o.has("out")) continue;
            shots.add(new Shot(vec(o.get("eye")), vec(o.get("look")), o.has("fov") ? o.get("fov").getAsDouble() : 70, o.has("time") ? o.get("time").getAsLong() : 6000,
                    o.has("settle") ? o.get("settle").getAsInt() : 60, items(o), Path.of(o.get("out").getAsString())));
        }
        if (shots.isEmpty()) throw new IllegalStateException("No shot with an eye, a look and an out in " + JOB);
    }

    private static List<ItemStack> items(JsonObject shot) {
        List<ItemStack> items = new ArrayList<>();
        if (shot.has("items")) for (JsonElement id : shot.getAsJsonArray("items")) items.add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.getAsString()))));
        return items;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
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
                    FacilityScenes.createFlatWorld(mc, "apoc-facility-job");
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
                    t = 0;
                    return;
                }
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    try {
                        go(server, shots.getFirst());
                        build(server.overworld());
                        if (job.has("commands")) for (JsonElement c : job.getAsJsonArray("commands")) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c.getAsString());
                    } catch (Exception e) {
                        LOG.error("apoc-facility job: the scene cannot be built", e);
                    }
                    built = true;
                });
                stage = Stage.BUILDING;
                t = 0;
            }
            case BUILDING -> {
                if (!built) t = 0;
                if (t < 100) return;
                stage = Stage.SHOTS;
                turn(mc, 0);
            }
            case SHOTS -> {
                Shot s = shots.get(shot);
                look(mc, s);
                if (t < s.settle() + (shot == 0 ? 60 : 0)) return;
                try {
                    Files.createDirectories(s.out().toAbsolutePath().getParent());
                    try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        image.writeToFile(s.out());
                    }
                    LOG.info("apoc-facility job: wrote {}", s.out());
                } catch (IOException e) {
                    LOG.error("apoc-facility job: {} cannot be written", s.out(), e);
                }
                if (shot + 1 < shots.size()) turn(mc, shot + 1);
                else {
                    stage = Stage.DONE;
                    t = 0;
                    mc.options.hideGui = false;
                }
            }
            case DONE -> {
                if (t == 20) mc.stop();
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        if (ENABLED && stage == Stage.SHOTS) look(Minecraft.getInstance(), shots.get(shot));
    }

    /** The angle of the job, as the previewer has it: any at all, and no wider for flying. */
    @SubscribeEvent
    static void angle(ViewportEvent.ComputeFov event) {
        if (ENABLED && stage == Stage.SHOTS) event.setFOV(shots.get(shot).fov());
    }

    private static void turn(Minecraft mc, int to) {
        shot = to;
        t = 0;
        Shot s = shots.get(to);
        MinecraftServer server = mc.getSingleplayerServer();
        if (server != null) server.execute(() -> go(server, s));
    }

    private static void go(MinecraftServer server, Shot s) {
        server.overworld().setDayTime(s.time());
        Vec3 way = s.look().subtract(s.eye());
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.getAbilities().mayfly = p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(server.overworld(), s.eye().x, s.eye().y - p.getEyeHeight(), s.eye().z, yaw(way), pitch(way));
            p.closeContainer();
            if (s.items().isEmpty()) continue;
            SimpleContainer chest = new SimpleContainer(54);
            for (int i = 0; i < Math.min(54, s.items().size()); i++) chest.setItem(i, s.items().get(i).copy());
            p.openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.sixRows(id, inventory, chest), Component.literal("Items")));
        }
    }

    private static void look(Minecraft mc, Shot s) {
        if (mc.player == null) return;
        Vec3 way = s.look().subtract(s.eye());
        mc.player.setPos(s.eye().x, s.eye().y - mc.player.getEyeHeight(), s.eye().z);
        mc.player.setYRot(mc.player.yRotO = yaw(way));
        mc.player.setXRot(mc.player.xRotO = pitch(way));
    }

    private static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
    }

    private static float pitch(Vec3 way) {
        return (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
    }

    private static void put(ServerLevel level, BlockPos at, String state) {
        try {
            BlockState s = BlockStateParser.parseForBlock(level.registryAccess().lookupOrThrow(BuiltInRegistries.BLOCK.key()), state, false).blockState();
            level.setBlock(at, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        } catch (CommandSyntaxException e) {
            LOG.error("apoc-facility job: no such block at {}: {}", at.toShortString(), e.getMessage());
        }
    }

    private static void build(ServerLevel level) {
        for (JsonElement e : job.getAsJsonArray("scene")) {
            JsonObject o = e.getAsJsonObject();
            BlockPos at = o.has("at") ? pos(o.get("at")) : new BlockPos(0, GROUND, 0);
            if (o.has("block")) put(level, at, o.get("block").getAsString());
            else if (o.has("fill")) {
                for (BlockPos p : BlockPos.betweenClosed(pos(o.get("from")), pos(o.get("to")))) put(level, p, o.get("fill").getAsString());
            } else if (o.has("blocks")) {
                for (JsonElement b : o.getAsJsonArray("blocks")) {
                    JsonArray a = b.getAsJsonArray();
                    put(level, at.offset(a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()), a.get(0).getAsString());
                }
            } else if (o.has("template")) {
                ResourceLocation id = ResourceLocation.parse(o.get("template").getAsString());
                StructureTemplate template = level.getStructureManager().get(id).orElseThrow(() -> new IllegalStateException("No template " + id));
                Rotation turn = Rotation.values()[o.has("turn") ? o.get("turn").getAsInt() / 90 & 3 : 0];
                template.placeInWorld(level, at, at, new StructurePlaceSettings().setRotation(turn), level.random, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            } else LOG.warn("apoc-facility job: the game cannot put up {}", o);
        }
    }
}
