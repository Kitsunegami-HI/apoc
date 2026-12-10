package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.safehouse.SafehouseGeneratorBlock;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SafehouseEvent;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The safehouse generator (#185). Every test takes its generators away again: the ones that are on are saved with the test world. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class SafehouseGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private SafehouseGameTests() {}

    private static PowerState state(GameTestHelper h) {
        return h.getBlockState(AT).getValue(PowerState.STATE);
    }

    private static void place(GameTestHelper h, PowerState state) {
        h.setBlock(AT, FacilityBlocks.SAFEHOUSE_GENERATOR.get().defaultBlockState().setValue(PowerState.STATE, state));
    }

    /** Right-clicks the generator with {@code stack} in hand, as the game does: the item first, then the bare block. */
    private static void use(GameTestHelper h, Player player, ItemStack stack) {
        BlockPos at = h.absolutePos(AT);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false);
        BlockState state = h.getLevel().getBlockState(at);
        if (!state.useItemOn(stack, h.getLevel(), player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
            state.useWithoutItem(h.getLevel(), player, hit);
        }
    }

    private static boolean hit(GameTestHelper h, float damage, Zombie by) {
        return SafehouseQuery.get().hit(h.getLevel(), h.absolutePos(AT), damage, by);
    }

    /** The safehouse of the test's own generator, if it is on. */
    private static List<SafehouseQuery.Safehouse> on(GameTestHelper h) {
        return SafehouseQuery.get().active(h.getLevel()).stream().filter(s -> s.generator().equals(h.absolutePos(AT))).toList();
    }

    /**
     * Anyone starts it by hand, for everyone, and it stays on until it has taken its durability in hits: then it is broken,
     * the safehouse falls, and nothing starts it. A part makes it whole again and off, and it can be started once more.
     */
    @GameTest(template = EMPTY)
    public static void itIsOnUntilMobsBreakIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
        BlockPos at = h.absolutePos(AT);
        int radius = FacilityConfig.safehouseRadius();
        float durability = FacilityConfig.safehouseGeneratorDurability();
        List<String> heard = new ArrayList<>();
        Consumer<SafehouseEvent.Started> started = e -> {
            if (e.safehouse().generator().equals(at)) heard.add("started, " + (on(h).isEmpty() ? "off" : "on"));
        };
        Consumer<SafehouseEvent.Fallen> fallen = e -> {
            if (e.safehouse().generator().equals(at)) heard.add("fallen to " + (e.by() == zombie ? "it" : e.by()) + ", " + (on(h).isEmpty() ? "off" : "on"));
        };
        NeoForge.EVENT_BUS.addListener(SafehouseEvent.Started.class, started);
        NeoForge.EVENT_BUS.addListener(SafehouseEvent.Fallen.class, fallen);
        try {
            place(h, PowerState.OFF);
            h.assertTrue(on(h).isEmpty(), "a generator nobody started is a safehouse");

            use(h, player, ItemStack.EMPTY);
            h.assertTrue(state(h) == PowerState.ON && heard.equals(List.of("started, on")), "started, it is " + state(h) + "; heard " + heard);
            h.assertTrue(on(h).equals(List.of(new SafehouseQuery.Safehouse(at, radius))), "started, the safehouse is " + on(h));
            h.assertTrue(SafehouseQuery.get().at(level, at.offset(radius, 40, 0)).isPresent(), "its edge is not in it");
            use(h, player, ItemStack.EMPTY);
            use(h, player, new ItemStack(Items.IRON_BLOCK));
            h.assertTrue(state(h) == PowerState.ON && player.getMainHandItem().getCount() == 1, "used again, it is " + state(h));

            h.assertTrue(hit(h, durability / 2, zombie) && hit(h, durability / 4, zombie), "it could not be hit");
            h.assertTrue(state(h) == PowerState.ON && on(h).size() == 1, "hit for three quarters of its durability, it is " + state(h));
            h.assertTrue(hit(h, durability / 4, zombie), "the last hit did not land");
            h.assertTrue(state(h) == PowerState.BROKEN && on(h).isEmpty(), "hit for all of its durability, it is " + state(h));
            h.assertTrue(heard.equals(List.of("started, on", "fallen to it, off")), "broken, it was heard " + heard);
            h.assertFalse(hit(h, durability, zombie), "a broken generator was hit");

            use(h, player, ItemStack.EMPTY);
            use(h, player, new ItemStack(Items.IRON_INGOT));
            h.assertTrue(state(h) == PowerState.BROKEN, "without a part, it went from broken to " + state(h));
            use(h, player, new ItemStack(Items.IRON_BLOCK, 3));
            h.assertTrue(state(h) == PowerState.OFF && player.getMainHandItem().getCount() == 2,
                    "with a part, it is " + state(h) + " and " + player.getMainHandItem().getCount() + " of 3 are left");
            use(h, player, ItemStack.EMPTY);
            h.assertTrue(hit(h, durability - 1, zombie) && state(h) == PowerState.ON, "repaired, it is not as good as new");
            h.assertTrue(heard.equals(List.of("started, on", "fallen to it, off", "started, on")), "in all, it was heard " + heard);
        } finally {
            NeoForge.EVENT_BUS.unregister(started);
            NeoForge.EVENT_BUS.unregister(fallen);
            h.setBlock(AT, Blocks.AIR);
        }
        h.assertTrue(on(h).isEmpty(), "a generator taken away is still a safehouse");
        h.succeed();
    }

    /** One that is off breaks too; no safehouse falls. */
    @GameTest(template = EMPTY)
    public static void oneThatIsOffBreaksQuietly(GameTestHelper h) {
        List<SafehouseEvent> heard = new ArrayList<>();
        Consumer<SafehouseEvent.Fallen> listener = e -> {
            if (e.safehouse().generator().equals(h.absolutePos(AT))) heard.add(e);
        };
        NeoForge.EVENT_BUS.addListener(SafehouseEvent.Fallen.class, listener);
        try {
            place(h, PowerState.OFF);
            h.assertTrue(hit(h, FacilityConfig.safehouseGeneratorDurability(), null), "it could not be hit");
            h.assertTrue(state(h) == PowerState.BROKEN && heard.isEmpty(), "hit, it is " + state(h) + "; heard " + heard.size() + " events");
            h.assertFalse(SafehouseQuery.get().hit(h.getLevel(), h.absolutePos(AT.above()), 5, null), "thin air was hit");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }

    /** Players cannot mine it, nor explosions, pistons, the wither or the dragon take it. */
    @GameTest(template = EMPTY)
    public static void nothingElseBreaksIt(GameTestHelper h) {
        try {
            place(h, PowerState.ON);
            BlockState state = h.getBlockState(AT);
            h.assertTrue(state.getDestroySpeed(h.getLevel(), h.absolutePos(AT)) < 0, "it can be mined");
            h.assertTrue(state.getPistonPushReaction() == PushReaction.BLOCK, "a piston can push it");
            h.assertTrue(state.is(BlockTags.WITHER_IMMUNE) && state.is(BlockTags.DRAGON_IMMUNE), "the wither or the dragon can take it");
            Vec3 beside = h.absoluteVec(new Vec3(3.5, 2.5, 2.5));
            h.getLevel().explode(null, beside.x, beside.y, beside.z, 4, Level.ExplosionInteraction.TNT);
            h.assertTrue(h.getBlockState(AT).equals(state), "an explosion left " + h.getBlockState(AT));
        } finally {
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }

    /** A player another mod holds back (a downed one) neither starts it nor repairs it. */
    @GameTest(template = EMPTY)
    public static void whoIsHeldBackCannotUseIt(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        Consumer<PlayerActionEvent> refuse = e -> {
            if (e.player() == player && e.action().equals(SafehouseGeneratorBlock.ACTION)) e.deny(null);
        };
        NeoForge.EVENT_BUS.addListener(PlayerActionEvent.class, refuse);
        try {
            place(h, PowerState.OFF);
            use(h, player, ItemStack.EMPTY);
            h.assertTrue(state(h) == PowerState.OFF, "one held back started it");
            place(h, PowerState.BROKEN);
            use(h, player, new ItemStack(Items.IRON_BLOCK));
            h.assertTrue(state(h) == PowerState.BROKEN && player.getMainHandItem().getCount() == 1, "one held back repaired it");
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }

    /** One that comes with the chunk and is on (a structure's) is a safehouse; what one has taken is saved with it. */
    @GameTest(template = EMPTY)
    public static void itIsKeptWithTheWorld(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(AT);
        // As the world's generation puts blocks, without a word to them: there is only its block entity loading, next tick.
        level.captureBlockSnapshots = true;
        try {
            place(h, PowerState.ON);
        } finally {
            level.captureBlockSnapshots = false;
            level.capturedBlockSnapshots.clear();
        }
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(on(h).size() == 1, "one that came with the chunk is no safehouse");

                hit(h, FacilityConfig.safehouseGeneratorDurability() - 1, null);
                BlockEntity was = h.getBlockEntity(AT);
                CompoundTag saved = was.saveWithFullMetadata(level.registryAccess());
                level.removeBlockEntity(at);
                BlockEntity now = BlockEntity.loadStatic(at, h.getBlockState(AT), saved, level.registryAccess());
                h.assertTrue(now != null && now != was, "its block entity did not load");
                level.setBlockEntity(now);
                h.assertTrue(hit(h, 1, null) && state(h) == PowerState.BROKEN, "loaded again, it has forgotten what it had taken");
            } finally {
                h.setBlock(AT, Blocks.AIR);
            }
            h.succeed();
        });
    }
}
