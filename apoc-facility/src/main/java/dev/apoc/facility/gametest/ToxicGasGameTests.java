package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.gas.GasProtection;
import dev.apoc.facility.gas.ToxicGasSourceBlockEntity;
import dev.apoc.fx.Smokes;
import dev.apoc.lib.service.GearQuery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;

/** Tests for persistent industrial toxic gas emitters, wall occlusion, filter depletion, and gas suit immunity. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ToxicGasGameTests {
    private static final String EMPTY = "gametest/empty_48";
    private static final BlockPos AT = new BlockPos(12, 2, 12);

    private ToxicGasGameTests() {}

    private static ToxicGasSourceBlockEntity put(GameTestHelper h, BlockPos at, double radius, double height, double strength) {
        h.setBlock(at, FacilityBlocks.TOXIC_GAS_SOURCE.get());
        ToxicGasSourceBlockEntity source = h.getBlockEntity(at);
        CompoundTag data = new CompoundTag();
        data.putDouble("radius", radius);
        data.putDouble("height", height);
        data.putDouble("strength", strength);
        source.loadCustomOnly(data, h.getLevel().registryAccess());
        return source;
    }

    private static void sealBox(GameTestHelper h, BlockPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0 && (dy == 0 || dy == 1)) continue;
                    h.setBlock(center.offset(dx, dy, dz), Blocks.STONE);
                }
            }
        }
    }

    private static GearQuery faceGear(ItemStack faceStack, List<LivingEntity> changedCalls) {
        return new GearQuery() {
            @Override
            public List<ItemStack> worn(LivingEntity wearer) {
                List<ItemStack> list = new ArrayList<>(Collections.nCopies(SLOTS, ItemStack.EMPTY));
                list.set(FACE, faceStack);
                return list;
            }

            @Override
            public void changed(LivingEntity wearer) {
                changedCalls.add(wearer);
            }

            @Override
            public IItemHandlerModifiable carried(LivingEntity wearer) {
                return (IItemHandlerModifiable) EmptyItemHandler.INSTANCE;
            }

            @Override
            public List<ItemStack> takeOff(LivingEntity wearer) {
                return worn(wearer);
            }

            @Override
            public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
                return stack;
            }
        };
    }

    @GameTest(template = EMPTY, batch = "toxic_gas_exposure")
    public static void gasHurtsInsideAndStopsAtWalls(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ToxicGasSourceBlockEntity source = put(h, AT, 6.0, 3.0, 4.0);
        BlockPos walledPos = AT.offset(3, 0, 0);
        sealBox(h, walledPos);

        Villager exposed = h.spawn(EntityType.VILLAGER, AT.offset(-2, 0, 0));
        Villager behindWall = h.spawn(EntityType.VILLAGER, walledPos);
        Villager outside = h.spawn(EntityType.VILLAGER, AT.offset(8, 0, 0));
        Villager above = h.spawn(EntityType.VILLAGER, AT.offset(0, 5, 0));
        Husk infected = h.spawn(EntityType.HUSK, AT.offset(0, 0, 2));

        // Clear any leftover velocity/fall issues
        for (LivingEntity e : List.of(exposed, behindWall, outside, above, infected)) {
            e.setNoGravity(true);
            e.setHealth(e.getMaxHealth());
        }

        try {
            source.pulse(level, false);
            h.assertTrue(exposed.getHealth() < exposed.getMaxHealth(), "exposed villager took no damage");
            h.assertTrue(exposed.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "exposed villager missing slowness");
            h.assertTrue(exposed.hasEffect(MobEffects.WEAKNESS), "exposed villager missing weakness");
            h.assertTrue(behindWall.getHealth() == behindWall.getMaxHealth(), "wall did not block toxic gas");
            h.assertTrue(outside.getHealth() == outside.getMaxHealth(), "villager outside radius took damage");
            h.assertTrue(above.getHealth() == above.getMaxHealth(), "villager above height took damage");
            h.assertTrue(infected.getHealth() == infected.getMaxHealth(), "infected mob took toxic gas damage");
        } finally {
            for (LivingEntity e : List.of(exposed, behindWall, outside, above, infected)) e.discard();
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "toxic_gas_protection")
    public static void masksAndSuitsKeepItOut(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ToxicGasSourceBlockEntity source = put(h, AT, 6.0, 3.0, 4.0);
        Villager victim = h.spawn(EntityType.VILLAGER, AT.offset(1, 0, 0));
        victim.setNoGravity(true);

        try {
            Map<net.minecraft.world.item.Item, GasProtection> masks = Map.of(
                    Items.TURTLE_HELMET, new GasProtection(1.0F, true));
            Set<net.minecraft.world.item.Item> suits = Set.of(
                    Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
            List<LivingEntity> changed = new ArrayList<>();
            GasProtection.overrideForTest(masks, suits, faceGear(ItemStack.EMPTY, changed));

            // 1. Full intact 4-piece suit grants 100% immunity
            victim.setHealth(victim.getMaxHealth());
            victim.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            victim.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            victim.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.LEATHER_LEGGINGS));
            victim.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() == victim.getMaxHealth(), "full gas suit did not block damage");

            // 2. Worn-through suit piece (damageValue == maxDamage - 1) breaks suit immunity
            victim.invulnerableTime = 0;
            victim.getItemBySlot(EquipmentSlot.FEET).setDamageValue(
                    victim.getItemBySlot(EquipmentSlot.FEET).getMaxDamage() - 1);
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() < victim.getMaxHealth(), "worn-through suit still blocked damage");

            // 3. Missing one piece breaks suit immunity
            victim.invulnerableTime = 0;
            victim.setHealth(victim.getMaxHealth());
            victim.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() < victim.getMaxHealth(), "incomplete suit still blocked damage");

            // 4. Filtered mask on HEAD protects and consumes filter without destroying the item
            victim.invulnerableTime = 0;
            victim.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            victim.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
            ItemStack mask = new ItemStack(Items.TURTLE_HELMET);
            mask.setDamageValue(mask.getMaxDamage() - 1);
            victim.setItemSlot(EquipmentSlot.HEAD, mask);
            victim.setHealth(victim.getMaxHealth());
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() == victim.getMaxHealth(), "HEAD filtered mask did not block damage");
            h.assertTrue(!victim.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "depleted mask item was destroyed");
            h.assertTrue(mask.getDamageValue() == mask.getMaxDamage(), "HEAD filter durability was not spent");

            // 5. Depleted filter no longer protects
            victim.invulnerableTime = 0;
            victim.setHealth(victim.getMaxHealth());
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() < victim.getMaxHealth(), "depleted HEAD mask still blocked damage");

            // 6. Filtered mask in GearQuery.FACE protects, consumes filter, and invokes changed()
            victim.invulnerableTime = 0;
            victim.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            ItemStack faceMask = new ItemStack(Items.TURTLE_HELMET);
            GasProtection.overrideForTest(masks, suits, faceGear(faceMask, changed));
            victim.setHealth(victim.getMaxHealth());
            source.pulse(level, true);
            h.assertTrue(victim.getHealth() == victim.getMaxHealth(), "FACE filtered mask did not block damage");
            h.assertTrue(faceMask.getDamageValue() == 1, "FACE filter durability was not spent");
            h.assertTrue(changed.contains(victim), "GearQuery.changed was not called after FACE filter spend");
        } finally {
            GasProtection.clearTestOverrides();
            victim.discard();
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "toxic_gas_block")
    public static void itIsNotThereAndCleansUp(GameTestHelper h) {
        ToxicGasSourceBlockEntity source = put(h, AT, 2.0, 2.0, 0.0);
        BlockPos at = h.absolutePos(AT);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        try {
            BlockState state = h.getBlockState(AT);
            h.assertTrue(
                    state.getShape(h.getLevel(), at, CollisionContext.of(player)).isEmpty()
                            && state.getCollisionShape(h.getLevel(), at).isEmpty(),
                    "it can be touched");
            h.assertTrue(state.getDestroySpeed(h.getLevel(), at) < 0 && !state.canBeReplaced(), "it can be mined, or built over");
            h.assertTrue(state.is(BlockTags.WITHER_IMMUNE) && state.is(BlockTags.DRAGON_IMMUNE), "wither or dragon can break it");
            h.getLevel().explode(null, at.getX() + 1.5, at.getY() + 0.5, at.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
            h.assertTrue(h.getBlockState(AT).equals(state), "an explosion broke it");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FacilityBlocks.TOXIC_GAS_SOURCE.get()));
            h.assertFalse(state.getShape(h.getLevel(), at, CollisionContext.of(player)).isEmpty(), "holder cannot touch it");

            // Optional NBT defaults and clamping
            source.loadCustomOnly(new CompoundTag(), h.getLevel().registryAccess());
            h.assertTrue(source.radius() == 8.0 && source.height() == 3.5 && source.strength() == 1.5, "defaults wrong");
            CompoundTag bad = new CompoundTag();
            bad.putDouble("radius", 0.0);
            bad.putDouble("height", 999.0);
            bad.putDouble("strength", Double.NaN);
            source.loadCustomOnly(bad, h.getLevel().registryAccess());
            h.assertTrue(source.radius() == 1.0 && source.height() == 32.0 && source.strength() == 1.5, "clamping wrong");

            int testSmoke = Smokes.spawn(h.getLevel(), at.getCenter(), 4.0F, 3.0F, 0x8F9E7A, 0.34F, 200, 1.0F);
            h.assertTrue(Smokes.active(testSmoke), "smoke failed to spawn");
            h.setBlock(AT, Blocks.AIR);
            Smokes.remove(testSmoke);
            h.assertFalse(Smokes.active(testSmoke), "smoke handle remained active");
        } finally {
            h.setBlock(AT, Blocks.AIR);
        }
        h.succeed();
    }
}
