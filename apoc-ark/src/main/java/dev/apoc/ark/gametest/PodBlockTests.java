package dev.apoc.ark.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.LandingPodBlock;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * The landing pod as a block: two blocks tall, placed and taken away whole, open from either half, shaped like the
 * capsule, never hiding or darkening what is round it; and in the hull, each pod stands on a pod base.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class PodBlockTests {
    private static final String ROOM = "gametest/room";

    private PodBlockTests() {}

    /** A survival player in the room: unlike {@link GameTestHelper#makeMockServerPlayerInLevel}, not always creative. */
    private static ServerPlayer survivalPlayer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-survival"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(3.5, 1, 5.5));
        player.teleportTo(level, at.x, at.y, at.z, 180, 0);
        return player;
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
    }

    /** Puts a whole pod at {@code pos} (relative), front to the south, the way the item would. */
    private static BlockPos pod(GameTestHelper h, BlockPos pos) {
        BlockState lower = ArkBlocks.LANDING_POD.get().defaultBlockState().setValue(LandingPodBlock.FACING, Direction.SOUTH);
        h.setBlock(pos, lower);
        h.setBlock(pos.above(), lower.setValue(LandingPodBlock.HALF, DoubleBlockHalf.UPPER));
        return h.absolutePos(pos);
    }

    private static BlockHitResult hit(BlockPos pos, Direction face) {
        return new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
    }

    private static int dropped(GameTestHelper h, BlockPos at, Item item) {
        int count = 0;
        for (ItemEntity entity : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3))) {
            if (entity.getItem().is(item)) count += entity.getItem().getCount();
        }
        return count;
    }

    private static void clearDrops(GameTestHelper h, BlockPos at) {
        h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)).forEach(ItemEntity::discard);
    }

    /**
     * The pod item puts both halves down, front towards the player, and uses up one item; with no room for the upper
     * half it puts nothing down and keeps the item.
     */
    @GameTest(template = ROOM)
    public static void podIsPlacedWholeFacingThePlacer(GameTestHelper h) {
        floor(h);
        ServerPlayer player = survivalPlayer(h);
        ServerLevel level = h.getLevel();
        ItemStack pods = new ItemStack(ArkItems.LANDING_POD.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, pods);

        BlockPos floor = h.absolutePos(new BlockPos(3, 0, 2));
        InteractionResult placed = player.gameMode.useItemOn(player, level, pods, InteractionHand.MAIN_HAND, hit(floor, Direction.UP));
        h.assertTrue(placed.consumesAction(), "the pod was not placed: " + placed);
        BlockState lower = level.getBlockState(floor.above());
        BlockState upper = level.getBlockState(floor.above(2));
        h.assertTrue(lower.is(ArkBlocks.LANDING_POD.get()) && lower.getValue(LandingPodBlock.HALF) == DoubleBlockHalf.LOWER,
                "no lower half where the pod was placed: " + lower);
        h.assertTrue(upper.is(ArkBlocks.LANDING_POD.get()) && upper.getValue(LandingPodBlock.HALF) == DoubleBlockHalf.UPPER,
                "no upper half above the lower: " + upper);
        // The player looks north, so the front faces south, back at them.
        h.assertTrue(lower.getValue(LandingPodBlock.FACING) == Direction.SOUTH && upper.getValue(LandingPodBlock.FACING) == Direction.SOUTH,
                "the pod's front does not face the player: " + lower + ", " + upper);
        h.assertTrue(pods.getCount() == 1, "placing a pod used " + (2 - pods.getCount()) + " items");

        // A ceiling one block up: no room for the upper half.
        BlockPos low = h.absolutePos(new BlockPos(1, 0, 2));
        level.setBlockAndUpdate(low.above(2), Blocks.STONE.defaultBlockState());
        InteractionResult refused = player.gameMode.useItemOn(player, level, pods, InteractionHand.MAIN_HAND, hit(low, Direction.UP));
        h.assertFalse(level.getBlockState(low.above()).is(ArkBlocks.LANDING_POD.get()), "half a pod was placed under a low ceiling");
        h.assertFalse(refused.consumesAction(), "a pod with no room above was placed: " + refused);
        h.assertTrue(pods.getCount() == 1, "a refused pod used up the item");
        h.succeed();
    }

    /**
     * Breaking either half takes the whole pod away. A survival player gets one pod back, whichever half they broke; a
     * creative player gets none. The pod base drops itself.
     */
    @GameTest(template = ROOM)
    public static void breakingEitherHalfTakesTheWholePod(GameTestHelper h) {
        floor(h);
        ServerPlayer survival = survivalPlayer(h);
        ServerPlayer creative = h.makeMockServerPlayerInLevel();
        creative.setGameMode(GameType.CREATIVE);
        Item pod = ArkItems.LANDING_POD.get();
        BlockPos at = new BlockPos(3, 1, 3);
        record Case(ServerPlayer player, boolean upper, int drops) {}
        for (Case c : List.of(new Case(survival, true, 1), new Case(survival, false, 1), new Case(creative, true, 0), new Case(creative, false, 0))) {
            String which = (c.player == survival ? "survival" : "creative") + " player breaking the " + (c.upper ? "upper" : "lower") + " half";
            BlockPos lower = pod(h, at);
            clearDrops(h, lower);
            h.assertTrue(c.player.gameMode.destroyBlock(c.upper ? lower.above() : lower), which + ": could not break it");
            h.assertTrue(h.getLevel().getBlockState(lower).isAir() && h.getLevel().getBlockState(lower.above()).isAir(),
                    which + ": left " + h.getLevel().getBlockState(lower) + " / " + h.getLevel().getBlockState(lower.above()));
            int drops = dropped(h, lower, pod);
            h.assertTrue(drops == c.drops, which + ": dropped " + drops + " pods, not " + c.drops);
        }

        BlockPos base = h.absolutePos(at);
        h.getLevel().setBlockAndUpdate(base, ArkBlocks.LANDING_POD_BASE.get().defaultBlockState());
        clearDrops(h, base);
        h.assertTrue(survival.gameMode.destroyBlock(base), "could not break the pod base");
        h.assertTrue(dropped(h, base, ArkItems.LANDING_POD_BASE.get()) == 1, "the pod base did not drop itself");
        h.succeed();
    }

    /**
     * Using either half opens the pod screen for the pod: the lower half's position, whichever half was clicked. A
     * client without apoc-ark's pod screen is sent nothing rather than a packet it cannot read.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void eitherHalfOpensThePodScreen(GameTestHelper h) {
        ArkState state = ArkState.get(h.getLevel().getServer());
        ArkState.Spot bay = state.spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay"));
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertTrue(ArkTravel.bringAboard(player, bay, ApocArk.id("gametest")), "could not bring the player aboard");
        ServerLevel ark = (ServerLevel) player.level();
        BlockPos lower = podsAround(ark, bay.pos()).getFirst();

        // No pod screen on this client yet: nothing is sent, and the click is not turned into an error.
        for (BlockPos clicked : List.of(lower, lower.above())) {
            InteractionResult used = player.gameMode.useItemOn(player, ark, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit(clicked, Direction.SOUTH));
            h.assertTrue(used.consumesAction(), "using the pod at " + clicked.subtract(lower) + " did nothing: " + used);
        }
        h.assertTrue(screensSent(player).isEmpty(), "a pod screen was sent to a client that cannot show it");

        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(PodPayloads.OpenPodScreen.TYPE.id());
        for (BlockPos clicked : List.of(lower, lower.above())) {
            InteractionResult used = player.gameMode.useItemOn(player, ark, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit(clicked, Direction.SOUTH));
            h.assertTrue(used.consumesAction(), "using the pod at " + clicked.subtract(lower) + " did nothing: " + used);
            List<BlockPos> sent = screensSent(player);
            h.assertTrue(sent.equals(List.of(lower)), "using the pod at " + clicked.subtract(lower) + " opened " + sent + ", not " + List.of(lower));
        }
        h.succeed();
    }

    /** The pod screens sent to {@code player} since the last call, by the pod each was for. */
    private static List<BlockPos> screensSent(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<BlockPos> pods = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) {
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof PodPayloads.OpenPodScreen screen) {
                pods.add(screen.pod());
            }
        }
        return pods;
    }

    /** The lower halves of the pods within a room's reach of {@code centre}. */
    private static List<BlockPos> podsAround(ServerLevel level, BlockPos centre) {
        List<BlockPos> pods = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-5, -1, -5), centre.offset(5, 3, 5))) {
            BlockState state = level.getBlockState(p);
            if (state.is(ArkBlocks.LANDING_POD.get()) && state.getValue(LandingPodBlock.HALF) == DoubleBlockHalf.LOWER) pods.add(p.immutable());
        }
        return pods;
    }

    /** Each pod in the hull's pod bay is whole, faces into the room, and stands on a pod base. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void hullPodsStandOnTheirBases(GameTestHelper h) {
        ArkState state = ArkState.get(h.getLevel().getServer());
        BlockPos bay = state.spot(ArkPoint.POD_BAY).orElseThrow(() -> new IllegalStateException("no pod bay")).pos();
        ServerLevel ark = h.getLevel().getServer().getLevel(state.dimension().orElseThrow());
        List<BlockPos> pods = podsAround(ark, bay);
        h.assertTrue(pods.size() == 3, "the pod bay has " + pods.size() + " pods, not 3");
        for (BlockPos lower : pods) {
            BlockState upper = ark.getBlockState(lower.above());
            h.assertTrue(upper.is(ArkBlocks.LANDING_POD.get()) && upper.getValue(LandingPodBlock.HALF) == DoubleBlockHalf.UPPER,
                    "the pod at " + lower + " has no upper half: " + upper);
            h.assertTrue(ark.getBlockState(lower).getValue(LandingPodBlock.FACING) == Direction.SOUTH, "the pod at " + lower + " faces the wall");
            h.assertTrue(ark.getBlockState(lower.below()).is(ArkBlocks.LANDING_POD_BASE.get()), "the pod at " + lower + " stands on no pod base");
        }
        h.succeed();
    }

    /**
     * The pod is a capsule, not two cubes: it stops what walks into its hull but not what is beside it in the corners; at
     * the floor it stands on a ring a pixel short of the block's edge, with no plate over the whole block; pistons cannot
     * move it.
     */
    @GameTest(template = ROOM)
    public static void podIsShapedLikeTheCapsule(GameTestHelper h) {
        floor(h);
        BlockPos lower = pod(h, new BlockPos(3, 1, 3));
        ServerLevel level = h.getLevel();
        Vec3 o = Vec3.atLowerCornerOf(lower);
        // Through the middle of both halves: the hull.
        h.assertFalse(level.noCollision(new AABB(o.add(0.45, 0.5, 0.45), o.add(0.55, 1.6, 0.55))), "the hull lets things through");
        // A corner beside the hull, above the foot ring, in both halves: open.
        h.assertTrue(level.noCollision(new AABB(o.add(0.01, 0.2, 0.01), o.add(0.1, 1.9, 0.1))), "the corners beside the hull are solid");
        // At the floor: the ring (from 1 to 15 pixels, 1 high) is solid, the pixel outside it open.
        h.assertFalse(level.noCollision(new AABB(o.add(0.07, 0.01, 0.07), o.add(0.1, 0.05, 0.1))), "there is no foot ring");
        h.assertTrue(level.noCollision(new AABB(o.add(0.005, 0.01, 0.005), o.add(0.05, 0.05, 0.05))),
                "the pod covers its block to the edge at the floor");
        h.assertTrue(level.noCollision(new AABB(o.add(0.07, 0.07, 0.07), o.add(0.11, 0.12, 0.11))), "the foot is more than a pixel high");
        // Over the nose, under the top of the upper block: open.
        h.assertTrue(level.noCollision(new AABB(o.add(0.2, 1.85, 0.2), o.add(0.3, 1.99, 0.3))), "the pod fills its upper block to the top");
        for (BlockState half : List.of(level.getBlockState(lower), level.getBlockState(lower.above()))) {
            h.assertTrue(half.getPistonPushReaction() == PushReaction.BLOCK, "pistons can move " + half);
        }
        h.succeed();
    }

    /**
     * Neither half hides the faces next to it ({@code noOcclusion}): the top of the block under the pod is still drawn
     * round the foot ring. Neither stops light, because neither fills its block: the pod's blocks are lit, as a pod made
     * into an opaque cube would not be (dark inside, and its model drawn black). Light is worked out on another thread
     * and the GameTest server does not wait between ticks, so on a busy machine it takes many of them to come.
     */
    @GameTest(template = ROOM, timeoutTicks = 6000)
    public static void podHidesNoFaceAndStopsNoLight(GameTestHelper h) {
        floor(h);
        BlockPos lower = pod(h, new BlockPos(3, 1, 3));
        h.setBlock(new BlockPos(1, 2, 3), Blocks.GLOWSTONE);
        ServerLevel level = h.getLevel();
        for (BlockPos half : List.of(lower, lower.above())) {
            h.assertFalse(level.getBlockState(half).canOcclude(), level.getBlockState(half) + " hides the faces next to it");
        }
        h.assertTrue(Block.shouldRenderFace(level.getBlockState(lower.below()), level, lower.below(), Direction.UP, lower),
                "the floor's top face under the pod is not drawn");
        for (BlockPos half : List.of(lower, lower.above())) {
            h.assertTrue(level.getBlockState(half).getLightBlock(level, half) == 0, level.getBlockState(half) + " stops light");
        }
        h.succeedWhen(() -> {
            for (BlockPos half : List.of(lower, lower.above())) {
                int light = level.getBrightness(LightLayer.BLOCK, half);
                h.assertTrue(light >= 12, "the pod at " + half.subtract(lower) + " is lit " + light + " by glowstone two blocks away");
            }
        });
    }
}
