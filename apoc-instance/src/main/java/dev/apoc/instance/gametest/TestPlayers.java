package dev.apoc.instance.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Players who really join the server, in survival; what the server sends them is kept in their connection, an embedded channel. */
final class TestPlayers {
    private TestPlayers() {}

    static ServerPlayer join(MinecraftServer server) {
        UUID id = UUID.randomUUID();
        return join(server, new GameProfile(id, "in-" + id.toString().substring(0, 8)));
    }

    /** One who has left logs in again. */
    static ServerPlayer rejoin(ServerPlayer left) {
        return join(left.server, left.getGameProfile());
    }

    private static ServerPlayer join(MinecraftServer server, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        if (ModList.get().isLoaded("tacz")) takesTacz(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** TaCZ sends whoever logs in its guns without asking first whether they can be sent any: this one says so, of TaCZ's alone. */
    private static void takesTacz(Connection connection) {
        NetworkRegistry.configureMockConnection(connection);
        Set<ResourceLocation> theirs = ChannelAttributes.getPayloadSetup(connection).getChannels(ConnectionProtocol.PLAY).keySet().stream()
                .filter(id -> id.getNamespace().equals("tacz")).collect(Collectors.toSet());
        ChannelAttributes.setPayloadSetup(connection, NetworkPayloadSetup.empty());
        ChannelAttributes.getOrCreateAdHocChannels(connection).addAll(theirs);
    }

    /** Takes up the fire axe that lies at {@code marked}, as walking over it does, and has it in his hand. */
    static void takesTheAxe(ServerPlayer player, BlockPos marked) {
        List<ItemEntity> lying = player.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(marked).inflate(1.5));
        if (lying.size() != 1 || !BuiltInRegistries.ITEM.getKey(lying.getFirst().getItem().getItem()).toString().equals("apoc_gear:fire_axe")) throw new IllegalStateException("at the axe's place lies " + lying);
        ItemStack axe = lying.getFirst().getItem().copy();
        lying.getFirst().setNoPickUpDelay();
        lying.getFirst().playerTouch(player);
        int slot = player.getInventory().findSlotMatchingItem(axe);
        if (slot < 0 || slot > 8) throw new IllegalStateException("he does not take it: " + player.getInventory().items);
        player.getInventory().selected = slot;
        // A test's player gets what a weapon gives him not till long after.
        player.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).addOrUpdateTransientModifier(modifier));
    }

    /** Goes on to that step of the story, from 1 on, by its command. */
    static void goesOnTo(ServerPlayer player, int instance, int step) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2), "apoc_instance step " + instance + " " + step);
    }

    /** Creeps up beside {@code asleep}, two and a half blocks off, or as far before it as there is room: not so far that its core shows. */
    static void creepsBeside(ServerPlayer player, LivingEntity asleep) {
        player.setShiftKeyDown(true);
        for (float round : new float[] {90, -90, 75, -75, 60, -60, 50, -50}) {
            Vec3 at = asleep.position().add(Vec3.directionFromRotation(0, asleep.yBodyRot + round).scale(2.5));
            if (!player.serverLevel().noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(at).move(0, 0.01, 0))) continue;
            player.teleportTo(at.x, at.y, at.z);
            return;
        }
        throw new IllegalStateException("there is no room beside " + asleep);
    }

    /** One full blow at its head. */
    static void strikesItsHead(ServerPlayer player, LivingEntity asleep) {
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 1000, "attackStrengthTicker");
        player.lookAt(EntityAnchorArgument.Anchor.EYES, asleep.position().add(0, asleep.getBbHeight() * 0.9, 0));
        player.attack(asleep);
    }

    static void leave(ServerPlayer player) {
        if (player.server.getPlayerList().getPlayers().contains(player)) player.server.getPlayerList().remove(player);
    }
}
