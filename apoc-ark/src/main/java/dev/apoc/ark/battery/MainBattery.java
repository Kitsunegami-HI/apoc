package dev.apoc.ark.battery;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.fx.FlashBursts;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** A round is committed to a surface column at launch. It survives the gunner getting out.
 * The short ticket brings the landing point back even if nobody is on the surface. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class MainBattery {
    public static final int FLIGHT = 26;
    public static final float POWER = 7.5f;
    public static final int VISIBILITY = 192;
    private static int serial;
    private static final TicketType<ChunkPos> IMPACT = TicketType.create("ark_battery", Comparator.comparingLong(ChunkPos::toLong), 80);
    private static final List<Shell> SHELLS = new ArrayList<>();
    private record Shell(ServerLevel surface, BlockPos target, UUID owner, BlockPos mount, long due, int id, boolean announced) {
        Shell announcedRound() {
            return new Shell(surface, target, owner, mount, due, id, true);
        }
    }

    private MainBattery() {}

    static boolean manning(ServerPlayer player, BlockPos mount) {
        return !player.isSpectator() && player.isAlive() && player.level().dimension().equals(ArkDimension.key())
                && player.getVehicle() instanceof WatchSeat seat && seat.gun() && seat.getFirstPassenger() == player
                && seat.blockPosition().equals(mount) && seat.valid();
    }

    public static boolean fire(ServerPlayer player, ShipFeed.Fire fire) {
        ServerLevel ark = player.serverLevel();
        if (!manning(player, fire.mount()) || !(ark.getBlockEntity(fire.mount()) instanceof MachineEntity gun)
                || gun.elapsed() < MachineEntity.CYCLE) return false;
        LandingArea area = LandingArea.current(player.server).orElse(null);
        if (area == null || !area.equals(fire.area()) || Voyages.underWay(player.server) || !area.contains(fire.x(), fire.z())) return false;
        ServerLevel surface = player.server.getLevel(area.surface());
        BlockPos target = new BlockPos(fire.x(), 0, fire.z());
        if (surface == null || surface == ark || !surface.getWorldBorder().isWithinBounds(target)
                || !PlayerActionEvent.allowed(player, ApocArk.id("fire_main_gun"))) return false;

        gun.fire();
        ChunkPos chunk = new ChunkPos(target);
        surface.getChunkSource().addRegionTicket(IMPACT, chunk, 3, chunk);
        SHELLS.add(new Shell(surface, target, player.getUUID(), fire.mount(), Voyages.now(player.server) + FLIGHT, ++serial, false));
        Direction front = gun.getBlockState().getValue(DeckMachine.FACING);
        Vec3 muzzle = Vec3.atCenterOf(fire.mount().relative(front, 8).above(2)).relative(front, .85);
        FlashBursts.emit(ark, muzzle, 8, .72f, 7);
        ark.playSound(null, fire.mount(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3f, .58f);
        ark.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 3.5f, .65f);
        return true;
    }

    static void tick(MinecraftServer server) {
        if (SHELLS.isEmpty()) return;
        long now = Voyages.now(server);
        for (int i = SHELLS.size() - 1; i >= 0; i--) {
            Shell round = SHELLS.get(i);
            if (round.due > now) {
                // Use an already loaded heightmap. An absent column may become available during the flight.
                if (!round.announced) {
                    int x = round.target.getX(), z = round.target.getZ();
                    var chunk = round.surface.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk != null) {
                        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
                        if (y > round.surface.getMinBuildHeight()) {
                            report(round, new BlockPos(x, y, z), round.due - FLIGHT, false, false);
                            SHELLS.set(i, round.announcedRound());
                        }
                    }
                }
                continue;
            }
            if (now < round.due + 40 && !round.surface.hasChunkAt(round.target)) continue;
            SHELLS.remove(i);
            strike(round, server.getPlayerList().getPlayer(round.owner));
        }
    }

    private static void strike(Shell shot, @Nullable ServerPlayer owner) {
        ServerLevel level = shot.surface;
        int x = shot.target.getX(), z = shot.target.getZ();
        level.getChunkAt(shot.target);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight()) {
            if (owner != null) owner.displayClientMessage(Component.translatable("apoc_ark.gun.empty"), true);
            return;
        }
        Vec3 center = new Vec3(x + .5, y + .35, z + .5);
        level.explode(null, level.damageSources().explosion(null, owner), null, center, POWER, false, Level.ExplosionInteraction.NONE);
        AreaStrikeEvent.post(level, center, POWER * 2, POWER * 14 + 1, ApocArk.id("main_gun"), owner);
        BlockPos point = BlockPos.containing(center);
        boolean water = level.getFluidState(point.below()).is(FluidTags.WATER);
        FlashBursts.emit(level, center, POWER * 2, .85f, 9);
        level.playSound(null, point, water ? SoundEvents.GENERIC_SPLASH : SoundEvents.LIGHTNING_BOLT_IMPACT,
                SoundSource.BLOCKS, 4f, .55f);
        report(shot, point, Voyages.now(level.getServer()), true, water);
    }

    /** Two small messages per shot. Impact always comes from the server, even if the gun is now empty. */
    private static void report(Shell shell, BlockPos point, long time, boolean impact, boolean water) {
        var event = new ShipFeed.Round(shell.id, shell.surface.dimension(), shell.mount, point, time, impact, water);
        for (var p : shell.surface.players()) {
            double dx = p.getX() - point.getX() - .5, dz = p.getZ() - point.getZ() - .5;
            if (dx * dx + dz * dz <= VISIBILITY * VISIBILITY) send(p, event);
        }
        var ark = ArkDimension.level(shell.surface.getServer());
        if (ark != null) {
            for (var p : ark.players()) {
                if (p.getVehicle() instanceof WatchSeat seat && seat.gun() && seat.valid()) send(p, event);
            }
        }
    }

    private static void send(ServerPlayer player, ShipFeed.Round event) {
        if (player.connection != null && player.connection.hasChannel(ShipFeed.Round.TYPE))
            PacketDistributor.sendToPlayer(player, event);
    }

    static boolean exposed(ServerLevel level, LivingEntity living) {
        BlockPos p = living.blockPosition();
        var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return chunk != null && chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) <= living.getEyeY();
    }

    /** The wide-angle map never loads chunks. */
    static @Nullable ShipFeed.Returns contacts(MinecraftServer server) {
        LandingArea area = LandingArea.current(server).orElse(null);
        ServerLevel level = area == null ? null : server.getLevel(area.surface());
        if (level == null) return null;
        List<ShipFeed.Contact> contacts = new ArrayList<>();
        var box = new AABB(area.minX(), level.getMinBuildHeight(), area.minZ(),
                area.maxX() + 1, level.getMaxBuildHeight(), area.maxZ() + 1);
        List<LivingEntity> nearby = new ArrayList<>();
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class), box, e -> (e instanceof Enemy || e instanceof Player)
                && e.isAlive() && !e.isInvisible() && !e.isSpectator() && area.contains(e.blockPosition()) && exposed(level, e), nearby, 96);
        for (var living : nearby) contacts.add(new ShipFeed.Contact(living.blockPosition(), living instanceof Player));
        return new ShipFeed.Returns(area, contacts);
    }

    @SubscribeEvent
    static void stop(ServerStoppedEvent event) {
        SHELLS.clear();
        SurfaceCamera.stop();
    }
}
