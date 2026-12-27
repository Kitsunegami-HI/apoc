package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Weapons;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.tag.ApocTags;
import java.util.List;
import java.util.UUID;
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

    /** How hard, how often, how far, for how long. */
    @GameTest(template = EMPTY)
    public static void theNumbers(GameTestHelper h) {
        record Numbers(Item item, double damage, double often, double reach, int lasts, float severs) {}
        FakePlayer player = striker(h);
        for (Numbers n : List.of(new Numbers(Weapons.KITCHEN_KNIFE.get(), 4, 2, 2.5, 25, 0.6F), new Numbers(Weapons.BASEBALL_BAT.get(), 5, 1.4, 3, 90, 0.1F),
                new Numbers(Weapons.FIRE_AXE.get(), 9, 0.9, 3, 1561, 1.2F), new Numbers(Weapons.COMBAT_KNIFE.get(), 5.5, 2.2, 2.5, 300, 0.5F))) {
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
            h.assertValueEqual(stack.getDamageValue(), n.item == Weapons.FIRE_AXE.get() ? 2 : 1, "what a blow wears off " + n.item);
            at.discard();
        }
        h.assertTrue(new ItemStack(Weapons.KITCHEN_KNIFE.get()).is(ApocTags.Items.SLASHING) && new ItemStack(Weapons.FIRE_AXE.get()).is(ApocTags.Items.SLASHING)
                && new ItemStack(Weapons.COMBAT_KNIFE.get()).is(ApocTags.Items.PIERCING) && new ItemStack(Weapons.BASEBALL_BAT.get()).is(ApocTags.Items.BLUNT), "they are not slashing, piercing and blunt");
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
        for (Share s : List.of(new Share(Items.IRON_SWORD, 6, 4), new Share(Items.IRON_AXE, 9, 5.5F), new Share(Weapons.FIRE_AXE.get(), 9, 5.5F), new Share(Items.IRON_SHOVEL, 4.5F, 3.25F),
                new Share(Weapons.BASEBALL_BAT.get(), 5, 2.75F), new Share(Weapons.KITCHEN_KNIFE.get(), 4, 0), new Share(Weapons.COMBAT_KNIFE.get(), 5.5F, 0),
                new Share(Items.TRIDENT, 9, 0), new Share(Items.IRON_PICKAXE, 4, 0), new Share(Items.STICK, 1, 0), new Share(Items.AIR, 1, 0))) {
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
}
