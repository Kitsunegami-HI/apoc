package dev.apoc.mobs.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.mobs.ApocMobs;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Players for the GameTests that strike things: in survival, on the player list, holding a weapon whose attributes
 * apply (a mock player never ticks, so vanilla would not put them on), with the swing charged or not, aimed at a point.
 * Tests take their players off when done; any still on the list {@link #LIFETIME} ticks after joining (a test that
 * failed or timed out first) is taken off here, so no later test's infected hunt it.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class TestPlayers {
    /** Longer than any test that uses one runs (900): one taken away before its test is over leaves nobody to shoot at. */
    static final int LIFETIME = 1200;
    private static final Map<ServerPlayer, Integer> JOINED = new HashMap<>();
    private static final Map<ServerPlayer, GameTestInfo> ONLOOKERS = new HashMap<>();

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
        JOINED.put(player, server.getTickCount());
        Vec3 world = h.absoluteVec(at);
        player.moveTo(world.x, world.y, world.z, 0, 0);
        return player;
    }

    /** Someone the infected do not hunt (in creative), for what happens only with a player near; gone when the test is over. */
    static void onlooker(GameTestHelper h) {
        ServerPlayer player = fighter(h, new Vec3(0.5, 0, 0.5));
        player.setGameMode(GameType.CREATIVE);
        ONLOOKERS.put(player, h.testInfo);
    }

    static void leave(ServerPlayer player) {
        JOINED.remove(player);
        ONLOOKERS.remove(player);
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
    }

    @SubscribeEvent
    static void sweep(ServerTickEvent.Post event) {
        if (JOINED.isEmpty()) return;
        int now = event.getServer().getTickCount();
        List<ServerPlayer> stale = JOINED.entrySet().stream().filter(e -> now - e.getValue() > LIFETIME).map(Map.Entry::getKey).toList();
        stale.forEach(TestPlayers::leave);
        List.copyOf(ONLOOKERS.keySet()).stream().filter(p -> ONLOOKERS.get(p).isDone()).forEach(TestPlayers::leave);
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
