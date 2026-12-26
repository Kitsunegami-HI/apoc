package dev.apoc.guns.gametest;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.init.ModDamageTypes;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.ArmourKitItem;
import dev.apoc.guns.armour.Armours;
import dev.apoc.guns.armour.Ballistics;
import dev.apoc.guns.armour.Pattern;
import dev.apoc.guns.armour.Penetrations;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.severing.Severings;
import dev.apoc.guns.wear.Repairs;
import dev.apoc.guns.wear.Wear;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.tag.ApocTags;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Armour against bullets (design doc, guns, M3.5 plan). A husk in each, shot from a step away where a body part is: what
 * it loses, of what kind of damage, and how its armour wears. The cases are those where the chance is 0 or 1.
 */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class ArmourGameTests {
    private static final String NINE = "glock_17", RIFLE = "m4a1", MP7 = "hk_mp7a1";
    /** Heights on the body, as shares of it: in the chest's band and the head's. */
    private static final double CHEST = 0.65, HEAD = 0.85;
    /** Out to the side, on an arm: past 0.225 of the middle, in the box's 0.3. */
    private static final double ARM = 0.27;

    private ArmourGameTests() {}

    /** What one bullet did, and what each blow it came as is worth against a limb. */
    private record Hit(float lost, Set<ResourceLocation> kinds, Set<Float> severing) {
        boolean only(ResourceLocation kind) {
            return kinds.equals(Set.of(kind));
        }

        /** It came as TaCZ's bullets, as it does with no armour in the way. */
        boolean bullet() {
            return !kinds.isEmpty() && kinds.stream().allMatch(kind -> kind.getNamespace().equals("tacz") && kind.getPath().startsWith("bullet"));
        }
    }

    private static ItemStack piece(int index) {
        return new ItemStack(ApocGuns.ARMOUR.get(index).get());
    }

    private static ItemStack piece(String id) {
        return new ItemStack(ApocGuns.ARMOUR.stream()
                .map(h -> h.get())
                .filter(item -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath().equals(id))
                .findFirst()
                .orElseThrow());
    }

    /** A bullet of {@code gun}'s, just fired, into a husk wearing {@code worn}, a step ahead, {@code height} up it and {@code side} to its right. */
    private static Hit shoot(GameTestHelper h, String gun, double height, double side, Map<EquipmentSlot, ItemStack> worn) {
        return shoot(h, gun, height, side, worn, EntityType.HUSK, false);
    }

    /** As above, into one of {@code type}; one whose every hit is {@code refused}, too. */
    private static Hit shoot(GameTestHelper h, String gun, double height, double side, Map<EquipmentSlot, ItemStack> worn, EntityType<? extends Mob> type, boolean refused) {
        Shooter s = new Shooter(h, gun, 0, true);
        s.fire(1);
        EntityKineticBullet bullet = s.bullets.getFirst();
        s.bullets.clear();
        Mob husk = h.spawnWithNoFreeWill(type, new BlockPos(1, 1, 1));
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); // each hit comes in two, and neither is to be its last
        husk.setHealth(1000);
        worn.forEach(husk::setItemSlot);
        husk.tick(); // its armour value catches up with what it wears on its next tick
        if (husk.getOffhandItem().is(Items.SHIELD)) { // raised: a shield blocks after it has been up a quarter of a second
            husk.startUsingItem(InteractionHand.OFF_HAND);
            for (int i = 0; i < 6; i++) husk.tick();
        }
        Vec3 along = bullet.getDeltaMovement().normalize();
        // It faces the shooter: its right hand is to the shooter's left.
        float yaw = (float) (Mth.atan2(along.x, -along.z) * Mth.RAD_TO_DEG);
        Vec3 right = new Vec3(-Mth.cos(yaw * Mth.DEG_TO_RAD), 0, -Mth.sin(yaw * Mth.DEG_TO_RAD));
        Vec3 at = bullet.position().add(along.scale(1.5)).subtract(right.scale(side)).subtract(0, height * husk.getBbHeight(), 0);
        husk.moveTo(at.x, at.y, at.z, yaw, 0);
        husk.setYBodyRot(yaw);
        husk.yBodyRotO = yaw;
        husk.setYHeadRot(yaw);
        Set<ResourceLocation> kinds = new HashSet<>();
        Set<Float> severing = new HashSet<>();
        Consumer<LivingIncomingDamageEvent> hear = event -> {
            if (event.getEntity() != husk) return;
            kinds.add(event.getSource().typeHolder().unwrapKey().orElseThrow().location());
            severing.add(Severing.of(event.getSource()));
            if (refused) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, hear);
        try {
            bullet.tick();
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
            bullet.discard();
        }
        float lost = 1000 - husk.getHealth();
        husk.discard(); // or the next shot here strikes this one
        h.assertTrue(!kinds.isEmpty(), "the bullet missed");
        return new Hit(lost, kinds, severing);
    }

    private static Map<EquipmentSlot, ItemStack> wearing(EquipmentSlot slot, ItemStack stack) {
        Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
        worn.put(slot, stack);
        return worn;
    }

    private static final Map<EquipmentSlot, ItemStack> BARE = Map.of();

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-3, what + " " + is + ", not " + should);
    }

    private static void done(GameTestHelper h, Hit... hits) {
        h.succeed();
    }

    // --- stopped and through

    /** A 9 mm bullet on a plate carrier's chest (class 4 against 15) is stopped: only its blunt share hurts, as a blow; the plate wears by the whole bullet. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void stoppedIsABlow(GameTestHelper h) {
        Hit bare = shoot(h, NINE, CHEST, 0, BARE);
        ItemStack carrier = piece("plate_carrier");
        Hit hit = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, carrier));
        h.assertTrue(bare.bullet(), "bare, it took " + bare.kinds());
        h.assertTrue(hit.only(Ballistics.BLUNT.location()), "in a plate carrier, it took " + hit.kinds());
        near(h, "it lost", hit.lost(), bare.lost() * 0.25);
        near(h, "the plate has left", Wears.of(carrier).left(), 1 - bare.lost() / 130.0);
        done(h, bare, hit);
    }

    /** A 5.56 bullet on a soft vest (class 2 against 35) gets through and does all its damage; the vest wears by half of it. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void throughDoesAll(GameTestHelper h) {
        Hit bare = shoot(h, RIFLE, CHEST, 0, BARE);
        ItemStack vest = piece("soft_vest");
        Hit hit = shoot(h, RIFLE, CHEST, 0, wearing(EquipmentSlot.CHEST, vest));
        h.assertTrue(hit.bullet(), "it took " + hit.kinds());
        near(h, "it lost", hit.lost(), bare.lost());
        near(h, "the vest has left", Wears.of(vest).left(), 1 - 0.5 * bare.lost() / 80.0);
        done(h, bare, hit);
    }

    /** Body armour covers the chest and the abdomen, not the arms. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void notTheArms(GameTestHelper h) {
        Hit bare = shoot(h, NINE, CHEST, ARM, BARE);
        ItemStack carrier = piece("plate_carrier");
        Hit hit = shoot(h, NINE, CHEST, ARM, wearing(EquipmentSlot.CHEST, carrier));
        h.assertTrue(hit.bullet(), "it took " + hit.kinds());
        near(h, "it lost", hit.lost(), bare.lost());
        h.assertTrue(!carrier.has(ApocGuns.WEAR), "the plate wore");
        Hit abdomen = shoot(h, NINE, 0.45, 0, wearing(EquipmentSlot.CHEST, carrier));
        h.assertTrue(abdomen.only(Ballistics.BLUNT.location()), "on the abdomen it took " + abdomen.kinds());
        done(h, bare, hit, abdomen);
    }

    /** A helmet covers the head and only the head; stopped, a shot to the head is a blow like any other. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void helmetsCoverTheHead(GameTestHelper h) {
        Hit body = shoot(h, NINE, CHEST, 0, BARE);
        ItemStack helmet = piece("combat_helmet");
        Hit head = shoot(h, NINE, HEAD, 0, wearing(EquipmentSlot.HEAD, helmet));
        h.assertTrue(head.only(Ballistics.BLUNT.location()), "on the head it took " + head.kinds());
        near(h, "it lost", head.lost(), body.lost() * 0.3);
        Hit chest = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.HEAD, piece("combat_helmet")));
        h.assertTrue(chest.bullet(), "on the chest it took " + chest.kinds());
        near(h, "on the chest it lost", chest.lost(), body.lost());
        done(h, body, head, chest);
    }

    /** Class 5 titanium helmets (Altyn) stop 5.56 rifle headshots cleanly with minimal blunt trauma and no headshot multiplier. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void heavyHelmetsStopRifleHeadshots(GameTestHelper h) {
        Hit rifleChest = shoot(h, RIFLE, CHEST, 0, BARE);
        ItemStack altyn = piece("altyn_helmet");
        Hit head = shoot(h, RIFLE, HEAD, 0, wearing(EquipmentSlot.HEAD, altyn));
        h.assertTrue(head.only(Ballistics.BLUNT.location()), "on the head Altyn took " + head.kinds());
        near(h, "Altyn blunt", head.lost(), rifleChest.lost() * 0.15);
        h.assertTrue(altyn.has(ApocGuns.WEAR), "Altyn did not wear on stopped rifle headshot");
        done(h, rifleChest, head);
    }

    /** Worn through, it does nothing against bullets. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void wornThroughIsNothing(GameTestHelper h) {
        Hit bare = shoot(h, NINE, CHEST, 0, BARE);
        ItemStack carrier = piece("plate_carrier");
        carrier.set(ApocGuns.WEAR, new Wear(0, 1));
        Hit hit = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, carrier));
        h.assertTrue(hit.bullet(), "it took " + hit.kinds());
        near(h, "it lost", hit.lost(), bare.lost());
        done(h, bare, hit);
    }

    /**
     * Vanilla armour is class 1 against bullets, over what medical has it cover (a chestplate the arms too), and its armour
     * value takes nothing off them: a 5.56 bullet through a diamond chestplate does all its damage.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void vanillaIsClassOne(GameTestHelper h) {
        Hit bare = shoot(h, RIFLE, CHEST, 0, BARE);
        ItemStack diamond = new ItemStack(Items.DIAMOND_CHESTPLATE);
        Hit hit = shoot(h, RIFLE, CHEST, 0, wearing(EquipmentSlot.CHEST, diamond));
        near(h, "through diamond it lost", hit.lost(), bare.lost());
        // Through, it wears as vanilla wears armour by the hit: a player's would, a mob's does not.
        h.assertTrue(diamond.getDamageValue() == 0, "a husk's wore by " + diamond.getDamageValue());
        Optional<Armours.Protection> plain = Armours.worn(diamond, EquipmentSlot.CHEST);
        h.assertTrue(plain.isPresent() && plain.get().level() == 1, "a diamond chestplate is " + plain);
        h.assertTrue(plain.get().covers(EquipmentSlot.CHEST).contains(dev.apoc.lib.body.BodyPart.LEFT_ARM), "it does not cover the arms");
        h.assertTrue(Armours.worn(new ItemStack(Items.STICK), EquipmentSlot.CHEST).isEmpty(), "a stick is armour");
        done(h, bare, hit);
    }

    /**
     * A raised shield blocks what it blocked before, the part of a bullet that is not armour-piercing; what gets past it
     * still meets the armour. An MP7's 4.6 (65% armour-piercing) against a plate carrier behind a shield: the shield takes
     * its part, the plate stops the rest and lets a quarter of that through, as a blow.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void theShieldFirst(GameTestHelper h) {
        Map<EquipmentSlot, ItemStack> shield = wearing(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        Hit past = shoot(h, MP7, CHEST, 0, shield, EntityType.HUSK, false);
        Map<EquipmentSlot, ItemStack> both = wearing(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        ItemStack carrier = piece("plate_carrier");
        both.put(EquipmentSlot.CHEST, carrier);
        Hit hit = shoot(h, MP7, CHEST, 0, both, EntityType.HUSK, false);
        h.assertTrue(past.lost() > 0 && past.bullet(), "past the shield alone it lost " + past.lost() + " to " + past.kinds());
        h.assertTrue(hit.kinds().contains(Ballistics.BLUNT.location()), "past the shield the plate did nothing: " + hit.kinds());
        near(h, "past the shield and the plate it lost", hit.lost(), past.lost() * 0.25);
        h.assertTrue(carrier.has(ApocGuns.WEAR), "the plate did not wear");
        h.succeed();
    }

    /** A hit that is refused (no PvP, say) wears no armour, and does not ring. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void aRefusedHitWearsNothing(GameTestHelper h) {
        ItemStack carrier = piece("plate_carrier");
        Hit hit = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, carrier), EntityType.HUSK, true);
        h.assertTrue(hit.lost() == 0 && hit.only(Ballistics.BLUNT.location()), "it lost " + hit.lost() + " to " + hit.kinds());
        h.assertTrue(!carrier.has(ApocGuns.WEAR), "the plate wore");
        h.succeed();
    }

    /** What TaCZ hits as something else than a bullet (an enderman, by magic, which it does not dodge) armour has nothing to do with. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void notABulletToIt(GameTestHelper h) {
        ItemStack carrier = piece("plate_carrier");
        Hit hit = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, carrier), EntityType.ENDERMAN, false);
        h.assertTrue(!hit.kinds().contains(Ballistics.BLUNT.location()) && hit.lost() > 0, "it lost " + hit.lost() + " to " + hit.kinds());
        h.assertTrue(!carrier.has(ApocGuns.WEAR), "the plate wore");
        h.succeed();
    }

    /**
     * Of what covers a part, the best as it is now: worn-through leggings (class 5 here, in test data) leave the boots
     * (class 4) to stop it. A piece at its last point is worn through.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void theBestThatIsLeft(GameTestHelper h) {
        ItemStack leggings = new ItemStack(Items.DIAMOND_LEGGINGS), boots = new ItemStack(Items.IRON_BOOTS);
        leggings.setDamageValue(leggings.getMaxDamage() - 1);
        near(h, "at its last point it has left", Armours.left(leggings), 0);
        Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
        worn.put(EquipmentSlot.LEGS, leggings);
        worn.put(EquipmentSlot.FEET, boots);
        Hit hit = shoot(h, NINE, 0.2, 0.1, worn, EntityType.HUSK, false);
        h.assertTrue(hit.only(Ballistics.BLUNT.location()), "on the leg it took " + hit.kinds());
        h.assertTrue(boots.getDamageValue() > 0 && leggings.getDamageValue() == leggings.getMaxDamage() - 1, "the boots have " + boots.getDamageValue() + ", the leggings " + leggings.getDamageValue());
        h.succeed();
    }

    // --- the numbers

    /** Class against penetration: 10 a class, worn armour worth less; certain 10 either side, and as far as it goes between. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void theOdds(GameTestHelper h) {
        near(h, "new class 4", Armours.effective(4, 1), 40);
        near(h, "class 4 half worn", Armours.effective(4, 0.5), 30);
        near(h, "worn through", Armours.effective(4, 0), 0);
        near(h, "10 better", Armours.chance(50, 40), 1);
        near(h, "10 worse", Armours.chance(30, 40), 0);
        near(h, "even", Armours.chance(40, 40), 0.5);
        near(h, "5 better", Armours.chance(45, 40), 0.75);
        near(h, "against nothing", Armours.chance(0, 0), 1);
        h.succeed();
    }

    /** Calibres by the data, the rest by the default; armour-piercing more, hollow-point and subsonic less, a slug its own. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void penetration(GameTestHelper h) {
        ResourceLocation nine = ResourceLocation.fromNamespaceAndPath("tacz", "9mm"), gauge = ResourceLocation.fromNamespaceAndPath("tacz", "12g");
        near(h, "9 mm", Penetrations.of(nine, Optional.empty()), 15);
        near(h, "9 mm armour-piercing", Penetrations.of(nine, RoundTypes.get(ApocGuns.id("armor_piercing"))), 21);
        near(h, "9 mm hollow-point", Penetrations.of(nine, RoundTypes.get(ApocGuns.id("hollow_point"))), 9);
        near(h, "9 mm subsonic", Penetrations.of(nine, RoundTypes.get(ApocGuns.id("subsonic"))), 11.25);
        near(h, "buckshot", Penetrations.of(gauge, Optional.empty()), 5);
        near(h, "a slug", Penetrations.of(gauge, RoundTypes.get(ApocGuns.id("slug"))), 25);
        near(h, "one not in the data", Penetrations.of(ResourceLocation.fromNamespaceAndPath("nowhere", "x"), Optional.empty()), 25);
        h.succeed();
    }

    /** What a bullet is worth against a limb goes by its calibre, and is nothing where the data has nothing; its round changes it. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void severing(GameTestHelper h) {
        ResourceLocation nine = ResourceLocation.fromNamespaceAndPath("tacz", "9mm"), gauge = ResourceLocation.fromNamespaceAndPath("tacz", "12g");
        near(h, "9 mm", Severings.of(nine, Optional.empty()), 0.5);
        near(h, "9 mm hollow-point", Severings.of(nine, RoundTypes.get(ApocGuns.id("hollow_point"))), 0.65);
        near(h, "9 mm armour-piercing", Severings.of(nine, RoundTypes.get(ApocGuns.id("armor_piercing"))), 0.35);
        near(h, "9 mm subsonic", Severings.of(nine, RoundTypes.get(ApocGuns.id("subsonic"))), 0.4);
        near(h, "buckshot", Severings.of(gauge, Optional.empty()), 1);
        near(h, "a slug", Severings.of(gauge, RoundTypes.get(ApocGuns.id("slug"))), 1.5);
        near(h, ".50 BMG", Severings.of(ResourceLocation.fromNamespaceAndPath("tacz", "50bmg"), Optional.empty()), 3);
        near(h, "one not in the data", Severings.of(ResourceLocation.fromNamespaceAndPath("nowhere", "x"), Optional.empty()), 0);
        // None of TaCZ's own is forgotten: all but what does its work by blowing up.
        Set<String> without = new HashSet<>();
        TimelessAPI.getAllCommonAmmoIndex().forEach(e -> {
            if (e.getKey().getNamespace().equals("tacz") && !(Severings.of(e.getKey(), Optional.empty()) > 0)) without.add(e.getKey().getPath());
        });
        h.assertTrue(without.equals(Set.of("40mm", "rpg_rocket")), "of TaCZ's ammunition these take nothing off: " + without);
        h.succeed();
    }

    /**
     * Both halves of a bullet are worth what its calibre is, asked of the lib as apoc-medical and apoc-mobs ask; one that
     * armour stopped takes nothing off.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void aBulletSeversByItsCalibre(GameTestHelper h) {
        Hit pistol = shoot(h, NINE, CHEST, ARM, BARE), magnum = shoot(h, "deagle", CHEST, ARM, BARE), rifle = shoot(h, "m95", CHEST, ARM, BARE);
        h.assertTrue(pistol.severing().equals(Set.of(0.5F)), "9 mm: " + pistol.severing());
        h.assertTrue(magnum.severing().equals(Set.of(1.2F)), ".50 AE: " + magnum.severing());
        h.assertTrue(rifle.severing().equals(Set.of(3F)), ".50 BMG: " + rifle.severing());
        Hit stopped = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, piece("plate_carrier")));
        h.assertTrue(stopped.only(Ballistics.BLUNT.location()) && stopped.severing().equals(Set.of(0F)), "stopped: " + stopped.kinds() + stopped.severing());
        h.succeed();
    }

    /** A special round's bullet is worth what the round makes of its calibre; the blast of an explosive one is no bullet. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void aRoundSeversByWhatItIs(GameTestHelper h) {
        Shooter s = new Shooter(h, "m1014", 0, true);
        s.carry(s.ammo(ApocGuns.id("slug"), 1), s.ammo(ApocGuns.id("explosive"), 1));
        s.load(2);
        s.fire(3); // the ordinary one in the chamber first
        Set<String> rounds = new HashSet<>();
        for (EntityKineticBullet bullet : s.bullets) {
            String round = bullet.getPersistentData().getString("apoc_guns:round");
            rounds.add(round);
            near(h, "a bullet of " + round, Severing.of(ModDamageTypes.Sources.bullet(h.getLevel().registryAccess(), bullet, s.player, false)), round.isEmpty() ? 1 : 1.5);
            near(h, "the blast of " + round, Severing.of(h.getLevel().damageSources().explosion(bullet, s.player)), 0);
        }
        h.assertTrue(rounds.equals(Set.of("", "apoc_guns:slug", "apoc_guns:explosive")), "it fired " + rounds);
        s.leave();
    }

    /** What is struck with: a sword is the measure, an axe is worth more, a point or a blunt thing less, a gun's butt least. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void weaponsSeverByWhatTheyAre(GameTestHelper h) {
        FakePlayer someone = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "someone"));
        Shooter s = new Shooter(h, NINE, 0, false);
        Map<ItemStack, Double> worth = Map.of(new ItemStack(Items.IRON_SWORD), 1.0, new ItemStack(Items.NETHERITE_AXE), 1.2, new ItemStack(Items.TRIDENT), 0.5,
                new ItemStack(Items.IRON_SHOVEL), 0.5, new ItemStack(Items.MACE), 0.4, s.gun, 0.3, ItemStack.EMPTY, 1.0);
        worth.forEach((weapon, factor) -> {
            someone.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            near(h, weapon.toString(), Severing.of(h.getLevel().damageSources().playerAttack(someone)), factor);
        });
        h.succeed();
    }

    /** A blow from a stopped bullet is a blunt one, booked where it struck, through armour; not a bullet, not piercing. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void theBlowIsBlunt(GameTestHelper h) {
        Holder<DamageType> blow = h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Ballistics.BLUNT);
        TagKey<DamageType> struck = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("apoc_medical", "hits_where_struck"));
        TagKey<DamageType> bullets = TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("tacz", "bullets"));
        h.assertTrue(blow.is(ApocTags.DamageTypes.BLUNT) && blow.is(DamageTypeTags.BYPASSES_ARMOR) && blow.is(struck), "its tags are " + blow.tags().toList());
        h.assertTrue(!blow.is(ApocTags.DamageTypes.PIERCING) && !blow.is(bullets), "it is a bullet still");
        h.succeed();
    }

    // --- wear and repair

    /** Armour wears as guns do, and is repaired by what repairs armour, not by what repairs guns; a gun not by that. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void repairs(GameTestHelper h) {
        ItemStack carrier = piece("plate_carrier");
        GunWear wear = GunWear.get();
        h.assertTrue(wear.wears(carrier) && !carrier.isDamageableItem() && !carrier.isRepairable(), "it does not wear as guns do");
        wear.wearTo(carrier, 0.5);
        near(h, "worn to", wear.left(carrier), 0.5);
        near(h, "leather gives it", Repairs.gives(new ItemStack(Items.LEATHER), carrier), 0.25);
        near(h, "flint gives it", Repairs.gives(new ItemStack(Items.FLINT), carrier), 0);
        near(h, "repaired by", wear.repair(carrier, 0.25, 0.25), 0.25);
        near(h, "it can have again", wear.most(carrier), 1 - 0.25 * 0.25);
        Shooter s = new Shooter(h, RIFLE, 0, false);
        near(h, "leather gives a gun", Repairs.gives(new ItemStack(Items.LEATHER), s.gun), 0);
        h.assertTrue(!wear.wears(new ItemStack(Items.DIAMOND_CHESTPLATE)), "vanilla armour wears as guns do");
        s.leave();
    }

    /**
     * The repair kit, held in use, mends the most worn piece worn a hundredth at a time, for a point of its own, as a
     * player's own repairs do; with nothing worn to mend it is not used. Armour lasts twice what it first did.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void theRepairKit(GameTestHelper h) {
        near(h, "the plate carrier's points", Armours.of(piece("plate_carrier")).orElseThrow().points(), 130);
        near(h, "the 6B43's points", Armours.of(piece("heavy_armor")).orElseThrow().points(), 170);
        near(h, "the bump helmet's points", Armours.of(piece("bump_helmet")).orElseThrow().points(), 52);
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "mender"));
        GunWear wear = GunWear.get();
        double loss = Repairs.loss(player);
        ItemStack kit = new ItemStack(ApocGuns.ARMOUR_KIT.get()), helmet = piece("combat_helmet"), carrier = piece("plate_carrier");
        h.assertTrue(kit.getMaxDamage() == ArmourKitItem.POINTS && kit.getMaxStackSize() == 1, "the kit: " + kit.getMaxDamage());
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        h.assertFalse(kit.use(h.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction() || player.isUsingItem(), "used with nothing to mend");
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        player.setItemSlot(EquipmentSlot.CHEST, carrier);
        h.assertFalse(ArmourKitItem.mend(player, kit) || kit.getDamageValue() != 0, "mended what is whole");
        wear.wearTo(helmet, 0.9);
        wear.wearTo(carrier, 0.5);
        h.assertTrue(kit.use(h.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction() && player.isUsingItem(), "not used");
        h.assertTrue(ArmourKitItem.mend(player, kit), "mended nothing");
        near(h, "the carrier after a bit", wear.left(carrier), 0.51);
        near(h, "what it can have again", wear.most(carrier), 1 - ArmourKitItem.BIT * loss);
        near(h, "the helmet, not yet", wear.left(helmet), 0.9);
        h.assertTrue(kit.getDamageValue() == 1, "the kit spent " + kit.getDamageValue());
        // In use: a bit every EVERY ticks.
        for (int t = 0; t < 10 * ArmourKitItem.EVERY; t++) kit.getItem().onUseTick(h.getLevel(), player, kit, kit.getUseDuration(player) - t);
        near(h, "the carrier after ten more", wear.left(carrier), 0.61);
        h.assertTrue(kit.getDamageValue() == 11, "the kit spent " + kit.getDamageValue());
        // The carrier mended until it has no more to give than the helmet: then the helmet, then whichever has more.
        while (Wears.of(carrier).toGive(loss) > Wears.of(helmet).toGive(loss)) ArmourKitItem.mend(player, kit);
        ArmourKitItem.mend(player, kit);
        ArmourKitItem.mend(player, kit);
        h.assertTrue(wear.left(helmet) > 0.9 + 1e-6, "the helmet was not mended once it was the most worn: " + wear.left(helmet));
        // Spent, the kit is gone.
        kit.setDamageValue(ArmourKitItem.POINTS - 1);
        h.assertTrue(ArmourKitItem.mend(player, kit) && kit.isEmpty(), "the last point left " + kit);
        h.succeed();
    }

    /**
     * One not a player (a companion) repairs a piece as a player's use does, at her own loss (lib 1.34.0
     * {@code GunWear#planRepair}, {@code repairWith}): leather pressed on at once, all it gives back with room for it, else
     * the room and the rest lost, one of it spent; the kit held on it two ticks a bit for as long as the piece has room, a
     * point a bit, all its points if it has fewer, and gone with the last. Nothing on a piece with no room, with what does
     * not repair armour, or on a gun with what repairs armour.
     */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void oneNotAPlayerRepairs(GameTestHelper h) {
        Mob her = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        GunWear wear = GunWear.get();
        double loss = Repairs.loss(her);
        ItemStack carrier = piece("plate_carrier"), leather = new ItemStack(Items.LEATHER, 3);
        h.assertTrue(wear.planRepair(her, leather, carrier) == null, "planned on a new piece");
        wear.wearTo(carrier, 0.5);
        GunWear.Repair plan = wear.planRepair(her, leather, carrier);
        h.assertTrue(plan != null && plan.ticks() == 0, "leather: " + plan);
        near(h, "leather gives", plan.gives(), 0.25);
        near(h, "leather is worth", plan.worth(), 0.25);
        h.assertTrue(wear.planRepair(her, new ItemStack(Items.FLINT), carrier) == null, "flint planned on armour");
        near(h, "leather gave back", wear.repairWith(her, leather, carrier), 0.25);
        near(h, "it has", wear.left(carrier), 0.75);
        near(h, "it can have again", wear.most(carrier), 1 - 0.25 * loss);
        h.assertTrue(leather.getCount() == 2, "leather left: " + leather.getCount());
        // Less room than leather gives: the room, and the rest lost.
        double room = Wears.of(carrier).toGive(loss);
        h.assertTrue(room > 0.05 && room < 0.25, "room " + room);
        plan = wear.planRepair(her, leather, carrier);
        near(h, "with less room leather gives", plan.gives(), room);
        near(h, "and is worth", plan.worth(), 0.25);
        // The kit, as long as the piece has room.
        ItemStack kit = new ItemStack(ApocGuns.ARMOUR_KIT.get());
        int bits = (int) Math.ceil(room / ArmourKitItem.BIT - 1e-6);
        plan = wear.planRepair(her, kit, carrier);
        h.assertTrue(plan != null && plan.ticks() == bits * ArmourKitItem.EVERY, "the kit: " + plan + ", not " + bits + " bits");
        near(h, "the kit gives", plan.gives(), room);
        near(h, "the kit is worth", plan.worth(), room);
        near(h, "the kit gave back", wear.repairWith(her, kit, carrier), room);
        h.assertTrue(kit.getDamageValue() == bits, "the kit spent " + kit.getDamageValue() + ", not " + bits);
        near(h, "room left", Wears.of(carrier).toGive(loss), 0);
        h.assertTrue(wear.planRepair(her, kit, carrier) == null && wear.repairWith(her, leather, carrier) == 0 && leather.getCount() == 2,
                "repaired one with no room");
        // A kit with fewer points than the room: those, and it is gone.
        ItemStack helmet = piece("combat_helmet");
        wear.wearTo(helmet, 0.5);
        kit.setDamageValue(ArmourKitItem.POINTS - 3);
        plan = wear.planRepair(her, kit, helmet);
        h.assertTrue(plan != null && plan.ticks() == 3 * ArmourKitItem.EVERY, "three points: " + plan);
        near(h, "three points give", plan.gives(), 3 * ArmourKitItem.BIT);
        wear.repairWith(her, kit, helmet);
        near(h, "the helmet has", wear.left(helmet), 0.5 + 3 * ArmourKitItem.BIT);
        h.assertTrue(kit.isEmpty(), "the kit's last points spent, it is still there: " + kit);
        // A gun, with what repairs armour.
        Shooter s = new Shooter(h, RIFLE, 0, false);
        wear.wearTo(s.gun, 0.5);
        h.assertTrue(wear.planRepair(her, leather, s.gun) == null && wear.planRepair(her, new ItemStack(ApocGuns.ARMOUR_KIT.get()), s.gun) == null,
                "armour's repairs planned on a gun");
        s.leave();
        her.discard();
        h.succeed();
    }

    /** Chest-only carriers protect the chest, leaving the abdomen bare. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void chestOnlyLeavesAbdomenBare(GameTestHelper h) {
        Hit bareAbdomen = shoot(h, NINE, 0.45, 0, BARE);
        ItemStack jpc = piece("jpc_carrier");
        Hit abdomen = shoot(h, NINE, 0.45, 0, wearing(EquipmentSlot.CHEST, jpc));
        h.assertTrue(abdomen.bullet(), "on the abdomen JPC took " + abdomen.kinds());
        near(h, "on the abdomen it lost", abdomen.lost(), bareAbdomen.lost());
        h.assertTrue(!jpc.has(ApocGuns.WEAR), "JPC wore from an unarmoured abdomen shot");
        Hit chest = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, jpc));
        h.assertTrue(chest.only(Ballistics.BLUNT.location()), "on the chest JPC took " + chest.kinds());
        done(h, bareAbdomen, abdomen, chest);
    }

    /** Full-protection heavy armours with pauldrons cover the arms as well as the torso. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void heavyArmorCoversArms(GameTestHelper h) {
        for (String id : new String[] {"iotv_armor", "heavy_armor", "black_fox_armor", "juggernaut_plate_armor"}) {
            ItemStack armor = piece(id);
            Hit arm = shoot(h, NINE, CHEST, ARM, wearing(EquipmentSlot.CHEST, armor));
            h.assertTrue(arm.only(Ballistics.BLUNT.location()), armor + " on arm took " + arm.kinds());
            h.assertTrue(armor.has(ApocGuns.WEAR), armor + " did not wear on arm hit");
        }
        Hit rifleBare = shoot(h, RIFLE, CHEST, 0, BARE);
        ItemStack jug = piece("juggernaut_plate_armor");
        Hit jugHit = shoot(h, RIFLE, CHEST, 0, wearing(EquipmentSlot.CHEST, jug));
        h.assertTrue(jugHit.only(Ballistics.BLUNT.location()), "Class 6 juggernaut armor took " + jugHit.kinds());
        near(h, "Class 6 juggernaut blunt", jugHit.lost(), rifleBare.lost() * 0.10);
        h.succeed();
    }

    /** Each piece is in the data if ballistic, or unarmoured cloth headwear/ghillie, and worn in the right slot. */
    @GameTest(template = "gametest/empty", batch = "armour")
    public static void thePieces(GameTestHelper h) {
        int[] classes = {2, 2, 2, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 2, 2, 2, 3, 3, 3, 4, 4, 4, 5, 5, 5};
        for (int i = 0; i < classes.length; i++) {
            ItemStack stack = piece(i);
            Optional<Armours.Protection> protection = Armours.of(stack);
            h.assertTrue(protection.isPresent() && protection.get().level() == classes[i] && protection.get().points() > 0, stack + " is " + protection);
            EquipmentSlot slot = Armours.slotOf(stack);
            h.assertTrue(slot == (i < 13 ? EquipmentSlot.HEAD : EquipmentSlot.CHEST), stack + " is worn on the " + slot);
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        EquipmentSlot[] cosmeticSlots = {
                EquipmentSlot.HEAD, EquipmentSlot.HEAD, EquipmentSlot.HEAD, EquipmentSlot.HEAD, EquipmentSlot.HEAD,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.LEGS, EquipmentSlot.LEGS, EquipmentSlot.LEGS, EquipmentSlot.LEGS,
                EquipmentSlot.LEGS, EquipmentSlot.LEGS, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.FEET, EquipmentSlot.FEET, EquipmentSlot.FEET, EquipmentSlot.FEET
        };
        int[] bossClasses = {5, 5, 5, 5, 4, 6, 6, 3, 4};
        EquipmentSlot[] bossSlots = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.CHEST,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST
        };
        EquipmentSlot[] bossLowerSlots = {EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.LEGS};
        int[] goonsClasses = {4, 5, 0, 5, 2, 4};
        EquipmentSlot[] goonsSlots = {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD, EquipmentSlot.CHEST
        };
        int lowerStart = classes.length + cosmeticSlots.length;
        int goonsStart = lowerStart + bossClasses.length + bossLowerSlots.length;
        h.assertTrue(ApocGuns.ARMOUR.size() == goonsStart + goonsClasses.length,
                "unexpected armour count " + ApocGuns.ARMOUR.size());
        for (int i = 0; i < cosmeticSlots.length; i++) {
            ItemStack stack = piece(classes.length + i);
            EquipmentSlot slot = Armours.slotOf(stack);
            h.assertTrue(slot == cosmeticSlots[i], stack + " is worn on the " + slot);
            h.assertTrue(Armours.of(stack).isEmpty() && Armours.worn(stack, slot).isEmpty(), stack + " unexpectedly stops bullets");
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        for (int i = 0; i < bossClasses.length; i++) {
            ItemStack stack = piece(lowerStart + i);
            Optional<Armours.Protection> protection = Armours.of(stack);
            h.assertTrue(protection.isPresent() && protection.get().level() == bossClasses[i] && protection.get().points() > 0, stack + " is " + protection);
            h.assertTrue(Armours.slotOf(stack) == bossSlots[i], stack + " is worn on wrong slot");
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        for (int i = 0; i < bossLowerSlots.length; i++) {
            ItemStack stack = piece(lowerStart + bossClasses.length + i);
            EquipmentSlot slot = Armours.slotOf(stack);
            h.assertTrue(slot == bossLowerSlots[i], stack + " is worn on " + slot);
            h.assertTrue(Armours.of(stack).isEmpty() && Armours.worn(stack, slot).isEmpty(), stack + " unexpectedly stops bullets");
            h.assertTrue(((net.minecraft.world.item.ArmorItem) stack.getItem()).getDefense() > 0, stack + " has no vanilla defense");
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        for (int i = 0; i < goonsClasses.length; i++) {
            ItemStack stack = piece(goonsStart + i);
            EquipmentSlot slot = Armours.slotOf(stack);
            h.assertTrue(slot == goonsSlots[i], stack + " is worn on wrong slot " + slot);
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
            if (goonsClasses[i] > 0) {
                Optional<Armours.Protection> protection = Armours.of(stack);
                h.assertTrue(protection.isPresent() && protection.get().level() == goonsClasses[i] && protection.get().points() > 0, stack + " is " + protection);
            } else {
                h.assertTrue(Armours.of(stack).isEmpty() && Armours.worn(stack, slot).isEmpty(), stack + " unexpectedly stops bullets");
                h.assertTrue(((net.minecraft.world.item.ArmorItem) stack.getItem()).getDefense() == 0, stack + " has unexpected vanilla defense");
            }
        }
        Optional<Armours.Protection> grenadierProt = Armours.of(piece("vyacheslav_grenadier_armor"));
        h.assertTrue(grenadierProt.isPresent()
                        && grenadierProt.get().covers(EquipmentSlot.CHEST).contains(dev.apoc.lib.body.BodyPart.LEFT_ARM)
                        && grenadierProt.get().covers(EquipmentSlot.CHEST).contains(dev.apoc.lib.body.BodyPart.RIGHT_ARM),
                "vyacheslav_grenadier_armor must cover both arms");
        for (String id : new String[] {
                "combat_pants_black", "combat_pants_tan", "combat_pants_emr", "police_pants_navy",
                "gorka_pants", "tactical_jeans", "combat_boots_black", "combat_boots_tan", "jungle_boots"}) {
            h.assertTrue(((net.minecraft.world.item.ArmorItem) piece(id).getItem()).getDefense() > 0, id + " has no vanilla defense");
        }
        for (String id : new String[] {"tracksuit_pants", "work_boots", "tactical_sneakers"}) {
            h.assertTrue(((net.minecraft.world.item.ArmorItem) piece(id).getItem()).getDefense() == 0, id + " has unexpected vanilla defense");
        }
        Hit bare = shoot(h, NINE, CHEST, 0, BARE);
        for (ItemStack ghillieStack : new ItemStack[] {piece("ghillie_jacket"), Pattern.in(piece("ghillie_jacket"), "snow")}) {
            Hit ghillie = shoot(h, NINE, CHEST, 0, wearing(EquipmentSlot.CHEST, ghillieStack));
            h.assertTrue(ghillie.bullet(), "ghillie jacket stopped a bullet: " + ghillie.kinds());
            near(h, "ghillie jacket lost", ghillie.lost(), bare.lost());
        }
        for (String pat : new String[] {"desert", "snow"}) {
            ItemStack cloak = Pattern.in(piece("sniper_cloak"), pat);
            Optional<Armours.Protection> patProt = Armours.of(cloak);
            h.assertTrue(patProt.isPresent() && patProt.get().level() == 4, cloak + " lost protection with pattern " + pat);
        }
        h.assertTrue(BuiltInRegistries.ITEM.get(ApocGuns.id("ghillie_snow_jacket")) == piece("ghillie_jacket").getItem(),
                "legacy ghillie item alias did not resolve");
        h.assertTrue(BuiltInRegistries.ITEM.get(ApocGuns.id("highland_sniper_cloak")) == piece("sniper_cloak").getItem(),
                "legacy sniper cloak alias did not resolve");
        h.assertTrue(BuiltInRegistries.ITEM.get(ApocGuns.id("highland_hunter_pants")) == piece("sniper_pants").getItem(),
                "legacy sniper pants alias did not resolve");
        Hit bareLeg = shoot(h, NINE, 0.2, 0.1, BARE);
        Map<EquipmentSlot, ItemStack> lowerWorn = wearing(EquipmentSlot.LEGS, piece("combat_pants_black"));
        lowerWorn.put(EquipmentSlot.FEET, piece("combat_boots_black"));
        Hit combatLeg = shoot(h, NINE, 0.2, 0.1, lowerWorn);
        h.assertTrue(combatLeg.bullet(), "tactical pants/boots stopped a bullet: " + combatLeg.kinds());
        near(h, "tactical pants leg lost", combatLeg.lost(), bareLeg.lost());
        h.assertTrue(piece("steel_helmet").getItem() instanceof net.minecraft.world.item.ArmorItem, "not armour");
        h.succeed();
    }
}
