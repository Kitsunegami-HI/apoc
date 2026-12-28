package dev.apoc.instance.client.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.world.Setting;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=street}, with the seven mods the prologue is made of): the sample of the prologue's
 * street, photographed from the places its own script draws it from. Those are read from {@code street_shots.json} in the game's
 * directory, which {@code apoc-instance/tools/street/build.py --shots} writes: name, eye, look (in the template's blocks), fov, and,
 * if wanted, a command to run before it, to try another air.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class StreetScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("street");
    private static final ResourceLocation STREET = ApocInstance.id("prologue_street");
    private static final Minecraft MC = Minecraft.getInstance();

    /** Where the template's lowest corner is; its shots count from there. */
    private static volatile BlockPos corner;
    private static Script script;

    private record Shot(String name, Vec3 eye, Vec3 look, int fov, String run) {}

    private StreetScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (script == null) script = new Script("street", steps(shots(MC.gameDirectory.toPath().resolve("street_shots.json"))), StreetScenes::look);
        script.tick();
    }

    private static List<Script.Step> steps(List<Shot> shots) {
        List<Script.Step> steps = new ArrayList<>();
        steps.add(new Script.Step("begin", player -> {
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "apoc_instance prologue street");
        }, () -> {}, () -> MC.level != null && MC.level.dimension() == Setting.OPEN_AIR.dimension() && corner != null, 80));
        for (Shot shot : shots) {
            steps.add(new Script.Step(shot.name, player -> {
                player.setGameMode(GameType.SPECTATOR);
                if (!shot.run.isEmpty()) player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), shot.run);
                Vec3 at = shot.eye.add(corner.getX(), corner.getY(), corner.getZ()), way = shot.look.subtract(shot.eye);
                float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
                player.teleportTo(player.serverLevel(), at.x, at.y - player.getEyeHeight(), at.z, yaw, pitch);
            }, () -> {
                MC.options.hideGui = true;
                MC.options.setCameraType(CameraType.FIRST_PERSON);
                MC.options.fov().set(shot.fov);
            }, () -> MC.levelRenderer.hasRenderedAllSections(), 40));
        }
        return steps;
    }

    private static List<Shot> shots(Path file) {
        List<Shot> shots = new ArrayList<>();
        try (Reader in = Files.newBufferedReader(file)) {
            for (JsonElement one : JsonParser.parseReader(in).getAsJsonArray()) {
                JsonObject shot = one.getAsJsonObject();
                shots.add(new Shot(shot.get("name").getAsString(), vec(shot.getAsJsonArray("eye")), vec(shot.getAsJsonArray("look")), shot.get("fov").getAsInt(), shot.has("run") ? shot.get("run").getAsString() : ""));
            }
        } catch (IOException e) {
            LOG.error("STREET: no shots to take: {}", e.toString());
        }
        return shots;
    }

    private static Vec3 vec(JsonArray of) {
        return new Vec3(of.get(0).getAsDouble(), of.get(1).getAsDouble(), of.get(2).getAsDouble());
    }

    private static void look(MinecraftServer server) {
        ServerPlayer player = Script.player(server);
        Instance his = Instances.of(server).of(player, STREET).orElse(null);
        if (his != null) corner = his.corner().getWorldPosition().atY(64);
    }
}
