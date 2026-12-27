package dev.apoc.instance.gametest;

import static dev.apoc.instance.gametest.InstanceGameTests.eachTick;
import static dev.apoc.instance.gametest.InstanceGameTests.gone;
import static dev.apoc.instance.gametest.InstanceGameTests.instances;
import static dev.apoc.instance.gametest.InstanceGameTests.level;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.InstanceKinds;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.check.Check;
import dev.apoc.instance.story.Telling;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The sample of the prologue's street ({@code data/apoc_instance/apoc_instance/instance/prologue_street.json}, built by
 * {@code apoc-instance/tools/street}): its first three steps, its two shops, what there is to find. Only with all the mods it is
 * made of there ({@code -PinstanceWith}); that it goes up as drawn and leaves nothing behind is asked with all other instances.
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class StreetGameTests {
    private static final String GROUND = "gametest/ground", ALONE = "apoc_instance_street_";
    private static final ResourceLocation STREET = ApocInstance.id("prologue_street");
    /** Of the grocer's and of the noodle shop, all storeys: from which to which block of the template. */
    private static final List<List<BlockPos>> SHOPS = List.of(List.of(new BlockPos(61, 11, 27), new BlockPos(67, 20, 35)), List.of(new BlockPos(87, 11, 51), new BlockPos(94, 20, 59)));
    /** What a till has in it besides what the street's own pools name: somebody's notes. */
    private static final String NOTES = "apoc_raid:field_notes";

    private StreetGameTests() {}

    private static boolean absent(GameTestHelper h) {
        if (InstanceKinds.of(STREET).isPresent()) return false;
        h.succeed();
        return true;
    }

    private static int seen, simulated;

    /** As for the prologue: the GameTest server's players see no further than their chunk, and in the others nothing runs. */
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

    private static boolean holds(ServerPlayer player, String condition) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(condition)).getOrThrow().test(player);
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

    private static Runnable step(GameTestHelper h, Instance[] his, int step) {
        return eachTick(() -> h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), step, "the step that is on"));
    }

    /** By its command, from waking in the lorry, over the one asleep, to the door of the flats, where he is sent home with her. */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 6000)
    public static void theFirstThreeSteps(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance[] his = new Instance[1];
        h.startSequence().thenExecute(() -> {
            int[] number = {0};
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2).withCallback((ok, result) -> number[0] = ok ? result : 0), "apoc_instance prologue street");
            his[0] = instances(h).get(number[0]).orElseThrow();
        }).thenWaitUntil(eachTick(() -> h.assertTrue(Instances.around(player).isPresent(), "he is not in it yet"))).thenWaitUntil(StoryGameTests.peopled(h, his)).thenIdle(20).thenExecute(() -> {
            h.assertTrue(player.blockPosition().equals(his[0].place("gate").orElseThrow()), "he wakes at " + player.blockPosition());
            h.assertTrue(MedicalApi.get().isOut(her(player)) && her(player).distanceToSqr(Vec3.atBottomCenterOf(his[0].place("front_seat").orElseThrow())) < 4, "she does not lie in the cab out cold");
            h.assertTrue(holds(player, "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:light_bleed\"}"), "he is not hurt");
            player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "bandage"))));
        }).thenWaitUntil(step(h, his, 1)).thenExecute(() -> {
            for (ItemStack stack : List.copyOf(player.getInventory().items)) if (!stack.isEmpty()) stack.finishUsingItem(player.level(), player);
        }).thenWaitUntil(step(h, his, 2)).thenExecute(() -> {
            Vec3 beside = her(player).position().add(-1, 0, 0);
            player.teleportTo(beside.x, beside.y, beside.z);
        }).thenWaitUntil(eachTick(() -> {
            if (MedicalApi.get().isOut(her(player))) player.interactOn(her(player), InteractionHand.MAIN_HAND);
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), 3, "the step that is on as he helps her up");
        })).thenExecute(() -> go(player, his[0], "outside")).thenWaitUntil(step(h, his, 4)).thenExecute(() -> go(player, his[0], "axe")).thenWaitUntil(step(h, his, 5)).thenIdle(120).thenExecute(() -> {
            // As far from the axe as that is, he has not woken it.
            List<LivingEntity> asleep = level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place("sleeper").orElseThrow()).inflate(1.5), e -> e.getTags().contains("apoc_instance.sleeper"));
            h.assertTrue(asleep.size() == 1 && asleep.getFirst().saveWithoutId(new CompoundTag()).getByte("Dormant") == 1, "against the shutter there is nobody asleep, but " + asleep);
            // To fetching the axe, which is done as soon as he has it.
            TestPlayers.goesOnTo(player, his[0].id(), 7);
        }).thenIdle(10).thenExecute(() -> {
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), 6, "the step that is on without the axe");
            TestPlayers.takesTheAxe(player, his[0].place("axe").orElseThrow());
        }).thenWaitUntil(step(h, his, 7)).thenExecute(() -> {
            List<LivingEntity> asleep = level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place("sleeper").orElseThrow()).inflate(1.5), e -> e.getTags().contains("apoc_instance.sleeper"));
            TestPlayers.creepsBeside(player, asleep.getFirst());
            TestPlayers.strikesItsHead(player, asleep.getFirst());
            h.assertTrue(asleep.getFirst().isDeadOrDying(), "struck in the side of its head with the fire axe, asleep, it has " + asleep.getFirst().getHealth() + " left");
        }).thenWaitUntil(step(h, his, 9)).thenExecute(() -> go(player, his[0], "tunnel")).thenWaitUntil(step(h, his, 10)).thenWaitUntil(gone(h, his)).thenExecute(() -> {
            h.assertTrue(player.level() == h.getLevel() && her(player).level() == h.getLevel(), "he is in " + player.level().dimension() + ", she in " + her(player).level().dimension());
            her(player).kill();
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /**
     * Nothing is wrong with its building; and on foot, without breaking anything, one gets from the lorry into both shops and up
     * their stairs, and not past the bridge.
     */
    @GameTest(template = GROUND)
    public static void whereOneGets(GameTestHelper h) {
        if (absent(h)) return;
        InstanceKind street = InstanceKinds.of(STREET).orElseThrow();
        h.assertTrue(wrong(h, street).isEmpty(), "wrong with it is " + wrong(h, street));
        JsonObject asked = InstanceKind.CODEC.encodeStart(JsonOps.INSTANCE, street).getOrThrow().getAsJsonObject();
        JsonArray places = new JsonArray();
        for (String place : List.of("grocer", "grocer_upstairs", "noodles", "noodles_upstairs", "tunnel", "beyond")) places.add(place);
        asked.add("extracts", places);
        h.assertValueEqual(wrong(h, InstanceKind.CODEC.parse(JsonOps.INSTANCE, asked).getOrThrow()), List.of("out_of_reach beyond"), "where one does not get");
        h.succeed();
    }

    private static List<String> wrong(GameTestHelper h, InstanceKind kind) {
        return Check.of(Setting.OPEN_AIR.level(h.getLevel().getServer()), kind).stream().filter(Check.Line::wrong).map(line -> line.what() + (line.args().length > 0 ? " " + line.args()[0] : "")).toList();
    }

    /** Everything there is to search in the two shops, searched to the bottom: food, drink, odds and ends; nothing to fight or to heal with, for that is what the prologue teaches. */
    @GameTest(template = GROUND, batch = ALONE + "searched", timeoutTicks = 3000)
    public static void theShopsHoldNoWeaponsAndNoMedicine(GameTestHelper h) {
        if (absent(h)) return;
        Set<String> harmless = harmless(h);
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance[] his = {instances(h).open(STREET, player).instance()};
        h.assertTrue(his[0] != null, "it is not put up");
        Deque<BlockPos> left = new ArrayDeque<>();
        SHOPS.forEach(shop -> BlockPos.betweenClosed(shop.getFirst(), shop.getLast()).forEach(pos -> left.add(pos.immutable())));
        Map<String, Integer> searched = new TreeMap<>();
        Set<String> found = new TreeSet<>();
        h.startSequence().thenWaitUntil(StoryGameTests.peopled(h, his)).thenExecute(() -> Visits.enter(player, his[0], "gate")).thenIdle(20).thenWaitUntil(eachTick(() -> {
            ServerLevel level = level(h, his[0]);
            BlockPos corner = his[0].corner().getWorldPosition().atY(64);
            while (!left.isEmpty()) {
                BlockPos pos = left.pop().offset(corner);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasProperty(BlockStateProperties.OPEN)) continue;
                player.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
                player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
                if (player.containerMenu == player.inventoryMenu) continue;
                searchAll(player.containerMenu);
                for (Slot slot : player.containerMenu.slots) if (slot.container != player.getInventory() && slot.hasItem()) found.add(BuiltInRegistries.ITEM.getKey(slot.getItem().getItem()).toString());
                player.closeContainer();
                searched.merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), 1, Integer::sum);
                h.assertTrue(left.isEmpty(), "still searching");
            }
        })).thenExecute(() -> {
            h.assertTrue(searched.values().stream().mapToInt(Integer::intValue).sum() >= 8, "all there is to search is " + searched);
            h.assertTrue(!found.isEmpty() && harmless.containsAll(found), "of what was in " + searched + " these were not to be: " + found.stream().filter(item -> !harmless.contains(item)).toList());
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> {
            CompanionQuery.get().companionsOf(player.getUUID()).forEach(id -> player.server.getAllLevels().forEach(level -> {
                if (level.getEntity(id) instanceof LivingEntity one) one.kill();
            }));
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** All of what is open searched at once, which takes a player minutes: apoc-raid's own search, asked by name, for its classes are not here to compile with. */
    private static void searchAll(AbstractContainerMenu menu) {
        try {
            Object target = menu.getClass().getMethod("target").invoke(menu);
            Object search = Class.forName("dev.apoc.raid.search.Searchable", true, menu.getClass().getClassLoader()).getMethod("search").invoke(target);
            search.getClass().getMethod("reveal").invoke(search);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("not apoc-raid's search: " + menu.getClass(), e);
        }
    }

    /** What the street's own pools have in them, which must be nothing to fight or to heal with; and somebody's notes. */
    private static Set<String> harmless(GameTestHelper h) {
        Set<String> items = new TreeSet<>(Set.of(NOTES));
        Map<ResourceLocation, Resource> pools = h.getLevel().getServer().getResourceManager().listResources("apoc_raid/loot_pool/prologue_street", id -> id.getNamespace().equals(ApocInstance.MODID));
        h.assertFalse(pools.isEmpty(), "the street has no pools of its own");
        pools.forEach((id, file) -> {
            try (Reader in = file.openAsReader()) {
                for (JsonElement entry : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("items")) {
                    JsonElement item = entry.getAsJsonObject().get("item");
                    items.add(item.isJsonObject() ? item.getAsJsonObject().get("id").getAsString() : item.getAsString());
                }
            } catch (IOException e) {
                throw new IllegalStateException(id.toString(), e);
            }
        });
        Set<String> harmful = items.stream().filter(id -> {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            return id.startsWith("apoc_medical:") || id.startsWith("tacz:") || id.startsWith("apoc_gear:") || item instanceof TieredItem || item instanceof ProjectileWeaponItem;
        }).collect(Collectors.toCollection(TreeSet::new));
        h.assertTrue(harmful.isEmpty(), "in its pools are " + harmful);
        return items;
    }
}
