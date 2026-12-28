package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.PartArmor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Armour by body part (design doc, medical: parts and injuries): only the pieces covering where a hit lands reduce it.
 * The expected numbers are vanilla's armour formula worked by hand: a part protected by 20 armour and 8 toughness (a
 * full diamond set's worth) lets 1.25 of a 5-point hit through.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ArmorGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A helmet alone guards the head as a full diamond set would, and nothing else. */
    @GameTest(template = EMPTY)
    public static void helmetGuardsOnlyTheHead(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        PartArmor.Protection head = PartArmor.protection(player)[Part.HEAD.ordinal()];
        h.assertTrue(head.armor() == 20 && head.toughness() == 8, "a diamond helmet should count as 20 armour and 8 toughness on the head, is " + head);
        h.assertTrue(PartArmor.protection(player)[Part.CHEST.ordinal()].armor() == 0, "the helmet protects the chest");
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 5);
        expectPart(h, body, Part.HEAD, 7 - 1.25f);
        hurt(player, arrowAt(player, 1.2, 0, null), 5);
        expectPart(h, body, Part.CHEST, 14 - 5);
        leave(player);
        h.succeed();
    }

    /** A full set protects every part as vanilla protects the whole player. */
    @GameTest(template = EMPTY)
    public static void fullSetMatchesVanilla(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        for (PartArmor.Protection p : PartArmor.protection(player)) {
            h.assertTrue(p.armor() == 20 && p.toughness() == 8, "every part should have 20 armour and 8 toughness under a full set, one has " + p);
        }
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 5);
        hurt(player, arrowAt(player, 1.2, 0, null), 5);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 5);
        hurt(player, arrowAt(player, 0.3, 0.2, null), 5);
        expectPart(h, body, Part.HEAD, 7 - 1.25f);
        expectPart(h, body, Part.CHEST, 14 - 1.25f);
        expectPart(h, body, Part.LEFT_ARM, 9 - 1.25f);
        expectPart(h, body, Part.RIGHT_LEG, 10 - 1.25f);
        leave(player);
        h.succeed();
    }

    /**
     * Any material's full set protects every part as vanilla's whole set would: iron 15 armour, gold 11, leather 7. Each
     * slot's share comes from the worn piece's own material.
     */
    @GameTest(template = EMPTY)
    public static void everyMaterialsFullSetMatchesVanilla(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Object[][] sets = {
                {15, new Item[] {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS}},
                {11, new Item[] {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS}},
                {7, new Item[] {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS}},
        };
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (Object[] set : sets) {
            Item[] items = (Item[]) set[1];
            for (int i = 0; i < 4; i++) player.setItemSlot(slots[i], new ItemStack(items[i]));
            for (Part p : Part.ALL) {
                float armor = PartArmor.protection(player)[p.ordinal()].armor();
                h.assertTrue(armor == (int) set[0], "a full " + items[0] + " set should give the " + p.id() + " " + set[0] + " armour, gives " + armor);
            }
        }
        leave(player);
        h.succeed();
    }

    /** Scaled armour is held to the attribute's limit of 30, so no hit is turned into healing. */
    @GameTest(template = EMPTY)
    public static void scaledArmourHeldToItsLimit(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.getAttribute(Attributes.ARMOR).addTransientModifier(new AttributeModifier(ApocMedical.id("gametest/armor"), 25, AttributeModifier.Operation.ADD_VALUE));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        h.assertTrue(PartArmor.protection(player)[Part.HEAD.ordinal()].armor() == 30, "the head's armour was not held to 30: " + PartArmor.protection(player)[Part.HEAD.ordinal()]);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 5);
        h.assertTrue(body.hp(Part.HEAD) < 7 && body.hp(Part.HEAD) > 5, "a hit on 30 armour should take a little, the head is at " + body.hp(Part.HEAD));
        leave(player);
        h.succeed();
    }

    /** With fullSetEquivalent off, a piece counts as it is: a diamond helmet is 3 armour and 2 toughness on the head. */
    @GameTest(template = EMPTY)
    public static void literalCoverage(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        Body body = Bodies.of(player);
        MedicalConfig.with(MedicalConfig.FULL_SET_EQUIVALENT, false, () -> {
            PartArmor.Protection head = PartArmor.protection(player)[Part.HEAD.ordinal()];
            h.assertTrue(head.armor() == 3 && head.toughness() == 2, "a diamond helmet as it is should be 3 armour and 2 toughness, is " + head);
            hurt(player, arrowAt(player, 1.6, 0, null), 5);
        });
        // 3 armour against 5 damage at toughness 2: clamp(3 - 5 / 2.5, 0.6, 20) / 25 = 0.04 taken off.
        expectPart(h, body, Part.HEAD, 7 - 4.8f);
        leave(player);
        h.succeed();
    }

    /**
     * A hit over the whole body is reduced part by part: with only a helmet on, the head's share is cut and every other
     * part takes its full share.
     */
    @GameTest(template = EMPTY)
    public static void wholeBodyHitSplitByArmor(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        Body body = Bodies.of(player);
        // Cactus: no direct entity and not in any of apoc-medical's location tags, so it lands over the whole body.
        hurt(player, player.damageSources().cactus(), 7.1f);
        expectPart(h, body, Part.LEFT_LEG, 9);
        expectPart(h, body, Part.CHEST, 12.6f);
        // The head's 0.7 at 20 armour and 8 toughness against a 7.1 hit: 1 - clamp(20 - 7.1 / 4, 4, 20) / 25 of it gets through.
        expectPart(h, body, Part.HEAD, 7 - 0.7f * (1 - (20 - 7.1f / 4) / 25));
        leave(player);
        h.succeed();
    }

    /** Armour from anything but the armour slots (here a plain modifier, as an effect or a mod's gear would add) covers every part. */
    @GameTest(template = EMPTY)
    public static void otherArmourCoversEveryPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.getAttribute(Attributes.ARMOR).addTransientModifier(new AttributeModifier(ApocMedical.id("gametest/armor"), 4, AttributeModifier.Operation.ADD_VALUE));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        PartArmor.Protection[] protection = PartArmor.protection(player);
        h.assertTrue(protection[Part.LEFT_LEG.ordinal()].armor() == 4, "armour from elsewhere does not cover the legs: " + protection[Part.LEFT_LEG.ordinal()]);
        h.assertTrue(protection[Part.HEAD.ordinal()].armor() == 24, "the head should have the helmet's 20 and the other 4: " + protection[Part.HEAD.ordinal()]);
        leave(player);
        h.succeed();
    }

    /** Armour leaves the rest of the pipeline as it was: absorption still soaks what gets past armour first. */
    @GameTest(template = EMPTY)
    public static void armourThenAbsorption(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 5);
        h.assertTrue(Math.abs(player.getAbsorptionAmount() - (4 - 1.25f)) <= Bodies.EPSILON, "absorption should have soaked the 1.25 past the helmet, is " + player.getAbsorptionAmount());
        expectPart(h, body, Part.HEAD, 7);
        leave(player);
        h.succeed();
    }

    private static DamageSource shrapnelAt(ServerPlayer player, Vec3 origin) {
        ResourceKey<DamageType> key = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("gametest/shrapnel"));
        return new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key), null, null, origin);
    }

    /** A 25-point {@code #apoc_medical:hits_each_part} blast in the open deals 25 to every exposed part independently. */
    @GameTest(template = EMPTY)
    public static void eachPartBlastHitsEveryExposedPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Vec3 origin = player.position().add(0.0, 0.5, 1.5);
        hurt(player, shrapnelAt(player, origin), 25.0f);
        for (Part p : Part.ALL) {
            expectPart(h, body, p, 0.0f);
        }
        h.assertTrue(body.downed() || body.dead() || player.isDeadOrDying(),
                "unarmored player hit by 25 per-part blast should be downed or dead: " + body);
        leave(player);
        h.succeed();
    }

    /** Per-part blasts apply part armour independently, respect low cover occlusion, and leave non-bodied mobs single-pool. */
    @GameTest(template = EMPTY)
    public static void eachPartBlastRespectsPartArmorAndCover(GameTestHelper h) {
        // 1) Diamond helmet + chestplate (bare legs) taking 10 per-part in the open:
        //    head/chest/abdomen/arms take 10 * (1 - clamp(20 - 10/4, 4, 20)/25) = 3.0 each; bare legs take 10 -> 0.
        ServerPlayer armored = survivor(h);
        armored.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        armored.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        Body armoredBody = Bodies.of(armored);
        hurt(armored, shrapnelAt(armored, armored.position().add(0.0, 0.5, 1.5)), 10.0f);
        expectPart(h, armoredBody, Part.HEAD, 7.0f - 3.0f);
        expectPart(h, armoredBody, Part.LEFT_LEG, 0.0f);
        expectPart(h, armoredBody, Part.RIGHT_LEG, 0.0f);
        expectPart(h, armoredBody, Part.ABDOMEN, 12.0f - 3.0f);
        leave(armored);

        // 2) Low 1-block stone wall between feet blast (y=minY+0.5) and player: legs & abdomen stay full while exposed head takes damage.
        ServerPlayer covered = survivor(h);
        covered.setPos(h.absoluteVec(new Vec3(4.5, 1.0, 2.5)));
        covered.setYBodyRot(0.0f);
        h.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
        h.setBlock(new BlockPos(3, 1, 3), Blocks.STONE);
        h.setBlock(new BlockPos(5, 1, 3), Blocks.STONE);
        Body coveredBody = Bodies.of(covered);
        Vec3 lowBlast = h.absoluteVec(new Vec3(4.5, 1.5, 7.5));
        hurt(covered, shrapnelAt(covered, lowBlast), 4.0f);
        expectPart(h, coveredBody, Part.LEFT_LEG, 10.0f);
        expectPart(h, coveredBody, Part.RIGHT_LEG, 10.0f);
        expectPart(h, coveredBody, Part.ABDOMEN, 12.0f);
        h.assertTrue(coveredBody.hp(Part.HEAD) < 7.0f, "exposed head above low wall should take damage: " + coveredBody);
        leave(covered);

        // 3) Non-bodied Husk takes a normal single-pool 10 damage hit (not 70!).
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 1, 2));
        float startHp = husk.getHealth();
        ResourceKey<DamageType> key = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("gametest/shrapnel"));
        DamageSource source = new DamageSource(
                h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key),
                null, null, husk.position().add(0.0, 0.5, 1.0));
        husk.hurt(source, 10.0f);
        h.assertTrue(husk.isAlive() && Math.abs((startHp - husk.getHealth()) - 10.0f) <= 2.5f,
                "non-bodied mob should take single-pool ~10 damage, lost " + (startHp - husk.getHealth()));
        h.succeed();
    }

    /** Absorption soaks what a per-part blast deals in all, not one part's worth of it: health and body stay as one. */
    @GameTest(template = EMPTY)
    public static void eachPartBlastThenAbsorption(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 1));
        Body body = Bodies.of(player);
        // 4 to each of the seven parts, 28 in all; 8 of it soaked.
        hurt(player, shrapnelAt(player, player.position().add(0.0, 0.5, 1.5)), 4.0f);
        h.assertTrue(player.getAbsorptionAmount() == 0, "absorption should be used up, is " + player.getAbsorptionAmount());
        h.assertTrue(Math.abs(body.total() - (Part.BASE_TOTAL - 20)) <= 0.01f, "the 20 past absorption should be booked: " + body);
        h.assertTrue(Math.abs(player.getHealth() - body.health()) <= Bodies.EPSILON, "health " + player.getHealth() + " and the body's " + body.health() + " are apart");
        leave(player);
        h.succeed();
    }

    private static void expectPart(GameTestHelper h, Body body, Part part, float hp) {
        h.assertTrue(Math.abs(body.hp(part) - hp) <= Bodies.EPSILON, "expected " + part.id() + " at " + hp + ", have " + body.hp(part) + " in " + body);
    }
}
