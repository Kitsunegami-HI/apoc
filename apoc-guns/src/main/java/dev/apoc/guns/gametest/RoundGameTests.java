package dev.apoc.guns.gametest;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.sync.ModSyncedEntityData;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import com.tacz.guns.item.ModernKineticGunScriptAPI;
import com.tacz.guns.resource.modifier.AttachmentPropertyManager;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.validation.DirectoryValidator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * TaCZ's own guns with special rounds, loaded, fired and unloaded the way it does it. They are in the hands of fake
 * players: one that logs in to a GameTest does not get past TaCZ.
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class RoundGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point");
    /** What TaCZ asks for that has no property of its own, and what this mod does. */
    private static final Set<String> OURS = Set.of("aim_inaccuracy", "recoil", "damage");

    private RoundGameTests() {}

    // --- which rounds are in it

    /** What is loaded last is fired first, under the one in the chamber; and what is fired is what was loaded. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void whatIsLoadedLastIsFiredFirst(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 3, true);
        s.carry(s.ammo(HP, 2), s.ammo(AP, 3));
        s.load(5);
        h.assertTrue(s.loaded().equals(rounds(null, 1, AP, 3, HP, 2, null, 3)), "loaded: " + s.loaded());
        h.assertTrue(s.carried().isEmpty(), "it carries yet " + s.carried());
        List<String> fired = new ArrayList<>();
        for (int i = 0; i < 9; i++) fired.add(s.fire(1).getFirst());
        h.assertTrue(fired.equals(List.of("", "armor_piercing", "armor_piercing", "armor_piercing", "hollow_point", "hollow_point", "", "", "")), "fired: " + fired);
        h.assertTrue(!s.gun.has(ApocGuns.LOADED), "empty, it has yet " + s.gun.get(ApocGuns.LOADED));
        s.leave();
    }

    /** What goes in one after another in the same tick is told apart all the same. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void loadedOneAfterAnother(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 1, true);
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
        Shooter s = new Shooter(h, "glock_17", 3, true);
        s.carry(s.ammo(null, 5));
        s.load(2);
        h.assertTrue(!s.gun.has(ApocGuns.LOADED) && s.count() == 5, "ordinary rounds made it " + s.gun.get(ApocGuns.LOADED) + ", of " + s.count());
        h.assertTrue(s.fire(1).equals(List.of("")), "it fired something else");
        s.carry(s.ammo(AP, 2));
        s.load(2);
        s.carry(s.ammo(null, 4));
        s.load(4);
        h.assertTrue(s.loaded().equals(rounds(null, 5, AP, 2, null, 4)), "loaded: " + s.loaded());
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
        Shooter s = new Shooter(h, "glock_17", 0, false);
        s.carry(s.ammo(HP, 2), s.ammo(null, 3), s.ammo(AP, 4));
        s.load(9);
        s.bolt();
        h.assertTrue(s.loaded().equals(rounds(AP, 4, null, 3, HP, 2)), "loaded: " + s.loaded());
        int out = s.item.unloadAmmo(s.gun, s.player, false, 4);
        h.assertTrue(out == 4 && s.carried().equals(Map.of("armor_piercing", 3, "", 1)), "four came out as " + out + ": " + s.carried());
        h.assertTrue(s.loaded().equals(rounds(AP, 1, null, 2, HP, 2)) && s.count() == 4, "left: " + s.loaded() + ", and " + s.count() + " in the magazine");
        out = s.item.unloadAmmo(s.gun, s.player, true, -1);
        h.assertTrue(out == 5 && s.carried().equals(Map.of("armor_piercing", 4, "", 3, "hollow_point", 2)), "the rest came out as " + out + ": " + s.carried());
        h.assertTrue(!s.gun.has(ApocGuns.LOADED) && s.count() == 0, "there are left " + s.loaded());
        s.leave();
    }

    /** With another magazine on it the rounds in the old one come back, and the one in the chamber stays. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void anotherMagazineGivesThemBack(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 0, false);
        s.carry(s.ammo(null, 2), s.ammo(AP, 4));
        s.load(6);
        s.bolt();
        s.item.dropAllAmmo(s.player, s.gun);
        h.assertTrue(s.carried().equals(Map.of("armor_piercing", 3, "", 2)), "back came " + s.carried());
        h.assertTrue(s.loaded().equals(rounds(AP, 1)) && s.count() == 0, "left: " + s.loaded());
        s.leave();
    }

    /** One that fires straight out of the inventory fires what is in there. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void oneFedOutOfTheInventoryFiresWhatIsThere(GameTestHelper h) {
        Shooter s = new Shooter(h, "minigun", 0, false);
        s.carry(s.ammo(AP, 1), s.ammo(null, 1));
        h.assertTrue(s.fire(1).equals(List.of("armor_piercing")) && s.fire(1).equals(List.of("")), "it fired something else");
        s.leave();
    }

    /** A reload broken off does not leave its rounds for the next. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aReloadBrokenOffIsForgotten(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 2, true);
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
        EntityKineticBullet plain = bullet(h, "hk_g3", null), ap = bullet(h, "hk_g3", "armor_piercing"), hp = bullet(h, "hk_g3", "hollow_point");
        EntityKineticBullet fire = bullet(h, "hk_g3", "incendiary"), boom = bullet(h, "hk_g3", "explosive"), hot = bullet(h, "hk_g3", "overpressure");
        h.assertTrue((int) get(plain, "pierce") == 2 && (int) get(ap, "pierce") == 3 && (int) get(hp, "pierce") == 1, "pierce: " + get(plain, "pierce") + ", " + get(ap, "pierce") + ", " + get(hp, "pierce"));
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
        float plain = hurt(h, bullet(h, "hk_g3", null));
        near(h, "hollow-point", hurt(h, bullet(h, "hk_g3", "hollow_point")), plain * 1.3F);
        near(h, "overpressure", hurt(h, bullet(h, "hk_g3", "overpressure")), plain * 1.5F);

        Shooter s = new Shooter(h, "hk_g3", 0, false);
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

    /** What the bullet does not tell: how fast it goes, and how straight, aimed or not. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void theyFlyAsTheySay(GameTestHelper h) {
        Shooter s = new Shooter(h, "hk_g3", 0, false);
        near(h, "an empty gun's speed", s.value("ammo_speed", 100F), 100);
        s.carry(s.ammo(null, 1), s.ammo(AP, 1));
        s.load(2);
        near(h, "speed", s.value("ammo_speed", 100F), 110);
        s.fire(1);
        near(h, "the next one's speed", s.value("ammo_speed", 100F), 100);
        s.carry(s.ammo(ApocGuns.id("explosive"), 1));
        s.load(1);
        near(h, "spread", s.value("inaccuracy", 2F), 2);
        s.player.setOnGround(true);
        ModSyncedEntityData.AIMING_PROGRESS_KEY.setValue(s.player, 1F);
        near(h, "spread when aiming", s.value("inaccuracy", 2F), 0.5F);
        s.leave();
    }

    /** A slug is one ball of all the shot. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aSlugIsOneBall(GameTestHelper h) {
        Shooter s = new Shooter(h, "m870", 0, false);
        s.carry(s.ammo(null, 1), s.ammo(ApocGuns.id("slug"), 1));
        s.load(2);
        s.bolt();
        h.assertTrue(s.fire(1).equals(List.of("slug")), "a slug came as " + s.bullets.size());
        s.bolt();
        int shot = s.fire(1).size();
        h.assertTrue(shot > 1, "shot came as " + shot);
        s.leave();
    }

    /** A core-breaker is a bullet to all, and the infected's side can tell it from one. */
    @GameTest(template = "gametest/empty", batch = "rounds")
    public static void aCoreBreakerIsTold(GameTestHelper h) {
        TagKey<DamageType> bullets = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("tacz", "bullets"));
        TagKey<DamageType> core = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "strikes_core"));
        List<LivingIncomingDamageEvent> hits = hits(h, bullet(h, "hk_g3", "core_breaker"));
        h.assertTrue(hits.size() == 2 && hits.stream().allMatch(hit -> hit.getSource().is(bullets) && hit.getSource().is(core)), "it hit as " + hits.stream().map(hit -> hit.getSource().getMsgId()).toList());
        h.assertTrue(!hits.get(0).getSource().is(DamageTypeTags.BYPASSES_ARMOR) && hits.get(1).getSource().is(DamageTypeTags.BYPASSES_ARMOR), "armour is no matter to it");
        h.assertTrue(hits(h, bullet(h, "hk_g3", "armor_piercing")).stream().noneMatch(hit -> hit.getSource().is(core)), "others strike the core too");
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
        h.assertTrue(RoundTypes.all().size() == 7, "there are " + RoundTypes.all().keySet());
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
        }
        h.succeed();
    }

    // --- helpers

    /** Round, count, round, count… ; null for ordinary ones. */
    private static Rounds rounds(Object... what) {
        Rounds rounds = Rounds.NONE;
        for (int i = 0; i < what.length; i += 2) rounds = rounds.then(Rounds.of(Optional.ofNullable((ResourceLocation) what[i]), (int) what[i + 1]));
        return rounds;
    }

    private static void near(GameTestHelper h, String what, float is, float should) {
        h.assertTrue(Math.abs(is - should) < 0.01 * Math.max(1, Math.abs(should)), what + " is " + is + ", not " + should);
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

    private static float hurt(GameTestHelper h, EntityKineticBullet bullet) {
        return (float) hits(h, bullet).stream().mapToDouble(LivingIncomingDamageEvent::getOriginalAmount).sum();
    }

    /** What {@code bullet} does to a husk put in its way. */
    private static List<LivingIncomingDamageEvent> hits(GameTestHelper h, EntityKineticBullet bullet) {
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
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

    /** Someone with a gun, and TaCZ's hand on it. */
    private static final class Shooter {
        final GameTestHelper h;
        final FakePlayer player;
        final ItemStack gun;
        final AbstractGunItem item;
        final GunData data;
        final ModernKineticGunScriptAPI api = new ModernKineticGunScriptAPI();
        final List<EntityKineticBullet> bullets = new ArrayList<>();

        Shooter(GameTestHelper h, String id, int rounds, boolean chambered) {
            this.h = h;
            player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "shooter"));
            player.setGameMode(GameType.SURVIVAL);
            Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
            player.moveTo(at.x, at.y, at.z, 0, 0);
            gun = GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", id)).setAmmoCount(rounds).setAmmoInBarrel(chambered).build(h.getLevel().registryAccess());
            item = (AbstractGunItem) gun.getItem();
            data = TimelessAPI.getCommonGunIndex(item.getGunId(gun)).orElseThrow().getGunData();
            item.setFireMode(gun, data.getFireModeSet().getFirst());
            player.setItemInHand(InteractionHand.MAIN_HAND, gun);
            IGunOperator.fromLivingEntity(player).initialData();
            AttachmentPropertyManager.postChangeEvent(player, gun);
            api.setItemStack(gun);
            api.setShooter(player);
            api.setDataHolder(IGunOperator.fromLivingEntity(player).getDataHolder());
        }

        /** {@code count} of this gun's ammunition: of a special round, or ordinary. */
        ItemStack ammo(ResourceLocation round, int count) {
            return round == null ? AmmoItemBuilder.create().setId(data.getAmmoId()).setCount(count).build() : Loads.ammunition(data.getAmmoId(), round, count);
        }

        void carry(ItemStack... stacks) {
            for (int i = 0; i < stacks.length; i++) player.getInventory().setItem(9 + i, stacks[i]);
        }

        /** The ammunition it carries, by its round. */
        Map<String, Integer> carried() {
            Map<String, Integer> carried = new TreeMap<>();
            for (ItemStack stack : player.getInventory().items) {
                if (!(stack.getItem() instanceof IAmmo ammo)) continue;
                h.assertTrue(ammo.isAmmoOfGun(gun, stack), "it carries " + stack);
                ResourceLocation round = stack.get(ApocGuns.ROUND);
                carried.merge(round == null ? "" : round.getPath(), stack.getCount(), Integer::sum);
            }
            return carried;
        }

        /** {@code count} rounds into the magazine, as a gun's script does it. */
        void load(int count) {
            api.putAmmoInMagazine(api.consumeAmmoFromPlayer(count));
            Loads.settle(gun);
        }

        /** The one on top of the magazine into the chamber. */
        void bolt() {
            h.assertTrue(api.removeAmmoFromMagazine(1) == 1, "there is nothing to chamber");
            api.setAmmoInBarrel(true);
            Loads.settle(gun);
        }

        /** Fires, and returns which round each of the bullets is. */
        List<String> fire(int shots) {
            Set<EntityKineticBullet> before = Set.copyOf(all());
            for (int i = 0; i < shots; i++) api.shootOnce(true);
            List<EntityKineticBullet> now = all().stream().filter(b -> !before.contains(b)).toList();
            bullets.addAll(now);
            return now.stream().map(b -> b.getPersistentData().getString("apoc_guns:round").replace("apoc_guns:", "")).toList();
        }

        private List<EntityKineticBullet> all() {
            return h.getLevel().getEntitiesOfClass(EntityKineticBullet.class, AABB.ofSize(player.position(), 8, 8, 8), b -> b.getOwner() == player);
        }

        /** What the gun makes of {@code value}, its {@code what}, as it is about to fire. */
        float value(String what, float value) {
            return item.modifyProperty(IGunOperator.fromLivingEntity(player).getDataHolder(), gun, player, what, Float.class, value);
        }

        Rounds loaded() {
            return gun.getOrDefault(ApocGuns.LOADED, Rounds.NONE);
        }

        int count() {
            return item.getCurrentAmmoCount(gun);
        }

        void leave() {
            bullets.forEach(b -> b.discard());
            h.succeed();
        }
    }
}
