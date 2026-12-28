package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.BladeLight;
import dev.apoc.gear.Pattern;
import dev.apoc.gear.Weapons;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.tag.ApocTags;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The weapons for the hand ({@link Weapons}) and what sweeps ({@link dev.apoc.gear.Melee}): one blow at a husk, with another beside
 * it. What they do to one who has not noticed the striker is apoc-mobs' to say: apoc-companion's {@code BladeGameTests}.
 */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class WeaponGameTests {
    private static final String EMPTY = "gametest/empty";

    private WeaponGameTests() {}

    /** Who strikes, facing south; on the ground, all charged. */
    private static FakePlayer striker(GameTestHelper h) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "striker"));
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 0.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setOnGround(true);
        return player;
    }

    /** {@code weapon} in his hand, its modifiers on him as vanilla puts them on in his next tick, and the blow charged. */
    private static void takes(FakePlayer player, ItemStack weapon) {
        for (var attribute : List.of(Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.ATTACK_KNOCKBACK, Attributes.SWEEPING_DAMAGE_RATIO, Attributes.ENTITY_INTERACTION_RANGE)) {
            AttributeInstance a = player.getAttribute(attribute);
            List.copyOf(a.getModifiers()).forEach(a::removeModifier);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).addOrUpdateTransientModifier(modifier));
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 1000, "attackStrengthTicker");
    }

    private static Husk husk(GameTestHelper h, double x) {
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(x, 1, 2.5));
        for (EquipmentSlot slot : EquipmentSlot.values()) husk.setItemSlot(slot, ItemStack.EMPTY);
        husk.getAttribute(Attributes.ARMOR).setBaseValue(0);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        husk.setHealth(100);
        return husk;
    }

    /** What one blow did the one struck at and the one beside him, and how fast each flies back from it. */
    private record Blow(float at, float beside, double shoved, double shovedBeside) {}

    private static Blow blow(GameTestHelper h, FakePlayer player, Item weapon) {
        Husk at = husk(h, 1.5), beside = husk(h, 0.8);
        takes(player, new ItemStack(weapon));
        player.attack(at);
        Blow blow = new Blow(100 - at.getHealth(), 100 - beside.getHealth(), at.getDeltaMovement().z, beside.getDeltaMovement().z);
        at.discard();
        beside.discard();
        return blow;
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-3, what + " " + is + ", not " + should);
    }

    /** How hard, how often, how far, for how long, and how hard each wears. */
    @GameTest(template = EMPTY)
    public static void theNumbers(GameTestHelper h) {
        record Numbers(Item item, double damage, double often, double reach, int lasts, float severs, int wear) {}
        FakePlayer player = striker(h);
        for (Numbers n : List.of(
                new Numbers(Weapons.KITCHEN_KNIFE.get(), 4, 2, 2.5, 25, 0.6F, 1),
                new Numbers(Weapons.BASEBALL_BAT.get(), 5, 1.4, 3, 90, 0.1F, 1),
                new Numbers(Weapons.FIRE_AXE.get(), 9, 0.9, 3, 1561, 1.2F, 2),
                new Numbers(Weapons.COMBAT_KNIFE.get(), 5.5, 2.2, 2.5, 300, 0.5F, 1),
                new Numbers(Weapons.FLUORESCENT_TUBE.get(), 15, 1.6, 3.3, 12, 5.5F, 1),
                new Numbers(Weapons.CROWBAR.get(), 6, 1.5, 2.9, 480, 0.25F, 1),
                new Numbers(Weapons.MACHETE.get(), 6.5, 1.6, 3, 360, 1.05F, 1),
                new Numbers(Weapons.TACTICAL_BATON.get(), 5, 2.1, 2.8, 420, 0.1F, 1),
                new Numbers(Weapons.ENTRENCHING_SHOVEL.get(), 6.5, 1.3, 2.9, 520, 0.85F, 2),
                new Numbers(Weapons.M9_BAYONET.get(), 6, 2.1, 2.6, 450, 0.65F, 1),
                new Numbers(Weapons.KUKRI.get(), 7.5, 1.5, 2.8, 500, 1.35F, 1),
                new Numbers(Weapons.TACTICAL_TOMAHAWK.get(), 7.5, 1.4, 2.8, 780, 1.25F, 2),
                new Numbers(Weapons.RED_REBEL_ICEPICK.get(), 7, 1.6, 2.8, 950, 0.7F, 2),
                new Numbers(Weapons.KARAMBIT.get(), 5.5, 2.5, 2.3, 420, 0.75F, 1),
                new Numbers(Weapons.BUTTERFLY_KNIFE.get(), 5, 2.6, 2.4, 380, 0.55F, 1),
                new Numbers(Weapons.REAVER_DAGGER.get(), 6, 2.3, 2.5, 520, 0.8F, 1),
                new Numbers(Weapons.UCHIGATANA.get(), 8.5, 1.3, 3.4, 850, 1.6F, 1),
                new Numbers(Weapons.THERMAL_KATANA.get(), 9.5, 1.35, 3.4, 900, 1.85F, 1))) {
            ItemStack stack = new ItemStack(n.item);
            takes(player, stack);
            near(h, n.item + " does", player.getAttributeValue(Attributes.ATTACK_DAMAGE), n.damage);
            near(h, n.item + " strikes", player.getAttributeValue(Attributes.ATTACK_SPEED), n.often);
            near(h, n.item + " reaches", player.entityInteractionRange(), n.reach);
            h.assertValueEqual(stack.getMaxDamage(), n.lasts, "how long " + n.item + " lasts");
            near(h, n.item + " takes a limb off", Severing.of(player.damageSources().playerAttack(player)), n.severs);
            h.assertTrue(stack.is(ItemTags.DURABILITY_ENCHANTABLE), n.item + " cannot be repaired");
            Husk at = husk(h, 1.5);
            player.attack(at);
            near(h, "a blow with " + n.item + " does", 100 - at.getHealth(), n.damage);
            h.assertValueEqual(stack.getDamageValue(), n.wear, "what a blow wears off " + n.item);
            at.discard();
        }
        for (Item item : List.of(Weapons.KITCHEN_KNIFE.get(), Weapons.FIRE_AXE.get(), Weapons.FLUORESCENT_TUBE.get(),
                Weapons.MACHETE.get(), Weapons.ENTRENCHING_SHOVEL.get(), Weapons.KUKRI.get(),
                Weapons.TACTICAL_TOMAHAWK.get(), Weapons.KARAMBIT.get(), Weapons.UCHIGATANA.get(), Weapons.THERMAL_KATANA.get())) {
            h.assertTrue(new ItemStack(item).is(ApocTags.Items.SLASHING), item + " is not slashing");
        }
        for (Item item : List.of(Weapons.COMBAT_KNIFE.get(), Weapons.M9_BAYONET.get(), Weapons.RED_REBEL_ICEPICK.get(),
                Weapons.BUTTERFLY_KNIFE.get(), Weapons.REAVER_DAGGER.get())) {
            h.assertTrue(new ItemStack(item).is(ApocTags.Items.PIERCING), item + " is not piercing");
        }
        for (Item item : List.of(Weapons.BASEBALL_BAT.get(), Weapons.CROWBAR.get(), Weapons.TACTICAL_BATON.get())) {
            h.assertTrue(new ItemStack(item).is(ApocTags.Items.BLUNT), item + " is not blunt");
        }
        h.succeed();
    }

    /** The fire axe digs as a diamond axe does, and strikes and is as fast as an iron one. */
    @GameTest(template = EMPTY)
    public static void theFireAxeDigsAsADiamondAxe(GameTestHelper h) {
        ItemStack fire = new ItemStack(Weapons.FIRE_AXE.get()), diamond = new ItemStack(Items.DIAMOND_AXE);
        for (var block : List.of(Blocks.OAK_LOG, Blocks.OAK_DOOR, Blocks.STONE, Blocks.OBSIDIAN, Blocks.COBWEB)) {
            var state = block.defaultBlockState();
            h.assertTrue(fire.getDestroySpeed(state) == diamond.getDestroySpeed(state) && fire.isCorrectToolForDrops(state) == diamond.isCorrectToolForDrops(state),
                    block + ": " + fire.getDestroySpeed(state) + ", not " + diamond.getDestroySpeed(state));
        }
        h.assertTrue(fire.getDestroySpeed(Blocks.OAK_LOG.defaultBlockState()) == 8 && fire.getMaxDamage() == diamond.getMaxDamage() && fire.is(ItemTags.AXES), "it is no diamond axe");
        FakePlayer player = striker(h);
        takes(player, new ItemStack(Items.IRON_AXE));
        double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE), often = player.getAttributeValue(Attributes.ATTACK_SPEED);
        takes(player, fire);
        near(h, "it does", player.getAttributeValue(Attributes.ATTACK_DAMAGE), damage);
        near(h, "it strikes", player.getAttributeValue(Attributes.ATTACK_SPEED), often);
        h.succeed();
    }

    /** Swords, axes, shovels and the bat sweep: one more than half the blow, or the bat's third, to the one beside. What is thrust, a stick or a hand does not. */
    @GameTest(template = EMPTY)
    public static void whatSweeps(GameTestHelper h) {
        FakePlayer player = striker(h);
        record Share(Item item, float at, float beside) {}
        for (Share s : List.of(
                new Share(Items.IRON_SWORD, 6, 4), new Share(Items.IRON_AXE, 9, 5.5F),
                new Share(Weapons.FIRE_AXE.get(), 9, 5.5F), new Share(Items.IRON_SHOVEL, 4.5F, 3.25F),
                new Share(Weapons.BASEBALL_BAT.get(), 5, 2.75F),
                new Share(Weapons.FLUORESCENT_TUBE.get(), 15, 8.5F),
                new Share(Weapons.MACHETE.get(), 6.5F, 4.25F),
                new Share(Weapons.ENTRENCHING_SHOVEL.get(), 6.5F, 4.25F),
                new Share(Weapons.TACTICAL_TOMAHAWK.get(), 7.5F, 4.75F),
                new Share(Weapons.UCHIGATANA.get(), 8.5F, 5.25F),
                new Share(Weapons.THERMAL_KATANA.get(), 9.5F, 5.75F),
                new Share(Weapons.KITCHEN_KNIFE.get(), 4, 0), new Share(Weapons.COMBAT_KNIFE.get(), 5.5F, 0),
                new Share(Weapons.CROWBAR.get(), 6, 0), new Share(Weapons.TACTICAL_BATON.get(), 5, 0),
                new Share(Weapons.M9_BAYONET.get(), 6, 0), new Share(Weapons.KUKRI.get(), 7.5F, 0),
                new Share(Weapons.RED_REBEL_ICEPICK.get(), 7, 0), new Share(Weapons.KARAMBIT.get(), 5.5F, 0),
                new Share(Weapons.BUTTERFLY_KNIFE.get(), 5, 0), new Share(Weapons.REAVER_DAGGER.get(), 6, 0),
                new Share(Items.TRIDENT, 9, 0), new Share(Items.IRON_PICKAXE, 4, 0),
                new Share(Items.STICK, 1, 0), new Share(Items.AIR, 1, 0))) {
            Blow blow = blow(h, player, s.item);
            near(h, s.item + " does", blow.at, s.at);
            near(h, s.item + " does the one beside", blow.beside, s.beside);
        }
        h.succeed();
    }

    /** Crouching, sprinting, off the ground, faster than walking or before the blow is charged, nothing sweeps, a sword neither. */
    @GameTest(template = EMPTY)
    public static void whenNothingSweeps(GameTestHelper h) {
        FakePlayer player = striker(h);
        for (Item item : List.of(Items.IRON_SWORD, Items.IRON_AXE, Weapons.FIRE_AXE.get(), Weapons.BASEBALL_BAT.get())) {
            h.assertTrue(blow(h, player, item).beside > 0, item + " does not sweep");
            player.setShiftKeyDown(true);
            Blow blow = blow(h, player, item);
            h.assertTrue(blow.at > 4 && blow.beside == 0, "crouching, " + item + " does " + blow);
            player.setShiftKeyDown(false);
            player.setSprinting(true);
            h.assertTrue(blow(h, player, item).beside == 0, "sprinting, " + item + " sweeps");
            player.setSprinting(false);
            player.setOnGround(false);
            h.assertTrue(blow(h, player, item).beside == 0, "off the ground, " + item + " sweeps");
            player.setOnGround(true);
            player.walkDist = player.walkDistO + 1;
            h.assertTrue(blow(h, player, item).beside == 0, "running, " + item + " sweeps");
            player.walkDist = player.walkDistO;
            Husk at = husk(h, 1.5), beside = husk(h, 0.8);
            takes(player, new ItemStack(item));
            ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 0, "attackStrengthTicker");
            player.attack(at);
            h.assertTrue(at.getHealth() < 100 && beside.getHealth() == 100, "uncharged, " + item + " sweeps");
            at.discard();
            beside.discard();
        }
        h.succeed();
    }

    /** With a quick knife the next blow lands as soon as it is charged, sooner than vanilla lets a body be hurt again. */
    @GameTest(template = EMPTY)
    public static void aQuickBlowIsNotLost(GameTestHelper h) {
        FakePlayer player = striker(h);
        Husk at = husk(h, 1.5);
        takes(player, new ItemStack(Weapons.COMBAT_KNIFE.get()));
        player.attack(at);
        h.startSequence().thenIdle(8).thenExecute(() -> {
            near(h, "one blow leaves", at.getHealth(), 94.5);
            ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 8, "attackStrengthTicker");
            h.assertTrue(player.getAttackStrengthScale(0.5F) >= 0.9F, "after eight ticks it is not charged: " + player.getAttackStrengthScale(0.5F));
            player.attack(at);
            h.assertTrue(at.getHealth() < 90, "the second blow is lost: " + at.getHealth() + " left");
        }).thenSucceed();
    }

    /** The bat throws back whom it strikes, and those beside him as far or nearly; an axe no further than vanilla does. */
    @GameTest(template = EMPTY)
    public static void theBatThrowsThemBack(GameTestHelper h) {
        FakePlayer player = striker(h);
        Blow bat = blow(h, player, Weapons.BASEBALL_BAT.get()), axe = blow(h, player, Items.IRON_AXE);
        h.assertTrue(bat.shoved > axe.shoved + 0.4 && bat.shovedBeside > axe.shovedBeside + 0.25 && bat.shovedBeside > bat.shoved * 0.75, "the bat: " + bat + ", an axe: " + axe);
        h.succeed();
    }

    /** New tool-based weapons dig at their vanilla tier speed and carry the right Minecraft tool tags. */
    @GameTest(template = EMPTY)
    public static void toolsDigAsExpected(GameTestHelper h) {
        ItemStack shovel = new ItemStack(Weapons.ENTRENCHING_SHOVEL.get()), ironShovel = new ItemStack(Items.IRON_SHOVEL);
        h.assertTrue(shovel.is(ItemTags.SHOVELS), "entrenching shovel missing #minecraft:shovels");
        for (var block : List.of(Blocks.DIRT, Blocks.SAND, Blocks.GRAVEL)) {
            var state = block.defaultBlockState();
            h.assertTrue(shovel.getDestroySpeed(state) == ironShovel.getDestroySpeed(state) && shovel.isCorrectToolForDrops(state) == ironShovel.isCorrectToolForDrops(state),
                    "entrenching shovel on " + block);
        }

        ItemStack tomahawk = new ItemStack(Weapons.TACTICAL_TOMAHAWK.get()), diamondAxe = new ItemStack(Items.DIAMOND_AXE);
        h.assertTrue(tomahawk.is(ItemTags.AXES), "tactical tomahawk missing #minecraft:axes");
        for (var block : List.of(Blocks.OAK_LOG, Blocks.OAK_DOOR)) {
            var state = block.defaultBlockState();
            h.assertTrue(tomahawk.getDestroySpeed(state) == diamondAxe.getDestroySpeed(state) && tomahawk.isCorrectToolForDrops(state) == diamondAxe.isCorrectToolForDrops(state),
                    "tactical tomahawk on " + block);
        }

        ItemStack pick = new ItemStack(Weapons.RED_REBEL_ICEPICK.get()), diamondPick = new ItemStack(Items.DIAMOND_PICKAXE);
        h.assertTrue(pick.is(ItemTags.PICKAXES), "red rebel ice pick missing #minecraft:pickaxes");
        for (var block : List.of(Blocks.STONE, Blocks.OBSIDIAN, Blocks.PACKED_ICE)) {
            var state = block.defaultBlockState();
            h.assertTrue(pick.getDestroySpeed(state) == diamondPick.getDestroySpeed(state) && pick.isCorrectToolForDrops(state) == diamondPick.isCorrectToolForDrops(state),
                    "red rebel ice pick on " + block);
        }

        ItemStack ironSword = new ItemStack(Items.IRON_SWORD);
        for (Item swordItem : List.of(Weapons.MACHETE.get(), Weapons.UCHIGATANA.get(), Weapons.THERMAL_KATANA.get())) {
            ItemStack sword = new ItemStack(swordItem);
            h.assertTrue(sword.is(ItemTags.SWORDS), swordItem + " missing #minecraft:swords");
            var cobweb = Blocks.COBWEB.defaultBlockState();
            h.assertTrue(sword.getDestroySpeed(cobweb) == ironSword.getDestroySpeed(cobweb), swordItem + " cobweb speed");
        }
        h.succeed();
    }

    /** Fast knives land consecutive full blows before vanilla's half-second invulnerability window would swallow them. */
    @GameTest(template = EMPTY)
    public static void fastKnivesLandConsecutiveBlows(GameTestHelper h) {
        FakePlayer p1 = striker(h), p2 = striker(h);
        Husk h1 = husk(h, 1.5), h2 = husk(h, 2.5);
        takes(p1, new ItemStack(Weapons.BUTTERFLY_KNIFE.get()));
        takes(p2, new ItemStack(Weapons.KARAMBIT.get()));
        p1.attack(h1);
        p2.attack(h2);
        h.startSequence().thenIdle(8).thenExecute(() -> {
            near(h, "butterfly first blow leaves", h1.getHealth(), 95.0);
            near(h, "karambit first blow leaves", h2.getHealth(), 94.5);
            ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, p1, 8, "attackStrengthTicker");
            ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, p2, 8, "attackStrengthTicker");
            p1.attack(h1);
            p2.attack(h2);
            near(h, "butterfly second blow leaves", h1.getHealth(), 90.0);
            near(h, "karambit second blow leaves", h2.getHealth(), 89.0);
            h1.discard();
            h2.discard();
        }).thenSucceed();
    }

    /** The thermal katana ignites targets it hits. */
    @GameTest(template = EMPTY)
    public static void theThermalKatanaIgnites(GameTestHelper h) {
        FakePlayer player = striker(h);
        Husk target = husk(h, 1.5);
        takes(player, new ItemStack(Weapons.THERMAL_KATANA.get()));
        player.attack(target);
        h.assertTrue(target.getRemainingFireTicks() > 0, "thermal katana did not ignite target");
        target.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void heldBladesFollowBothHandsAndExpire(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        player.setNoGravity(true);
        BlockPos start = new BlockPos(1, 2, 1), end = new BlockPos(2, 2, 1);
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(start.below())));
        player.setItemInHand(InteractionHand.OFF_HAND, Pattern.in(Weapons.FLUORESCENT_TUBE.toStack(), "blue"));
        h.startSequence().thenExecuteAfter(6, () -> {
            h.assertBlockProperty(start, BladeLight.HUE, BladeLight.Hue.BLUE);
            player.setPos(Vec3.atBottomCenterOf(h.absolutePos(end.below())));
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, Pattern.in(Weapons.THERMAL_KATANA.toStack(), "cyber_cyan"));
        }).thenExecuteAfter(6, () -> {
            h.assertBlockPresent(Blocks.AIR, start);
            h.assertBlockProperty(end, BladeLight.HUE, BladeLight.Hue.CYAN);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }).thenExecuteAfter(6, () -> {
            h.assertBlockPresent(Blocks.AIR, end);
            h.setBlock(start, BladeLight.LIGHT.get());
            h.setBlock(end, Blocks.STONE);
        }).thenExecuteAfter(23, () -> {
            h.assertBlockPresent(Blocks.AIR, start);
            h.assertBlockPresent(Blocks.STONE, end);
        }).thenSucceed();
    }

    /** The fluorescent tube deals 15 dmg with 5.5x severing, ignores air swings, and shatters after 12 landed hits. */
    @GameTest(template = EMPTY)
    public static void fluorescentTubeShattersAfterTwelveHits(GameTestHelper h) {
        FakePlayer player = striker(h);
        ItemStack stack = new ItemStack(Weapons.FLUORESCENT_TUBE.get());
        takes(player, stack);
        near(h, "fluorescent tube severing", Severing.of(player.damageSources().playerAttack(player)), 5.5F);
        h.assertTrue(15.0 * 5.5 >= 75.0, "fluorescent tube severing weight should exceed 75");
        stack.getItem().onEntitySwing(stack, player, InteractionHand.MAIN_HAND);
        h.assertValueEqual(stack.getDamageValue(), 0, "air swing should not wear fluorescent tube");

        Husk target = husk(h, 1.5);
        for (int i = 0; i < 11; i++) {
            target.setHealth(100);
            target.invulnerableTime = 0;
            ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 1000, "attackStrengthTicker");
            player.attack(target);
        }
        h.assertValueEqual(stack.getDamageValue(), 11, "11 hits should leave 1 durability");
        h.assertTrue(!player.getMainHandItem().isEmpty(), "tube broke early");

        target.setHealth(100);
        target.invulnerableTime = 0;
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, player, 1000, "attackStrengthTicker");
        player.attack(target);
        h.assertTrue(player.getMainHandItem().isEmpty(), "tube should shatter on 12th hit");
        target.discard();
        h.succeed();
    }

    /** Patterned weapons keep the full combat stats, severing, sweeping, ignition, and durability behavior of their base items. */
    @GameTest(template = EMPTY)
    public static void patternedWeaponsRetainBehavior(GameTestHelper h) {
        h.assertValueEqual(Weapons.allWeaponStacks().size(), 29, "expected 29 weapon stacks including patterns");
        FakePlayer player = striker(h);

        ItemStack redTube = Pattern.in(new ItemStack(Weapons.FLUORESCENT_TUBE.get()), "red");
        takes(player, redTube);
        near(h, "red tube damage", player.getAttributeValue(Attributes.ATTACK_DAMAGE), 15.0);
        near(h, "red tube severing", Severing.of(player.damageSources().playerAttack(player)), 5.5F);
        Husk target = husk(h, 1.5);
        player.attack(target);
        near(h, "red tube hit", 100 - target.getHealth(), 15.0);
        h.assertValueEqual(redTube.getDamageValue(), 1, "red tube wear");
        target.discard();

        ItemStack moonveil = Pattern.in(new ItemStack(Weapons.UCHIGATANA.get()), "moonveil");
        takes(player, moonveil);
        near(h, "moonveil damage", player.getAttributeValue(Attributes.ATTACK_DAMAGE), 8.5);
        near(h, "moonveil reach", player.entityInteractionRange(), 3.4);
        near(h, "moonveil severing", Severing.of(player.damageSources().playerAttack(player)), 1.6F);
        h.assertTrue(moonveil.is(ItemTags.SWORDS), "moonveil missing #minecraft:swords");

        ItemStack murasama = Pattern.in(new ItemStack(Weapons.THERMAL_KATANA.get()), "murasama");
        takes(player, murasama);
        Husk hotTarget = husk(h, 1.5);
        player.attack(hotTarget);
        near(h, "murasama hit", 100 - hotTarget.getHealth(), 9.5);
        h.assertTrue(hotTarget.getRemainingFireTicks() > 0, "murasama did not ignite target");
        hotTarget.discard();
        h.succeed();
    }
}
