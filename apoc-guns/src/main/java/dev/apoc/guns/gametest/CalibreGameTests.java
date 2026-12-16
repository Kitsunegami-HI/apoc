package dev.apoc.guns.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.block.AmmoStorageBlock;
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import com.tacz.guns.config.sync.SyncConfig;
import com.tacz.guns.init.ModBlocks;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.item.AmmoItem;
import com.tacz.guns.item.ModernKineticGunItem;
import com.tacz.guns.resource.CommonAssetsManager;
import com.tacz.guns.resource.index.CommonAmmoIndex;
import com.tacz.guns.resource.manager.CommonDataManager;
import com.tacz.guns.resource.manager.GunDataManager;
import com.tacz.guns.resource.network.DataType;
import com.tacz.guns.util.AmmoStorageHelper;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.GunAmmoUnloadHelper;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.calibre.Calibre;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.Magazine.Family;
import dev.apoc.guns.magazine.Magazine.Size;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * One ammunition to a calibre. The calibres here are the GameTests' own ({@code apoc_guns/calibre/gametest}): they fold
 * ammunition no gun pack has into TaCZ's 9 mm and 12 gauge. So do the guns ({@code data/guns/gametest}): a pistol and a
 * shotgun whose data say they take that ammunition. None of it is in the jar, and TaCZ's own guns are as they were.
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class CalibreGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point"), SLUG = ApocGuns.id("slug");
    /** Folded: into 9 mm, ordinary; armour-piercing; a slug, which there is none of in 9 mm. Into 12 gauge, ordinary; a slug. */
    private static final ResourceLocation NINE = ApocGuns.id("gametest/9mm"), NINE_AP = ApocGuns.id("gametest/9mm_ap"), NINE_SLUG = ApocGuns.id("gametest/9mm_slug"),
            TWELVE = ApocGuns.id("gametest/12g"), TWELVE_SLUG = ApocGuns.id("gametest/12g_slug");
    private static final ResourceLocation TACZ_NINE = tacz("9mm"), TACZ_TWELVE = tacz("12g");
    /** Guns whose data give them folded ammunition: the pistol takes magazines, the shotgun loose rounds. */
    private static final ResourceLocation PISTOL = ApocGuns.id("gametest/pistol"), SHOTGUN = ApocGuns.id("gametest/shotgun");

    private CalibreGameTests() {}

    // --- the hooks and the data

    /** This TaCZ has all that calibres go round, and each of this mod's mixins went into it; the ammo box's method is the one this mod adds. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void taczIsKnown(GameTestHelper h) {
        h.assertTrue(Tacz.known(), "this TaCZ is not known");
        h.succeed();
    }

    /**
     * What {@link Tacz} checks: each of this mod's mixins into TaCZ in {@code apoc_guns.mixins.json} (the client's own, the
     * client checks), and that each went in, which one did not if TaCZ's class has no method of it: AmmoItem has none of the
     * ammo box's mixin.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void eachMixinIsChecked(GameTestHelper h) {
        JsonObject config;
        try (Reader in = new InputStreamReader(Objects.requireNonNull(Tacz.class.getResourceAsStream("/apoc_guns.mixins.json")), StandardCharsets.UTF_8)) {
            config = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Set<String> listed = new TreeSet<>(), client = new TreeSet<>(), checked = new TreeSet<>(Tacz.mixins().values());
        config.getAsJsonArray("mixins").forEach(name -> listed.add(name.getAsString()));
        config.getAsJsonArray("client").forEach(name -> client.add(name.getAsString()));
        h.assertTrue(listed.equals(checked), "Tacz checks " + checked + ", and there are " + listed);
        h.assertTrue(client.equals(Set.of("client.LocalPlayerUnloadMixin")), "the client's are " + client + ", and it checks LocalPlayerUnloadMixin");
        try {
            Method check = Tacz.class.getDeclaredMethod("check", Map.class);
            check.setAccessible(true);
            check.invoke(null, Tacz.mixins());
            try {
                check.invoke(null, Map.of(AmmoItem.class, "AmmoBoxItemMixin"));
                h.fail("the ammo box's mixin is taken to have gone into AmmoItem");
            } catch (InvocationTargetException e) {
                h.assertTrue(e.getCause() instanceof NoSuchMethodException && e.getCause().getMessage().contains("AmmoBoxItemMixin"), "it is told as " + e.getCause());
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        h.succeed();
    }

    /**
     * How {@link Tacz} tells that a mixin went in: each method of it in TaCZ's class says it is from it ({@link MixinMerged}),
     * those that go round one of TaCZ's ({@code WrapMethod}) and the one added to the ammo box alike.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void eachMixinSaysItWentIn(GameTestHelper h) {
        Map<Class<?>, Map<String, List<String>>> mixins = Map.of(
                AbstractGunItem.class, Map.of("AbstractGunItemMixin", List.of("apoc_guns$take", "apoc_guns$canReload", "apoc_guns$allowType", "apoc_guns$allow", "apoc_guns$drop")),
                AmmoBoxItem.class, Map.of("AmmoBoxItemMixin", List.of("verifyComponentsAfterLoad")),
                AmmoItem.class, Map.of("AmmoItemMixin", List.of("apoc_guns$calibre")),
                AmmoStorageBlockEntity.class, Map.of("AmmoStorageBlockEntityMixin", List.of("apoc_guns$taken")),
                AmmoStorageBlock.class, Map.of("AmmoStorageBlockMixin", List.of("apoc_guns$fill")),
                AttachmentDataUtils.class, Map.of("AttachmentDataUtilsMixin", List.of("apoc_guns$holds")),
                CommonDataManager.class, Map.of("CommonDataManagerMixin", List.of("apoc_guns$calibres")),
                GunAmmoUnloadHelper.class, Map.of("GunAmmoUnloadHelperMixin", List.of("apoc_guns$unload")),
                ModernKineticGunItem.class, Map.of("ModernKineticGunItemMixin", List.of("apoc_guns$change")));
        mixins.forEach((target, of) -> of.forEach((mixin, methods) -> {
            Map<String, String> from = new TreeMap<>();
            for (Method method : target.getDeclaredMethods()) {
                MixinMerged merged = method.getAnnotation(MixinMerged.class);
                from.put(method.getName(), merged == null ? "-" : merged.mixin());
            }
            for (String method : methods) {
                h.assertTrue(from.entrySet().stream().anyMatch(each -> each.getKey().endsWith(method) && each.getValue().equals("dev.apoc.guns.mixin." + mixin)),
                        target.getSimpleName() + " has no " + method + " from " + mixin + ": its methods are from " + from);
            }
        }));
        h.succeed();
    }

    /**
     * The client checks its own mixin as {@link Tacz} checks the others: the method it goes round is there, and a method of
     * it is in that class. One that is not there, of a class that is not there either, or not of that mixin, is told so;
     * and nothing else is turned off for it, as it is not on the server the client may be a client of.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void theClientChecksItsOwnMixin(GameTestHelper h) {
        h.assertTrue(Tacz.client(() -> AmmoItem.class.getDeclaredMethod("verifyComponentsAfterLoad", ItemStack.class), "AmmoItemMixin"), "AmmoItemMixin is taken not to have gone in");
        h.assertTrue(!Tacz.client(() -> AmmoItem.class.getDeclaredMethod("unloadAmmo"), "AmmoItemMixin"), "a method AmmoItem has not is taken to be there");
        h.assertTrue(!Tacz.client(() -> {
            throw new NoClassDefFoundError("com/tacz/guns/client/gameplay/LocalPlayerUnload");
        }, "client.LocalPlayerUnloadMixin"), "a class that is not there is taken to be");
        h.assertTrue(!Tacz.client(() -> AmmoItem.class.getDeclaredMethod("verifyComponentsAfterLoad", ItemStack.class), "AmmoBoxItemMixin"), "the ammo box's mixin is taken to have gone into AmmoItem");
        h.assertTrue(Tacz.known(), "with the client's own mixin left out, all is turned off");
        h.succeed();
    }

    /**
     * No gun takes folded ammunition, and TaCZ lists none of it; it lists each calibre's own; the rounds said are rounds there
     * are. Of the GameTests' calibres, those that may not be are left out, all of each, and the rest read: one that folds a
     * calibre's own ({@code chain}), one that folds what another file before it does ({@code zz_twice}), one whose rounds are
     * of ammunition it does not fold ({@code not_same}), one that is not JSON ({@code broken}), and one whose own ammunition
     * no pack has ({@code nowhere}).
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void theCalibresAreSound(GameTestHelper h) {
        Map<ResourceLocation, Calibres.Fold> folds = Calibres.now().folds();
        h.assertTrue(folds.keySet().containsAll(Set.of(NINE, NINE_AP, NINE_SLUG, TWELVE, TWELVE_SLUG)), "the GameTests' calibres were not read: " + folds.keySet());
        h.assertTrue(folds.get(TWELVE).equals(new Calibres.Fold(TACZ_TWELVE, Optional.empty())) && !folds.containsKey(TACZ_TWELVE), "12 gauge folds as " + folds.get(TWELVE) + ", " + folds.get(TACZ_TWELVE));
        for (String only : List.of("chain_only", "twice_only", "not_same_only", "broken_only", "nowhere_only")) {
            h.assertTrue(!folds.containsKey(ApocGuns.id("gametest/" + only)), "a calibre that may not be was read: " + only);
        }
        folds.forEach((ammo, fold) -> {
            h.assertTrue(!folds.containsKey(fold.ammo()), ammo + " is folded into " + fold.ammo() + ", which is folded too");
            h.assertTrue(TimelessAPI.getCommonAmmoIndex(fold.ammo()).isPresent(), ammo + " is folded into " + fold.ammo() + ", which TaCZ does not have");
            h.assertTrue(TimelessAPI.getCommonAmmoIndex(ammo).isEmpty(), ammo + " is folded, and TaCZ lists it yet");
            fold.round().ifPresent(round -> h.assertTrue(RoundTypes.get(round).isPresent(), ammo + " becomes " + round + ", which there is not"));
        });
        TimelessAPI.getAllCommonGunIndex().forEach(gun -> {
            ResourceLocation takes = gun.getValue().getGunData().getAmmoId();
            h.assertTrue(!folds.containsKey(takes), gun.getKey() + " takes " + takes + ", which is folded");
        });
        h.succeed();
    }

    /**
     * TaCZ loads a gun whose data give it folded ammunition: it takes the calibre's, and so it is in what clients are sent.
     * The rest of its data is as it was, exclusive attachments and all; the file TaCZ was given is as it was; and a gun of
     * other ammunition is as it was.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void gunDataTakesTheCalibre(GameTestHelper h) {
        ResourceManager data = h.getLevel().getServer().getResourceManager();
        JsonObject m4 = json(data, tacz("data/guns/m4a1_data.json"));
        h.assertTrue(m4.has("exclusive_attachments") && m4.get("ammo").getAsString().equals("tacz:556x45"), "TaCZ's M4A1 is not what it was: " + m4.get("ammo"));
        JsonObject folded = m4.deepCopy();
        folded.addProperty("ammo", NINE.toString());
        ResourceLocation movedId = ApocGuns.id("gametest/moved"), plainId = ApocGuns.id("gametest/plain");
        Guns guns = new Guns();
        guns.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(movedId, folded, plainId, m4)), data);
        h.assertTrue(guns.getData(movedId).getAmmoId().equals(TACZ_NINE), "the gun takes " + guns.getData(movedId).getAmmoId());
        JsonObject should = m4.deepCopy();
        should.addProperty("ammo", TACZ_NINE.toString());
        JsonElement sent = JsonParser.parseString(guns.getNetworkCache().get(movedId));
        h.assertTrue(sent.equals(should), "clients are sent " + sent);
        h.assertTrue(folded.get("ammo").getAsString().equals(NINE.toString()), "the file TaCZ was given became " + folded.get("ammo"));
        h.assertTrue(guns.getData(plainId).getAmmoId().equals(tacz("556x45")) && JsonParser.parseString(guns.getNetworkCache().get(plainId)).equals(m4), "another gun is not as it was");
        h.succeed();
    }

    /** Folded ammunition is not in TaCZ's list, nor in what clients are sent of it; what they are sent of the guns has the calibre's. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void foldedAmmunitionIsNotThere(GameTestHelper h) {
        ResourceManager data = h.getLevel().getServer().getResourceManager();
        h.assertTrue(data.getResource(ApocGuns.id("index/ammo/gametest/9mm.json")).isPresent(), "there is no folded ammunition in the data to leave out");
        h.assertTrue(TimelessAPI.getCommonAmmoIndex(NINE).isEmpty(), "TaCZ lists " + NINE);
        Map<DataType, Map<ResourceLocation, String>> sent = CommonAssetsManager.getInstance().getNetworkCache();
        h.assertTrue(!sent.get(DataType.AMMO_INDEX).containsKey(NINE) && sent.get(DataType.AMMO_INDEX).containsKey(TACZ_NINE), "clients are sent the ammunition " + new TreeMap<>(sent.get(DataType.AMMO_INDEX)).keySet());
        String pistol = sent.get(DataType.GUN_DATA).get(ApocGuns.id("gametest/pistol_data"));
        h.assertTrue(pistol != null && JsonParser.parseString(pistol).getAsJsonObject().get("ammo").getAsString().equals(TACZ_NINE.toString()), "clients are sent the pistol as " + pistol);
        // So with TaCZ's own loader of the list, given the files.
        JsonObject nine = json(data, tacz("index/ammo/9mm.json"));
        ResourceLocation plainId = ApocGuns.id("gametest/plain");
        Ammo ammo = new Ammo();
        ammo.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(NINE, nine, plainId, nine)), data);
        h.assertTrue(!ammo.getAllData().containsKey(NINE) && ammo.getAllData().containsKey(plainId), "it lists " + ammo.getAllData().keySet());
        h.assertTrue(!ammo.getNetworkCache().containsKey(NINE) && ammo.getNetworkCache().containsKey(plainId), "clients are sent " + ammo.getNetworkCache().keySet());
        h.succeed();
    }

    /**
     * With TaCZ not known, nothing is left out, no gun takes other ammunition, and none becomes another, nor an ammo box of
     * it or a magazine; the ammo storage block fills a box as TaCZ has it, with the first it has. Calibres are all or nothing.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void withoutTaczNothingChanges(GameTestHelper h) {
        ResourceManager data = h.getLevel().getServer().getResourceManager();
        JsonObject nine = json(data, tacz("index/ammo/9mm.json")), gun = json(data, tacz("data/guns/m4a1_data.json"));
        gun.addProperty("ammo", NINE.toString());
        ResourceLocation gunId = ApocGuns.id("gametest/moved");
        Ammo ammo = new Ammo();
        Guns guns = new Guns();
        Magazine magazine = new Magazine(new Family(NINE, "pistol"), Size.STANDARD);
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "filler"));
        player.setGameMode(GameType.SURVIVAL);
        ItemStack[] read = new ItemStack[3];
        Map<String, Long> left = new TreeMap<>();
        unknown(() -> {
            ammo.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(NINE, nine)), data);
            guns.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(gunId, gun)), data);
            read[0] = saved(h, AmmoItemBuilder.create().setId(NINE).setCount(5).build());
            read[1] = saved(h, box(NINE, 10));
            read[2] = saved(h, MagazineItem.of(magazine, rounds(null, 18)));
            AmmoStorageBlockEntity storage = storage(h, new BlockPos(1, 1, 1), Map.entry(Loads.ammunition(TACZ_NINE, Round.of(AP), 1), 1000L),
                    Map.entry(AmmoItemBuilder.create().setId(TACZ_NINE).build(), 1000L));
            player.setItemInHand(InteractionHand.MAIN_HAND, box(TACZ_NINE, 0));
            use(h, player, new BlockPos(1, 1, 1));
            left.putAll(contents(storage));
        });
        h.assertTrue(ammo.getAllData().containsKey(NINE) && ammo.getNetworkCache().containsKey(NINE), "it was left out");
        h.assertTrue(guns.getData(gunId).getAmmoId().equals(NINE), "the gun takes " + guns.getData(gunId).getAmmoId());
        h.assertTrue(ammo(read[0]).equals(NINE), "it became " + ammo(read[0]));
        h.assertTrue(type.getAmmoId(read[1]).equals(NINE), "the box became " + type.getAmmoId(read[1]));
        h.assertTrue(magazine.equals(MagazineItem.which(read[2])), "the magazine became " + MagazineItem.which(read[2]));
        int in = type.getAmmoCount(player.getMainHandItem());
        h.assertTrue(in > 0 && left.equals(Map.of("tacz:9mm armor_piercing", 1000L - in, "tacz:9mm", 1000L)), "the box has " + in + ", and the block " + left);
        h.succeed();
    }

    // --- guns

    /** A gun whose data give it folded ammunition takes the calibre's: loose, out of an ammo box, and in the calibre's magazines. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aGunTakesItsCalibre(GameTestHelper h) {
        Shooter s = new Shooter(h, SHOTGUN, 0, false);
        h.assertTrue(s.data.getAmmoId().equals(TACZ_TWELVE), "the shotgun takes " + s.data.getAmmoId());
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, TACZ_TWELVE);
        type.setAmmoCount(box, 10);
        s.carry(AmmoItemBuilder.create().setId(TACZ_TWELVE).setCount(2).build(), box);
        h.assertTrue(s.item.canReload(s.player, s.gun), "it cannot be reloaded");
        s.load(5);
        ItemStack left = s.player.getInventory().getItem(10);
        h.assertTrue(s.count() == 5 && s.player.getInventory().getItem(9).isEmpty() && type.getAmmoCount(left) == 7, "it has " + s.count() + ", and the box " + type.getAmmoCount(left));

        Shooter p = new Shooter(h, PISTOL, 0, false);
        h.assertTrue(new Family(TACZ_NINE, "pistol").equals(Magazines.family(p.gun)), "the pistol takes " + Magazines.family(p.gun));
        p.carry(saved(h, MagazineItem.of(new Magazine(new Family(NINE, "pistol"), Size.STANDARD), rounds(AP, 2, null, 8))));
        p.api.putAmmoInMagazine(p.api.consumeAmmoFromPlayer(p.api.getNeededAmmoAmount()));
        Loads.settle(p.gun);
        h.assertTrue(p.count() == 10 && p.loaded().equals(rounds(AP, 2, null, 8)), "the pistol has " + p.count() + ": " + p.loaded());
        h.succeed();
    }

    /** A gun loaded before is as it was out of a save: as many rounds, in that order; they are the calibre's, as they come out. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aLoadedGunKeepsItsRounds(GameTestHelper h) {
        Shooter s = new Shooter(h, SHOTGUN, 5, false);
        s.gun.set(ApocGuns.LOADED, rounds(AP, 2, null, 3));
        ItemStack read = saved(h, s.gun);
        IGun item = (IGun) read.getItem();
        h.assertTrue(item.getCurrentAmmoCount(read) == 5 && rounds(AP, 2, null, 3).equals(read.get(ApocGuns.LOADED)), "out of a save it has " + read.get(ApocGuns.LOADED));
        s.player.setItemInHand(InteractionHand.MAIN_HAND, read);
        int out = s.item.unloadAmmo(read, s.player, false, 3);
        h.assertTrue(out == 3 && s.carried().equals(Map.of("armor_piercing", 2, "", 1)), "three came out as " + out + ": " + s.carried());
        h.assertTrue(!read.has(ApocGuns.LOADED) && item.getCurrentAmmoCount(read) == 2, "left: " + read.get(ApocGuns.LOADED) + ", and " + item.getCurrentAmmoCount(read));
        s.leave();
    }

    /**
     * A gun with a magazine in it of a size that does not hold what is in it, as one may whose family is its calibre's now: it
     * is as big as a magazine of the calibre's with those rounds would be, in the gun and out of it. One of a size that holds
     * them stays that size.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aMagazineInAGunHoldsWhatIsInIt(GameTestHelper h) {
        Shooter s = new Shooter(h, PISTOL, 25, false);
        s.gun.set(ApocGuns.INSERTED, Optional.of(Size.STANDARD));
        h.assertTrue(s.count() == 25 && Loads.holds(s.gun) == 30, "with 25 in a standard magazine it has " + s.count() + " and holds " + Loads.holds(s.gun));
        s.player.getInventory().clearContent();
        s.player.getInventory().setItem(0, s.gun);
        s.item.unloadAmmo(s.gun, s.player, false, -1);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(new Magazine(new Family(TACZ_NINE, "pistol"), Size.DRUM).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(null, 25)),
                "out came " + MagazineItem.which(magazine) + " with " + MagazineItem.in(magazine));
        Shooter t = new Shooter(h, PISTOL, 10, false);
        t.gun.set(ApocGuns.INSERTED, Optional.of(Size.EXTENDED));
        h.assertTrue(Loads.holds(t.gun) == 20, "with 10 in an extended magazine it holds " + Loads.holds(t.gun));
        s.leave();
    }

    // --- what there is of folded ammunition

    /** Folded ammunition out of a save is the calibre's, as many as there were; and a stack given its id is so once it is copied. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void looseAmmunitionBecomesTheCalibre(GameTestHelper h) {
        ItemStack read = saved(h, AmmoItemBuilder.create().setId(NINE).setCount(50).build());
        int most = TimelessAPI.getCommonAmmoIndex(TACZ_NINE).orElseThrow().getStackSize();
        h.assertTrue(ammo(read).equals(TACZ_NINE) && read.getCount() == 50 && read.getMaxStackSize() == most && Round.of(read).equals(Round.ORDINARY) && !read.has(DataComponents.ITEM_NAME),
                "it is " + read + ", " + read.getComponentsPatch());
        h.assertTrue(ItemStack.isSameItemSameComponents(read, AmmoItemBuilder.create().setId(TACZ_NINE).build()), "it does not stack with the calibre's: " + read.getComponentsPatch());
        ItemStack given = AmmoItemBuilder.create().setId(TACZ_NINE).setCount(5).build();
        ((IAmmo) given.getItem()).setAmmoId(given, NINE);
        ItemStack copied = given.copy();
        h.assertTrue(ammo(given).equals(NINE) && ammo(copied).equals(TACZ_NINE), "copied, it is " + ammo(copied));
        h.succeed();
    }

    /**
     * A load the calibre says is a special round becomes that round of the calibre, named and made as the bench makes it, so
     * the two stack; who made it stays. So does one of a round made in some calibres alone, of one of them (a 12 gauge slug).
     * One of a round the calibre has none of is ordinary.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aLoadBecomesASpecialRound(GameTestHelper h) {
        ItemStack ap = saved(h, AmmoItemBuilder.create().setId(NINE_AP).setCount(20).build());
        ItemStack pressed = Loads.ammunition(TACZ_NINE, Round.of(AP), 1);
        h.assertTrue(ItemStack.isSameItemSameComponents(ap, pressed) && ap.getCount() == 20, "it is " + ap.getComponentsPatch() + ", not " + pressed.getComponentsPatch());
        ItemStack made = AmmoItemBuilder.create().setId(NINE_AP).setCount(20).build();
        made.set(ApocGuns.MADE_BY, "Somebody");
        ItemStack theirs = saved(h, made);
        h.assertTrue(ItemStack.isSameItemSameComponents(theirs, Loads.ammunition(TACZ_NINE, new Round(Optional.of(AP), Optional.of("Somebody")), 1)), "theirs is " + theirs.getComponentsPatch());
        ItemStack slugs = saved(h, AmmoItemBuilder.create().setId(TWELVE_SLUG).setCount(4).build());
        h.assertTrue(ItemStack.isSameItemSameComponents(slugs, Loads.ammunition(TACZ_TWELVE, Round.of(SLUG), 1)), "a 12 gauge slug is " + slugs.getComponentsPatch());
        ItemStack slug = saved(h, AmmoItemBuilder.create().setId(NINE_SLUG).setCount(3).build());
        h.assertTrue(ammo(slug).equals(TACZ_NINE) && Round.of(slug).equals(Round.ORDINARY) && !slug.has(DataComponents.ITEM_NAME), "a 9 mm slug is " + slug.getComponentsPatch());
        h.succeed();
    }

    /** One pressed at the bench as a special round stays that round and its maker's, of the calibre, and is named so. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aPressedRoundStaysWhatItIs(GameTestHelper h) {
        Round bobs = new Round(Optional.of(HP), Optional.of("Bob"));
        ItemStack old = AmmoItemBuilder.create().setId(NINE_AP).setCount(7).build();
        Loads.mark(old, NINE_AP, bobs);
        ItemStack read = saved(h, old);
        ItemStack pressed = Loads.ammunition(TACZ_NINE, bobs, 1);
        h.assertTrue(ItemStack.isSameItemSameComponents(read, pressed) && read.getCount() == 7, "it is " + read.getComponentsPatch() + ", not " + pressed.getComponentsPatch());
        h.assertTrue(!read.get(DataComponents.ITEM_NAME).equals(old.get(DataComponents.ITEM_NAME)), "it has its old name");
        h.succeed();
    }

    /**
     * Folded ammunition of which there were more than make a stack of the calibre's (50 of a pack's 12 gauge, of which 64
     * made a stack; 36 of TaCZ's do) stays as many, and makes a stack of as many as TaCZ makes, as all of its ammunition
     * does: out of a save, saved again, and as a copy, which is the same as it, so a menu that has it does not send it again.
     * The server's pass over what a player has open leaves it as it is; shift-clicked into an empty chest, all of it goes,
     * 36 to a slot and the rest to the next.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void anOverfullStackKeepsItsRounds(GameTestHelper h) {
        int most = TimelessAPI.getCommonAmmoIndex(TACZ_TWELVE).orElseThrow().getStackSize();
        ItemStack read = oversized(h, 50), fresh = AmmoItemBuilder.create().setId(TACZ_TWELVE).build();
        h.assertTrue(most < 50 && ammo(read).equals(TACZ_TWELVE) && read.getCount() == 50 && read.getMaxStackSize() == most && ItemStack.isSameItemSameComponents(read, fresh),
                "it is " + read + " of " + read.getMaxStackSize() + ", " + read.getComponentsPatch());
        ItemStack copy = read.copy(), again = saved(h, read);
        h.assertTrue(ItemStack.matches(read, copy) && ItemStack.matches(read, again), "a copy is " + copy + " of " + copy.getMaxStackSize() + ", and saved again it is " + again + " of " + again.getMaxStackSize());
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "holder"));
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(at);
        player.getInventory().items.set(9, read);
        player.containerMenu = ChestMenu.threeRows(1, player.getInventory(), chest);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        h.assertTrue(player.getInventory().getItem(9) == read && ItemStack.matches(read, copy), "after a tick it is " + read + " of " + read.getMaxStackSize() + ", " + read.getComponentsPatch());
        player.containerMenu.clicked(27, 0, ClickType.QUICK_MOVE, player);
        ItemStack first = chest.getItem(0), second = chest.getItem(1);
        h.assertTrue(player.getInventory().getItem(9).isEmpty() && first.getCount() == most && second.getCount() == 50 - most && chest.getItem(2).isEmpty()
                && ItemStack.isSameItemSameComponents(first, fresh) && ItemStack.isSameItemSameComponents(second, fresh),
                "shift-clicked, the chest has " + first + " and " + second + ", and there is left " + player.getInventory().getItem(9));
        h.succeed();
    }

    /**
     * Such a stack (50 of a pack's 12 gauge, of which 64 made a stack; 36 of TaCZ's do) is cut to a stack where vanilla puts
     * it into a container of its own ({@link SimpleContainer}): out of a save, into a player's ender chest, a donkey's chest
     * and what an allay carries; and off the ground, into a hopper and a hopper minecart. The rest is gone. Out of the same
     * save, the player's inventory and a chest keep all of it.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void someContainersKeepAStacksWorth(GameTestHelper h) {
        int most = TimelessAPI.getCommonAmmoIndex(TACZ_TWELVE).orElseThrow().getStackSize();
        HolderLookup.Provider registries = h.getLevel().registryAccess();
        ListTag save = new ListTag();
        save.add(pack(50).save(registries, new CompoundTag()));
        save.getCompound(0).putByte("Slot", (byte) 0);
        CompoundTag items = new CompoundTag();
        items.put("Items", save);

        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "keeper"));
        player.getInventory().load(save);
        player.getEnderChestInventory().fromTag(save, registries);
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(at);
        chest.loadWithComponents(items, registries);
        Donkey donkey = Objects.requireNonNull(EntityType.DONKEY.create(h.getLevel()));
        CompoundTag chested = items.copy();
        chested.putBoolean("ChestedHorse", true);
        donkey.readAdditionalSaveData(chested);
        Allay allay = Objects.requireNonNull(EntityType.ALLAY.create(h.getLevel()));
        CompoundTag carried = new CompoundTag();
        carried.put("Inventory", save);
        allay.readAdditionalSaveData(carried);
        kept(h, "the inventory", player.getInventory().getItem(0), 50);
        kept(h, "the chest", chest.getItem(0), 50);
        kept(h, "the ender chest", player.getEnderChestInventory().getItem(0), most);
        kept(h, "the donkey's chest", donkey.getSlot(500).get(), most);
        kept(h, "the allay", allay.getInventory().getItem(0), most);

        BlockPos under = new BlockPos(3, 1, 1);
        h.setBlock(under, Blocks.HOPPER);
        HopperBlockEntity hopper = h.getBlockEntity(under);
        Vec3 above = h.absoluteVec(Vec3.atCenterOf(under.above()));
        ItemEntity dropped = new ItemEntity(h.getLevel(), above.x, above.y, above.z, oversized(h, 50));
        HopperBlockEntity.addItem(hopper, dropped);
        MinecartHopper cart = new MinecartHopper(h.getLevel(), above.x, above.y, above.z);
        ItemEntity alsoDropped = new ItemEntity(h.getLevel(), above.x, above.y, above.z, oversized(h, 50));
        HopperBlockEntity.addItem(cart, alsoDropped);
        kept(h, "the hopper", hopper.getItem(0), most);
        kept(h, "the hopper minecart", cart.getItem(0), most);
        h.assertTrue(dropped.isRemoved() && alsoDropped.isRemoved(), "on the ground there is left " + dropped.getItem() + " and " + alsoDropped.getItem());
        h.succeed();
    }

    /**
     * A magazine of folded ammunition is one of the calibre's for its kind of gun, with what is in it in the same order: as big
     * as it was if that size of the calibre's holds them, else the smallest that does, or the biggest there is. TaCZ's 9 mm
     * pistol magazines hold 17, 20 and 30.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aMagazineBecomesTheCalibre(GameTestHelper h) {
        Family was = new Family(NINE, "pistol"), is = new Family(TACZ_NINE, "pistol");
        h.assertTrue(Magazines.capacities().holds(new Magazine(is, Size.STANDARD)) == 17 && Magazines.capacities().holds(new Magazine(is, Size.EXTENDED)) == 20
                && Magazines.capacities().holds(new Magazine(is, Size.DRUM)) == 30, "TaCZ's 9 mm pistol magazines are not what they were");
        became(h, new Magazine(was, Size.STANDARD), rounds(AP, 2, null, 8), new Magazine(is, Size.STANDARD));
        became(h, new Magazine(was, Size.STANDARD), rounds(null, 18), new Magazine(is, Size.EXTENDED));
        became(h, new Magazine(was, Size.EXTENDED), Rounds.NONE, new Magazine(is, Size.EXTENDED));
        became(h, new Magazine(was, Size.EXTENDED), rounds(HP, 5, null, 20), new Magazine(is, Size.DRUM));
        became(h, new Magazine(was, Size.DRUM), rounds(null, 40), new Magazine(is, Size.DRUM));
        h.succeed();
    }

    /** An ammo box of folded ammunition is one of the calibre's, as full and as big as it was, creative or not, and feeds the calibre's guns. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void anAmmoBoxBecomesTheCalibre(GameTestHelper h) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = box(TWELVE, 30);
        type.setAmmoLevel(box, 1);
        ItemStack read = saved(h, box);
        h.assertTrue(type.getAmmoId(read).equals(TACZ_TWELVE) && type.getAmmoCount(read) == 30 && type.getAmmoLevel(read) == 1 && !type.isCreative(read),
                "it is of " + type.getAmmoId(read) + ", with " + type.getAmmoCount(read) + ", of level " + type.getAmmoLevel(read) + ", creative " + type.isCreative(read));
        Shooter s = new Shooter(h, SHOTGUN, 0, false);
        h.assertTrue(type.isAmmoBoxOfGun(s.gun, read), "it does not feed the shotgun");
        ItemStack creative = box(TWELVE, 30);
        type.setCreative(creative, false);
        ItemStack readCreative = saved(h, creative);
        h.assertTrue(type.getAmmoId(readCreative).equals(TACZ_TWELVE) && type.isCreative(readCreative) && type.isAllTypeCreative(readCreative) == type.isAllTypeCreative(creative),
                "a creative one is of " + type.getAmmoId(readCreative) + ", creative " + type.isCreative(readCreative) + ", of all " + type.isAllTypeCreative(readCreative));
        ItemStack empty = saved(h, new ItemStack(type));
        h.assertTrue(type.getAmmoId(empty).equals(DefaultAssets.EMPTY_AMMO_ID), "an empty one is of " + type.getAmmoId(empty));
        h.succeed();
    }

    /**
     * An ammo box of folded ammunition may hold more than one of the calibre's can: one of a pack's 12 gauge, of which 64
     * made a stack, held 192, and one of TaCZ's holds 108. Right-clicked onto 12 gauge in a slot of a NeoForge item handler,
     * as apoc-gear's menus have, it takes none, and the slot is as it was, click after click: TaCZ would take less than none
     * out of the slot, which puts that many more in it. Nor does one that holds just as many as it can take any. Rounds still
     * come out of it onto an empty slot, and one that holds fewer fills; onto other ammunition, and a creative one onto its
     * own, it is as TaCZ has it. A gold one holds twice as many as an iron one, and fills with more than an iron one holds.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aBoxThatHoldsMoreTakesNoMore(GameTestHelper h) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        int most = TimelessAPI.getCommonAmmoIndex(TACZ_TWELVE).orElseThrow().getStackSize(), holds = most * SyncConfig.AMMO_BOX_STACK_SIZE.get();
        ItemStack over = saved(h, box(TWELVE, 192));
        h.assertTrue(type.getAmmoId(over).equals(TACZ_TWELVE) && type.getAmmoCount(over) == 192 && type.getAmmoLevel(over) == 0 && holds < 192,
                "it is of " + type.getAmmoId(over) + ", with " + type.getAmmoCount(over) + ", and one holds " + holds);
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "boxer"));
        ItemStackHandler handler = new ItemStackHandler(2);
        handler.setStackInSlot(0, AmmoItemBuilder.create().setId(TACZ_TWELVE).setCount(10).build());
        Handled menu = new Handled(handler);
        menu.setCarried(over);
        menu.clicked(0, 1, ClickType.PICKUP, player);
        menu.clicked(0, 1, ClickType.PICKUP, player);
        h.assertTrue(handler.getStackInSlot(0).getCount() == 10 && menu.getCarried() == over && type.getAmmoCount(over) == 192,
                "clicked twice, the slot has " + handler.getStackInSlot(0).getCount() + ", and the box " + type.getAmmoCount(menu.getCarried()));
        Slot slot = menu.getSlot(0);
        h.assertTrue(CommonHooks.onItemStackedOn(box(TACZ_TWELVE, holds), slot.getItem(), slot, ClickAction.SECONDARY, player, SlotAccess.NULL), "one that holds as many as it can may take more");
        menu.clicked(1, 1, ClickType.PICKUP, player);
        h.assertTrue(handler.getStackInSlot(1).getCount() == most && type.getAmmoCount(over) == 192 - most, "out of it came " + handler.getStackInSlot(1) + ", and it has " + type.getAmmoCount(over));
        ItemStack fewer = box(TACZ_TWELVE, holds - 4);
        menu.setCarried(fewer);
        menu.clicked(0, 1, ClickType.PICKUP, player);
        h.assertTrue(type.getAmmoCount(fewer) == holds && handler.getStackInSlot(0).getCount() == 6, "one that holds fewer has " + type.getAmmoCount(fewer) + ", and the slot " + handler.getStackInSlot(0).getCount());
        ItemStack creative = box(TACZ_TWELVE, 0), all = box(TACZ_TWELVE, 0);
        type.setCreative(creative, false);
        type.setCreative(all, true);
        h.assertTrue(!CommonHooks.onItemStackedOn(over, AmmoItemBuilder.create().setId(TACZ_NINE).setCount(5).build(), slot, ClickAction.SECONDARY, player, SlotAccess.NULL)
                && !CommonHooks.onItemStackedOn(creative, slot.getItem(), slot, ClickAction.SECONDARY, player, SlotAccess.NULL)
                && !CommonHooks.onItemStackedOn(all, slot.getItem(), slot, ClickAction.SECONDARY, player, SlotAccess.NULL), "onto 9 mm, or as a creative one, it is not as TaCZ has it");
        ItemStack gold = box(TACZ_TWELVE, holds + 42);
        type.setAmmoLevel(gold, 1);
        menu.setCarried(gold);
        menu.clicked(0, 1, ClickType.PICKUP, player);
        h.assertTrue(type.getAmmoCount(gold) == holds + 48 && handler.getStackInSlot(0).isEmpty(), "a gold one has " + type.getAmmoCount(gold) + ", and the slot " + handler.getStackInSlot(0).getCount());
        h.succeed();
    }

    /**
     * One that holds more than it can is otherwise as any: a gun reloads out of it; an ammo storage block, held against,
     * fills it with none, and shift-held against, takes all it holds, with the 12 gauge it has.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aBoxThatHoldsMoreIsEmptiedAsAnyIs(GameTestHelper h) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        Shooter s = new Shooter(h, SHOTGUN, 0, false);
        s.carry(saved(h, box(TWELVE, 192)));
        s.load(5);
        ItemStack over = s.player.getInventory().getItem(9);
        h.assertTrue(s.count() == 5 && type.getAmmoCount(over) == 187, "the shotgun has " + s.count() + ", and the box " + type.getAmmoCount(over));
        BlockPos at = new BlockPos(1, 1, 1);
        AmmoStorageBlockEntity storage = storage(h, at, Map.entry(AmmoItemBuilder.create().setId(TACZ_TWELVE).build(), 100L));
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "filler"));
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, over);
        use(h, player, at);
        h.assertTrue(type.getAmmoCount(over) == 187 && contents(storage).equals(Map.of("tacz:12g", 100L)), "filled, the box has " + type.getAmmoCount(over) + ", and the block " + contents(storage));
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertTrue(type.getAmmoCount(over) == 0 && storage.getContents().size() == 1 && contents(storage).equals(Map.of("tacz:12g", 287L)),
                "emptied, the box has " + type.getAmmoCount(over) + ", and the block " + storage.getContents());
        s.leave();
    }

    /** An ammo storage block out of a save has all it had: folded ammunition is the calibre's before TaCZ looks at it, one with what it had of that. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void anAmmoStorageKeepsItsRounds(GameTestHelper h) {
        ItemStack ap = AmmoItemBuilder.create().setId(NINE_AP).build();
        AmmoStorageBlockEntity storage = storage(h, new BlockPos(1, 1, 1), Map.entry(AmmoItemBuilder.create().setId(NINE).build(), 300L),
                Map.entry(AmmoItemBuilder.create().setId(TACZ_NINE).build(), 200L), Map.entry(ap, 40L));
        h.assertTrue(contents(storage).equals(Map.of("tacz:9mm", 500L, "tacz:9mm armor_piercing", 40L)), "it has " + contents(storage));
        h.succeed();
    }

    /**
     * The ammo storage block fills an ammo box held against it with ordinary rounds of the box's calibre alone, pressed by
     * nobody: the box would make ordinary ones, and nobody's, of the others. Taken out otherwise (with a gun) it gives the
     * first it has, as TaCZ has it, special or not.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void theStorageFillsABoxWithOrdinaryOnes(GameTestHelper h) {
        BlockPos all = new BlockPos(1, 1, 1), special = new BlockPos(3, 1, 1);
        // The others first: TaCZ fills a box with the first it has of its calibre.
        AmmoStorageBlockEntity storage = storage(h, all, Map.entry(Loads.ammunition(TACZ_NINE, Round.of(AP), 1), 1000L),
                Map.entry(Loads.ammunition(TACZ_NINE, new Round(Optional.empty(), Optional.of("Bob")), 1), 1000L),
                Map.entry(AmmoItemBuilder.create().setId(TACZ_TWELVE).build(), 1000L), Map.entry(AmmoItemBuilder.create().setId(TACZ_NINE).build(), 1000L));
        AmmoStorageBlockEntity specials = storage(h, special, Map.entry(Loads.ammunition(TACZ_NINE, Round.of(AP), 1), 50L));
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "filler"));
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, box(TACZ_NINE, 0));
        use(h, player, all);
        int in = type.getAmmoCount(player.getMainHandItem());
        Map<String, Long> left = contents(storage);
        h.assertTrue(in > 0 && left.equals(Map.of("tacz:9mm armor_piercing", 1000L, "tacz:9mm by Bob", 1000L, "tacz:12g", 1000L, "tacz:9mm", 1000L - in)), "the box has " + in + ", and the block " + left);
        ItemStack taken = storage.extractAmmo(TACZ_NINE, 10, false);
        h.assertTrue(taken.getCount() == 10 && Round.of(taken).equals(Round.of(AP)), "taken out with a gun: " + taken + ", " + taken.getComponentsPatch());
        player.setItemInHand(InteractionHand.MAIN_HAND, box(TACZ_NINE, 0));
        use(h, player, special);
        h.assertTrue(type.getAmmoCount(player.getMainHandItem()) == 0 && contents(specials).equals(Map.of("tacz:9mm armor_piercing", 50L)),
                "out of special ones alone the box has " + type.getAmmoCount(player.getMainHandItem()) + ", and the block " + contents(specials));
        h.succeed();
    }

    /**
     * What there is of ammunition folded into a calibre TaCZ has not (as it has none while it reads its data again) is as it
     * was, and so is an ammo box of it: they become the calibre's once TaCZ has it, as they are read or copied again. So is a
     * magazine of a kind the calibre has no magazines of.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void whatTaczHasNotWaits(GameTestHelper h) {
        ResourceLocation odd = ApocGuns.id("gametest/odd"), unlisted = ApocGuns.id("gametest/unlisted");
        Calibres.Table table = Calibres.Table.of(Map.of(unlisted, new Calibre(unlisted, List.of(odd), Map.of(odd, AP))));
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack[] read = new ItemStack[2];
        folding(table, () -> {
            read[0] = saved(h, AmmoItemBuilder.create().setId(odd).setCount(5).build());
            read[1] = saved(h, box(odd, 10));
        });
        h.assertTrue(ammo(read[0]).equals(odd) && read[0].getCount() == 5 && Round.of(read[0]).equals(Round.ORDINARY), "it became " + ammo(read[0]) + ", " + read[0].getComponentsPatch());
        h.assertTrue(type.getAmmoId(read[1]).equals(odd) && type.getAmmoCount(read[1]) == 10, "the box became " + type.getAmmoId(read[1]));
        Magazine nowhere = new Magazine(new Family(NINE, "gametest"), Size.EXTENDED);
        ItemStack magazine = saved(h, MagazineItem.of(nowhere, rounds(null, 5)));
        h.assertTrue(!Magazines.capacities().has(new Family(TACZ_NINE, "gametest")) && nowhere.equals(MagazineItem.which(magazine)), "the magazine became " + MagazineItem.which(magazine));
        h.succeed();
    }

    /**
     * What a player has open, which was not read or copied since the calibres were (as what was read while TaCZ had not
     * the calibre's waits): their inventory, what they hold on the cursor, and a chest, becomes the calibre's where it is,
     * after a tick of the server's. So it is the same as the copies of it that their client is sent.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void whatIsOpenBecomesTheCalibre(GameTestHelper h) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "holder"));
        ItemStack loose = folded(NINE_AP, 50), box = box(TWELVE, 10), magazine = MagazineItem.of(new Magazine(new Family(NINE, "pistol"), Size.STANDARD), rounds(null, 18));
        ItemStack chested = folded(TWELVE, 5), held = folded(TWELVE, 7);
        h.assertTrue(ammo(loose).equals(NINE_AP) && ammo(chested).equals(TWELVE) && ammo(held).equals(TWELVE) && MagazineItem.which(magazine).family().ammo().equals(NINE),
                "they are not folded ammunition's to begin with");
        player.getInventory().items.set(0, loose);
        player.getInventory().items.set(1, box);
        player.getInventory().items.set(2, magazine);
        player.containerMenu.setCarried(held);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        ItemStack ap = Loads.ammunition(TACZ_NINE, Round.of(AP), 1);
        h.assertTrue(player.getInventory().getItem(0) == loose && ItemStack.isSameItemSameComponents(loose, ap) && loose.getCount() == 50 && ItemStack.matches(loose, loose.copy()),
                "the ammunition is " + loose + ", " + loose.getComponentsPatch());
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        h.assertTrue(type.getAmmoId(box).equals(TACZ_TWELVE) && type.getAmmoCount(box) == 10 && ItemStack.matches(box, box.copy()), "the box is of " + type.getAmmoId(box));
        h.assertTrue(new Magazine(new Family(TACZ_NINE, "pistol"), Size.EXTENDED).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(null, 18))
                && ItemStack.matches(magazine, magazine.copy()), "the magazine is " + MagazineItem.which(magazine));
        h.assertTrue(player.containerMenu.getCarried() == held && ammo(held).equals(TACZ_TWELVE) && held.getCount() == 7 && ItemStack.matches(held, held.copy()),
                "on the cursor it is " + player.containerMenu.getCarried() + " of " + ammo(held));
        SimpleContainer chest = new SimpleContainer(27);
        chest.getItems().set(0, chested);
        player.containerMenu = ChestMenu.threeRows(1, player.getInventory(), chest);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        h.assertTrue(chest.getItem(0) == chested && ammo(chested).equals(TACZ_TWELVE) && chested.getCount() == 5 && ItemStack.matches(chested, chested.copy()),
                "in the chest it is " + chest.getItem(0) + " of " + ammo(chest.getItem(0)) + ", and what was put there " + chested + " of " + ammo(chested));
        h.succeed();
    }

    /**
     * A gun with a magazine in it of a size that does not hold what is in it (25 rounds in a standard one) is taken to have
     * the size that does, a drum, and has it: fired down to 10 rounds, which a standard one would hold, it holds 30, and
     * out comes a drum.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aGunKeepsTheMagazineItIsTakenToHave(GameTestHelper h) {
        Shooter s = new Shooter(h, PISTOL, 25, false);
        s.gun.set(ApocGuns.INSERTED, Optional.of(Size.STANDARD));
        s.fire(15);
        h.assertTrue(s.count() == 10 && Loads.holds(s.gun) == 30 && Optional.of(Size.DRUM).equals(s.gun.get(ApocGuns.INSERTED)),
                "fired down to " + s.count() + " it holds " + Loads.holds(s.gun) + ", and says " + s.gun.get(ApocGuns.INSERTED));
        s.player.getInventory().clearContent();
        s.player.getInventory().setItem(0, s.gun);
        s.item.unloadAmmo(s.gun, s.player, false, -1);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(new Magazine(new Family(TACZ_NINE, "pistol"), Size.DRUM).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(null, 10)),
                "out came " + MagazineItem.which(magazine) + " with " + MagazineItem.in(magazine));
        s.leave();
    }

    /**
     * So does one that says nothing of its magazine, as TaCZ made it, which is taken to have one that holds what is in it:
     * with 25 rounds, a drum. Fired down to 10 it holds 30, and out comes a drum.
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aGunThatSaysNothingKeepsItsMagazine(GameTestHelper h) {
        Shooter s = new Shooter(h, PISTOL, 25, false);
        h.assertTrue(!s.gun.has(ApocGuns.INSERTED) && Loads.holds(s.gun) == 30, "as it was made it says " + s.gun.get(ApocGuns.INSERTED) + ", and holds " + Loads.holds(s.gun));
        s.fire(15);
        h.assertTrue(s.count() == 10 && Loads.holds(s.gun) == 30 && Optional.of(Size.DRUM).equals(s.gun.get(ApocGuns.INSERTED)),
                "fired down to " + s.count() + " it holds " + Loads.holds(s.gun) + ", and says " + s.gun.get(ApocGuns.INSERTED));
        s.player.getInventory().clearContent();
        s.player.getInventory().setItem(0, s.gun);
        s.item.unloadAmmo(s.gun, s.player, false, -1);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(new Magazine(new Family(TACZ_NINE, "pistol"), Size.DRUM).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(null, 10)),
                "out came " + MagazineItem.which(magazine) + " with " + MagazineItem.in(magazine));
        s.leave();
    }

    /**
     * Where no server runs in this process, as for a client of another's, nothing becomes the calibre's: not ammunition, an
     * ammo box or a magazine as they are read, nor what is open. (That the client of one's own world converts as its server
     * does, and the client of another's converts nothing, cannot be shown here, where there is no client.)
     */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void withoutAServerNothingConverts(GameTestHelper h) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "client"));
        ItemStack held = folded(NINE, 5);
        player.getInventory().items.set(0, held);
        ItemStack[] read = new ItemStack[3];
        with(Calibres.class, "server", (Supplier<MinecraftServer>) () -> null, () -> {
            read[0] = saved(h, AmmoItemBuilder.create().setId(NINE).setCount(5).build());
            read[1] = saved(h, box(NINE, 10));
            read[2] = saved(h, MagazineItem.of(new Magazine(new Family(NINE, "pistol"), Size.STANDARD), rounds(null, 5)));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        });
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        h.assertTrue(ammo(read[0]).equals(NINE) && type.getAmmoId(read[1]).equals(NINE) && MagazineItem.which(read[2]).family().ammo().equals(NINE) && ammo(held).equals(NINE),
                "they became " + ammo(read[0]) + ", " + type.getAmmoId(read[1]) + ", " + MagazineItem.which(read[2]) + ", " + ammo(held));
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        h.assertTrue(ammo(saved(h, read[0])).equals(TACZ_NINE) && ammo(held).equals(TACZ_NINE), "with a server they are " + ammo(saved(h, read[0])) + ", " + ammo(held));
        h.succeed();
    }

    // --- helpers

    /** {@code count} of {@code ammo}, which is folded, as it is made: not read or copied since. TaCZ makes a stack of one of it. */
    private static ItemStack folded(ResourceLocation ammo, int count) {
        ItemStack stack = AmmoItemBuilder.create().setId(TACZ_NINE).setCount(count).build();
        ((IAmmo) stack.getItem()).setAmmoId(stack, ammo);
        return stack;
    }

    /** {@code count} of folded 12 gauge, a stack of a pack's, out of a save: TaCZ's 12 gauge, of which fewer make a stack. */
    private static ItemStack oversized(GameTestHelper h, int count) {
        return saved(h, pack(count));
    }

    /** {@code count} of folded 12 gauge as a pack's are saved, of which 64 make a stack: not read or copied since. */
    private static ItemStack pack(int count) {
        ItemStack old = AmmoItemBuilder.create().setId(TWELVE).setCount(count).build();
        old.set(DataComponents.MAX_STACK_SIZE, 64);
        return old;
    }

    /** {@code stack}, which is in {@code where}, is {@code count} of TaCZ's 12 gauge. */
    private static void kept(GameTestHelper h, String where, ItemStack stack, int count) {
        h.assertTrue(stack.getItem() instanceof IAmmo && ammo(stack).equals(TACZ_TWELVE) && stack.getCount() == count, where + " has " + stack + ", " + stack.getComponentsPatch() + ", not " + count);
    }

    private static ResourceLocation tacz(String path) {
        return ResourceLocation.fromNamespaceAndPath("tacz", path);
    }

    private static Rounds rounds(Object... what) {
        return RoundGameTests.rounds(what);
    }

    private static ResourceLocation ammo(ItemStack stack) {
        return ((IAmmo) stack.getItem()).getAmmoId(stack);
    }

    /** {@code stack} as it is once written to a save and read out of it again, as a chest's are. */
    private static ItemStack saved(GameTestHelper h, ItemStack stack) {
        HolderLookup.Provider registries = h.getLevel().registryAccess();
        return ItemStack.parseOptional(registries, (CompoundTag) stack.save(registries));
    }

    private static void became(GameTestHelper h, Magazine was, Rounds rounds, Magazine should) {
        ItemStack read = saved(h, MagazineItem.of(was, rounds));
        h.assertTrue(should.equals(MagazineItem.which(read)) && MagazineItem.in(read).equals(rounds), was + " with " + rounds + " became " + MagazineItem.which(read) + " with " + MagazineItem.in(read));
    }

    private static JsonObject json(ResourceManager data, ResourceLocation file) {
        try (Reader in = data.openAsReader(file)) {
            return JsonParser.parseReader(new JsonReader(in)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@code run}, with this TaCZ taken not to be known. */
    private static void unknown(Runnable run) {
        with(Tacz.class, "known", false, run);
    }

    /** {@code run}, with {@code table} the calibres there are. */
    private static void folding(Calibres.Table table, Runnable run) {
        with(Calibres.class, "table", table, run);
    }

    /** {@code run}, with {@code owner}'s static field {@code name} {@code value} meanwhile. */
    private static void with(Class<?> owner, String name, Object value, Runnable run) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            Object was = field.get(null);
            field.set(null, value);
            try {
                run.run();
            } finally {
                field.set(null, was);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** An ammo box of {@code ammo}, with {@code count} in it. */
    private static ItemStack box(ResourceLocation ammo, int count) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, ammo);
        if (count > 0) type.setAmmoCount(box, count);
        return box;
    }

    /** An ammo storage block at {@code at}, as it is read out of a save that had {@code stored} in it, in that order: so many of each. */
    @SafeVarargs
    private static AmmoStorageBlockEntity storage(GameTestHelper h, BlockPos at, Map.Entry<ItemStack, Long>... stored) {
        h.setBlock(at, ModBlocks.AMMO_STORAGE.get());
        AmmoStorageBlockEntity storage = h.getBlockEntity(at);
        HolderLookup.Provider registries = h.getLevel().registryAccess();
        ListTag entries = new ListTag();
        for (Map.Entry<ItemStack, Long> stack : stored) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Slot", entries.size());
            entry.put("Stack", stack.getKey().save(registries));
            entry.putLong("Count", stack.getValue());
            entries.add(entry);
        }
        CompoundTag saved = new CompoundTag();
        saved.put("Entries", entries);
        storage.loadWithComponents(saved, registries);
        return storage;
    }

    /** What {@code storage} has: so many of each ammunition, round and who pressed it. */
    private static Map<String, Long> contents(AmmoStorageBlockEntity storage) {
        Map<String, Long> contents = new TreeMap<>();
        storage.getContents().forEach(content -> {
            Round round = Round.of(content.sample());
            contents.merge(AmmoStorageHelper.getAmmoId(content.sample()) + round.special().map(special -> " " + special.getPath()).orElse("")
                    + round.madeBy().map(who -> " by " + who).orElse(""), content.count(), Long::sum);
        });
        return contents;
    }

    /** {@code player} uses what they hold on the block at {@code at}. */
    private static void use(GameTestHelper h, FakePlayer player, BlockPos at) {
        BlockPos where = h.absolutePos(at);
        h.getLevel().getBlockState(where).useItemOn(player.getMainHandItem(), h.getLevel(), player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(where), Direction.UP, where, false));
    }

    /** A menu of the slots of {@code handler}, as apoc-gear's loadout and storage menus have them. */
    private static final class Handled extends AbstractContainerMenu {
        Handled(IItemHandler handler) {
            super(null, 0);
            for (int i = 0; i < handler.getSlots(); i++) addSlot(new SlotItemHandler(handler, i, 0, 0));
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    /** TaCZ's loader of guns' data, loading the files it is given. */
    private static final class Guns extends GunDataManager {
        void load(Map<ResourceLocation, JsonElement> files, ResourceManager resources) {
            apply(files, resources, InactiveProfiler.INSTANCE);
        }
    }

    /** TaCZ's loader of its list of ammunition, likewise. */
    private static final class Ammo extends CommonDataManager<CommonAmmoIndex> {
        Ammo() {
            super(DataType.AMMO_INDEX, CommonAmmoIndex.class, CommonAssetsManager.GSON, "index/ammo", "CalibreGameTests");
        }

        void load(Map<ResourceLocation, JsonElement> files, ResourceManager resources) {
            apply(files, resources, InactiveProfiler.INSTANCE);
        }
    }
}
