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
import dev.apoc.lib.service.SafehouseQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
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
 * The prologue's first eight steps ({@code data/apoc_instance/apoc_instance/story/prologue.json}), done as a player does them
 * but for the walking, the shooting and the reload, which is TaCZ's. Only with all the mods it is made of there
 * ({@code -PinstanceWith}), apoc-guns and so TaCZ among them.
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
public final class PrologueGameTests {
    private static final String GROUND = "gametest/ground", ALONE = "apoc_instance_prologue_";
    private static final ResourceLocation PROLOGUE = ApocInstance.id("prologue");
    /** The number, from 0 on, of the step in which one is sent over to the guard's room: the sixth of the plan's. */
    private static final int GUARD = 18;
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

    private static ItemStack medicine(String name) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", name)));
        if (stack.isEmpty()) throw new IllegalStateException("there is no " + name);
        return stack;
    }

    /** What {@code player} is given to use, and uses on himself, as holding it to the end of its time does. */
    private static void uses(ServerPlayer player, String medicine) {
        medicine(medicine).finishUsingItem(player.level(), player);
    }

    /** Drags a medicine he has, or is given, onto that part of {@code patient} on the medical screen: apoc-medical takes the time it takes, if they are near. */
    private static void drags(ServerPlayer player, String medicine, LivingEntity patient, String part) {
        int slot = player.getInventory().findSlotMatchingItem(medicine(medicine));
        if (slot < 0) player.getInventory().setItem(slot = 20, medicine(medicine));
        try {
            Class<?> parts = Class.forName("dev.apoc.medical.body.Part");
            Object refused = Class.forName("dev.apoc.medical.drug.Treatments").getMethod("request", ServerPlayer.class, int.class, int.class, parts)
                    .invoke(null, player, patient.getId(), slot, parts.getMethod("byId", String.class).invoke(null, part));
            if (refused != null) throw new IllegalStateException(medicine + " does not go there: " + refused);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static LivingEntity her(ServerPlayer player) {
        List<UUID> his = CompanionQuery.get().companionsOf(player.getUUID());
        for (ServerLevel level : player.server.getAllLevels()) for (UUID id : his) if (level.getEntity(id) instanceof LivingEntity one) return one;
        throw new IllegalStateException("he has nobody: " + his);
    }

    private static void go(ServerPlayer player, Instance to, String marker) {
        Vec3 at = Vec3.atBottomCenterOf(to.place(marker).orElseThrow());
        player.teleportTo(at.x, at.y, at.z);
        // As his client's next step would: the chunks about him run now, and no more those he has left.
        player.serverLevel().getChunkSource().move(player);
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Those with {@code tag} on them in his instance, alive. */
    private static List<LivingEntity> tagged(GameTestHelper h, Instance[] his, String tag) {
        return level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place("lobby").orElseThrow()).inflate(64), e -> e.isAlive() && e.getTags().contains("apoc_instance." + tag));
    }

    /** Those asleep by the wall. */
    private static List<LivingEntity> asleep(GameTestHelper h, Instance[] his) {
        return level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place("sleeper").orElseThrow()).inflate(1.5), e -> e.getTags().contains("apoc_instance.sleeper"));
    }

    /** What lies on the guard's body, for whoever searches it. */
    private static List<ItemStack> onTheGuard(GameTestHelper h, Instance[] his) {
        List<Entity> bodies = level(h, his[0]).getEntitiesOfClass(Entity.class, new AABB(his[0].place("guard").orElseThrow()).inflate(2), e -> e.getTags().contains("apoc_instance.guard"));
        h.assertTrue(bodies.size() == 1, "on the floor of the room lies " + bodies);
        return bodies.getFirst().saveWithoutId(new CompoundTag()).getCompound("search").getList("Items", Tag.TAG_COMPOUND).stream()
                .map(tag -> ItemStack.parse(h.getLevel().registryAccess(), tag).orElseThrow()).toList();
    }

    /** Those with {@code tag} on them about that marker, alive. */
    private static List<LivingEntity> near(GameTestHelper h, Instance[] his, String marker, String tag) {
        return level(h, his[0]).getEntitiesOfClass(LivingEntity.class, new AABB(his[0].place(marker).orElseThrow()).inflate(40), e -> e.isAlive() && e.getTags().contains("apoc_instance." + tag));
    }

    /** The use key on that block, with nothing in his hand. */
    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    /** What is wrong with {@code one}'s body, as a doctor would count it. */
    private static MedicalApi.Treatment wrong(LivingEntity one) {
        return MedicalApi.get().treatment(one).orElse(new MedicalApi.Treatment(0, 0, 0, false, List.of(), 0));
    }

    /** Dead by {@code by}'s hand, bare. */
    private static void strikesDown(ServerPlayer by, LivingEntity one) {
        for (int i = 0; i < 50 && one.isAlive(); i++) {
            one.invulnerableTime = 0;
            one.hurt(by.damageSources().playerAttack(by), 20);
        }
        if (one.isAlive()) throw new IllegalStateException(one + " does not die");
    }

    /** Has him in his prologue, and {@code /apoc_instance step} over the first five of the plan's. */
    private static GameTestSequence fromTheGuardOn(GameTestHelper h, ServerPlayer[] player, Instance[] his) {
        return h.startSequence().thenWaitUntil(StoryGameTests.peopled(h, his)).thenIdle(10).thenExecute(() -> {
            CommandSourceStack source = player[0].createCommandSourceStack().withPermission(2);
            player[0].server.getCommands().performPrefixedCommand(source, "apoc_instance step " + his[0].id() + " " + (GUARD + 1));
        }).thenIdle(5).thenExecute(() -> {
            LivingEntity her = her(player[0]);
            h.assertTrue(player[0].blockPosition().closerThan(his[0].place("lobby").orElseThrow(), 2) && her.distanceTo(player[0]) < 4, "he is at " + player[0].blockPosition() + ", she " + her.distanceTo(player[0]) + " off");
            h.assertTrue(!MedicalApi.get().isOut(her) && wrong(player[0]).wounds() == 0, "she is out cold still, or he is hurt: " + wrong(player[0]).lines());
        });
    }

    /** That it is at that step still. */
    private static void stays(GameTestHelper h, Instance[] his, int step, String though) {
        h.assertTrue(Telling.at(level(h, his[0]), his[0]) == step, though + " it goes on to " + Telling.at(level(h, his[0]), his[0]));
    }

    private static void fill(ServerPlayer player, ItemStack magazine, ItemStack rounds) {
        if (!magazine.getItem().overrideOtherStackedOnMe(magazine, rounds, new Slot(player.getInventory(), 0, 0, 0), ClickAction.PRIMARY, player, SlotAccess.NULL)) throw new IllegalStateException("the rounds do not go into the magazine");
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
     * From waking in the lorry to flying off home. In the lorry he bleeds, and goes on bleeding until he has
     * bandaged it himself; Kotoba is his from the start, out cold and with nothing on her, till he helps her up; the one asleep
     * in the street; the floor that gives way, by which he breaks a leg and nothing else; the glass. Then the guard's gun, the
     * magazine he fills, and three in the yard, one and then two, for which she has a gun of her own; the one that goes off on
     * the porch, by which he loses the use of a leg, and she is burnt and out cold, and nothing else is wrong with either, nor
     * gets worse with time; the dressing he puts on her; the surgery. Then up the dike and over the fields to the safehouse, those
     * after them, its generator, by which the gate comes down; the ferry he calls from its roof, and in it out of there.
     */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 9000)
    public static void fromTheLorryToTheArk(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance[] his = new Instance[1];
        List<ItemStack> guns = new ArrayList<>();
        MedicalApi.Treatment[] before = new MedicalApi.Treatment[1];
        float[] health = new float[2];
        BlockPos[] beacon = new BlockPos[1];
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
            go(player, his[0], "outside");
        }).thenWaitUntil(step(h, his, 4)).thenExecute(() -> {
            go(player, his[0], "axe");
            // Long enough for the blood on him to be smelt: that would wake any other.
        }).thenWaitUntil(step(h, his, 5)).thenIdle(120).thenExecute(() -> {
            List<LivingEntity> asleep = asleep(h, his);
            h.assertTrue(asleep.size() == 1 && asleep.getFirst().saveWithoutId(new CompoundTag()).getByte("Dormant") == 1, "by the wall there is nobody asleep, but " + asleep);
            // To fetching the axe, which is done as soon as he has it.
            TestPlayers.goesOnTo(player, his[0].id(), 7);
        }).thenIdle(10).thenExecute(() -> {
            stays(h, his, 6, "without the axe");
            TestPlayers.takesTheAxe(player, his[0].place("axe").orElseThrow());
        }).thenWaitUntil(step(h, his, 7)).thenExecute(() -> TestPlayers.creepsBeside(player, asleep(h, his).getFirst())).thenIdle(30).thenExecute(() -> {
            LivingEntity asleep = asleep(h, his).getFirst();
            h.assertTrue(asleep.saveWithoutId(new CompoundTag()).getByte("Dormant") == 1, "creeping up to it he has woken it");
            TestPlayers.strikesItsHead(player, asleep);
            h.assertTrue(asleep.isDeadOrDying(), "struck in the side of its head with the fire axe, asleep, it has " + asleep.getHealth() + " left");
            player.setShiftKeyDown(false);
            player.getInventory().clearContent();
            // She was never told to stay, so there is nobody to call.
        }).thenWaitUntil(step(h, his, 9)).thenExecute(() -> go(player, his[0], "tunnel")).thenWaitUntil(step(h, his, 10)).thenExecute(() -> {
            h.assertFalse(level(h, his[0]).getBlockState(his[0].place("flat").orElseThrow().below()).isAir(), "there is no floor to fall through");
            go(player, his[0], "flat");
        }).thenWaitUntil(step(h, his, 11)).thenIdle(2).thenExecute(() -> {
            BlockPos flat = his[0].place("flat").orElseThrow();
            ServerLevel level = level(h, his[0]);
            h.assertTrue(BlockPos.betweenClosedStream(flat.offset(-1, -1, -1), flat.offset(1, -1, 1)).allMatch(pos -> level.getBlockState(pos).isAir()), "the floor holds");
            h.assertTrue(CommonHooks.onLivingFall(player, 6, 1) == null, "the fall hurts him");
            go(player, his[0], "pit");
        }).thenWaitUntil(step(h, his, 13)).thenIdle(5).thenExecute(() -> {
            h.assertTrue(hurt(player, "fracture") && !hurt(player, "heavy_bleed") && !hurt(player, "light_bleed"), "he is not hurt as he should be by the fall");
            h.assertTrue(holds(player, "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:fracture\", \"part\": \"left_leg\"}"), "it is not the leg");
            uses(player, "splint");
        }).thenWaitUntil(step(h, his, 14)).thenExecute(() -> go(player, his[0], "clinic")).thenWaitUntil(step(h, his, 15)).thenExecute(() -> {
            BlockPos post = his[0].place("clinic").orElseThrow();
            player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(post), Direction.UP, post, false));
        }).thenWaitUntil(step(h, his, 16)).thenExecute(() -> go(player, his[0], "lobby")).thenWaitUntil(step(h, his, 17)).thenIdle(5).thenExecute(() -> {
            h.assertTrue(hurt(player, "heavy_bleed"), "the glass has not cut him");
            h.assertTrue(level(h, his[0]).getBlockState(his[0].place("window").orElseThrow().south()).isAir(), "the window is whole");
            uses(player, "hemostatic_dressing");
        }).thenWaitUntil(step(h, his, GUARD)).thenExecute(() -> go(player, his[0], "guard")).thenIdle(40).thenExecute(() -> {
            guns.addAll(onTheGuard(h, his));
            h.assertValueEqual(guns.stream().map(stack -> stack.getCount() + " " + id(stack)).toList(), List.of("1 tacz:modern_kinetic_gun", "1 apoc_guns:magazine", "1 apoc_guns:magazine", "40 tacz:ammo"), "what the guard has on him");
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), GUARD, "the step that is on with nothing taken");
            guns.forEach(stack -> player.getInventory().add(stack.copy()));
            guns.replaceAll(stack -> player.getInventory().items.stream().filter(one -> ItemStack.isSameItemSameComponents(one, stack)).findFirst().orElseThrow());
        }).thenWaitUntil(step(h, his, GUARD + 1)).thenIdle(20).thenExecute(() -> {
            h.assertTrue(Belongings.of(her(player)).isEmpty(), "she has her gun already");
            ItemStack magazine = guns.get(1), rounds = guns.get(3);
            fill(player, magazine, rounds);
            h.assertTrue(rounds.getCount() == 23, "of forty are left " + rounds.getCount());
        }).thenWaitUntil(step(h, his, GUARD + 2)).thenExecute(() -> {
            h.assertTrue(tagged(h, his, "yard_1").isEmpty(), "they come before he can fire");
            // The reload itself is TaCZ's, by the client's key: this is what is in the gun after it.
            CustomData.update(DataComponents.CUSTOM_DATA, guns.getFirst(), tag -> tag.putInt("GunCurrentAmmoCount", 17));
        }).thenWaitUntil(step(h, his, GUARD + 3)).thenIdle(2).thenExecute(() -> {
            h.assertTrue(tagged(h, his, "yard_1").size() == 1 && tagged(h, his, "yard_2").isEmpty(), "at first come " + tagged(h, his, "yard_1") + tagged(h, his, "yard_2"));
            h.assertTrue(Belongings.of(her(player)).isEmpty(), "she has her gun already");
            tagged(h, his, "yard_1").forEach(LivingEntity::kill);
        }).thenWaitUntil(step(h, his, GUARD + 4)).thenIdle(2).thenExecute(() -> {
            h.assertTrue(tagged(h, his, "yard_2").size() == 2, "then come " + tagged(h, his, "yard_2"));
            LivingEntity her = her(player);
            h.assertValueEqual(id(her.getMainHandItem()), "tacz:modern_kinetic_gun", "what she has in her hand");
            h.assertTrue(Belongings.of(her).stream().filter(thing -> id(thing.stack()).equals("apoc_guns:magazine")).count() == 2, "she has on her " + Belongings.of(her));
            tagged(h, his, "yard_2").forEach(LivingEntity::kill);
        }).thenWaitUntil(step(h, his, GUARD + 5)).thenExecute(() -> {
            before[0] = wrong(player);
            h.assertTrue(before[0].disabled() == 0 && wrong(her(player)).wounds() == 0, "hurt already: he by " + before[0].lines() + ", she by " + wrong(her(player)).lines());
            go(player, his[0], "porch");
        }).thenWaitUntil(step(h, his, GUARD + 6)).thenIdle(2).thenExecute(() -> {
            h.assertTrue(tagged(h, his, "lunger").size() == 1 && tagged(h, his, "lunger").getFirst().distanceTo(player) > 12, "there comes " + tagged(h, his, "lunger"));
            health[0] = player.getHealth();
        }).thenWaitUntil(eachTick(() -> {
            List<LivingEntity> it = tagged(h, his, "lunger");
            h.assertTrue(Telling.at(level(h, his[0]), his[0]) == GUARD + 7, "it has not gone off: " + it + (it.isEmpty() ? "" : " after " + ((Mob) it.getFirst()).getTarget()));
        })).thenIdle(15).thenExecute(() -> { // she is out half a second after she is put there, and he for longer
            LivingEntity her = her(player);
            MedicalApi.Treatment his1 = wrong(player), hers = wrong(her);
            h.assertTrue(player.isAlive() && !MedicalApi.get().isDowned(player) && !his1.lethal() && holds(player, "{\"type\": \"apoc_medical:disabled\", \"part\": \"right_leg\"}"), "he is hurt by " + his1.lines());
            h.assertTrue(his1.disabled() == 1 && his1.wounds() == before[0].wounds(), "of the blast he has " + his1.lines() + ", and before it had " + before[0].lines());
            h.assertTrue(player.getHealth() > health[0] - 5, "of " + health[0] + " he has left " + player.getHealth());
            h.assertTrue(her.isAlive() && MedicalApi.get().isOut(her) && !MedicalApi.get().isDowned(her) && !hers.lethal(), "she is hurt by " + hers.lines());
            h.assertTrue(hers.wounds() == 1 && hers.disabled() == 0 && holds(player, "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:burn\", \"part\": \"chest\", \"companion\": true}"), "she is hurt by " + hers.lines());
            h.assertTrue(her.getHealth() < her.getMaxHealth() * 0.9 && her.blockPosition().closerThan(his[0].place("porch").orElseThrow(), 2), "she has " + her.getHealth() + " left, and lies at " + her.blockPosition());
            health[1] = her.getHealth();
        }).thenWaitUntil(step(h, his, GUARD + 8)).thenIdle(600).thenExecute(() -> {
            LivingEntity her = her(player);
            h.assertTrue(!MedicalApi.get().isOut(player), "he has not come to");
            h.assertTrue(MedicalApi.get().isOut(her) && her.getHealth() >= health[1] && wrong(her).wounds() == 1, "left alone she has " + her.getHealth() + " of " + health[1] + ", and is hurt by " + wrong(her).lines());
            h.assertValueEqual(Telling.at(level(h, his[0]), his[0]), GUARD + 8, "the step that is on with nothing done");
            player.teleportTo(her.getX(), her.getY(), her.getZ() - 1);
            drags(player, "burn_dressing", her, "chest");
        }).thenWaitUntil(step(h, his, GUARD + 9)).thenIdle(30).thenExecute(() -> {
            h.assertTrue(holds(player, KOTOBA.formatted(", \"up\": true, \"within\": 32")), "dressed she is not up");
        }).thenWaitUntil(step(h, his, GUARD + 10)).thenIdle(30).thenExecute(() -> {
            h.assertTrue(holds(player, "{\"type\": \"apoc_medical:disabled\"}"), "his leg is well by itself");
            player.getInventory().add(medicine("surgery_kit"));
        }).thenWaitUntil(step(h, his, GUARD + 11)).thenExecute(() -> {
            BlockPos bed = his[0].place("lobby").orElseThrow().east(8);
            Vec3 beside = Vec3.atBottomCenterOf(bed.north());
            player.teleportTo(beside.x, beside.y, beside.z);
            player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false));
            h.assertTrue(MedicalApi.get().onSurgeryBed(player), "he does not lie on the bed, which is " + player.serverLevel().getBlockState(bed));
            drags(player, "surgery_kit", player, "right_leg");
        }).thenWaitUntil(step(h, his, GUARD + 12)).thenExecute(() -> h.assertTrue(wrong(player).disabled() == 0 && wrong(player).reduced() == 0, "operated on, he is hurt by " + wrong(player).lines())).thenIdle(5).thenExecute(() -> {
            go(player, his[0], "dike");
        }).thenWaitUntil(step(h, his, GUARD + 13)).thenExecute(() -> go(player, his[0], "gateway")).thenWaitUntil(step(h, his, GUARD + 14)).thenExecute(() -> {
            h.assertTrue(SafehouseQuery.get().active(level(h, his[0])).isEmpty(), "the safehouse is on before he has started it");
            go(player, his[0], "shelter");
        }).thenWaitUntil(step(h, his, GUARD + 15)).thenIdle(2).thenExecute(() -> {
            List<LivingEntity> after = near(h, his, "gateway", "pursuer");
            h.assertTrue(after.size() == 4, "after them come " + after);
            BlockPos generator = his[0].place("generator").orElseThrow().relative(Direction.fromYRot(his[0].facing("generator").y));
            use(player, generator);
            h.assertTrue(SafehouseQuery.get().at(level(h, his[0]), player.blockPosition()).isPresent(), "used, what stands there has not started: " + level(h, his[0]).getBlockState(generator));
        }).thenWaitUntil(step(h, his, GUARD + 16)).thenIdle(40).thenExecute(() -> {
            BlockPos gate = his[0].place("shelter").orElseThrow().west();
            h.assertFalse(level(h, his[0]).getBlockState(gate).getCollisionShape(level(h, his[0]), gate).isEmpty(), "with power the gate is open still: " + level(h, his[0]).getBlockState(gate));
            her(player).teleportTo(player.getX(), player.getY(), player.getZ());
            go(player, his[0], "pad");
        }).thenWaitUntil(step(h, his, GUARD + 17)).thenExecute(() -> {
            BlockPos pad = his[0].place("pad").orElseThrow();
            beacon[0] = BlockPos.betweenClosedStream(pad.offset(-6, -3, -6), pad.offset(6, 2, 6)).filter(pos -> BuiltInRegistries.BLOCK.getKey(level(h, his[0]).getBlockState(pos).getBlock()).getPath().equals("pickup_beacon"))
                    .map(BlockPos::immutable).findFirst().orElseThrow();
            use(player, beacon[0]);
        // Only whoever is on a sortie is heard: that he is since he came in.
        }).thenWaitUntil(step(h, his, GUARD + 18)).thenIdle(310).thenExecute(() -> {
            // It has come down by now. In its cabin he stands over the beacon, and she beside him.
            Vec3 cabin = Vec3.atBottomCenterOf(beacon[0].above()).add(0, 1.1, 0);
            player.teleportTo(cabin.x, cabin.y, cabin.z);
            her(player).teleportTo(cabin.x, cabin.y, cabin.z);
        }).thenWaitUntil(eachTick(() -> h.assertTrue(player.level() != level(h, his[0]), "he is there still, " + (player.isPassenger() ? "in his seat" : "at " + player.position())))).thenExecute(() -> {
            h.assertTrue(player.isAlive() && !player.isPassenger(), "out of it he is not himself");
            h.assertTrue(player.getInventory().contains(guns.getFirst()), "he has lost his gun on the way");
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> {
            CompanionQuery.get().companionsOf(player.getUUID()).forEach(id -> player.server.getAllLevels().forEach(level -> {
                if (level.getEntity(id) instanceof LivingEntity one) one.kill();
            }));
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /**
     * Sent on by the command to the guard's room, he is in the clinic, unhurt, with her up beside him. And whoever will not have
     * the gun, or has lost it, is not held up: back in the hall he is sent on, and those in the yard are dead by whatever they
     * die of.
     */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 8000)
    public static void withNoRoundLeftItGoesOn(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        fromTheGuardOn(h, player, his).thenExecute(() -> {
            go(player[0], his[0], "guard");
            player[0].getInventory().add(onTheGuard(h, his).getFirst());
        }).thenWaitUntil(step(h, his, GUARD + 1)).thenExecute(() -> {
            player[0].getInventory().clearContent();
            go(player[0], his[0], "lobby");
        }).thenWaitUntil(step(h, his, GUARD + 3)).thenIdle(2).thenExecute(() -> {
            h.assertTrue(tagged(h, his, "yard_1").size() == 1, "nobody comes");
            strikesDown(player[0], tagged(h, his, "yard_1").getFirst());
        }).thenWaitUntil(step(h, his, GUARD + 4)).thenIdle(2).thenExecute(() -> tagged(h, his, "yard_2").forEach(one -> strikesDown(player[0], one))).thenWaitUntil(step(h, his, GUARD + 5)).thenExecute(() -> {
            her(player[0]).kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** Who has all he needs to fire is told how until he can, though he has gone back to the clinic with it; without his rounds, he is not kept. */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 8000)
    public static void withAllForItHeIsToldHowStill(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        fromTheGuardOn(h, player, his).thenExecute(() -> {
            go(player[0], his[0], "guard");
            List<ItemStack> all = onTheGuard(h, his);
            for (int i = 0; i < all.size(); i++) player[0].getInventory().setItem(i, all.get(i));
        }).thenWaitUntil(step(h, his, GUARD + 1)).thenExecute(() -> go(player[0], his[0], "lobby")).thenIdle(40).thenExecute(() -> {
            stays(h, his, GUARD + 1, "with nothing filled");
            fill(player[0], player[0].getInventory().getItem(1), player[0].getInventory().getItem(3));
        }).thenWaitUntil(step(h, his, GUARD + 2)).thenIdle(40).thenExecute(() -> {
            stays(h, his, GUARD + 2, "with the gun empty");
            // A filled magazine will do without more rounds; an empty one will not.
            player[0].getInventory().setItem(3, ItemStack.EMPTY);
        }).thenIdle(40).thenExecute(() -> {
            stays(h, his, GUARD + 2, "with the gun empty and a magazine for it");
            player[0].getInventory().setItem(1, ItemStack.EMPTY);
        }).thenWaitUntil(step(h, his, GUARD + 3)).thenExecute(() -> {
            her(player[0]).kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /**
     * Whoever leaves the game with her lying there burnt finds her so: for a moment she is in no world, and it does not go on
     * for that. And who has found the surgery kit before is not spared what she has to say as she comes to.
     */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 8000)
    public static void heComesBackToHerBurnt(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        fromTheGuardOn(h, player, his).thenExecute(() -> {
            go(player[0], his[0], "porch");
            player[0].server.getCommands().performPrefixedCommand(player[0].createCommandSourceStack().withPermission(2), "apoc_instance step " + his[0].id() + " " + (GUARD + 7));
        }).thenWaitUntil(step(h, his, GUARD + 8)).thenIdle(20).thenExecute(() -> {
            h.assertTrue(MedicalApi.get().isOut(her(player[0])) && wrong(her(player[0])).wounds() == 1, "she does not lie there burnt");
            player[0].getInventory().add(medicine("surgery_kit"));
            TestPlayers.leave(player[0]);
            // Right after she would have been fetched: the longest she can be away.
        }).thenIdle(100).thenWaitUntil(eachTick(() -> h.assertTrue(player[0].server.getTickCount() % 20 == 1, "not yet"))).thenExecute(() -> player[0] = TestPlayers.rejoin(player[0])).thenIdle(100).thenExecute(() -> {
            stays(h, his, GUARD + 8, "left and come back to,");
            LivingEntity her = her(player[0]);
            h.assertTrue(her.level() == level(h, his[0]) && MedicalApi.get().isOut(her) && holds(player[0], "{\"type\": \"apoc_medical:injured\", \"injury\": \"apoc_medical:burn\", \"companion\": true}"), "she is hurt by " + wrong(her).lines() + ", out " + MedicalApi.get().isOut(her));
            player[0].teleportTo(her.getX(), her.getY(), her.getZ() - 1);
            drags(player[0], "burn_dressing", her, "chest");
        }).thenWaitUntil(step(h, his, GUARD + 9)).thenIdle(80).thenExecute(() -> {
            stays(h, his, GUARD + 9, "with the kit on him, before she has said what she has to,");
            h.assertFalse(MedicalApi.get().isOut(her(player[0])), "dressed she has not come to");
        }).thenWaitUntil(step(h, his, GUARD + 11)).thenExecute(() -> {
            her(player[0]).kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
    }

    /** Whoever dies in the yard is back at the clinic's deploy point, his gun with his body, those he fought there still, and it goes on from there. */
    @GameTest(template = GROUND, batch = ALONE + "through", timeoutTicks = 8000)
    public static void whoDiesInTheYardGoesOn(GameTestHelper h) {
        if (absent(h)) return;
        ServerPlayer[] player = {TestPlayers.join(h.getLevel().getServer())};
        Instance[] his = {instances(h).get(asks(player[0])).orElseThrow()};
        BlockPos[] fell = new BlockPos[1];
        fromTheGuardOn(h, player, his).thenExecute(() -> {
            BlockPos post = his[0].place("clinic").orElseThrow();
            player[0].gameMode.useItemOn(player[0], player[0].serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(post), Direction.UP, post, false));
            go(player[0], his[0], "guard");
            ItemStack gun = onTheGuard(h, his).getFirst();
            CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt("GunCurrentAmmoCount", 17));
            player[0].getInventory().add(gun);
        }).thenWaitUntil(step(h, his, GUARD + 3)).thenIdle(2).thenExecute(() -> {
            fell[0] = player[0].blockPosition();
            StoryGameTests.dies(player);
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(player[0].blockPosition().closerThan(his[0].place("clinic").orElseThrow(), 3) && Belongings.of(player[0]).isEmpty(), "he is back at " + player[0].blockPosition() + " with " + Belongings.of(player[0]));
            h.assertTrue(CorpseQuery.get().lying(player[0].server).stream().anyMatch(c -> c.pos().dimension() == level(h, his[0]).dimension() && c.pos().pos().closerThan(fell[0], 3)), "his body does not lie where he fell");
            h.assertTrue(tagged(h, his, "yard_1").size() == 1 && Telling.at(level(h, his[0]), his[0]) == GUARD + 3, "it has gone on without him");
            strikesDown(player[0], tagged(h, his, "yard_1").getFirst());
        }).thenWaitUntil(step(h, his, GUARD + 4)).thenExecute(() -> {
            her(player[0]).kill();
            instances(h).close(his[0]);
        }).thenWaitUntil(gone(h, his)).thenExecute(() -> TestPlayers.leave(player[0])).thenSucceed();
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

    /** With the gun in his hand the use key is TaCZ's, to aim with: all he has to use from then on answers to the key TaCZ has for that, which is on the screen as he looks at it. */
    @GameTest(template = GROUND)
    public static void withAGunInHandHeCanUseIt(GameTestHelper h) {
        if (absent(h)) return;
        TagKey<Block> usable = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("tacz", "interact_key/whitelist"));
        for (String block : List.of("apoc_facility:hospital_swing_door", "apoc_raid:wall_container", "apoc_raid:loot_container", "apoc_medical:surgery_bed", "apoc_instance:deploy_point",
                "apoc_facility:safehouse_generator", "apoc_raid:pickup_beacon")) {
            h.assertTrue(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block)).defaultBlockState().is(usable), block + " does nothing for one with a gun in his hand");
        }
        h.succeed();
    }

    /** Nothing is wrong with its building, and each of its boxes has what its step wants him to find. */
    @GameTest(template = GROUND)
    public static void whatItNeedsIsThere(GameTestHelper h) {
        if (absent(h)) return;
        List<Check.Line> lines = Check.of(Setting.OPEN_AIR.level(h.getLevel().getServer()), InstanceKinds.of(PROLOGUE).orElseThrow());
        h.assertTrue(lines.stream().noneMatch(Check.Line::wrong), "wrong with it is " + lines.stream().filter(Check.Line::wrong).map(line -> line.what() + List.of(line.args())).toList());
        new TreeMap<>(java.util.Map.of("bandages", List.of("bandage"), "splints", List.of("splint"), "dressings", List.of("hemostatic_dressing"),
                "burn_dressings", List.of("burn_dressing"), "surgery_kit", List.of("surgery_kit"))).forEach((box, wanted) -> {
            var table = h.getLevel().getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ApocInstance.id("prologue/" + box)));
            List<String> found = table.getRandomItems(new LootParams.Builder(h.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST)).stream()
                    .map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()).toList();
            h.assertTrue(found.equals(wanted), "in the box of " + box + " are " + found);
        });
        h.succeed();
    }
}
