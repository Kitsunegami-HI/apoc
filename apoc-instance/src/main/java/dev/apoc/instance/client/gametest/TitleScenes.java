package dev.apoc.instance.client.gametest;

import dev.apoc.fx.client.FxClient;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.world.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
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
 * credits over its street, the HUD and all, each card as it comes, as it stands and as it goes. {@code titles_film}: a slow way up
 * the street under three of them, a picture a tick ({@code film_<tick>.png}).
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class TitleScenes {
    private static final String MODE = System.getProperty("apoc.instance.scenes", "");
    private static final boolean FILM = MODE.equals("titles_film"), ON = MODE.equals("titles") || FILM;
    private static final ResourceLocation STREET = ApocInstance.id("prologue_street");
    private static final Minecraft MC = Minecraft.getInstance();

    /** The street's ground is so many blocks over the template's lowest. */
    private static final int GROUND = 10;

    /** Where he stands and looks for some of the cards, in the blocks of tools/street. */
    private record Look(Vec3 eye, Vec3 at, List<String> cards) {}

    private static final List<Look> LOOKS = List.of(
            new Look(new Vec3(66, 2.62, 44), new Vec3(100, 4, 43), List.of("inspiration", "cast_kotoba", "guns", "gun_packs")),
            new Look(new Vec3(80.5, 2.62, 38.5), new Vec3(50, 5, 43), List.of("director", "cast_nekoyashiki", "design", "cities")),
            new Look(new Vec3(58.5, 2.62, 45.5), new Vec3(95, 5, 42), List.of("world_design", "cast_akane", "art", "agents")));

    /** The film: from here to there, in so many ticks, and when which card comes. */
    private static final Vec3 FROM = new Vec3(49.5, 1, 42.6), TO = new Vec3(72, 1, 41.8);
    private static final int TICKS = 585;
    private static final Map<Integer, String> CARDS = Map.of(30, "inspiration", 215, "cast_kotoba", 400, "director");
    private static int filmed;

    private static volatile BlockPos corner;
    private static Script script;

    private TitleScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (script == null) script = new Script("titles", steps(), TitleScenes::look);
        if (FILM && filmed > 0 && filmed <= TICKS) film();
        script.tick();
    }

    private static void film() {
        float much = (filmed - 1) / (float) TICKS;
        Vec3 at = FROM.lerp(TO, much).add(corner.getX(), corner.getY() + GROUND, corner.getZ());
        MC.player.setPos(at);
        MC.player.setOldPosAndRot();
        MC.player.setYRot(-88 + 7 * (float) Math.sin(filmed * 0.011));
        MC.player.setXRot(-3 + 2.5F * (float) Math.sin(filmed * 0.017));
        MC.player.setDeltaMovement(Vec3.ZERO);
        String card = CARDS.get(filmed);
        if (card != null) FxClient.title(ApocInstance.id("prologue/" + card));
        Screenshot.grab(MC.gameDirectory, String.format("film_%04d.png", filmed), MC.getMainRenderTarget(), said -> {});
        filmed++;
    }

    private static List<Script.Step> steps() {
        List<Script.Step> steps = new ArrayList<>();
        steps.add(new Script.Step("begin", player -> {
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.setInvulnerable(true);
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "apoc_instance prologue street");
        }, () -> {
            MC.getWindow().setWindowed(FILM ? 1280 : 1920, FILM ? 720 : 1080);
            MC.options.guiScale().set(FILM ? 2 : 3);
            MC.resizeDisplay();
        }, () -> MC.level != null && MC.level.dimension() == Setting.OPEN_AIR.dimension() && corner != null, 80));
        if (FILM) {
            steps.add(new Script.Step("there", player -> {
                Vec3 at = FROM.add(corner.getX(), corner.getY() + GROUND, corner.getZ());
                player.teleportTo(player.serverLevel(), at.x, at.y, at.z, -88, 0);
            }, () -> MC.options.setCameraType(CameraType.FIRST_PERSON), () -> MC.levelRenderer.hasRenderedAllSections(), 60));
            steps.add(new Script.Step("film", player -> {}, () -> filmed = 1, () -> filmed > TICKS, 5));
            return steps;
        }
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
