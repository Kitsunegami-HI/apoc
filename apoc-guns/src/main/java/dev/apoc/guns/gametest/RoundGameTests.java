package dev.apoc.guns.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.config.common.AmmoConfig;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.sync.ModSyncedEntityData;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.network.message.event.ServerMessageGunDraw;
import com.tacz.guns.network.message.event.ServerMessageGunFinishReload;
import com.tacz.guns.network.message.event.ServerMessageGunFire;
import com.tacz.guns.network.message.event.ServerMessageGunFirePost;
import com.tacz.guns.network.message.event.ServerMessageGunFireSelect;
import com.tacz.guns.network.message.event.ServerMessageGunMelee;
import com.tacz.guns.network.message.event.ServerMessageGunReload;
import com.tacz.guns.network.message.event.ServerMessageGunShoot;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Penetrations;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundType;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.severing.Severings;
import dev.apoc.guns.tacz.GunEvents;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Loudness;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.GunshotLoudness;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.Pair;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.validation.DirectoryValidator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.LogicalSide;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

/**
 * TaCZ's own guns with special rounds, loaded, fired and unloaded the way it does it. They are in the hands of fake
 * players: one that logs in to a GameTest does not get past TaCZ.
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class RoundGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point"), SUBSONIC = ApocGuns.id("subsonic");
    /** A gun of a calibre subsonic rounds are made in, .357, that takes loose rounds as the taurus500 does. */
    private static final String REVOLVER = "rhino357";
    /** What TaCZ asks for that has no property of its own, and what this mod does. */
    private static final Set<String> OURS = Set.of("aim_inaccuracy", "recoil", "damage", Penetrations.KEY, Severings.KEY, Loudness.KEY);

    private RoundGameTests() {}

    // --- which rounds are in it

    /** What is loaded last is fired first, under the one in the chamber; and what is fired is what was loaded. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void whatIsLoadedLastIsFiredFirst(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 2, true);
        s.carry(s.ammo(HP, 1), s.ammo(AP, 2));
        s.load(3);
        h.assertTrue(s.loaded().equals(rounds(null, 1, AP, 2, HP, 1, null, 2)), "loaded: " + s.loaded());
        h.assertTrue(s.carried().isEmpty(), "it carries yet " + s.carried());
        List<String> fired = new ArrayList<>();
        for (int i = 0; i < 6; i++) fired.add(s.fire(1).getFirst());
        h.assertTrue(fired.equals(List.of("", "armor_piercing", "armor_piercing", "hollow_point", "", "")), "fired: " + fired);
        h.assertTrue(!s.gun.has(ApocGuns.LOADED), "empty, it has yet " + s.gun.get(ApocGuns.LOADED));
        s.leave();
    }

    /**
     * Another mod loads a gun with special rounds, through lib's {@link GunRounds} (a boss's, each time she reloads): every
     * round in it, chamber and all, is one, and fired as one; and ammunition it marks is of it. A round not made in the
     * gun's calibre, or none there is, leaves it as it was.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void otherModsLoadGunsWithRounds(GameTestHelper h) {
        GunRounds rounds = GunRounds.get();
        Shooter s = new Shooter(h, "rpk", 40, true);
        rounds.fill(s.gun, AP);
        h.assertTrue(s.loaded().equals(rounds(AP, 41)), "filled: " + s.loaded());
        h.assertTrue(s.fire(1).getFirst().equals("armor_piercing"), "it did not fire what it was filled with");
        rounds.fill(s.gun, ApocGuns.id("slug"));
        rounds.fill(s.gun, ApocGuns.id("gametest_none"));
        h.assertTrue(s.loaded().equals(rounds(AP, 40)), "a slug, or none, made it " + s.loaded());
        ItemStack ammo = s.ammo(null, 30);
        rounds.mark(ammo, AP);
        h.assertTrue(AP.equals(ammo.get(ApocGuns.ROUND)) && ItemStack.isSameItemSameComponents(ammo, s.ammo(AP, 1)), "marked: " + ammo);
        ItemStack other = s.ammo(null, 1);
        rounds.mark(other, ApocGuns.id("slug"));
        h.assertTrue(!other.has(ApocGuns.ROUND), "marked a slug: " + other);
        s.leave();
    }

    /**
     * What TaCZ tells those who see a gun used is the gun as it was then, though the network writes it out a moment later on
     * a thread of its own: a boss's gun is filled with special rounds straight after she draws it, and a component more
     * between the network counting them and writing them out had the clients read the rest wrong, and leave the game.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void clientsAreToldOfTheGunAsItWas(GameTestHelper h) {
        Shooter s = new Shooter(h, "rpk", 40, true);
        int id = s.player.getId();
        ItemStack was = s.gun.copy();
        List<Told<?>> told = List.of(
                new Told<>("draw", ServerMessageGunDraw.STREAM_CODEC, (shooter, gun) -> new ServerMessageGunDraw(shooter, gun, gun)),
                new Told<>("finish reload", ServerMessageGunFinishReload.STREAM_CODEC, ServerMessageGunFinishReload::new),
                new Told<>("fire", ServerMessageGunFire.STREAM_CODEC, ServerMessageGunFire::new),
                new Told<>("fire post", ServerMessageGunFirePost.STREAM_CODEC, ServerMessageGunFirePost::new),
                new Told<>("fire select", ServerMessageGunFireSelect.STREAM_CODEC, ServerMessageGunFireSelect::new),
                new Told<>("melee", ServerMessageGunMelee.STREAM_CODEC, ServerMessageGunMelee::new),
                new Told<>("reload", ServerMessageGunReload.STREAM_CODEC, ServerMessageGunReload::new),
                new Told<>("shoot", ServerMessageGunShoot.STREAM_CODEC, ServerMessageGunShoot::new));
        List<Supplier<byte[]>> sent = told.stream().map(t -> t.of(h, id, s.gun)).toList();
        GunRounds.get().fill(s.gun, AP);
        h.assertTrue(s.loaded().equals(rounds(AP, 41)), "filled: " + s.loaded());
        h.assertTrue(!Arrays.equals(told.getFirst().of(h, id, was).get(), told.getFirst().of(h, id, s.gun).get()), "filled, the gun is written as it was");
        for (int i = 0; i < told.size(); i++) {
            h.assertTrue(Arrays.equals(sent.get(i).get(), told.get(i).of(h, id, was).get()), "the " + told.get(i).name + " message tells of the gun as it is now");
        }
        s.leave();
    }

    /** A message TaCZ sends of a gun: how it is made of who uses the gun and the gun, and how it is written. */
    private record Told<T>(String name, StreamCodec<RegistryFriendlyByteBuf, T> codec, BiFunction<Integer, ItemStack, T> make) {
        /** Made of {@code gun} now; written, as the network writes it, when asked. */
        Supplier<byte[]> of(GameTestHelper h, int shooter, ItemStack gun) {
            T message = make.apply(shooter, gun);
            return () -> {
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess(), ConnectionType.NEOFORGE);
                try {
                    codec.encode(buf, message);
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return bytes;
                } finally {
                    buf.release();
                }
            };
        }
    }

    /** What goes in one after another in the same tick is told apart all the same. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void loadedOneAfterAnother(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 1, true);
        s.carry(s.ammo(AP, 1), s.ammo(HP, 1));
        s.api.putAmmoInMagazine(s.api.consumeAmmoFromPlayer(1));
        s.api.putAmmoInMagazine(s.api.consumeAmmoFromPlayer(1));
        s.api.setAmmoInBarrel(true);
        Loads.settle(s.gun);
        h.assertTrue(s.loaded().equals(rounds(null, 1, HP, 1, AP, 1, null, 1)), "loaded: " + s.loaded());
        s.leave();
    }

    /** A gun of ordinary rounds is as TaCZ left it; and one with special rounds in it loads ordinary ones on top of them. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void ordinaryRoundsAreNothingNew(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 2, true);
        s.carry(s.ammo(null, 5));
        s.load(2);
        h.assertTrue(!s.gun.has(ApocGuns.LOADED) && s.count() == 4, "ordinary rounds made it " + s.gun.get(ApocGuns.LOADED) + ", of " + s.count());
        h.assertTrue(Set.copyOf(s.fire(1)).equals(Set.of("")), "it fired something else");
        s.carry(s.ammo(AP, 2));
        s.load(2);
        s.carry(s.ammo(null, 1));
        s.load(1);
        h.assertTrue(s.loaded().equals(rounds(null, 2, AP, 2, null, 3)), "loaded: " + s.loaded());
        s.leave();
    }

    /** One that has to be bolted takes the round on top into its chamber; shells go in one at a time. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aBoltTakesTheOneOnTop(GameTestHelper h) {
        Shooter s = new Shooter(h, "m870", 0, false);
        s.carry(s.ammo(AP, 1), s.ammo(HP, 1));
        s.load(1);
        s.load(1);
        h.assertTrue(s.loaded().equals(rounds(HP, 1, AP, 1)), "loaded: " + s.loaded());
        s.bolt();
        h.assertTrue(s.loaded().equals(rounds(HP, 1, AP, 1)) && s.count() == 1, "bolted: " + s.loaded() + ", and " + s.count() + " in the magazine");
        s.carry(s.ammo(null, 1));
        s.load(1);
        h.assertTrue(s.loaded().equals(rounds(HP, 1, null, 1, AP, 1)), "with one in the chamber: " + s.loaded());
        h.assertTrue(s.fire(1).getFirst().equals("hollow_point"), "it did not fire what is in the chamber");
        s.bolt();
        h.assertTrue(s.fire(1).getFirst().isEmpty(), "bolted again, it did not fire the one on top");
        s.leave();
    }

    /** One put straight into an empty chamber is fired before what is in the magazine. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void intoAnEmptyChamber(GameTestHelper h) {
        Shooter s = new Shooter(h, "m870", 2, false);
        s.carry(s.ammo(ApocGuns.id("slug"), 1));
        h.assertTrue(s.api.consumeAmmoFromPlayer(1) == 1, "it took none");
        s.api.setAmmoInBarrel(true);
        Loads.settle(s.gun);
        h.assertTrue(s.loaded().equals(rounds(ApocGuns.id("slug"), 1, null, 2)), "loaded: " + s.loaded());
        s.leave();
    }

    /** Rounds out of an ammo box go in when their turn comes, as those beside it do. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void outOfABoxToo(GameTestHelper h) {
        Shooter s = new Shooter(h, "m870", 0, false);
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, s.data.getAmmoId());
        type.setAmmoCount(box, 2);
        s.carry(s.ammo(HP, 1), box, s.ammo(AP, 1));
        s.load(4);
        h.assertTrue(s.loaded().equals(rounds(AP, 1, null, 2, HP, 1)), "loaded: " + s.loaded());
        s.leave();
    }

    /** Unloaded, all come back as they were, the one in the chamber if it is asked for; part of them, those on top. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void unloadedTheyAreWhatTheyWere(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 0, false);
        s.carry(s.ammo(HP, 1), s.ammo(null, 2), s.ammo(AP, 3));
        s.load(6);
        s.bolt();
        h.assertTrue(s.loaded().equals(rounds(AP, 3, null, 2, HP, 1)), "loaded: " + s.loaded());
        int out = s.item.unloadAmmo(s.gun, s.player, false, 3);
        h.assertTrue(out == 3 && s.carried().equals(Map.of("armor_piercing", 2, "", 1)), "three came out as " + out + ": " + s.carried());
        h.assertTrue(s.loaded().equals(rounds(AP, 1, null, 1, HP, 1)) && s.count() == 2, "left: " + s.loaded() + ", and " + s.count() + " in the magazine");
        out = s.item.unloadAmmo(s.gun, s.player, true, -1);
        h.assertTrue(out == 3 && s.carried().equals(Map.of("armor_piercing", 3, "", 2, "hollow_point", 1)), "the rest came out as " + out + ": " + s.carried());
        h.assertTrue(!s.gun.has(ApocGuns.LOADED) && s.count() == 0, "there are left " + s.loaded());
        s.leave();
    }

    /** With another magazine on it the rounds in the old one come back, and the one in the chamber stays. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void anotherMagazineGivesThemBack(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 0, false);
        s.carry(s.ammo(null, 2), s.ammo(AP, 4));
        s.load(6);
        s.bolt();
        s.item.dropAllAmmo(s.player, s.gun);
        h.assertTrue(s.carried().equals(Map.of("armor_piercing", 3, "", 2)), "back came " + s.carried());
        h.assertTrue(s.loaded().equals(rounds(AP, 1)) && s.count() == 0, "left: " + s.loaded());
        s.leave();
    }

    /**
     * One that fires straight out of the inventory fires what is in there, each as it is: an ordinary round, taken, is not
     * the special one that is next in the inventory.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void oneFedOutOfTheInventoryFiresWhatIsThere(GameTestHelper h) {
        Shooter s = new Shooter(h, "minigun", 0, false);
        s.carry(s.ammo(AP, 1), s.ammo(null, 1), s.ammo(ApocGuns.id("explosive"), 1));
        h.assertTrue(s.fire(1).equals(List.of("armor_piercing")) && s.fire(1).equals(List.of("")) && s.fire(1).equals(List.of("explosive")), "it fired something else");
        h.assertTrue(!(boolean) get(s.bullets.get(1), "explosion") && (boolean) get(s.bullets.get(2), "explosion"), "the ordinary one explodes, or the explosive one does not");
        s.leave();
    }

    /** One fed out of the inventory shoots each round as fast as it is, though TaCZ asks how fast before it has taken it. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void oneFedOutOfTheInventoryShootsEachAsFastAsItIs(GameTestHelper h) {
        Shooter s = new Shooter(h, "minigun", 0, false);
        s.carry(s.ammo(SUBSONIC, 1), s.ammo(null, 1));
        steady(s);
        h.assertTrue(s.fire(1).equals(List.of("subsonic")) && s.fire(1).equals(List.of("")), "it fired something else");
        // Aimed, a minigun still throws them up to 1.7% faster or slower.
        near(h, "the subsonic one's speed", speed(s, s.bullets.get(0)), 0.65F, 0.02F);
        near(h, "the ordinary one's after it", speed(s, s.bullets.get(1)), 1, 0.02F);
        s.leave();
    }

    /** A reload broken off does not leave its rounds for the next. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aReloadBrokenOffIsForgotten(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 2, true);
        s.carry(s.ammo(AP, 2));
        s.api.consumeAmmoFromPlayer(2);
        NeoForge.EVENT_BUS.post(new GunReloadEvent(s.player, s.gun, LogicalSide.SERVER));
        s.carry(s.ammo(null, 2));
        s.load(2);
        h.assertTrue(!s.gun.has(ApocGuns.LOADED), "it has " + s.gun.get(ApocGuns.LOADED));
        s.leave();
    }

    /** They do not go into an ammo box, which would make ordinary ones of them. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void theyDoNotGoInAnAmmoBox(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 0, false);
        ItemStack box = new ItemStack(ModItems.AMMO_BOX.get());
        s.player.getInventory().setItem(9, s.ammo(AP, 5));
        s.player.getInventory().setItem(10, s.ammo(null, 5));
        Slot special = s.player.inventoryMenu.slots.stream().filter(slot -> slot.getContainerSlot() == 9 && slot.container == s.player.getInventory()).findFirst().orElseThrow();
        Slot ordinary = s.player.inventoryMenu.slots.stream().filter(slot -> slot.getContainerSlot() == 10 && slot.container == s.player.getInventory()).findFirst().orElseThrow();
        h.assertTrue(clicked(box, special, s.player, ClickAction.SECONDARY), "a special round can go into a box");
        h.assertTrue(!clicked(box, special, s.player, ClickAction.PRIMARY), "a box cannot change places with a special round");
        h.assertTrue(!clicked(box, ordinary, s.player, ClickAction.SECONDARY), "an ordinary round cannot go into a box");
        s.leave();
    }

    private static boolean clicked(ItemStack carried, Slot slot, Player player, ClickAction how) {
        return CommonHooks.onItemStackedOn(carried, slot.getItem(), slot, how, player, SlotAccess.NULL);
    }

    // --- what they do

    /** Each does what it says, to the bullet and to what it hits; ordinary ones, what they always did. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void theyDoWhatTheySay(GameTestHelper h) {
        EntityKineticBullet plain = bullet(h, "taurus500", null), ap = bullet(h, "taurus500", "armor_piercing"), hp = bullet(h, "taurus500", "hollow_point");
        EntityKineticBullet fire = bullet(h, "taurus500", "incendiary"), boom = bullet(h, "taurus500", "explosive"), hot = bullet(h, "taurus500", "overpressure");
        h.assertTrue((int) get(plain, "pierce") == 3 && (int) get(ap, "pierce") == 4 && (int) get(hp, "pierce") == 1, "pierce: " + get(plain, "pierce") + ", " + get(ap, "pierce") + ", " + get(hp, "pierce"));
        near(h, "armour ignored", (float) get(ap, "armorIgnore"), Math.min(1, (float) get(plain, "armorIgnore") * 1.75F));
        near(h, "armour ignored", (float) get(hp, "armorIgnore"), (float) get(plain, "armorIgnore") * 0.5F);
        near(h, "knockback", (float) get(hot, "knockback"), (float) get(plain, "knockback") * 2);
        h.assertTrue((boolean) get(fire, "igniteEntity") && (int) get(fire, "igniteEntityTime") == 100 && !(boolean) get(plain, "igniteEntity"), "what sets fire to what it hits");
        h.assertTrue((boolean) get(boom, "explosion") && (float) get(boom, "explosionRadius") == 1 && (float) get(boom, "headShot") == 1 && !(boolean) get(plain, "explosion"), "what explodes");
        h.succeed();
    }

    /** They hit as hard as they say, each its own: the gun has another in it by the time the first gets there. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void theyHitAsHardAsTheySay(GameTestHelper h) {
        float plain = hurt(h, bullet(h, "taurus500", null));
        near(h, "hollow-point", hurt(h, bullet(h, "taurus500", "hollow_point")), plain * 1.3F);
        near(h, "overpressure", hurt(h, bullet(h, "taurus500", "overpressure")), plain * 1.5F);

        Shooter s = new Shooter(h, "taurus500", 0, false);
        s.carry(s.ammo(null, 1), s.ammo(ApocGuns.id("overpressure"), 2));
        s.load(3);
        s.fire(1);
        near(h, "one with another like it in the gun", hurt(h, s.bullets.removeFirst()), plain * 1.5F);
        s.fire(1);
        near(h, "one with an ordinary one in the gun", hurt(h, s.bullets.removeFirst()), plain * 1.5F);
        s.fire(1);
        near(h, "the ordinary one", hurt(h, s.bullets.removeFirst()), plain);
        s.leave();
    }

    /** What the bullet does not tell: how fast it goes, each its own, and how straight, aimed or not. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void theyFlyAsTheySay(GameTestHelper h) {
        Shooter s = new Shooter(h, "taurus500", 0, false);
        s.carry(s.ammo(null, 1), s.ammo(AP, 1));
        s.load(2);
        steady(s);
        s.fire(1);
        s.fire(1);
        near(h, "an armour-piercing bullet's speed", speed(s, s.bullets.get(0)), 1.1F);
        near(h, "the ordinary one's after it", speed(s, s.bullets.get(1)), 1);
        s.carry(s.ammo(ApocGuns.id("explosive"), 1));
        s.load(1);
        ModSyncedEntityData.AIMING_PROGRESS_KEY.setValue(s.player, 0F);
        near(h, "spread", s.value("inaccuracy", 2F), 2);
        steady(s);
        near(h, "spread when aiming", s.value("inaccuracy", 2F), 0.5F);
        s.leave();
    }

    /**
     * A subsonic round flies slower, gets through armour less well and hits less hard. What is slowed is the bullet, not what
     * its shooter's own movement gives it: one walking gives it the walk, and one in the air the fall too, as fast as ever.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aSubsonicRoundIsSlowerAndWeaker(GameTestHelper h) {
        EntityKineticBullet plain = aimed(h, null, Vec3.ZERO, true), quiet = aimed(h, SUBSONIC, Vec3.ZERO, true);
        double ordinary = ordinarySpeed(new Shooter(h, REVOLVER, 0, false));
        near(h, "an ordinary bullet's speed", (float) (plain.getDeltaMovement().length() / ordinary), 1);
        near(h, "a subsonic bullet's speed", (float) (quiet.getDeltaMovement().length() / ordinary), 0.65F);
        near(h, "penetration", (float) Penetrations.of(quiet.getAmmoId(), GunEvents.round(quiet)), (float) Penetrations.of(plain.getAmmoId(), Optional.empty()) * 0.75F);
        near(h, "damage", hurt(h, quiet), hurt(h, plain) * 0.9F);
        // Straight ahead is +z. On the ground a shooter gives a bullet only the way it walks, in the air its fall or climb too.
        flies(h, "walking", aimed(h, SUBSONIC, new Vec3(0.5, 0.5, -0.5), true), new Vec3(0.5, 0, -0.5 + 0.65 * ordinary));
        flies(h, "falling", aimed(h, SUBSONIC, new Vec3(0.5, -0.75, -0.5), false), new Vec3(0.5, -0.75, -0.5 + 0.65 * ordinary));
        h.succeed();
    }

    /**
     * A round that adds to the speed adds to the gun's own, not to 1: the bullet is sped by what the round makes of the gun's
     * speed, over that speed. No round in the data adds to it; one that adds half the revolver's speed is made up here, for
     * the length of the test, which a test's body has to itself.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aRoundThatAddsToTheSpeedAddsToTheGunsOwn(GameTestHelper h) {
        ResourceLocation faster = ApocGuns.id("gametest_faster");
        float gun = IGunOperator.fromLivingEntity(new Shooter(h, REVOLVER, 0, false).player).getCacheProperty().getCache(GunProperties.AMMO_SPEED);
        RoundType adds = RoundType.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"changes\": {\"ammo_speed\": {\"add\": " + gun / 2 + "}}}")).getOrThrow();
        Map<ResourceLocation, RoundType> were = RoundTypes.all(), with = new HashMap<>(were);
        with.put(faster, adds);
        RoundTypes.Payload.received(new RoundTypes.Payload(with));
        try {
            EntityKineticBullet bullet = aimed(h, faster, Vec3.ZERO, true);
            bullet.discard();
            near(h, "its speed", (float) (bullet.getDeltaMovement().length() / ordinarySpeed(new Shooter(h, REVOLVER, 0, false))), 1.5F);
        } finally {
            RoundTypes.Payload.received(new RoundTypes.Payload(were));
        }
        h.succeed();
    }

    /**
     * A bullet of {@code round} (null for an ordinary one), just fired from a revolver held steady and aimed, which throws it
     * hardly off its line, by one moving by {@code moving} a tick, on the ground or not.
     */
    private static EntityKineticBullet aimed(GameTestHelper h, ResourceLocation round, Vec3 moving, boolean onGround) {
        Shooter s = new Shooter(h, REVOLVER, 0, false);
        s.carry(s.ammo(round, 1));
        s.load(1);
        steady(s);
        s.player.setKnownMovement(moving);
        s.player.setOnGround(onGround);
        s.fire(1);
        h.assertTrue(s.bullets.size() == 1, "the revolver fired " + s.bullets.size() + " bullets");
        EntityKineticBullet bullet = s.bullets.getFirst();
        s.bullets.clear();
        return bullet;
    }

    /**
     * A subsonic shot is told to be half as loud as an ordinary one (lib's {@link GunshotLoudness}), as TaCZ says it went off,
     * which is when apoc-raid hears it: each shot its own, three in one tick too. One who has fired nothing in a tick is
     * told 1, and so is the one who fired, the tick after.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aSubsonicShotIsHalfAsLoud(GameTestHelper h) {
        Shooter s = new Shooter(h, REVOLVER, 0, false), idle = new Shooter(h, REVOLVER, 0, false);
        s.carry(s.ammo(SUBSONIC, 1), s.ammo(null, 1), s.ammo(SUBSONIC, 1));
        s.load(3);
        List<Double> told = loudness(s, 3);
        h.assertTrue(told.equals(List.of(0.5, 1.0, 0.5)), "the shots were told as " + told);
        h.assertTrue(GunshotLoudness.get().of(s.player) == 0.5, "after the last, its shooter is told " + GunshotLoudness.get().of(s.player));
        h.assertTrue(GunshotLoudness.get().of(idle.player) == 1, "one who fired nothing is told " + GunshotLoudness.get().of(idle.player));
        h.runAfterDelay(1, () -> {
            h.assertTrue(GunshotLoudness.get().of(s.player) == 1, "the tick after, its shooter is told " + GunshotLoudness.get().of(s.player));
            s.leave();
        });
    }

    /**
     * TaCZ has other players hear a subsonic round's gunshot half as far (rounded down), as the trigger is pulled; an ordinary
     * one's as far as ever. A gun fed out of the inventory has not taken its round by then: it goes by the one it will take,
     * the first of its ammunition there (out of an ammo box, an ordinary one; an empty box is passed over), and in creative
     * mode, where it takes none, by none.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aSubsonicShotIsHeardHalfAsFarByOthers(GameTestHelper h) {
        Shooter s = new Shooter(h, REVOLVER, 0, false);
        int far = heard(s);
        s.carry(s.ammo(null, 1), s.ammo(SUBSONIC, 1));
        s.load(2);
        h.assertTrue(far > 1 && s.whole("sound_distance", far) == far / 2, "a subsonic round is heard " + s.whole("sound_distance", far) + " blocks off, of " + far);
        s.fire(1);
        h.assertTrue(s.whole("sound_distance", far) == far, "an ordinary one is heard " + s.whole("sound_distance", far) + " blocks off, of " + far);
        s.bullets.forEach(EntityKineticBullet::discard);
        Shooter minigun = new Shooter(h, "minigun", 0, false);
        int loud = heard(minigun);
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, minigun.data.getAmmoId());
        type.setAmmoCount(box, 0);
        minigun.carry(box, minigun.ammo(SUBSONIC, 1), minigun.ammo(null, 1));
        h.assertTrue(loud > 1 && minigun.whole("sound_distance", loud) == loud / 2, "out of the inventory, a subsonic round is heard " + minigun.whole("sound_distance", loud) + " blocks off, of " + loud);
        minigun.player.setGameMode(GameType.CREATIVE);
        h.assertTrue(minigun.whole("sound_distance", loud) == loud, "in creative mode, a subsonic round is heard " + minigun.whole("sound_distance", loud) + " blocks off, of " + loud);
        minigun.player.setGameMode(GameType.SURVIVAL);
        h.assertTrue(minigun.fire(1).equals(List.of("subsonic")), "the minigun fired something else");
        h.assertTrue(minigun.whole("sound_distance", loud) == loud, "the ordinary one after it is heard " + minigun.whole("sound_distance", loud) + " blocks off, of " + loud);
        // TaCZ made an empty box of it as it looked in it.
        type.setAmmoId(box, minigun.data.getAmmoId());
        type.setAmmoCount(box, 2);
        minigun.carry(box, minigun.ammo(SUBSONIC, 1));
        h.assertTrue(minigun.whole("sound_distance", loud) == loud, "out of an ammo box, a round is heard " + minigun.whole("sound_distance", loud) + " blocks off, of " + loud);
        minigun.leave();
    }

    /**
     * What was fired in a world is forgotten when its server stops: in the next one the ticks count from 0 again, and one who
     * has fired nothing there is told 1 whatever tick it is. (Stopped on a bus of its own: on the game's, TaCZ would forget its
     * gun packs, which the other tests need. That Loudness is put on the game's bus, where the server's stopping is told, as
     * apoc-guns loads is checked by what it says of itself.)
     */
    @SuppressWarnings("removal") // Bus.GAME: which bus a subscriber is put on
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aShotIsForgottenWithItsWorld(GameTestHelper h) {
        EventBusSubscriber on = Loudness.class.getAnnotation(EventBusSubscriber.class);
        h.assertTrue(on != null && on.modid().equals(ApocGuns.MODID) && on.bus() == EventBusSubscriber.Bus.GAME, "Loudness is not on the game's bus as apoc-guns loads: " + on);
        Shooter s = new Shooter(h, REVOLVER, 0, false);
        s.carry(s.ammo(SUBSONIC, 1));
        s.load(1);
        s.fire(1);
        h.assertTrue(GunshotLoudness.get().of(s.player) == 0.5, "the shot was told as " + GunshotLoudness.get().of(s.player));
        IEventBus bus = BusBuilder.builder().build();
        bus.register(Loudness.class);
        bus.post(new ServerStoppedEvent(h.getLevel().getServer()));
        h.assertTrue(GunshotLoudness.get().of(s.player) == 1, "the server stopped, at the same tick its shooter is told " + GunshotLoudness.get().of(s.player));
        s.leave();
    }

    /**
     * Every pellet of a shell is the round it is, and the shot is told as that from the first pellet on, as each comes into
     * the world, and as TaCZ says it went off; a gun fed out of the inventory is told what it took for each shot. (No shotgun
     * shell is pressed subsonic: the m870's is here only for its pellets.)
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void pelletsAndRoundsOutOfTheInventoryAreToldToo(GameTestHelper h) {
        Shooter shotgun = new Shooter(h, "m870", 0, false);
        shotgun.carry(shotgun.ammo(SUBSONIC, 1));
        shotgun.load(1);
        shotgun.bolt();
        // Each pellet as it comes into the world, after apoc-guns has had it (at NORMAL): its round, and how loud its shot is told.
        List<String> rounds = new ArrayList<>();
        List<Double> each = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> pellet = event -> {
            if (!(event.getEntity() instanceof EntityKineticBullet bullet) || bullet.getOwner() != shotgun.player) return;
            rounds.add(bullet.getPersistentData().getString("apoc_guns:round"));
            each.add(GunshotLoudness.get().of(shotgun.player));
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, false, EntityJoinLevelEvent.class, pellet);
        List<Double> told;
        try {
            told = loudness(shotgun, 1);
        } finally {
            NeoForge.EVENT_BUS.unregister(pellet);
        }
        int pellets = shotgun.bullets.size();
        h.assertTrue(pellets > 1 && rounds.size() == pellets && Set.copyOf(rounds).equals(Set.of(SUBSONIC.toString())), pellets + " pellets came as " + rounds);
        h.assertTrue(each.size() == pellets && Set.copyOf(each).equals(Set.of(0.5)), "as each came, the shot was told as " + each);
        h.assertTrue(told.equals(List.of(0.5)), "as TaCZ said it went off, it was told as " + told);
        shotgun.bullets.forEach(EntityKineticBullet::discard);
        Shooter minigun = new Shooter(h, "minigun", 0, false);
        minigun.carry(minigun.ammo(SUBSONIC, 1), minigun.ammo(null, 1));
        told = loudness(minigun, 2);
        h.assertTrue(told.equals(List.of(0.5, 1.0)), "out of the inventory, the shots were told as " + told);
        minigun.leave();
    }

    /**
     * A slug is one ball of all the shot, and flies faster. The pellets of an ordinary shell fly as fast as TaCZ shoots them;
     * those of a special one each as its round says.
     */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aSlugIsOneBall(GameTestHelper h) {
        Shooter s = new Shooter(h, "m870", 0, false);
        s.carry(s.ammo(SUBSONIC, 1), s.ammo(null, 1), s.ammo(ApocGuns.id("slug"), 1));
        s.load(3);
        s.bolt();
        steady(s);
        h.assertTrue(s.fire(1).equals(List.of("slug")), "a slug came as " + s.bullets.size());
        near(h, "a slug's speed", speed(s, s.bullets.getFirst()), 1.1F);
        s.bullets.forEach(EntityKineticBullet::discard);
        s.bullets.clear();
        s.bolt();
        int shot = s.fire(1).size();
        h.assertTrue(shot > 1, "shot came as " + shot);
        // Even aimed, the m870 throws each pellet up to 6.4% faster or slower.
        for (EntityKineticBullet pellet : s.bullets) near(h, "an ordinary pellet's speed", speed(s, pellet), 1, 0.07F);
        s.bullets.forEach(EntityKineticBullet::discard);
        s.bullets.clear();
        s.bolt();
        h.assertTrue(Set.copyOf(s.fire(1)).equals(Set.of("subsonic")), "a subsonic shell's pellets came as something else");
        for (EntityKineticBullet pellet : s.bullets) near(h, "a subsonic pellet's speed", speed(s, pellet), 0.65F, 0.07F * 0.65F);
        s.leave();
    }

    /** A core-breaker is a bullet to all, and the infected's side can tell it from one. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aCoreBreakerIsTold(GameTestHelper h) {
        TagKey<DamageType> bullets = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("tacz", "bullets"));
        TagKey<DamageType> core = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "strikes_core"));
        List<LivingIncomingDamageEvent> hits = hits(h, bullet(h, "taurus500", "core_breaker"));
        h.assertTrue(hits.size() == 2 && hits.stream().allMatch(hit -> hit.getSource().is(bullets) && hit.getSource().is(core)), "it hit as " + hits.stream().map(hit -> hit.getSource().getMsgId()).toList());
        h.assertTrue(!hits.get(0).getSource().is(DamageTypeTags.BYPASSES_ARMOR) && hits.get(1).getSource().is(DamageTypeTags.BYPASSES_ARMOR), "armour is no matter to it");
        h.assertTrue(hits(h, bullet(h, "taurus500", "armor_piercing")).stream().noneMatch(hit -> hit.getSource().is(core)), "others strike the core too");
        h.succeed();
    }

    // --- the data

    /** What the rounds say they change is something TaCZ asks for, and the ammunition they name is there. */
    @GameTest(template = "gametest/empty")
    public static void theDataIsOfThingsThereAre(GameTestHelper h) {
        Set<String> known = new TreeSet<>(GunProperties.all().keySet());
        known.addAll(OURS);
        for (Field field : GunProperties.RuntimeOnly.class.getFields()) {
            try {
                if (Modifier.isStatic(field.getModifiers())) known.add((String) field.get(null));
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        }
        h.assertTrue(RoundTypes.all().size() == 8, "there are " + RoundTypes.all().keySet());
        RoundTypes.all().forEach((id, type) -> {
            Set<String> changed = new TreeSet<>(type.changes().keySet());
            type.perAmmo().values().forEach(changes -> changed.addAll(changes.keySet()));
            changed.removeAll(known);
            h.assertTrue(changed.isEmpty(), id + " changes what there is not: " + changed);
            for (ResourceLocation ammo : type.ammo()) h.assertTrue(TimelessAPI.getCommonAmmoIndex(ammo).isPresent(), id + " is of " + ammo);
            for (ResourceLocation ammo : type.perAmmo().keySet()) h.assertTrue(TimelessAPI.getCommonAmmoIndex(ammo).isPresent(), id + " is of " + ammo);
            h.assertTrue(!Loads.allOf(id).isEmpty(), id + " is made in nothing");
        });
        h.succeed();
    }

    /**
     * TaCZ's ammunition attachments are gone out of its gun pack, so they cannot be made, found or put on a gun; its others
     * are not. With the packs in the order a world has them in: a GameTest server has them in another.
     */
    @GameTest(template = "gametest/empty")
    public static void theAmmunitionAttachmentsAreGone(GameTestHelper h) {
        PackRepository packs = ServerPacksSource.createPackRepository(h.getLevel().getServer().getWorldPath(LevelResource.DATAPACK_DIR), new DirectoryValidator(path -> true));
        MinecraftServer.configurePackRepository(packs, WorldDataConfiguration.DEFAULT, false, false);
        try (MultiPackResourceManager data = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected())) {
            for (String where : List.of("index/attachments", "recipe/attachments")) {
                Set<String> there = data.listResources(where, id -> id.getNamespace().equals("tacz")).keySet().stream().map(ResourceLocation::getPath).collect(Collectors.toCollection(TreeSet::new));
                h.assertTrue(there.size() > 40 && there.stream().noneMatch(path -> path.contains("ammo_mod")), "there are " + there);
            }
            // Nor is any ammunition made at its tables, nor the one for that; the others are as they were.
            Set<String> recipes = data.listResources("recipe", id -> id.getNamespace().equals("tacz")).keySet().stream().map(ResourceLocation::getPath).collect(Collectors.toCollection(TreeSet::new));
            h.assertTrue(recipes.stream().noneMatch(path -> path.startsWith("recipe/ammo/")) && !recipes.contains("recipe/ammo_workbench.json") && recipes.contains("recipe/attachment_workbench.json")
                    && recipes.contains("recipe/gun/ak47.json"), "there are " + recipes);
        }
        h.succeed();
    }

    /** What ammunition is worth has to be said of every calibre: there is no recipe left to tell it by. */
    @GameTest(template = "gametest/empty")
    public static void everyCalibreHasAPrice(GameTestHelper h) {
        Set<String> priced = new TreeSet<>();
        try (Reader in = h.getLevel().getServer().getResourceManager().openAsReader(ApocGuns.id("apoc_trade/value/ammo.json"))) {
            for (JsonElement special : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("special")) {
                h.assertTrue(special.getAsJsonObject().get("value").getAsDouble() > 0, "for nothing: " + special);
                priced.add(special.getAsJsonObject().getAsJsonObject("item").getAsJsonObject("predicates").getAsJsonObject("minecraft:custom_data").get("AmmoId").getAsString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Set<String> all = TimelessAPI.getAllCommonAmmoIndex().stream().map(ammo -> ammo.getKey().toString()).filter(id -> id.startsWith("tacz:")).collect(Collectors.toCollection(TreeSet::new));
        h.assertTrue(priced.equals(all), "priced are " + priced + ", and there are " + all);
        h.succeed();
    }

    // --- helpers

    /** Round, count, round, count… ; null for ordinary ones. */
    static Rounds rounds(Object... what) {
        Rounds rounds = Rounds.NONE;
        for (int i = 0; i < what.length; i += 2) rounds = rounds.then(Rounds.of(Round.of((ResourceLocation) what[i]), (int) what[i + 1]));
        return rounds;
    }

    private static void near(GameTestHelper h, String what, float is, float should) {
        near(h, what, is, should, 0.01F);
    }

    /** {@code is} is {@code should}, give or take {@code within} (that much of it, if it is over 1). */
    private static void near(GameTestHelper h, String what, float is, float should, float within) {
        h.assertTrue(Math.abs(is - should) < within * Math.max(1, Math.abs(should)), what + " is " + is + ", not " + should);
    }

    /** {@code s} aims, standing: its gun throws a bullet as little off its line as it can. */
    private static void steady(Shooter s) {
        s.player.setOnGround(true);
        ModSyncedEntityData.AIMING_PROGRESS_KEY.setValue(s.player, 1F);
    }

    /** How fast {@code s}'s gun shoots an ordinary bullet, in blocks a tick: what TaCZ makes of the gun's speed. */
    private static double ordinarySpeed(Shooter s) {
        float speed = IGunOperator.fromLivingEntity(s.player).getCacheProperty().getCache(GunProperties.AMMO_SPEED);
        return speed * AmmoConfig.GLOBAL_BULLET_SPEED_MODIFIER.get() / 20;
    }

    /** How fast {@code bullet} flies, as a share of an ordinary one out of {@code s}'s gun; {@code s} stands still. */
    private static float speed(Shooter s, EntityKineticBullet bullet) {
        return (float) (bullet.getDeltaMovement().length() / ordinarySpeed(s));
    }

    /** How far other players hear {@code s}'s gun, in blocks, as TaCZ keeps it for its sounds. */
    private static int heard(Shooter s) {
        Pair<Integer, Boolean> silence = IGunOperator.fromLivingEntity(s.player).getCacheProperty().getCache(GunProperties.SILENCE);
        return silence.left();
    }

    /** {@code bullet} flies by {@code should} a tick, give or take how little off its line an aimed revolver throws it. */
    private static void flies(GameTestHelper h, String what, EntityKineticBullet bullet, Vec3 should) {
        bullet.discard();
        h.assertTrue(bullet.getDeltaMovement().distanceTo(should) < 0.05, what + ", a subsonic bullet flies by " + bullet.getDeltaMovement() + " a tick, not " + should);
    }

    /** A bullet of {@code round}, just fired, and nobody in the way yet. */
    private static EntityKineticBullet bullet(GameTestHelper h, String gun, String round) {
        Shooter s = new Shooter(h, gun, 0, false);
        s.carry(s.ammo(round == null ? null : ApocGuns.id(round), 1));
        s.load(1);
        s.fire(1);
        EntityKineticBullet bullet = s.bullets.getFirst();
        s.bullets.clear();
        return bullet;
    }

    /** Fires {@code shots}, one by one, and returns how loud each was told to be as TaCZ said it went off, as apoc-raid asks. */
    private static List<Double> loudness(Shooter s, int shots) {
        List<Double> told = new ArrayList<>();
        Consumer<GunFirePostEvent> hear = event -> {
            if (event.getLogicalSide().isServer() && event.getShooter() == s.player) told.add(GunshotLoudness.get().of(event.getShooter()));
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, GunFirePostEvent.class, hear);
        try {
            for (int i = 0; i < shots; i++) s.fire(1);
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
        }
        return told;
    }

    /** How much {@code bullet} hurts it, in all. */
    static float hurt(GameTestHelper h, EntityKineticBullet bullet) {
        return (float) hits(h, bullet).stream().mapToDouble(LivingIncomingDamageEvent::getOriginalAmount).sum();
    }

    /** What {@code bullet} does to a husk put in its way. */
    private static List<LivingIncomingDamageEvent> hits(GameTestHelper h, EntityKineticBullet bullet) {
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); // each hit comes in two, and neither is to be its last
        husk.setHealth(1000);
        Vec3 ahead = bullet.position().add(bullet.getDeltaMovement().normalize().scale(1.5));
        husk.moveTo(ahead.x, ahead.y - 1, ahead.z);
        List<LivingIncomingDamageEvent> hits = new ArrayList<>();
        Consumer<LivingIncomingDamageEvent> hear = event -> {
            if (event.getEntity() == husk) hits.add(event);
        };
        NeoForge.EVENT_BUS.addListener(hear);
        try {
            bullet.tick();
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
            husk.discard();
            bullet.discard();
        }
        h.assertTrue(!hits.isEmpty(), "the bullet missed");
        return hits;
    }

    private static Object get(EntityKineticBullet bullet, String field) {
        try {
            Field f = EntityKineticBullet.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(bullet);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
