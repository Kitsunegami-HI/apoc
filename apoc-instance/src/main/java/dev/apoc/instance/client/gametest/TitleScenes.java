package dev.apoc.instance.client.gametest;

import dev.apoc.fx.client.FxClient;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.world.Setting;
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

/**
 * Development only ({@code -PinstanceScenes=titles}, with the seven mods the prologue is made of): the prologue's opening
 * credits over its street, the HUD and all, each card as it comes, as it stands and as it goes.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class TitleScenes {
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("titles");
    private static final ResourceLocation STREET = ApocInstance.id("prologue_street");
    private static final Minecraft MC = Minecraft.getInstance();

    /** The street's ground is so many blocks over the template's lowest. */
    private static final int GROUND = 10;

    /** Where he stands and looks for some of the cards, in the blocks of tools/street. */
    private record Look(Vec3 eye, Vec3 at, List<String> cards) {}

    private static final List<Look> LOOKS = List.of(
            new Look(new Vec3(66, 2.62, 44), new Vec3(100, 4, 43), List.of("inspiration", "cast_kotoba", "guns", "gun_packs")),
            new Look(new Vec3(97, 2.62, 44), new Vec3(70, 6, 42), List.of("director", "cast_nekoyashiki", "design", "cities")),
            new Look(new Vec3(30, 5.62, 44), new Vec3(60, 4, 43), List.of("world_design", "cast_akane", "art", "agents")));

    private static volatile BlockPos corner;
    private static Script script;

    private TitleScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (script == null) script = new Script("titles", steps(), TitleScenes::look);
        script.tick();
    }

    private static List<Script.Step> steps() {
        List<Script.Step> steps = new ArrayList<>();
        steps.add(new Script.Step("begin", player -> {
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.setInvulnerable(true);
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "apoc_instance prologue street");
        }, () -> {
            MC.getWindow().setWindowed(1920, 1080);
            MC.options.guiScale().set(3);
            MC.resizeDisplay();
        }, () -> MC.level != null && MC.level.dimension() == Setting.OPEN_AIR.dimension() && corner != null, 80));
        for (Look look : LOOKS) {
            steps.add(new Script.Step("go", player -> {
                Vec3 at = look.eye.add(corner.getX(), corner.getY() + GROUND, corner.getZ()), way = look.at.subtract(look.eye);
                float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
                player.teleportTo(player.serverLevel(), at.x, at.y - player.getEyeHeight(), at.z, yaw, pitch);
            }, () -> MC.options.setCameraType(CameraType.FIRST_PERSON), () -> MC.levelRenderer.hasRenderedAllSections(), 40));
            for (String card : look.cards) {
                steps.add(new Script.Step(card + "_comes", player -> {}, () -> FxClient.title(ApocInstance.id("prologue/" + card)), () -> true, 11));
                steps.add(new Script.Step(card + "_stands", player -> {}, () -> {}, () -> true, 60));
                steps.add(new Script.Step(card + "_goes", player -> {}, () -> {}, () -> true, 42));
                steps.add(new Script.Step(card + "_gone", player -> {}, () -> {}, () -> true, 60));
            }
        }
        return steps;
    }

    private static void look(MinecraftServer server) {
        ServerPlayer player = Script.player(server);
        Instance his = Instances.of(server).of(player, STREET).orElse(null);
        if (his != null) corner = his.corner().getWorldPosition().atY(64);
    }
}
