package dev.apoc.instance;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.service.ArkQuery;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Players going into instances and coming out. Each keeps which one they went into ({@link #IN}): ground is used again, so
 * whoever was offline in one that is over since must not find himself in the next.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class Visits {
    /** Who issues the permits for the trips, so that the ark's gate lets them through. */
    public static final ResourceLocation ISSUER = ApocInstance.id("instance");
    private static final int PERMIT_TICKS = 100;
    private static final Logger LOG = LogUtils.getLogger();
    /** How often those in the instances' dimensions are looked at, in ticks. */
    private static final int LOOK_EVERY = 20;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocInstance.MODID);
    /** On players: the number of the instance they went into last; 0 for none. Not kept through death. */
    public static final Supplier<AttachmentType<Integer>> IN = ATTACHMENTS.register("in",
            () -> AttachmentType.builder(() -> 0).serialize(com.mojang.serialization.Codec.INT).build());

    /** On players the last tram has brought here: the platform in the world where they got on. Not kept through death. */
    public static final Supplier<AttachmentType<GlobalPos>> GOT_ON = ATTACHMENTS.register("got_on",
            () -> AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO)).serialize(GlobalPos.CODEC).build());

    private Visits() {}

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /** Puts {@code player} at the marker {@code at} of {@code instance}, or beside it. False if it does not stand, or has no such marker. */
    public static boolean enter(ServerPlayer player, Instance instance, String at) {
        ServerLevel level = instance.setting().level(player.server);
        Blueprint building = instance.blueprint().orElse(null);
        Marker marker = building == null ? null : building.marker(at).orElse(null);
        if (level == null || marker == null || instance.phase() != Phase.OPEN) return false;
        Vec3 to = Vec3.atBottomCenterOf(Places.by(level, building.place(marker, instance.corner()), Places.stood(level.players(), player)));
        if (level != player.level()) TravelPermit.grant(player, level.dimension(), PERMIT_TICKS, ISSUER);
        player.setData(IN, instance.id());
        player.removeData(GOT_ON);
        player.teleportTo(level, to.x, to.y, to.z, marker.facing() == null ? player.getYRot() : marker.yaw(), 0);
        if (player.level() != level) return false;
        Telling.cameIn(player, instance);
        return true;
    }

    /** Back from the dead in one. */
    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.isEndConquered()) Instances.around(player).ifPresent(instance -> Telling.cameIn(player, instance));
    }

    /** Someone has come down in one, by the ferry: it is the one they are in from now on. */
    @SubscribeEvent
    static void onLanding(LandingEvent event) {
        ServerPlayer player = event.player();
        if (Setting.of(player.level()).isPresent()) Instances.of(player.server).at(player.serverLevel(), event.landing()).ifPresent(i -> {
            player.setData(IN, i.id());
            Telling.cameIn(player, i);
        });
    }

    /** Nobody respawns in one: the dead come back by the way in. */
    @SubscribeEvent
    static void onSetSpawn(PlayerSetSpawnEvent event) {
        if (event.isForced() || event.getNewSpawn() == null || Arrays.stream(Setting.values()).noneMatch(setting -> setting.dimension() == event.getSpawnLevel())) return;
        event.setCanceled(true);
        event.getEntity().displayClientMessage(Component.translatable("apoc_instance.no_respawn"), true);
    }

    /**
     * Whoever died in one where one comes back inside ({@link InstanceKind#respawn}) does so, while it is open: by the deploy
     * point that is on and nearest to where they lie, or, with none on, by the gate. Before apoc-ark has its say, which
     * leaves a respawn somebody has moved alone.
     */
    @SubscribeEvent
    static void onRespawnPosition(PlayerRespawnPositionEvent event) {
        if (event.isFromEndFight() || !(event.getEntity() instanceof ServerPlayer dead)) return;
        Instance instance = Instances.around(dead).filter(i -> i.kind().filter(InstanceKind::respawn).isPresent()).orElse(null);
        String at = instance == null ? null : instance.active().stream().filter(point -> instance.place(point).isPresent())
                .min(Comparator.comparingDouble(point -> instance.place(point).get().distSqr(dead.blockPosition()))).orElse(instance.kind().get().gate());
        BlockPos marker = at == null ? null : instance.place(at).orElse(null);
        if (marker == null) return;
        ServerLevel level = dead.serverLevel();
        event.setDimensionTransition(new DimensionTransition(level, Vec3.atBottomCenterOf(Places.by(level, marker, Places.stood(level.players(), dead))), Vec3.ZERO,
                instance.facing(at).y, 0, event.getOriginalDimensionTransition().postDimensionTransition()));
    }

    /** Whoever comes back in an instance's dimension comes back in the instance they died in. */
    @SubscribeEvent
    static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && Setting.of(event.getEntity().level()).isPresent()) event.getEntity().setData(IN, event.getOriginal().getData(IN));
    }

    /** Takes {@code player} out: to where they got on, if the last tram brought them; else aboard the ark, as from any sortie; without it to their bed, else the world spawn. */
    public static void sendOut(ServerPlayer player) {
        ServerLevel level = null;
        Vec3 to = null;
        float yaw = player.getYRot();
        Optional<GlobalPos> ark = player.hasData(GOT_ON) ? Optional.of(player.getData(GOT_ON)) : ArkQuery.get().returnPoint(player, ArkQuery.Return.EXTRACTED);
        player.removeData(GOT_ON);
        if (ark.isPresent()) {
            level = player.server.getLevel(ark.get().dimension());
            to = Vec3.atBottomCenterOf(ark.get().pos());
        }
        if (level == null) {
            DimensionTransition respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            level = respawn.newLevel();
            to = respawn.pos();
            yaw = respawn.yRot();
        }
        player.removeData(IN);
        if (level != player.level()) TravelPermit.grant(player, level.dimension(), PERMIT_TICKS, ISSUER);
        player.teleportTo(level, to.x, to.y, to.z, yaw, player.getXRot());
    }

    /** Takes {@code companion}, one left behind in an instance, aboard on her own; to the world spawn without the ark. False if she does not get there. */
    static boolean sendOut(Entity companion) {
        MinecraftServer server = companion.getServer();
        GlobalPos to = ArkQuery.get().returnPoint(server, ArkQuery.Return.EXTRACTED).orElseGet(() -> GlobalPos.of(Level.OVERWORLD, server.overworld().getSharedSpawnPos()));
        ServerLevel level = server.getLevel(to.dimension());
        if (level == null) return false;
        level.getChunk(to.pos());
        TravelPermit.grant(companion, to.dimension(), PERMIT_TICKS, ISSUER);
        return companion.changeDimension(new DimensionTransition(level, Vec3.atBottomCenterOf(to.pos()), Vec3.ZERO, companion.getYRot(), 0, DimensionTransition.DO_NOTHING)) != null;
    }

    /** One who is in the instances' dimensions but not in the instance they went into is sent out: it is over, or they logged in to nothing. */
    private static void look(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (Setting.of(level).isEmpty() || !player.isAlive() || player.isSpectator() || player.isCreative()) return;
        BlockPos pos = player.blockPosition();
        Instances instances = Instances.of(player.server);
        boolean in = instances.at(level, pos).filter(i -> i.id() == player.getData(IN) && i.phase().compareTo(Phase.CLOSING) < 0).isPresent();
        if (in) return;
        LOG.info("{} is at {} of {}, in {}, but went into number {}: out with them", player.getScoreboardName(), pos.toShortString(), level.dimension().location(), instances.at(level, pos).orElse(null), player.getData(IN));
        sendOut(player);
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        look(player);
        Instances.around(player).ifPresent(instance -> Telling.cameIn(player, instance));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % LOOK_EVERY != 0) return;
        for (Setting setting : Setting.values()) {
            ServerLevel level = setting.level(event.getServer());
            if (level != null) java.util.List.copyOf(level.players()).forEach(Visits::look);
        }
    }
}
