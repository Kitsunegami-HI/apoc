package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.gear.Weapons;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Weapon;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.threat.Ability;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * apoc-gear's weapons on apoc-mobs' infected and bandits, neither of which knows the other's: what the first says of its own
 * in the second's data. Here because the runs of this module alone always have both.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class BladeGameTests {
    private BladeGameTests() {}

    /** Two asleep, side by side, north of the player, their backs to him; deaf, or not. */
    private static List<Infected> asleep(GameTestHelper h, boolean hear) {
        List<Infected> two = List.of(h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(20.5, 0, 12.5)), h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(21.4, 0, 12.5)));
        for (Infected t : two) {
            t.setNoAi(true);
            t.setYBodyRot(180);
            t.setYHeadRot(180);
            t.fallDormant();
            // Down at once, not in its next tick.
            t.setPose(Pose.SWIMMING);
            if (hear) t.abilities().add(Ability.HEAR);
        }
        return two;
    }

    /** One full blow with {@code weapon}, on the ground, at the head of {@code target}: so far up. */
    private static void blow(ServerPlayer p, Item weapon, LivingEntity target, double up) {
        for (var attribute : List.of(Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.ATTACK_KNOCKBACK, Attributes.SWEEPING_DAMAGE_RATIO)) {
            AttributeInstance a = p.getAttribute(attribute);
            List.copyOf(a.getModifiers()).forEach(a::removeModifier);
        }
        ItemStack stack = new ItemStack(weapon);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> p.getAttribute(attribute).addOrUpdateTransientModifier(modifier));
        ObfuscationReflectionHelper.setPrivateValue(LivingEntity.class, p, 1000, "attackStrengthTicker");
        p.setOnGround(true);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0, up, 0));
        p.attack(target);
    }

    /** Standing, with an axe: the one struck in the head dies of the ambush, the one beside it takes a sweep's plain share in the trunk, and wakes. */
    @GameTest(template = FIELD, batch = "blade_sweep")
    public static void twoAsleepAndTheAxe(GameTestHelper h) {
        ServerPlayer p = player(h, 20.5, 14.5, 180);
        for (Item axe : List.of(Weapons.FIRE_AXE.get(), Items.IRON_AXE)) {
            List<Infected> two = asleep(h, false);
            Infected first = two.getFirst(), second = two.getLast();
            blow(p, axe, first, 0.4);
            h.assertTrue(first.isDeadOrDying() && Anatomies.state(first).shattered(), axe + ": the one struck at has " + first.getHealth() + " left");
            h.assertTrue(Math.abs(second.getHealth() - 24.5F) < 1e-3 && !Anatomies.state(second).shattered() && Anatomies.state(second).core(Anatomies.of(second.getType())) == 16,
                    axe + ": the one beside it has " + second.getHealth() + " left");
            h.assertFalse(second.isDormant(), axe + ": the one beside it sleeps on");
            discard(first, second);
        }
        leave(p);
        h.succeed();
    }

    /** His own companion beside the one he strikes at is not hurt by the sweep; struck at herself she is. A companion of nobody's is swept along. */
    @GameTest(template = FIELD, batch = "blade_squad")
    public static void aSweepSparesHisSquad(GameTestHelper h) {
        ServerPlayer p = player(h, 20.5, 14.5, 180);
        List<Infected> two = asleep(h, false);
        var hers = companion(h, 21.4, 12.5, p, null, WeaponClass.NONE);
        var nobodys = companion(h, 19.6, 12.5, null, null, WeaponClass.NONE);
        float whole = hers.getHealth(), other = nobodys.getHealth();
        blow(p, Weapons.FIRE_AXE.get(), two.getFirst(), 0.4);
        h.assertTrue(two.getLast().getHealth() < 30 && nobodys.getHealth() < other, "the axe did not sweep: " + two.getLast().getHealth() + ", " + nobodys.getHealth());
        h.assertTrue(hers.getHealth() == whole, "swept along, his companion has " + hers.getHealth() + " of " + whole);
        blow(p, Weapons.FIRE_AXE.get(), hers, 1);
        h.assertTrue(hers.getHealth() < whole, "struck at, his companion is not hurt");
        two.forEach(Infected::discard);
        discard(hers, nobodys);
        leave(p);
        h.succeed();
    }

    /** Crouching, only the one struck at is struck; but an axe is heard, and wakes the other, and a knife is not. */
    @GameTest(template = FIELD, batch = "blade_quiet")
    public static void crouchingWithTheAxeAndTheKnife(GameTestHelper h) {
        ServerPlayer p = player(h, 20.5, 14.5, 180);
        p.setShiftKeyDown(true);
        for (Item weapon : List.of(Weapons.FIRE_AXE.get(), Weapons.BASEBALL_BAT.get(), Weapons.KITCHEN_KNIFE.get(), Weapons.COMBAT_KNIFE.get())) {
            boolean quiet = weapon == Weapons.KITCHEN_KNIFE.get() || weapon == Weapons.COMBAT_KNIFE.get();
            List<Infected> two = asleep(h, true);
            blow(p, weapon, two.getFirst(), 0.4);
            h.assertTrue(two.getFirst().isDeadOrDying(), weapon + ": the one struck at has " + two.getFirst().getHealth() + " left");
            h.assertTrue(two.getLast().getHealth() == 30 && two.getLast().isDormant() == quiet, weapon + ": the one beside it has " + two.getLast().getHealth() + " left, asleep " + two.getLast().isDormant());
            two.forEach(Infected::discard);
        }
        leave(p);
        h.succeed();
    }

    private static Bandit bandit(GameTestHelper h, double x, double z, String tier, Item... worn) {
        Bandit b = Bandits.BANDIT.get().create(h.getLevel());
        CompoundTag tag = b.saveWithoutId(new CompoundTag());
        tag.putString("tier", "apoc_mobs:" + tier);
        b.load(tag);
        Vec3 at = h.absoluteVec(new Vec3(x, 0, z));
        b.moveTo(at.x, at.y, at.z, 180, 0);
        h.getLevel().addFreshEntity(b);
        b.setNoAi(true);
        b.setYBodyRot(180);
        b.setYHeadRot(180);
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) b.setItemSlot(slot, ItemStack.EMPTY);
        double armour = 0;
        for (Item item : worn) if (item instanceof net.minecraft.world.item.ArmorItem piece) armour += piece.getDefense();
        // What one wears is reckoned in his next tick: here at once.
        b.getAttribute(Attributes.ARMOR).setBaseValue(armour);
        return b;
    }

    /**
     * Behind bandits who do not know of him: the kitchen knife is enough for a thug and for a gunman in all the iron one wears,
     * not for a veteran, though he had nothing on; the combat knife for a veteran in full iron, and not for a boss. The axes,
     * for none of them. And nobody near hears of the one the knife killed; the veteran it did not kill knows who it was.
     */
    @GameTest(template = FIELD, batch = "blade_bandits")
    public static void whomAKnifeIsEnoughFor(GameTestHelper h) {
        ServerPlayer p = player(h, 20.5, 14.5, 180);
        Bandit mate = bandit(h, 22.5, 11, "thug");
        Item[] mail = {Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS}, iron = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
        dies(h, p, Weapons.KITCHEN_KNIFE.get(), bandit(h, 20.5, 12.5, "thug", Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE), true);
        dies(h, p, Weapons.KITCHEN_KNIFE.get(), bandit(h, 20.5, 12.5, "gunman", mail), true);
        dies(h, p, Weapons.COMBAT_KNIFE.get(), bandit(h, 20.5, 12.5, "veteran", iron), true);
        h.assertTrue(mate.awareness().of(p) == null && mate.awareness().clue() == null, "the thug near by knows of it");
        dies(h, p, Weapons.COMBAT_KNIFE.get(), bandit(h, 20.5, 12.5, "anton"), false);
        dies(h, p, Weapons.FIRE_AXE.get(), bandit(h, 20.5, 12.5, "veteran"), false);
        dies(h, p, Items.DIAMOND_AXE, bandit(h, 20.5, 12.5, "veteran"), false);
        Bandit veteran = bandit(h, 20.5, 12.5, "veteran");
        blow(p, Weapons.KITCHEN_KNIFE.get(), veteran, 1.7);
        h.assertTrue(veteran.isAlive() && veteran.getHealth() < 2 && veteran.awareness().of(p) != null, "a veteran with nothing on has " + veteran.getHealth() + " left of a kitchen knife, and knows " + veteran.awareness().known());
        discard(veteran, mate);
        leave(p);
        h.succeed();
    }

    private static void dies(GameTestHelper h, ServerPlayer p, Item weapon, Bandit b, boolean should) {
        blow(p, weapon, b, 1.7);
        h.assertTrue(b.isDeadOrDying() == should, "of " + weapon + " a " + b.tier().name() + " with " + b.getMaxHealth() + " and " + b.getArmorValue() + " armour has " + b.getHealth() + " left");
        b.discard();
    }

    /** What apoc-gear says of its own is what apoc-mobs goes by, though what that says of all axes and all blunt things is said of them too. */
    @GameTest(template = FIELD, batch = "blade_said")
    public static void whatIsSaidOfThem(GameTestHelper h) {
        h.assertValueEqual(Weapon.of(Weapons.KITCHEN_KNIFE.toStack()), new Weapon(5.75F, 0), "the kitchen knife");
        h.assertValueEqual(Weapon.of(Weapons.BASEBALL_BAT.toStack()), new Weapon(2, 6), "the bat");
        h.assertValueEqual(Weapon.of(Weapons.FIRE_AXE.toStack()), new Weapon(2, 12), "the fire axe");
        h.assertValueEqual(Weapon.of(Weapons.COMBAT_KNIFE.toStack()), new Weapon(6, 0), "the combat knife");
        h.succeed();
    }

    /** She defends herself with a knife or a bat as with a sword; her blow is heard as his would be. */
    @GameTest(template = FIELD, batch = "blade_hers", timeoutTicks = 160)
    public static void sheUsesThemToo(GameTestHelper h) {
        CombatGameTests.clean(h);
        ServerPlayer p = player(h, 20.5, 10.5, 0);
        var c = companion(h, 20.5, 12.5, p, null, WeaponClass.NONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Weapons.BASEBALL_BAT.get()));
        var foe = CombatGameTests.standing(h, 20.5, 13.8);
        foe.setInvulnerable(false);
        float before = foe.getHealth();
        List<Float> heard = new ArrayList<>();
        Consumer<NoiseEvent> ear = e -> {
            if (e.source() == c) heard.add(e.loudness());
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, ear);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(foe.getHealth() < before - 1 && c.getMainHandItem().getDamageValue() > 0, "no blow with the bat"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(ear);
                    h.assertTrue(heard.contains(6F), "her bat is heard " + heard);
                    discard(c, foe);
                    leave(p);
                }).thenSucceed();
    }
}
