package dev.apoc.mobs.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * Players for the GameTests that strike things: in survival, on the player list, holding a weapon whose attributes
 * apply (a mock player never ticks, so vanilla would not put them on), with the swing charged or not, aimed at a point.
 */
final class TestPlayers {
    private TestPlayers() {}

    /** A survival player at {@code at} (relative to the test), on the player list. Take it off with {@link #leave}. */
    static ServerPlayer fighter(GameTestHelper h, Vec3 at) {
        MinecraftServer server = h.getLevel().getServer();
        UUID id = UUID.randomUUID();
        String name = "mb-" + id.toString().substring(0, 8);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 world = h.absoluteVec(at);
        player.moveTo(world.x, world.y, world.z, 0, 0);
        return player;
    }

    static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    /** Puts {@code weapon} in the main hand, with its attack damage and speed applied as vanilla would on the next tick. */
    static void wield(ServerPlayer player, ItemStack weapon) {
        ItemStack old = player.getMainHandItem();
        old.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            AttributeInstance a = player.getAttribute(attribute);
            if (a != null) a.removeModifier(modifier.id());
        });
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            AttributeInstance a = player.getAttribute(attribute);
            if (a != null) a.addOrUpdateTransientModifier(modifier);
        });
    }

    /** A full swing (the cooldown long past), or one straight after the last. */
    static void charge(ServerPlayer player, boolean full) {
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, full ? 1000 : 0, "attackStrengthTicker");
    }

    /** Turns the player's eyes to {@code point} (absolute). */
    static void aim(ServerPlayer player, Vec3 point) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, point);
    }
}
