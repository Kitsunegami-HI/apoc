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
import com.tacz.guns.block.entity.AmmoStorageBlockEntity;
import com.tacz.guns.init.ModBlocks;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.resource.CommonAssetsManager;
import com.tacz.guns.resource.index.CommonAmmoIndex;
import com.tacz.guns.resource.manager.CommonDataManager;
import com.tacz.guns.resource.manager.GunDataManager;
import com.tacz.guns.resource.network.DataType;
import com.tacz.guns.util.AmmoStorageHelper;
import dev.apoc.guns.ApocGuns;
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
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * One ammunition to a calibre. The calibres here are the GameTests' own ({@code apoc_guns/calibre/gametest}): they fold
 * ammunition no gun pack has into TaCZ's 9 mm and 12 gauge. So do the guns ({@code data/guns/gametest}): a pistol and a
 * shotgun whose data say they take that ammunition. None of it is in the jar, and TaCZ's own guns are as they were.
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class CalibreGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point");
    /** Folded: into 9 mm, ordinary; armour-piercing; a slug, which there is none of in 9 mm. Into 12 gauge, ordinary. */
    private static final ResourceLocation NINE = ApocGuns.id("gametest/9mm"), NINE_AP = ApocGuns.id("gametest/9mm_ap"), NINE_SLUG = ApocGuns.id("gametest/9mm_slug"),
            TWELVE = ApocGuns.id("gametest/12g");
    private static final ResourceLocation TACZ_NINE = tacz("9mm"), TACZ_TWELVE = tacz("12g");
    /** Guns whose data give them folded ammunition: the pistol takes magazines, the shotgun loose rounds. */
    private static final ResourceLocation PISTOL = ApocGuns.id("gametest/pistol"), SHOTGUN = ApocGuns.id("gametest/shotgun");

    private CalibreGameTests() {}

    // --- the hooks and the data

    /** This TaCZ has all that calibres go round; the ammo box's method is the one this mod adds. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void taczIsKnown(GameTestHelper h) {
        h.assertTrue(Tacz.known(), "this TaCZ is not known");
        h.succeed();
    }

    /** No gun takes folded ammunition, and TaCZ lists none of it; it lists each calibre's own; the rounds said are rounds there are. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void theCalibresAreSound(GameTestHelper h) {
        Map<ResourceLocation, Calibres.Fold> folds = Calibres.now().folds();
        h.assertTrue(folds.keySet().containsAll(Set.of(NINE, NINE_AP, NINE_SLUG, TWELVE)), "the GameTests' calibres were not read: " + folds.keySet());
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

    /** With TaCZ not known, nothing is left out, no gun takes other ammunition, and none becomes another: calibres are all or nothing. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void withoutTaczNothingChanges(GameTestHelper h) {
        ResourceManager data = h.getLevel().getServer().getResourceManager();
        JsonObject nine = json(data, tacz("index/ammo/9mm.json")), gun = json(data, tacz("data/guns/m4a1_data.json"));
        gun.addProperty("ammo", NINE.toString());
        ResourceLocation gunId = ApocGuns.id("gametest/moved");
        Ammo ammo = new Ammo();
        Guns guns = new Guns();
        ItemStack[] read = new ItemStack[1];
        unknown(() -> {
            ammo.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(NINE, nine)), data);
            guns.load(new HashMap<>(Map.<ResourceLocation, JsonElement>of(gunId, gun)), data);
            read[0] = saved(h, AmmoItemBuilder.create().setId(NINE).setCount(5).build());
        });
        h.assertTrue(ammo.getAllData().containsKey(NINE) && ammo.getNetworkCache().containsKey(NINE), "it was left out");
        h.assertTrue(guns.getData(gunId).getAmmoId().equals(NINE), "the gun takes " + guns.getData(gunId).getAmmoId());
        h.assertTrue(ammo(read[0]).equals(NINE), "it became " + ammo(read[0]));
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

    /** A gun loaded before is as it was: as many rounds, in that order; they are the calibre's, as they come out. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void aLoadedGunKeepsItsRounds(GameTestHelper h) {
        Shooter s = new Shooter(h, SHOTGUN, 5, false);
        s.gun.set(ApocGuns.LOADED, rounds(AP, 2, null, 3));
        ItemStack read = saved(h, s.gun);
        h.assertTrue(((IGun) read.getItem()).getCurrentAmmoCount(read) == 5 && rounds(AP, 2, null, 3).equals(read.get(ApocGuns.LOADED)), "out of a save it has " + read.get(ApocGuns.LOADED));
        int out = s.item.unloadAmmo(s.gun, s.player, false, 3);
        h.assertTrue(out == 3 && s.carried().equals(Map.of("armor_piercing", 2, "", 1)), "three came out as " + out + ": " + s.carried());
        h.assertTrue(s.loaded().equals(Rounds.NONE) && s.count() == 2, "left: " + s.loaded() + ", and " + s.count());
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
     * the two stack; who made it stays. One of a round the calibre has none of is ordinary.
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

    /** More than make a stack of the calibre's stay as many: out of a save and back, and through the creative inventory's packet. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void anOversizedStackKeepsItsRounds(GameTestHelper h) {
        ItemStack old = AmmoItemBuilder.create().setId(TWELVE).setCount(50).build();
        old.set(DataComponents.MAX_STACK_SIZE, 64);
        ItemStack read = saved(h, old);
        int most = TimelessAPI.getCommonAmmoIndex(TACZ_TWELVE).orElseThrow().getStackSize();
        h.assertTrue(most < 50 && ammo(read).equals(TACZ_TWELVE) && read.getCount() == 50 && read.getMaxStackSize() == most, "it is " + read + " of " + read.getMaxStackSize());
        h.assertTrue(saved(h, read).getCount() == 50, "saved again it is " + saved(h, read));
        StreamCodec<RegistryFriendlyByteBuf, ItemStack> creative = ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_STREAM_CODEC);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            creative.encode(buffer, read);
            ItemStack sent = creative.decode(buffer);
            h.assertTrue(sent.getCount() == 50 && ammo(sent).equals(TACZ_TWELVE), "sent, it is " + sent);
        } finally {
            buffer.release();
        }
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

    /** An ammo box of folded ammunition is one of the calibre's, as full and as big as it was, and feeds the calibre's guns. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void anAmmoBoxBecomesTheCalibre(GameTestHelper h) {
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, TWELVE);
        type.setAmmoCount(box, 30);
        type.setAmmoLevel(box, 1);
        ItemStack read = saved(h, box);
        h.assertTrue(type.getAmmoId(read).equals(TACZ_TWELVE) && type.getAmmoCount(read) == 30 && type.getAmmoLevel(read) == 1,
                "it is of " + type.getAmmoId(read) + ", with " + type.getAmmoCount(read) + ", of level " + type.getAmmoLevel(read));
        Shooter s = new Shooter(h, SHOTGUN, 0, false);
        h.assertTrue(type.isAmmoBoxOfGun(s.gun, read), "it does not feed the shotgun");
        ItemStack empty = saved(h, new ItemStack(type));
        h.assertTrue(type.getAmmoId(empty).equals(DefaultAssets.EMPTY_AMMO_ID), "an empty one is of " + type.getAmmoId(empty));
        h.succeed();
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

    /** The ammo storage block fills an ammo box held against it with ordinary rounds alone: the box would make ordinary ones of special ones. */
    @GameTest(template = "gametest/empty", batch = "calibres")
    public static void theStorageFillsABoxWithOrdinaryOnes(GameTestHelper h) {
        BlockPos both = new BlockPos(1, 1, 1), special = new BlockPos(3, 1, 1);
        // The special ones first: TaCZ fills a box with the first it has of its calibre.
        AmmoStorageBlockEntity storage = storage(h, both, Map.entry(Loads.ammunition(TACZ_NINE, Round.of(AP), 1), 100L), Map.entry(AmmoItemBuilder.create().setId(TACZ_NINE).build(), 100L));
        AmmoStorageBlockEntity specials = storage(h, special, Map.entry(Loads.ammunition(TACZ_NINE, Round.of(AP), 1), 50L));
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "filler"));
        player.setGameMode(GameType.SURVIVAL);
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, TACZ_NINE);
        player.setItemInHand(InteractionHand.MAIN_HAND, box);
        use(h, player, both);
        int in = type.getAmmoCount(player.getMainHandItem());
        Map<String, Long> left = contents(storage);
        h.assertTrue(in > 0 && left.get("tacz:9mm armor_piercing") == 100 && left.getOrDefault("tacz:9mm", 0L) == 100 - in, "the box has " + in + ", and the block " + left);
        ItemStack another = new ItemStack(type);
        type.setAmmoId(another, TACZ_NINE);
        player.setItemInHand(InteractionHand.MAIN_HAND, another);
        use(h, player, special);
        h.assertTrue(type.getAmmoCount(player.getMainHandItem()) == 0 && contents(specials).equals(Map.of("tacz:9mm armor_piercing", 50L)),
                "out of special ones alone the box has " + type.getAmmoCount(player.getMainHandItem()) + ", and the block " + contents(specials));
        h.succeed();
    }

    // --- helpers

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
        try {
            Field known = Tacz.class.getDeclaredField("known");
            known.setAccessible(true);
            boolean was = known.getBoolean(null);
            known.setBoolean(null, false);
            try {
                run.run();
            } finally {
                known.setBoolean(null, was);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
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

    /** What {@code storage} has: so many of each ammunition and round. */
    private static Map<String, Long> contents(AmmoStorageBlockEntity storage) {
        Map<String, Long> contents = new TreeMap<>();
        storage.getContents().forEach(content -> contents.merge(AmmoStorageHelper.getAmmoId(content.sample())
                + Round.of(content.sample()).special().map(round -> " " + round.getPath()).orElse(""), content.count(), Long::sum));
        return contents;
    }

    /** {@code player} uses what they hold on the block at {@code at}. */
    private static void use(GameTestHelper h, FakePlayer player, BlockPos at) {
        BlockPos where = h.absolutePos(at);
        h.getLevel().getBlockState(where).useItemOn(player.getMainHandItem(), h.getLevel(), player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(where), Direction.UP, where, false));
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
