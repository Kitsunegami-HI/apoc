package dev.apoc.raid.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.crafting.GunSmithTableIngredient;
import com.tacz.guns.crafting.GunSmithTableRecipe;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.compat.tacz.TaczLoot;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootPool;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.validation.DirectoryValidator;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.common.conditions.WithConditions;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With Timeless and Classics Zero installed ({@link GunModTests}): a real gun fired. */
@PrefixGameTestTemplate(false)
public final class TaczGameTests {
    private TaczGameTests() {}

    /** A glock fired is heard, as loud as a gunshot; silenced, as a silenced one; a monster's not at all. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = TestWaits.TIMEOUT)
    public static void aTaczGunIsHeard(GameTestHelper h) {
        Husk gunner = GunModTests.gunner(h);
        Husk monster = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 1, 2));
        ItemStack gun = glock();
        ItemStack silencer = AttachmentItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "muzzle_silencer_ptilopsis")).build();
        IGun type = IGun.getIGunOrNull(gun);
        h.assertTrue(type != null && type.allowAttachment(gun, silencer), "the test's silencer does not go on the test's gun");
        draw(gunner, gun);
        draw(monster, glock());
        // TaCZ's delays are in real time, and the GameTest server's ticks are not: each shot is tried until it goes off.
        h.startSequence()
                .thenWaitUntil(TestWaits.resting(() -> fire(h, gunner)))
                .thenWaitUntil(TestWaits.resting(() -> fire(h, monster)))
                .thenExecute(() -> {
                    h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot())), "fired, heard " + GunModTests.heard(gunner));
                    h.assertTrue(GunModTests.heard(monster).isEmpty(), "a monster's gun was heard: " + GunModTests.heard(monster));
                    type.installAttachment(h.getLevel().registryAccess(), gun, silencer);
                    draw(gunner, gun);
                })
                .thenIdle(30)
                .thenWaitUntil(TestWaits.resting(() -> fire(h, gunner)))
                .thenExecute(() -> h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot(),
                        (float) RaidConfig.noise().silencedGunshot())), "silenced, heard " + GunModTests.heard(gunner)))
                .thenSucceed();
    }

    /**
     * A TaCZ shot is as loud as its round, which TaCZ's compat asks ({@code Gunshots.ofRound}): the stand-in for apoc-guns says
     * half, and it is heard at half a gunshot. With apoc-guns installed there is no stand-in, and the glock's ordinary round is
     * heard whole, as it would be were it not asked: that it is asked is told only without apoc-guns.
     */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = TestWaits.TIMEOUT)
    public static void aTaczShotIsAsLoudAsItsRound(GameTestHelper h) {
        Husk gunner = GunModTests.gunner(h);
        float share = ModList.get().isLoaded("apoc_guns") ? 1 : 0.5F;
        StandInLoudness.set(gunner, 0.5);
        draw(gunner, glock());
        h.startSequence()
                .thenWaitUntil(TestWaits.resting(() -> fire(h, gunner)))
                .thenExecute(() -> {
                    StandInLoudness.clear(gunner);
                    h.assertTrue(GunModTests.heard(gunner).equals(List.of((float) RaidConfig.noise().gunshot() * share)), "fired, heard " + GunModTests.heard(gunner));
                })
                .thenSucceed();
    }

    /** Everything of TaCZ's in the pools, its own and that of any gun packs there are besides, is something a gun pack has; and a gun found can be fired as it is, with some of its magazine gone. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty")
    public static void thePoolsHaveTaczsThings(GameTestHelper h) {
        TaczLoot loot = new TaczLoot();
        RandomSource random = RandomSource.create(1);
        int guns = 0, others = 0;
        for (Map.Entry<ResourceLocation, LootPool> file : LootPool.LOADER.entries().entrySet()) {
            for (LootPool.Entry entry : file.getValue().items()) {
                ItemStack stack = entry.item().copy();
                if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("tacz")) continue;
                h.assertTrue(loot.known(stack), file.getKey() + " has what TaCZ has not: " + stack.getComponents());
                h.assertTrue(entry.max() <= stack.getMaxStackSize(), file.getKey() + " would put " + entry.max() + " in a slot of " + stack.getComponents());
                IGun gun = IGun.getIGunOrNull(stack);
                if (gun == null) {
                    others++;
                    continue;
                }
                guns++;
                GunData data = TaczLoot.data(stack).orElseThrow();
                int most = 0;
                for (int i = 0; i < 50; i++) {
                    loot.found(stack, random);
                    int rounds = gun.getCurrentAmmoCount(stack);
                    h.assertTrue(rounds >= 0 && rounds < Math.max(1, data.getAmmoAmount()), gun.getGunId(stack) + " has " + rounds + " of " + data.getAmmoAmount() + " rounds");
                    most = Math.max(most, rounds);
                }
                h.assertTrue(most > 0 || data.getAmmoAmount() <= 1, gun.getGunId(stack) + " is always empty");
                h.assertTrue(data.getFireModeSet().contains(gun.getFireMode(stack)), gun.getGunId(stack) + " cannot be fired: " + gun.getFireMode(stack));
            }
        }
        h.assertTrue(guns >= 70 && others >= 86 + 25, "the pools have " + guns + " guns, and " + others + " other things");
        Set<String> rifles = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            for (ItemStack prize : LootByValue.prizes(List.of("weapon"), Set.of(ResourceLocation.parse("apoc_facility:magitech_containment")), random)) {
                if (IGun.getIGunOrNull(prize) == null) continue; // there are other prizes, with other mods
                h.assertTrue(TaczLoot.data(prize).orElseThrow().getFireModeSet().contains(IGun.getIGunOrNull(prize).getFireMode(prize)), "the prize cannot be fired: " + prize.getComponents());
                rifles.add(IGun.getIGunOrNull(prize).getGunId(prize).getPath());
            }
        }
        h.assertTrue(rifles.equals(Set.of("ai_awp", "mrad", "m95", "m107")), "the prizes are " + rifles);
        ItemStack none = GunItemBuilder.create().setId(ApocRaid.id("no_such_gun")).forceBuild(h.getLevel().registryAccess());
        h.assertFalse(loot.known(none), "a gun of a pack that is not there may be found");
        h.assertTrue(loot.known(new ItemStack(Items.STICK)), "a stick may not be found");
        h.succeed();
    }

    /**
     * TaCZ's recipes as raid has them. Attachments, and the guns there are blueprints of, are made of things found; the ammo
     * mods and the magazines not at all. Its other guns, and its rounds, are as TaCZ has them. With the packs in the order a new world has them in, which puts TaCZ's own beneath
     * every mod's; here they are in another.
     */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty")
    public static void recipesWantWhatIsFound(GameTestHelper h) {
        Set<String> blueprints = Set.of("gun/minigun", "gun/hm50b", "gun/rpg7", "gun/deagle_golden");
        RegistryOps<JsonElement> ops = new ConditionalOps<>(h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), ICondition.IContext.EMPTY);
        PackRepository packs = ServerPacksSource.createPackRepository(h.getLevel().getServer().getWorldPath(LevelResource.DATAPACK_DIR), new DirectoryValidator(path -> true));
        MinecraftServer.configurePackRepository(packs, WorldDataConfiguration.DEFAULT, false, false);
        int ofFound = 0, gone = 0;
        try (MultiPackResourceManager data = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected())) {
            for (Map.Entry<ResourceLocation, Resource> file : data.listResources("recipe", id -> id.getNamespace().equals("tacz")).entrySet()) {
                String path = file.getKey().getPath().substring("recipe/".length()).replace(".json", "");
                if (!path.startsWith("attachments/") && !path.startsWith("gun/")) continue;
                // As they are loaded: one whose conditions do not hold is none.
                Optional<WithConditions<Recipe<?>>> loaded;
                try (Reader json = file.getValue().openAsReader()) {
                    loaded = Recipe.CONDITIONAL_CODEC.parse(ops, JsonParser.parseReader(json)).getOrThrow();
                }
                boolean none = path.startsWith("attachments/ammo_mod_") || path.contains("extended_mag");
                h.assertTrue(loaded.isEmpty() == none, path + (none ? " can be made" : " cannot be made") + ", with the packs " + packs.getSelectedIds());
                if (none) {
                    gone++;
                    continue;
                }
                GunSmithTableRecipe recipe = (GunSmithTableRecipe) loaded.get().carrier();
                recipe.init(h.getLevel().registryAccess());
                h.assertTrue(!recipe.getOutput().isEmpty() && new TaczLoot().known(recipe.getOutput()), path + " makes " + recipe.getOutput());
                List<Ingredient> wants = recipe.getInputs().stream().map(GunSmithTableIngredient::getIngredient).toList();
                h.assertTrue(wants.stream().allMatch(in -> in.getItems().length > 0), path + " wants something there is none of");
                boolean found = wants.stream().flatMap(in -> Arrays.stream(in.getItems())).anyMatch(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(ApocRaid.MODID));
                boolean wanted = path.startsWith("attachments/") || blueprints.contains(path);
                h.assertTrue(found == wanted, path + (wanted ? " wants nothing that is found" : " is not as TaCZ has it"));
                if (wanted) ofFound++;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // apoc-guns has those of the ammo mods left out altogether.
        int wantGone = ModList.get().isLoaded("apoc_guns") ? 12 : 6 + 12;
        h.assertTrue(ofFound == 86 + 4 && gone == wantGone, ofFound + " are of things found, " + gone + " are gone");
        h.succeed();
    }

    /** {@link LootValueGameTests#measure}, with the guns. */
    @GameTest(templateNamespace = GunModTests.NAMESPACE, template = "gametest/empty", timeoutTicks = 2000)
    public static void measure(GameTestHelper h) {
        LootValueGameTests.measure(h);
    }

    private static ItemStack glock() {
        return GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "glock_17")).setAmmoCount(10).setAmmoInBarrel(true)
                .setFireMode(FireMode.SEMI).build();
    }

    private static void draw(Husk gunner, ItemStack gun) {
        gunner.setItemInHand(InteractionHand.MAIN_HAND, gun);
        IGunOperator operator = IGunOperator.fromLivingEntity(gunner);
        operator.initialData();
        operator.draw(gunner::getMainHandItem);
    }

    private static void fire(GameTestHelper h, Husk gunner) {
        ShootResult result = IGunOperator.fromLivingEntity(gunner).shoot(() -> -90f, () -> 0f); // straight up
        h.assertTrue(result == ShootResult.SUCCESS, "the gun did not fire: " + result);
    }
}
