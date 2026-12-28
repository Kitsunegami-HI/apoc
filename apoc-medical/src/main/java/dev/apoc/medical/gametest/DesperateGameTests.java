package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.ItemKind;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.illness.Catching;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Severed;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Desperate measures (the lead, 2026-12-26): things found anywhere that treat a wound from the medical screen, each at its
 * price: powder or cartridges set off in it, duct tape, cloth, a belt for a tourniquet, spirits, snow. And that nobody but
 * a player uses them of their own accord. Those of apoc-raid and TaCZ are tried on their own items where those mods are
 * there; without them their own data files are read all the same, for a vanilla item standing in.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class DesperateGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final TagKey<Item> SUPPLIES = TagKey.create(Registries.ITEM, ApocMedical.id("medical_supplies"));
    /** Each drug file of one, an item it is, and what stands in for one of another mod's. */
    private static final Map<String, List<Item>> VANILLA = Map.of(
            "powder", List.of(Items.GUNPOWDER), "lead", List.of(Items.LEAD), "snowball", List.of(Items.SNOWBALL),
            "cloth", List.of(Items.WHITE_WOOL, Items.RED_CARPET));
    private static final Map<String, Item> STAND_INS = Map.of("rounds", Items.IRON_NUGGET, "duct_tape", Items.PAPER,
            "spirits", Items.DRIED_KELP, "drive_belt", Items.LEATHER, "latex_tubing", Items.STRING);
    private static final Map<String, List<String>> THEIRS = Map.of("rounds", List.of("tacz:ammo"), "duct_tape", List.of("apoc_raid:duct_tape"),
            "spirits", List.of("apoc_raid:medical_alcohol", "apoc_raid:moonshine"), "drive_belt", List.of("apoc_raid:drive_belt"),
            "latex_tubing", List.of("apoc_raid:latex_tubing"));

    private DesperateGameTests() {}

    /** The items the drug file {@code name} is of: another mod's if it is there, else a stand-in that the file is read for. */
    private static List<Item> items(GameTestHelper h, String name) {
        if (VANILLA.containsKey(name)) return VANILLA.get(name);
        List<Item> theirs = THEIRS.get(name).stream().map(ResourceLocation::parse).filter(BuiltInRegistries.ITEM::containsKey).map(BuiltInRegistries.ITEM::get).toList();
        if (!theirs.isEmpty()) return theirs;
        Item standIn = STAND_INS.get(name);
        ResourceLocation id = ApocMedical.id(name);
        if (Drugs.idOf(standIn) == null) {
            ResourceLocation file = ApocMedical.id("apoc_medical/drug/" + name + ".json");
            try (Reader reader = h.getLevel().getServer().getResourceManager().getResourceOrThrow(file).openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                json.remove("neoforge:conditions");
                json.addProperty("item", BuiltInRegistries.ITEM.getKey(standIn).toString());
                Drugs.put(id, Drug.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return List.of(standIn);
    }

    private static List<String> names() {
        return java.util.stream.Stream.concat(VANILLA.keySet().stream(), STAND_INS.keySet().stream()).sorted().toList();
    }

    /** {@code name} used on {@code part} here and now, as at the end of a use from the medical screen. */
    private static void use(GameTestHelper h, ServerPlayer user, net.minecraft.world.entity.LivingEntity patient, String name, Part part) {
        items(h, name);
        h.assertTrue(Drugs.administer(user, patient, ApocMedical.id(name), part) == Drugs.Result.USED, name + " did not go on the " + part.id());
    }

    private static boolean goes(GameTestHelper h, Body body, String name, Part part) {
        items(h, name);
        ResourceLocation id = ApocMedical.id(name);
        return Drugs.chooseOn(body, id, Drugs.get(id), part, Surgery.Site.NONE) instanceof Drugs.On;
    }

    private static void refused(GameTestHelper h, @Nullable Component refusal, String key, String what) {
        h.assertTrue(refusal != null && refusal.getContents() instanceof TranslatableContents t && t.getKey().equals(key),
                what + " should be refused with " + key + ", got " + refusal);
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) < 0.02f;
    }

    // --- powder

    /**
     * Powder needs a light on one, then two seconds: every bleed of the part is shut at once, the part hurt and badly burnt,
     * with a bang the infected hear, and more pain than a torch leaves, enough to black out of; the light is kept.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void powderShutsEveryBleed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        player.getInventory().setItem(3, new ItemStack(Items.GUNPOWDER, 2));
        refused(h, Treatments.request(player, player.getId(), 3, Part.LEFT_ARM), "apoc_medical.drug.needs_item", "powder with no light");
        player.getInventory().setItem(20, new ItemStack(Items.TORCH));
        refused(h, Treatments.request(player, player.getId(), 3, Part.RIGHT_ARM), "apoc_medical.drug.nothing_here", "powder on an arm that does not bleed");
        List<NoiseEvent> heard = new ArrayList<>();
        Consumer<NoiseEvent> listener = e -> {
            if (e.source() == player && e.kind().equals(ApocMedical.id("powder"))) heard.add(e);
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        Component refusal = Treatments.request(player, player.getId(), 3, Part.LEFT_ARM);
        h.assertTrue(refusal == null, "powder with a torch was refused: " + refusal);
        h.runAtTickTime(35, () -> h.assertTrue(heard.isEmpty() && body.wound(Part.LEFT_ARM, Injuries.BURN) == null, "the powder went off early"));
        h.runAtTickTime(45, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) == null && body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "a bleed is left: " + body);
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.BURN) != null && body.wound(Part.LEFT_ARM, Injuries.BURN).severity() == 1, "no bad burn: " + body);
            // Two bleeds for those two seconds, besides.
            h.assertTrue(body.hp(Part.LEFT_ARM) < body.max(Part.LEFT_ARM) - 3 && body.hp(Part.LEFT_ARM) > body.max(Part.LEFT_ARM) - 4, "the arm was left " + body.hp(Part.LEFT_ARM));
            h.assertTrue(heard.size() == 1 && heard.getFirst().loudness() == 48, "the bang: " + heard);
            h.assertTrue(player.getInventory().getItem(3).getCount() == 1 && player.getInventory().getItem(20).is(Items.TORCH), "what was spent: "
                    + player.getInventory().getItem(3) + ", " + player.getInventory().getItem(20));
            h.assertTrue(Downed.fainted(player), "not out cold of " + Conditions.pain(body) + " pain");
            leave(player);
            h.succeed();
        });
    }

    /**
     * It shuts a stump too, where a torch would hurt less; can go on the same part again at once; and takes no care where: on
     * a head with little left it is what any such blow is. Its pain is over in half a minute, and a painkiller dulls it.
     */
    @GameTest(template = EMPTY)
    public static void powderSparesNothing(GameTestHelper h) {
        ServerPlayer player = survivor(h), torch = survivor(h);
        Body body = Bodies.of(player), burnt = Bodies.of(torch);
        for (ServerPlayer p : List.of(player, torch)) Severed.sever(p, Bodies.of(p), Part.LEFT_LEG);
        use(h, player, player, "powder", Part.LEFT_LEG);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.HEMORRHAGE) == null && body.wound(Part.LEFT_LEG, Injuries.BURN) != null, "the stump: " + body);
        Drugs.administer(torch, torch, ApocMedical.id("torch"), Part.LEFT_LEG);
        h.assertTrue(Conditions.pain(body) > Conditions.pain(burnt), "powder hurts " + Conditions.pain(body) + ", a torch " + Conditions.pain(burnt));
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        use(h, player, player, "powder", Part.LEFT_LEG);
        h.assertTrue(body.drugs().size() == 1 && close(Drugs.pain(body), 6), "twice on one part: " + body.drugs());
        body.drugs().getFirst().setAge(600);
        h.assertTrue(Drugs.pain(body) == 0, "it hurts still, half a minute on");

        ServerPlayer head = survivor(h);
        Bodies.of(head).set(Part.HEAD, 2);
        Bodies.apply(head, Bodies.of(head));
        Bodies.of(head).addWound(Part.HEAD, Injuries.LIGHT_BLEED, 1);
        use(h, head, head, "powder", Part.HEAD);
        h.assertTrue(Bodies.of(head).hp(Part.HEAD) == 0 && (Downed.is(head) || head.isDeadOrDying()), "three off a head of two: " + Bodies.of(head));
        for (ServerPlayer p : List.of(player, torch, head)) leave(p);
        h.succeed();
    }

    /** Cartridges do as powder does, five at a time: four are too few, and two of seven are left. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void fiveRoundsAtATime(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        Item rounds = items(h, "rounds").getFirst();
        player.getInventory().setItem(20, new ItemStack(Items.FLINT_AND_STEEL));
        player.getInventory().setItem(0, new ItemStack(rounds, 4));
        refused(h, Treatments.request(player, player.getId(), 0, Part.CHEST), "apoc_medical.drug.too_few", "four rounds");
        player.getInventory().setItem(0, new ItemStack(rounds, 7));
        h.assertTrue(Treatments.request(player, player.getId(), 0, Part.CHEST) == null, "seven rounds were refused");
        h.runAtTickTime(45, () -> {
            h.assertTrue(body.wound(Part.CHEST, Injuries.HEAVY_BLEED) == null && body.wound(Part.CHEST, Injuries.BURN) != null, "the chest: " + body);
            h.assertTrue(player.getInventory().getItem(0).getCount() == 2, "left of seven: " + player.getInventory().getItem(0));
            leave(player);
            h.succeed();
        });
    }

    // --- tape and cloth

    /** Duct tape shuts a bleed of either kind, one at a time, and now and then the wound goes bad; cloth only a light one, and it goes bad more. */
    @GameTest(template = EMPTY)
    public static void tapeAndClothGoBad(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.CHEST, Injuries.LIGHT_BLEED, 1);
        use(h, player, player, "duct_tape", Part.CHEST);
        h.assertTrue(body.wound(Part.CHEST, Injuries.HEAVY_BLEED) == null && body.wound(Part.CHEST, Injuries.LIGHT_BLEED) != null, "one tape: " + body);
        use(h, player, player, "cloth", Part.CHEST);
        h.assertFalse(body.wounded(), "cloth on the light one: " + body);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        h.assertFalse(goes(h, body, "cloth", Part.CHEST), "cloth goes on a heavy bleed");
        body.removeWound(Part.CHEST, Injuries.HEAVY_BLEED);
        for (Item item : List.of(Items.WHITE_WOOL, Items.BLACK_WOOL, Items.RED_CARPET)) {
            h.assertTrue(ApocMedical.id("cloth").equals(Drugs.idOf(item)), item + " is no cloth");
        }
        int tape = wentBad(h, player, "duct_tape"), cloth = wentBad(h, player, "cloth");
        // 3 and 5 in 10 of 400, give or take five times what chance does.
        h.assertTrue(tape > 74 && tape < 166 && cloth > 150 && cloth < 250, "went bad of 400: tape " + tape + ", cloth " + cloth);
        leave(player);
        h.succeed();
    }

    /** How many of 400 light bleeds treated with {@code name} went bad. */
    private static int wentBad(GameTestHelper h, ServerPlayer player, String name) {
        Body body = Bodies.of(player);
        int bad = 0;
        for (int i = 0; i < 400; i++) {
            body.setIllness(Catching.WOUND_INFECTION, -1);
            body.addWound(Part.CHEST, Injuries.LIGHT_BLEED, 1);
            use(h, player, player, name, Part.CHEST);
            if (body.illnesses().containsKey(Catching.WOUND_INFECTION)) bad++;
        }
        body.setIllness(Catching.WOUND_INFECTION, -1);
        return bad;
    }

    // --- belts

    /** A lead, a drive belt and latex tubing hold a limb's bleeding back as a tourniquet does, starve it two and a half times as fast, and come off again. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void beltsStarveALimbFaster(GameTestHelper h) {
        List<String> names = List.of("tourniquet", "lead", "drive_belt", "latex_tubing");
        List<ServerPlayer> players = new ArrayList<>();
        for (String name : names) {
            ServerPlayer player = survivor(h);
            players.add(player);
            Body body = Bodies.of(player);
            body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
            if (!name.equals("tourniquet")) h.assertFalse(goes(h, body, name, Part.CHEST), name + " goes round a chest");
            body.removeWound(Part.CHEST, Injuries.HEAVY_BLEED);
            body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
            if (name.equals("tourniquet")) Drugs.administer(player, player, ApocMedical.id(name), Part.LEFT_LEG);
            else use(h, player, player, name, Part.LEFT_LEG);
            h.assertTrue(Drugs.bleedFactor(body, Part.LEFT_LEG) == 0, name + " does not hold the bleeding back");
        }
        h.runAtTickTime(102, () -> {
            float usual = 0;
            for (int i = 0; i < names.size(); i++) {
                ServerPlayer player = players.get(i);
                Body body = Bodies.of(player);
                float lost = body.max(Part.LEFT_LEG) - body.hp(Part.LEFT_LEG);
                if (i == 0) usual = lost;
                else {
                    h.assertTrue(Math.abs(lost / usual - 2.5f) < 0.1f, names.get(i) + " took " + lost + ", a tourniquet " + usual);
                    Item item = items(h, names.get(i)).getFirst();
                    h.assertTrue(Drugs.administer(player, player, ApocMedical.id(names.get(i)), Part.LEFT_LEG) == Drugs.Result.TAKEN_OFF
                            && player.getInventory().countItem(item) == 1, names.get(i) + " did not come back");
                }
                leave(player);
            }
            h.succeed();
        });
    }

    // --- spirits and snow

    /** Spirits do what a disinfectant does, early in a wound's infection and in an infection's window, and hurt for half a minute; again at once if need be. */
    @GameTest(template = EMPTY)
    public static void spiritsClean(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (int i = 0; i < 2; i++) {
            body.setIllness(Catching.WOUND_INFECTION, 20 * 700);
            body.setInfection(20);
            use(h, player, player, "spirits", Part.HEAD);
            h.assertFalse(body.illnesses().containsKey(Catching.WOUND_INFECTION) || body.infected(), "time " + i + " cleaned nothing: " + body);
            h.assertTrue(close(Conditions.pain(body), 3), "it hurts " + Conditions.pain(body));
        }
        body.drugs().getFirst().setAge(599);
        h.assertTrue(Conditions.pain(body) > 0, "over too soon");
        body.drugs().getFirst().setAge(600);
        h.assertTrue(Conditions.pain(body) == 0, "it hurts still");
        body.setIllness(Catching.WOUND_INFECTION, 20 * 800);
        use(h, player, player, "spirits", Part.HEAD);
        h.assertTrue(body.illnesses().containsKey(Catching.WOUND_INFECTION), "it cured a late one, which a disinfectant does not");
        leave(player);
        h.succeed();
    }

    /** Snow takes a burn off, or dulls what aches where there is none, for a minute; each takes half a degree off the core. */
    @GameTest(template = EMPTY)
    public static void snowDullsAndChills(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        h.assertFalse(goes(h, body, "snowball", Part.CHEST), "snow goes where nothing hurts");
        body.addWound(Part.CHEST, Injuries.BURN, 1);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        float before = Conditions.pain(body), burn = Injuries.effects(Injuries.BURN, body.wound(Part.CHEST, Injuries.BURN)).pain();
        body.setCore(Body.NORMAL_CORE);
        use(h, player, player, "snowball", Part.CHEST);
        h.assertTrue(body.wound(Part.CHEST, Injuries.BURN) == null && close(Conditions.pain(body), before - burn - 1), "a burn under snow: " + Conditions.pain(body) + " of " + before);
        h.assertTrue(close(body.core(), Body.NORMAL_CORE - 0.5f), "core " + body.core());
        use(h, player, player, "snowball", Part.LEFT_ARM);
        h.assertTrue(close(Conditions.pain(body), Math.max(0, before - burn - 2)) && close(body.core(), Body.NORMAL_CORE - 1), "a second on the arm: " + Conditions.pain(body) + ", " + body.core());
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.FRACTURE) != null, "snow set a bone");
        body.drugs().forEach(d -> d.setAge(1200));
        h.assertTrue(close(Conditions.pain(body), before - burn), "it lasts over a minute");
        leave(player);
        h.succeed();
    }

    // --- what they were for before

    /**
     * In hand each does what it always did, however its holder bleeds, and treats nothing: a flint and steel lights a fire, a
     * torch, wool and a carpet are placed, a snowball is thrown, a lead goes on a sheep, gunpowder does nothing. Only the
     * medical screen makes medicine of them. The other mods' are tried in apoc-companion's RoughMedicineGameTests.
     */
    @GameTest(template = EMPTY)
    public static void inHandTheyAreWhatTheyWere(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (ResourceLocation wound : List.of(Injuries.HEAVY_BLEED, Injuries.LIGHT_BLEED, Injuries.BURN)) body.addWound(Part.LEFT_LEG, wound, 1);
        Map<Item, Block> placed = Map.of(Items.FLINT_AND_STEEL, Blocks.FIRE, Items.TORCH, Blocks.TORCH, Items.WHITE_WOOL, Blocks.WHITE_WOOL,
                Items.RED_CARPET, Blocks.RED_CARPET);
        BlockPos stone = new BlockPos(1, 1, 3);
        for (Map.Entry<Item, Block> e : placed.entrySet()) {
            h.setBlock(stone, Blocks.STONE);
            h.setBlock(stone.above(), Blocks.AIR);
            ItemStack stack = hold(player, e.getKey());
            h.assertTrue(player.gameMode.useItemOn(player, h.getLevel(), stack, InteractionHand.MAIN_HAND, onTop(h, stone)).consumesAction(), e.getKey() + " did nothing on a block");
            h.assertBlockPresent(e.getValue(), stone.above());
            h.assertTrue(stack.isDamageableItem() ? stack.getDamageValue() == 1 : stack.getCount() == 7, "spent of " + e.getKey() + ": " + stack);
        }
        h.setBlock(stone.above(), Blocks.AIR);
        ItemStack snow = hold(player, Items.SNOWBALL);
        h.assertTrue(player.gameMode.useItem(player, h.getLevel(), snow, InteractionHand.MAIN_HAND).consumesAction() && snow.getCount() == 7, "the snowball was not thrown: " + snow);
        h.assertTrue(h.getLevel().getEntitiesOfClass(Snowball.class, player.getBoundingBox().inflate(4), s -> s.getOwner() == player).size() == 1, "no snowball in the air");
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        Bodies.of(sheep).addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        ItemStack lead = hold(player, Items.LEAD);
        h.assertTrue(player.interactOn(sheep, InteractionHand.MAIN_HAND).consumesAction() && sheep.getLeashHolder() == player && lead.getCount() == 7, "the sheep is not on the lead");
        ItemStack powder = hold(player, Items.GUNPOWDER);
        h.assertFalse(player.gameMode.useItem(player, h.getLevel(), powder, InteractionHand.MAIN_HAND).consumesAction()
                || player.gameMode.useItemOn(player, h.getLevel(), powder, InteractionHand.MAIN_HAND, onTop(h, stone)).consumesAction(), "gunpowder in hand does something");
        h.assertTrue(powder.getCount() == 8 && !player.isUsingItem(), "gunpowder in hand was used");
        h.assertTrue(body.wounds(Part.LEFT_LEG).size() == 3 && body.drugs().isEmpty() && Bodies.of(sheep).drugs().isEmpty(), "one of them treated a wound from the hand: " + body);
        sheep.dropLeash(true, false);
        sheep.discard();
        leave(player);
        h.succeed();
    }

    private static ItemStack hold(ServerPlayer player, Item item) {
        ItemStack stack = new ItemStack(item, Math.min(8, item.getDefaultMaxStackSize()));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    /** A click on the top of the block at {@code pos} of the test. */
    private static BlockHitResult onTop(GameTestHelper h, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        return new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false);
    }

    // --- whose they are

    /**
     * Someone not a player, a companion say, uses none of them, on herself or on another, nor counts them as what would stop a
     * bleed, whatever she has; a bandage she does. A player may use them on her. None is a medical supply.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void onlyPlayersUseThem(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Sheep her = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        for (Body body : List.of(Bodies.of(player), Bodies.of(her))) {
            for (ResourceLocation wound : List.of(Injuries.HEAVY_BLEED, Injuries.LIGHT_BLEED, Injuries.BURN)) body.addWound(Part.LEFT_LEG, wound, 1);
        }
        MedicalApi api = MedicalApi.get();
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get());
        h.assertTrue(api.plan(her, bandage) != null && api.plan(her, player, bandage) != null && api.stopsBleeding(her, player, bandage), "she would not use a bandage");
        for (String name : names()) {
            for (Item item : items(h, name)) {
                ItemStack stack = new ItemStack(item, Math.min(16, item.getDefaultMaxStackSize()));
                h.assertTrue(ApocMedical.id(name).equals(Drugs.idOf(item)), item + " is no " + name);
                h.assertTrue(goes(h, Bodies.of(her), name, Part.LEFT_LEG), name + " would not go on her leg");
                h.assertTrue(api.plan(her, stack) == null && api.plan(her, player, stack) == null, "she would use " + item);
                h.assertFalse(api.stopsBleeding(her, player, stack) || api.stopsBleeding(her, her, stack), "she would stop a bleed with " + item);
                h.assertFalse(api.use(her, stack) || api.use(her, player, stack), "she used " + item);
                h.assertFalse(stack.is(SUPPLIES), item + " is a medical supply");
                h.assertTrue(Drugs.get(ApocMedical.id(name)).note().isPresent(), name + " says nothing of its price");
            }
        }
        player.getInventory().setItem(0, new ItemStack(Items.RED_CARPET, 3));
        h.assertTrue(Treatments.request(player, her.getId(), 0, Part.LEFT_LEG) == null, "a player may not use cloth on her");
        h.runAtTickTime(65, () -> {
            h.assertTrue(Bodies.of(her).wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) == null && player.getInventory().getItem(0).getCount() == 2, "his cloth on her: " + Bodies.of(her));
            // What only players have: she neither falls ill nor cools.
            for (int i = 0; i < 20; i++) {
                Bodies.of(her).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
                use(h, player, her, "cloth", Part.LEFT_LEG);
            }
            use(h, player, her, "snowball", Part.LEFT_LEG);
            h.assertTrue(Bodies.of(her).illnesses().isEmpty() && Bodies.of(her).core() == Body.NORMAL_CORE, "she is ill or cold: " + Bodies.of(her));
            leave(player);
            her.discard();
            h.succeed();
        });
    }

    /** A drug that takes several, or needs something besides, is no one's but a player's either, flagged or not; a tag's drug gives way to an item's own. */
    @GameTest(template = EMPTY)
    public static void aPacksOwn(GameTestHelper h) {
        String json = """
                {"item": "minecraft:%s", "target": "part", "treats": ["apoc_medical:light_bleed"]%s}""";
        Sheep her = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 1.5));
        Bodies.of(her).addWound(Part.CHEST, Injuries.LIGHT_BLEED, 1);
        String[][] cases = {{"kelp", "", "yes"}, {"bamboo", ", \"count\": 2", "no"}, {"cactus", ", \"needs\": \"minecraft:torch\"", "no"}, {"wither_rose", ", \"improvised\": true", "no"}};
        for (String[] c : cases) {
            Drug drug = Drug.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json.formatted(c[0], c[1]))).getOrThrow();
            Item item = drug.item().only().orElseThrow();
            Drugs.put(ApocMedical.id("gametest/" + c[0]), drug);
            h.assertTrue((MedicalApi.get().plan(her, new ItemStack(item, 8)) != null) == c[2].equals("yes"), "she and " + c[0] + c[1]);
        }
        h.assertTrue(Drug.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"item": "#minecraft:wool", "target": "part", "curve": {"hold": -1}}""")).isError(), "a tag to be given back was read");
        h.assertTrue(ItemKind.of(Items.TORCH).is(Items.TORCH) && !ItemKind.of(Items.TORCH).is(ItemStack.EMPTY), "a kind of one item");
        her.discard();
        h.succeed();
    }
}
