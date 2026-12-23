package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.Risen;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Those who get up ({@link Risen}), by a damage type of the tests' own in {@code #apoc_mobs:turns}. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class RisenGameTests {
    private static final ResourceKey<DamageType> TURNING = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/turning"));
    /** In the arena: outside a test's own ground nothing may tick. */
    private static final Vec3 AT = new Vec3(8.5, 0, 4.5);

    /** A player gets up with their face and all they had, the worn worn and the held held, and nothing lies about. Killed, it leaves each thing once. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void playersGetUp(GameTestHelper h) {
        ServerPlayer player = TestPlayers.fighter(h, AT);
        // A joining player cannot be hurt for three seconds.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        player.getInventory().selected = 3;
        player.getInventory().setItem(3, new ItemStack(Items.IRON_SWORD));
        player.getInventory().setItem(20, new ItemStack(Items.BREAD, 7));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        // Something from a slot of another mod's.
        java.util.function.Consumer<LivingDropsEvent> extra = e -> {
            if (e.getEntity() == player) e.getDrops().add(new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.CLOCK)));
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingDropsEvent.class, extra);
        try {
            turn(h, player);
        } finally {
            NeoForge.EVENT_BUS.unregister(extra);
        }
        h.assertTrue(player.isDeadOrDying() && player.getInventory().isEmpty(), "the dead player still has " + player.getInventory().items);
        List<Risen> all = near(h, player, Risen.class);
        h.assertTrue(all.size() == 1, "got up: " + all);
        h.assertTrue(near(h, player, ItemEntity.class).isEmpty(), "dropped " + near(h, player, ItemEntity.class));
        Risen risen = copy(h, all.getFirst());
        h.assertTrue(risen.owner().equals(Optional.of(player.getUUID())) && risen.getCustomName().getString().equals(player.getGameProfile().getName()),
                "it is " + risen.owner() + ", " + risen.getCustomName());
        wears(h, risen, EquipmentSlot.MAINHAND, Items.IRON_SWORD);
        wears(h, risen, EquipmentSlot.OFFHAND, Items.SHIELD);
        wears(h, risen, EquipmentSlot.HEAD, Items.GOLDEN_HELMET);
        wears(h, risen, EquipmentSlot.FEET, Items.LEATHER_BOOTS);
        wears(h, risen, EquipmentSlot.CHEST, Items.AIR);
        h.assertTrue(risen.isPersistenceRequired() && !risen.isDormant(), "it may go by itself, or sleeps");
        risen.hurt(risen.damageSources().genericKill(), Float.MAX_VALUE);
        List<ItemEntity> left = near(h, player, ItemEntity.class);
        for (ItemStack stack : List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD), new ItemStack(Items.GOLDEN_HELMET),
                new ItemStack(Items.LEATHER_BOOTS), new ItemStack(Items.BREAD, 7), new ItemStack(Items.CLOCK))) {
            h.assertTrue(left.stream().filter(e -> e.getItem().is(stack.getItem()) && e.getItem().getCount() == stack.getCount()).count() == 1, stack + " is not once in what it left: " + left);
        }
        h.assertTrue(left.size() == 6, "it left " + left);
        left.forEach(Entity::discard);
        risen.discard();
        TestPlayers.leave(player);
        h.succeed();
    }

    /** Anyone else gets up as a common infected, awake. Of the infected themselves, and by any other death, nobody does. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void othersGetUp(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, AT);
        turn(h, pig);
        List<Infected> all = near(h, pig, Infected.class);
        h.assertTrue(all.size() == 1 && all.getFirst().getType() == InfectedTypes.SHAMBLER.get() && !all.getFirst().isDormant(), "got up: " + all);
        turn(h, all.getFirst());
        Pig other = h.spawn(EntityType.PIG, AT);
        other.hurt(other.damageSources().genericKill(), Float.MAX_VALUE);
        ServerPlayer player = TestPlayers.fighter(h, AT);
        player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(near(h, pig, Infected.class).stream().noneMatch(LivingEntity::isAlive), "got up too: " + near(h, pig, Infected.class));
        near(h, pig, Entity.class).stream().filter(e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
        TestPlayers.leave(player);
        h.succeed();
    }

    /** As it is once saved and loaded; the first is taken away. */
    private static Risen copy(GameTestHelper h, Risen risen) {
        CompoundTag tag = new CompoundTag();
        risen.saveWithoutId(tag);
        risen.discard();
        Risen copy = InfectedTypes.RISEN.get().create(h.getLevel());
        copy.load(tag);
        h.getLevel().addFreshEntity(copy);
        return copy;
    }

    private static void turn(GameTestHelper h, LivingEntity entity) {
        // Not so hard that it breaks their armour.
        entity.setHealth(0.1F);
        entity.hurt(new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TURNING)), 4);
    }

    private static void wears(GameTestHelper h, Risen risen, EquipmentSlot slot, Item item) {
        h.assertTrue(risen.getItemBySlot(slot).is(item), "in " + slot + " it has " + risen.getItemBySlot(slot));
    }

    private static <T extends Entity> List<T> near(GameTestHelper h, Entity where, Class<T> type) {
        return h.getLevel().getEntitiesOfClass(type, where.getBoundingBox().inflate(3));
    }
}
