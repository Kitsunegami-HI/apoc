package dev.apoc.optics.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Pair;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Development only (not in the jar): where {@link OpticsScenes} are set, and who and what is in them. */
final class OpticsSets {
    /** The ground of the superflat world; and how far east of where one spawns, which is where apoc-ark's camp would be. */
    static final int GROUND = -60, EAST = 600;
    /** Some trees and a house with a light in it, to the east of here. */
    static final Vec3 WOODS = new Vec3(EAST + 0.5, GROUND, 0.5);
    /** To the east, someone with a lamp; they look south, at a wall. */
    static final Vec3 YARD = new Vec3(EAST + 0.5, GROUND, 60.5);
    /** To the south, a row of players before a wall. */
    static final Vec3 ROOM = new Vec3(EAST + 0.5, GROUND, 110.5);

    private static final int NETHER = 130;

    private static final String MARK = "apoc_optics.scene";
    /** The players in the row: they have joined the server, with no client. */
    private static final List<ServerPlayer> CAST = new ArrayList<>();

    private OpticsSets() {}

    static void build(ServerLevel level) {
        for (int x = -4; x <= 50; x++) for (int z = -30; z <= 30; z++) if (x > 2 && Math.floorMod(x * 734287 + z * 912271 + x * z * 31, 101) > 80) put(level, x, 0, z, Blocks.SHORT_GRASS.defaultBlockState());
        for (BlockPos at : BlockPos.betweenClosed(12, 0, -11, 18, 4, -5)) {
            int x = at.getX(), y = at.getY(), z = at.getZ();
            boolean door = x == 12 && z == -7 && y < 2, window = x == 12 && y == 1 && (z == -9 || z == -10);
            boolean wall = x == 12 || x == 18 || z == -11 || z == -5;
            put(level, x, y, z, (y == 4 ? Blocks.DARK_OAK_PLANKS : wall && !door && !window ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState());
        }
        put(level, 15, 3, -8, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        for (int[] at : new int[][] {{10, 9}, {16, 13}, {24, -2}, {27, -8}, {29, 8}, {36, 1}, {14, -22}, {22, 24}}) {
            put(level, at[0], 0, at[1], Blocks.AIR.defaultBlockState());
            level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(at[0] % 2 == 0 ? TreeFeatures.OAK : TreeFeatures.BIRCH)
                    .place(level, level.getChunkSource().getGenerator(), RandomSource.create(at[0] * 31L + at[1]), new BlockPos(EAST + at[0], GROUND, at[1]));
        }
        for (int x = -2; x <= 14; x++) for (int y = 0; y < 5; y++) put(level, x, y, 66, Blocks.STONE_BRICKS.defaultBlockState());
        for (int x = -8; x <= 8; x++) for (int y = 0; y < 5; y++) put(level, x, y, 119, Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        // To stand on, over the nether's roof.
        for (BlockPos at : BlockPos.betweenClosed(-3, NETHER, -3, 3, NETHER, 3)) level.getServer().getLevel(Level.NETHER).setBlockAndUpdate(at, Blocks.NETHERRACK.defaultBlockState());
    }

    /** {@code x, y}: east of {@link #EAST}, and above the ground. */
    private static void put(ServerLevel level, int x, int y, int z, BlockState of) {
        level.setBlock(new BlockPos(EAST + x, GROUND + y, z), of, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** {@code player} at {@code place}, {@link #WOODS} or another, looking that way. */
    static void at(ServerPlayer player, Vec3 place, int time) {
        ServerLevel level = player.server.overworld();
        level.setDayTime(time);
        player.teleportTo(level, place.x, place.y, place.z, place == ROOM ? 0 : -90, 0);
    }

    static void inNether(ServerPlayer player) {
        player.teleportTo(player.server.getLevel(Level.NETHER), 0.5, NETHER + 1, 0.5, -90, 0);
    }

    /** A stack as {@code /give} would have it; none for an empty name. */
    static ItemStack stack(HolderLookup.Provider registries, String item) {
        if (item.isEmpty()) return ItemStack.EMPTY;
        try {
            var parsed = new ItemParser(registries).parse(new StringReader(item));
            return new ItemStack(parsed.item(), 1, parsed.components());
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("no such item: " + item, e);
        }
    }

    static boolean exists(String item) {
        return item.isEmpty() || BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(item));
    }

    /** In the right hand, the left, and on the head. */
    static void give(LivingEntity who, String main, String off, String head) {
        who.setItemSlot(EquipmentSlot.MAINHAND, stack(who.registryAccess(), main));
        who.setItemSlot(EquipmentSlot.OFFHAND, stack(who.registryAccess(), off));
        who.setItemSlot(EquipmentSlot.HEAD, stack(who.registryAccess(), head));
        // With no client, a player's own ticks, which would tell the others, do not come.
        if (who instanceof ServerPlayer player && CAST.contains(player)) {
            player.serverLevel().getChunkSource().broadcast(player, new ClientboundSetEquipmentPacket(player.getId(),
                    Stream.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD).map(slot -> Pair.of(slot, player.getItemBySlot(slot).copy())).toList()));
        }
    }

    // --- players

    /** So many in a row, {@code apart} from one another, turned to {@code yaw} (180 looks at {@link #ROOM}); the rest are out of sight. */
    static List<ServerPlayer> row(ServerLevel level, int count, double ahead, double apart, float yaw) {
        while (CAST.size() < count) CAST.add(join(level, CAST.size()));
        for (int i = 0; i < CAST.size(); i++) {
            ServerPlayer player = CAST.get(i);
            give(player, "", "", "");
            if (i < count) turn(player, ROOM.x - (i - (count - 1) / 2.0) * apart, ROOM.z + ahead, yaw);
            else player.teleportTo(level, ROOM.x, GROUND + 100, ROOM.z, 0, 0);
        }
        return CAST.subList(0, count);
    }

    /** One in the yard, looking south past it. */
    static ServerPlayer inYard(ServerLevel level) {
        ServerPlayer player = row(level, 1, 4, 1, 180).getFirst();
        turn(player, YARD.x + 4, YARD.z - 3, 0);
        return player;
    }

    static void turn(ServerPlayer player, double x, double z, float yaw) {
        player.teleportTo(player.server.overworld(), x, GROUND, z, yaw, 0);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
    }

    /** They joined a server that is no more. */
    static void dismiss() {
        CAST.clear();
    }

    private static ServerPlayer join(ServerLevel level, int number) {
        // With everything of their skins showing, hair and all.
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("scene" + number).getBytes()), "scene" + number);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, skin);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, skin, false));
        player.setGameMode(GameType.CREATIVE);
        return player;
    }

    // --- others

    /** In the woods, 8 blocks off: someone warm with a gun, someone cold, and a villager; further on, one more who is warm. */
    static void crowd(ServerLevel level, String gun) {
        clear(level);
        Mob armed = mob(level, "apoc_mobs:bandit", EntityType.PILLAGER, 8, -1.5);
        armed.setItemSlot(EquipmentSlot.MAINHAND, stack(level.registryAccess(), gun));
        mob(level, "apoc_mobs:shambler", EntityType.ZOMBIE, 8, 1);
        mob(level, "minecraft:villager", EntityType.VILLAGER, 8, 3);
        mob(level, "minecraft:villager", EntityType.VILLAGER, 20, -0.5);
    }

    static void clear(ServerLevel level) {
        List<Entity> gone = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) if (entity.getTags().contains(MARK)) gone.add(entity);
        gone.forEach(Entity::discard);
    }

    /** If there is no such thing here, {@code or}. */
    private static Mob mob(ServerLevel level, String type, EntityType<? extends Mob> or, double ahead, double right) {
        Entity entity = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(type)).orElse((EntityType) or).create(level);
        if (!(entity instanceof Mob mob)) throw new IllegalStateException("no mob: " + type);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        return add(level, mob, WOODS.x + ahead, WOODS.z + right, 100);
    }

    /** Armour stands in the room, one of them small. */
    static void stands(ServerLevel level, String helmet) {
        for (boolean small : new boolean[] {false, true}) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", "minecraft:armor_stand");
            tag.putBoolean("Small", small);
            LivingEntity stand = (LivingEntity) EntityType.create(tag, level).orElseThrow();
            stand.setItemSlot(EquipmentSlot.HEAD, stack(level.registryAccess(), helmet));
            add(level, stand, ROOM.x + (small ? -0.6 : 0.6), ROOM.z + 2.5, 205);
        }
    }

    private static <T extends LivingEntity> T add(ServerLevel level, T entity, double x, double z, float yaw) {
        entity.moveTo(x, GROUND, z, yaw, 0);
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
        entity.addTag(MARK);
        level.addFreshEntity(entity);
        return entity;
    }
}
