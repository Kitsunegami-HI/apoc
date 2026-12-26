package dev.apoc.instance.gametest;

import static dev.apoc.instance.gametest.InstanceGameTests.eachTick;
import static dev.apoc.instance.gametest.InstanceGameTests.gone;
import static dev.apoc.instance.gametest.InstanceGameTests.instances;
import static dev.apoc.instance.gametest.InstanceGameTests.level;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.InstanceKinds;
import dev.apoc.instance.Instances;
import dev.apoc.instance.check.Check;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.service.Belongings;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The prologue's first five steps ({@code data/apoc_instance/apoc_instance/story/prologue.json}), done as a player does them but
 * for the walking. Only with all the mods it is made of there ({@code -PinstanceWith}).
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class PrologueGameTests {
    private static final String GROUND = "gametest/ground", ALONE = "apoc_instance_prologue_";
    private static final ResourceLocation PROLOGUE = ApocInstance.id("prologue");
    private static final String KOTOBA = "{\"type\": \"apoc_companion:companion\", \"who\": \"apoc_companion:kotoba\"%s}";

    private PrologueGameTests() {}

    private static boolean absent(GameTestHelper h) {
        if (InstanceKinds.of(PROLOGUE).isPresent()) return false;
        h.succeed();
        return true;
    }

    private static boolean holds(ServerPlayer player, String condition) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(condition)).getOrThrow().test(player);
    }

    private static boolean hurt(ServerPlayer player, String injury) {
        return holds(player, "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:" + injury + "\"}");
    }

    private static int asks(ServerPlayer player) {
        int[] done = {0};
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2).withCallback((ok, result) -> done[0] = ok ? result : 0), "apoc_instance prologue");
        return done[0];
    }

    /** What {@code player} is given to use, and uses on himself, as holding it to the end of its time does. */
    private static void uses(ServerPlayer player, String medicine) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", medicine)));
        if (stack.isEmpty()) throw new IllegalStateException("there is no " + medicine);
        stack.finishUsingItem(player.level(), player);
    }

    private static LivingEntity her(ServerPlayer player) {
        List<UUID> his = CompanionQuery.get().companionsOf(player.getUUID());
        for (ServerLevel level : player.server.getAllLevels()) for (UUID id : his) if (level.getEntity(id) instanceof LivingEntity one) return one;
        throw new IllegalStateException("he has nobody: " + his);
    }

    private static void go(ServerPlayer player, Instance to, String marker) {
        Vec3 at = Vec3.atBottomCenterOf(to.place(marker).orElseThrow());
        player.teleportTo(at.x, at.y, at.z);
    }

    private static int seen, simulated;

    /** The GameTest server's players see no further than the chunk they are in, and in the others nothing runs: she would never come to. */
    @BeforeBatch(batch = ALONE + "through")
    public static void seeFurther(ServerLevel level) {
        PlayerList players = level.getServer().getPlayerList();
        seen = players.getViewDistance();
        simulated = players.getSimulationDistance();
        players.setViewDistance(6);
        players.setSimulationDistance(6);
    }

    @AfterBatch(batch = ALONE + "through")
    public static void seeAsBefore(ServerLevel level) {
        level.getServer().getPlayerList().setViewDistance(seen);
        level.getServer().getPlayerList().setSimulationDistance(simulated);
    }

    private static Runnable step(GameTestHelper h, Instance[] his, int step) {
        return eachTick(() -> h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), step, "the step that is on"));
    }

    /**
     * From waking in the lorry to the clinic. In it he bleeds, and goes on bleeding until he has bandaged it himself; Kotoba is
     * his from the start, out cold and with nothing on her, till he helps her up; the one asleep in the street; the floor that
     * gives way, by which he breaks a leg and nothing else; the glass; and at the end both are out of it, and he still has her.
     */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 8000)
    public static void theFirstFiveSteps(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance[] his = new Instance[1];
        h.startSequence().thenExecute(() -> {
            int number = asks(player);
            h.assertTrue(number > 0, "he may not go in");
            his[0] = instances(h).get(number).orElseThrow();
        }).thenWaitUntil(eachTick(() -> h.assertTrue(Instances.around(player).isPresent(), "he is not in it yet"))).thenWaitUntil(StoryGameTests.peopled(h, his)).thenIdle(20).thenExecute(() -> {
            LivingEntity her = her(player);
            h.assertTrue(MedicalApi.get().isOut(her) && !MedicalApi.get().isDowned(her) && her.distanceTo(player) < 12, "she does not lie there out cold");
            h.assertTrue(Belongings.of(her).isEmpty(), "she has on her " + Belongings.of(her));
            h.assertTrue(hurt(player, "light_bleed") && !hurt(player, "heavy_bleed") && !hurt(player, "fracture"), "he is not hurt as he should be");
            h.assertTrue(asks(player) == 0, "he can go in twice");
            // Food, so that he does not get weaker for want of it while the test waits.
            player.getFoodData().setFoodLevel(20);
        }).thenIdle(600).thenExecute(() -> {
            h.assertTrue(hurt(player, "light_bleed"), "the bleeding has stopped by itself");
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), 0, "the step that is on with nothing done");
            player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "bandage"))));
        }).thenWaitUntil(step(h, his, 1)).thenExecute(() -> uses(player, "bandage")).thenWaitUntil(step(h, his, 2)).thenExecute(() -> {
            h.assertFalse(hurt(player, "light_bleed"), "bandaged, he bleeds still");
            Vec3 beside = her(player).position().add(-1, 0, 0);
            player.teleportTo(beside.x, beside.y, beside.z);
        }).thenWaitUntil(eachTick(() -> {
            // The use key held on her, as long as she is out.
            if (MedicalApi.get().isOut(her(player))) player.interactOn(her(player), InteractionHand.MAIN_HAND);
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), 3, "the step that is on as he helps her up");
        })).thenExecute(() -> {
            h.assertTrue(holds(player, KOTOBA.formatted(", \"up\": true, \"follows\": true")) && !MedicalApi.get().isOut(her(player)), "helped up she is not up");
            go(player, his[0], "axe");
            // Long enough for the blood on him to be smelt: that would wake any other.
        }).thenWaitUntil(step(h, his, 4)).thenIdle(120).thenExecute(() -> {
            List<LivingEntity> asleep = level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place("sleeper").orElseThrow()).inflate(1.5), e -> e.getTags().contains("apoc_instance.sleeper"));
            h.assertTrue(asleep.size() == 1 && asleep.getFirst().saveWithoutId(new CompoundTag()).getByte("Dormant") == 1, "by the wall there is nobody asleep, but " + asleep);
            asleep.getFirst().kill();
            // She was never told to stay, so there is nobody to call.
        }).thenWaitUntil(step(h, his, 8)).thenExecute(() -> go(player, his[0], "tunnel")).thenWaitUntil(step(h, his, 9)).thenExecute(() -> {
            h.assertFalse(level(h, his[0]).getBlockState(his[0].place("flat").orElseThrow().below()).isAir(), "there is no floor to fall through");
            go(player, his[0], "flat");
        }).thenWaitUntil(step(h, his, 10)).thenIdle(2).thenExecute(() -> {
            BlockPos flat = his[0].place("flat").orElseThrow();
            ServerLevel level = level(h, his[0]);
            h.assertTrue(BlockPos.betweenClosedStream(flat.offset(-1, -2, -1), flat.offset(2, -1, 3)).allMatch(pos -> level.getBlockState(pos).isAir()), "the floor holds");
            h.assertTrue(CommonHooks.onLivingFall(player, 6, 1) == null, "the fall hurts him");
            go(player, his[0], "pit");
        }).thenWaitUntil(step(h, his, 12)).thenIdle(5).thenExecute(() -> {
            h.assertTrue(hurt(player, "fracture") && !hurt(player, "heavy_bleed") && !hurt(player, "light_bleed"), "he is not hurt as he should be by the fall");
            h.assertTrue(holds(player, "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:fracture\", \"part\": \"left_leg\"}"), "it is not the leg");
            uses(player, "splint");
        }).thenWaitUntil(step(h, his, 13)).thenExecute(() -> go(player, his[0], "clinic")).thenWaitUntil(step(h, his, 14)).thenExecute(() -> {
            BlockPos post = his[0].place("clinic").orElseThrow();
            player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(post), Direction.UP, post, false));
        }).thenWaitUntil(step(h, his, 15)).thenExecute(() -> go(player, his[0], "lobby")).thenWaitUntil(step(h, his, 16)).thenIdle(5).thenExecute(() -> {
            h.assertTrue(hurt(player, "heavy_bleed"), "the glass has not cut him");
            h.assertTrue(level(h, his[0]).getBlockState(his[0].place("window").orElseThrow().south()).isAir(), "the window is whole");
            uses(player, "tourniquet");
        }).thenWaitUntil(step(h, his, 17)).thenExecute(() -> {
            h.assertTrue(hurt(player, "heavy_bleed"), "the tourniquet has healed it");
            uses(player, "hemostatic_dressing");
        }).thenWaitUntil(step(h, his, 18)).thenWaitUntil(gone(h, his)).thenExecute(() -> {
            h.assertTrue(player.level() == h.getLevel() && her(player).level() == h.getLevel(), "he is in " + player.level().dimension() + ", she in " + her(player).level().dimension());
            h.assertTrue(asks(player) == 0, "he may begin it again with her at his side");
            her(player).kill();
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** Whoever leaves the game in the middle of it finds everything as it was: she lies there still, his, and the step is the same. */
    @GameTest(template = GROUND, batch = ALONE + "back", timeoutTicks = 8000)
    public static void heComesBackToHer(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        UUID[] her = new UUID[1];
        h.startSequence().thenWaitUntil(StoryGameTests.peopled(h, his)).thenIdle(10).thenExecute(() -> {
            her[0] = her(player[0]).getUUID();
            TestPlayers.leave(player[0]);
        }).thenIdle(100).thenExecute(() -> player[0] = TestPlayers.rejoin(player[0])).thenIdle(100).thenExecute(() -> {
            h.assertTrue(Instances.around(player[0]).filter(his[0]::equals).isPresent(), "he is not back in it, but in " + player[0].level().dimension());
            LivingEntity found = her(player[0]);
            h.assertTrue(found.getUUID().equals(her[0]) && found.level() == level(h, his[0]) && MedicalApi.get().isOut(found), "she is not as he left her");
            h.assertTrue(hurt(player[0], "light_bleed") && Telling.at(level(h, his[0]), his[0]) == 0, "nor is he");
            found.kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** Whoever dies in it is back in it, at the gate while the clinic's deploy point is off; what he had lies where he fell, she is there still, and it goes on. */
    @GameTest(template = GROUND, batch = ALONE + "dead", timeoutTicks = 8000)
    public static void whoDiesGoesOn(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        BlockPos[] fell = new BlockPos[1];
        h.startSequence().thenWaitUntil(StoryGameTests.peopled(h, his)).thenIdle(10).thenExecute(() -> {
            player[0].getInventory().add(new ItemStack(Items.STICK));
            Vec3 at = Vec3.atBottomCenterOf(his[0].place("gate").orElseThrow()).add(5, 0, 0);
            player[0].teleportTo(at.x, at.y, at.z);
            fell[0] = player[0].blockPosition();
            StoryGameTests.dies(player);
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(Instances.around(player[0]).filter(his[0]::equals).isPresent() && player[0].blockPosition().equals(his[0].place("gate").orElseThrow()), "he is back at " + player[0].blockPosition());
            h.assertTrue(Belongings.of(player[0]).isEmpty(), "he has on him " + Belongings.of(player[0]));
            h.assertTrue(CorpseQuery.get().lying(player[0].server).stream().anyMatch(c -> c.pos().dimension() == level(h, his[0]).dimension() && c.pos().pos().closerThan(fell[0], 3)), "what lies there is " + CorpseQuery.get().lying(player[0].server) + ", and he fell at " + fell[0]);
            h.assertTrue(her(player[0]).level() == level(h, his[0]) && MedicalApi.get().isOut(her(player[0])), "she is not as he left her");
            // Hurt no more, he has nothing left to learn there.
        }).thenWaitUntil(step(h, his, 2)).thenExecute(() -> {
            her(player[0]).kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** Whoever has something on him is not let in, and told why; nor is anything put up for him. */
    @GameTest(template = GROUND, batch = ALONE + "refused", timeoutTicks = 200)
    public static void onlyEmptyHanded(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        player.getInventory().offhand.set(0, new ItemStack(Items.STICK));
        Instances.Opened opened = instances(h).open(PROLOGUE, player);
        h.assertTrue(opened.instance() == null && opened.why().equals(InstanceKinds.of(PROLOGUE).orElseThrow().requires().getFirst().otherwise()), "with a stick he is told " + opened.why());
        TestPlayers.leave(player);
        h.succeed();
    }

    /** Nothing is wrong with its building, and each of its boxes has what its step wants him to find. */
    @GameTest(template = GROUND)
    public static void whatItNeedsIsThere(GameTestHelper h) {
        if (absent(h)) return;
        List<Check.Line> lines = Check.of(Setting.OPEN_AIR.level(h.getLevel().getServer()), InstanceKinds.of(PROLOGUE).orElseThrow());
        h.assertTrue(lines.stream().noneMatch(Check.Line::wrong), "wrong with it is " + lines.stream().filter(Check.Line::wrong).map(line -> line.what() + List.of(line.args())).toList());
        new TreeMap<>(java.util.Map.of("bandages", List.of("bandage"), "splints", List.of("splint"), "tourniquets", List.of("tourniquet", "hemostatic_dressing"))).forEach((box, wanted) -> {
            var table = h.getLevel().getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ApocInstance.id("prologue/" + box)));
            List<String> found = table.getRandomItems(new LootParams.Builder(h.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST)).stream()
                    .map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()).toList();
            h.assertTrue(found.equals(wanted), "in the box of " + box + " are " + found);
        });
        h.succeed();
    }
}
