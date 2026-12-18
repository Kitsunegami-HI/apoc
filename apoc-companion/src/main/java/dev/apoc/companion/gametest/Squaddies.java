package dev.apoc.companion.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Leader;
import dev.apoc.companion.brain.SlotKind;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.SubtitlePayload;
import dev.apoc.companion.squad.Aim;
import dev.apoc.companion.squad.SquadPayloads;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * What the squad brain's GameTests share: players that walk and aim as the tests move them, companions of a character and
 * a class of gun, the frame of the way a player goes, walls and floors, and aims for the squad key. The test's floor is
 * the stone under its lowest layer: feet stand at y 0 of the test.
 */
final class Squaddies {
    static final String FIELD = "gametest/field";
    static final Vec3 SOUTH = new Vec3(0, 0, 1), NORTH = new Vec3(0, 0, -1), EAST = new Vec3(1, 0, 0), WEST = new Vec3(-1, 0, 0);

    private Squaddies() {}

    /** A survival player at {@code x, z} of the test facing {@code yaw}, whose connection takes the squad's payloads. */
    static ServerPlayer player(GameTestHelper h, double x, double z, float yaw) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "br-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        ChannelAttributes.getOrCreateAdHocChannels(connection).addAll(List.of(SquadPayloads.MarkPayload.TYPE.id(), SquadPayloads.NotePayload.TYPE.id(),
                SquadPayloads.StatePayload.TYPE.id(), SubtitlePayload.TYPE.id()));
        Vec3 at = h.absoluteVec(new Vec3(x, 0, z));
        player.moveTo(at.x, at.y, at.z, yaw, 0);
        player.setYHeadRot(yaw);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static void leave(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            if (p.server.getPlayerList().getPlayer(p.getUUID()) == p) p.server.getPlayerList().remove(p);
        }
    }

    /** A squad of these players: a scoreboard team. */
    static PlayerTeam squad(GameTestHelper h, ServerPlayer... players) {
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("br-" + UUID.randomUUID().toString().substring(0, 8));
        for (ServerPlayer p : players) board.addPlayerToTeam(p.getScoreboardName(), team);
        return team;
    }

    /**
     * A companion of {@code owner}'s at {@code x, z} of the test: {@code character} (an id under {@code apoc_companion:}; null
     * for 千两), holding a weapon of {@code weapon} ({@link TestWeapons}) with bolts in a daypack, in her field clothes.
     */
    static CompanionEntity companion(GameTestHelper h, double x, double z, @Nullable ServerPlayer owner, @Nullable String character, WeaponClass weapon) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(x, 0, z));
        if (owner != null) her.setOwnerUUID(owner.getUUID());
        if (character != null) her.setCharacter(ApocCompanion.id(character));
        her.setOutfit(Outfit.FIELD);
        her.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(weapon));
        // Bolts for her crossbow, so that she has no cause to say she is out of them.
        if (weapon != WeaponClass.NONE) bolts(her, 16);
        return her;
    }

    /** Gives her a daypack holding {@code bolts} bolts for her crossbow. */
    static void bolts(CompanionEntity her, int bolts) {
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        Carried.put(her, new ItemStack(Items.ARROW, bolts));
    }

    // --- moving players

    /** Moves {@code p} a step of {@code by} blocks along {@code way}, facing it. */
    static void step(ServerPlayer p, Vec3 way, double by) {
        float yaw = Formation.yaw(way);
        p.teleportTo(p.getX() + way.x * by, p.getY(), p.getZ() + way.z * by);
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
    }

    /** Turns {@code p} to face {@code at}. */
    static void face(ServerPlayer p, Vec3 at) {
        Vec3 d = at.subtract(p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
    }

    // --- reading them

    /** Where {@code e} is in the frame of one at {@code at} going {@code way}: x to his right, z behind him. */
    static Vec3 frame(Entity e, Vec3 at, Vec3 way) {
        Vec3 d = e.position().subtract(at);
        return new Vec3(d.dot(Formation.right(way)), 0, -d.dot(way));
    }

    static @Nullable SquadBrain.Assignment assignment(CompanionEntity her) {
        return SquadBrains.assignment(her);
    }

    /** Her job's place in her player's formation; null for none. */
    static @Nullable SlotKind slot(CompanionEntity her) {
        SquadBrain.Assignment a = assignment(her);
        return a == null || a.job().kind() != Job.Kind.FORMATION ? null : a.job().slot();
    }

    static @Nullable Job job(CompanionEntity her) {
        SquadBrain.Assignment a = assignment(her);
        return a == null ? null : a.job();
    }

    static @Nullable Leader leader(ServerPlayer p) {
        return SquadBrains.leader(p.getUUID());
    }

    /** How far her body faces from {@code yaw} (degrees, 0 to 180). */
    static float off(CompanionEntity her, float yaw) {
        return Math.abs(Formation.wrap(her.yBodyRot - yaw));
    }

    // --- blocks and aims

    /** Fills the box from {@code a} to {@code b} (of the test) with {@code block}. */
    static void fill(GameTestHelper h, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) h.setBlock(p, block);
    }

    /** A wall {@code height} blocks high from the floor (the floor is under the test's lowest layer; feet stand at y 0). */
    static void wall(GameTestHelper h, int x0, int z0, int x1, int z1, int height) {
        fill(h, x0, 0, z0, x1, height - 1, z1, Blocks.STONE_BRICKS);
    }

    /** An aim at the top of the floor at {@code x, z} of the test. */
    static Aim ground(GameTestHelper h, int x, int z) {
        BlockPos pos = h.absolutePos(new BlockPos(x, -1, z));
        return Aim.block(Vec3.atCenterOf(pos).add(0, 0.5, 0), pos, Direction.UP, new Vec3(0, 1, 0));
    }

    /** An aim at the middle of {@code face} of the block at {@code rel}. */
    static Aim block(GameTestHelper h, BlockPos rel, Direction face) {
        BlockPos pos = h.absolutePos(rel);
        Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        return Aim.block(hit, pos, face, new Vec3(0, 1, 0));
    }

    static Aim at(Entity e) {
        return Aim.entity(e.getId(), e.getBoundingBox().getCenter(), new Vec3(0, 1, 0));
    }

    static Aim sky() {
        return Aim.nothing(new Vec3(0, 1, 0));
    }

    static long now(GameTestHelper h) {
        return h.getLevel().getGameTime();
    }

    static void discard(Entity... all) {
        for (Entity e : all) if (e != null) e.discard();
    }
}
