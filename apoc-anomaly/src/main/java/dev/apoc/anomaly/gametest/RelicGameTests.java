package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.relic.Effects;
import dev.apoc.anomaly.relic.Glow;
import dev.apoc.anomaly.relic.Relic;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.anomaly.relic.Relics;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.RadiationQuery;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What relics do, by where they are. Each alone in its batch: they all look at the whole server's. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class RelicGameTests {
    private static final String ROOM = "gametest/field";

    private static double dose(GameTestHelper h, Vec3 at) {
        return RadiationQuery.get().at(h.getLevel(), at);
    }

    /** 辉光二十面体 gives off radiation on whoever has it and lying about, less further off, and none from inside a box. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_radiation")
    public static void theIcosahedronRadiates(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        ItemStack relic = new ItemStack(RelicItems.GLOW_ICOSAHEDRON.get());
        Relics.look(h.getLevel().getServer(), true);
        h.assertTrue(dose(h, p.position()) == 0, "radiation without it");
        p.getInventory().setItem(20, relic.copy());
        Relics.look(h.getLevel().getServer(), true);
        double most = dose(h, p.position()), near = dose(h, p.position().add(2, 0, 0)), far = dose(h, p.position().add(4.1, 0, 0));
        h.assertTrue(most > 0 && near > 0 && near < most && far == 0, "in the pack: " + most + ", " + near + ", " + far);
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(relic.copy())));
        p.getInventory().setItem(20, box);
        Relics.look(h.getLevel().getServer(), true);
        h.assertTrue(dose(h, p.position()) == 0, "through a box");
        Vec3 there = h.absoluteVec(new Vec3(12.5, 2, 12.5));
        ItemEntity lies = new ItemEntity(h.getLevel(), there.x, there.y, there.z, relic.copy(), 0, 0, 0);
        h.getLevel().addFreshEntity(lies);
        Relics.look(h.getLevel().getServer(), true);
        h.assertTrue(dose(h, there) == most, "lying: " + dose(h, there));
        lies.discard();
        Relics.look(h.getLevel().getServer(), true);
        h.assertTrue(dose(h, there) == 0, "gone: " + dose(h, there));
        TestPlayers.leave(p);
        h.succeed();
    }

    /**
     * 辉光二十面体 lights up where it lies and whoever holds it, wherever they go; put away it does not, and nothing is left
     * of the light where it was. It takes no block's place but air's, and one nothing asks for goes out by itself.
     */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_glow", timeoutTicks = 80)
    public static void theIcosahedronLightsUpWhereItIs(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RelicItems.GLOW_ICOSAHEDRON.get()));
        glow(level);
        BlockPos by = new BlockPos(3, 2, 3), then = new BlockPos(9, 2, 3), left = new BlockPos(14, 3, 14);
        h.assertTrue(h.getBlockState(by).is(Glow.LIGHT) && h.getBlockState(by).getLightEmission() == 10, "in hand: " + h.getBlockState(by));
        Vec3 to = h.absoluteVec(new Vec3(9.5, 2, 3.5));
        p.moveTo(to.x, to.y, to.z);
        h.setBlock(then, Blocks.SHORT_GRASS);
        glow(level);
        h.assertBlockPresent(Blocks.SHORT_GRASS, then);
        h.assertTrue(h.getBlockState(by).isAir() && h.getBlockState(then.above()).is(Glow.LIGHT), "gone on: " + h.getBlockState(by) + ", over the grass " + h.getBlockState(then.above()));
        p.getInventory().setItem(20, p.getMainHandItem().copy());
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        glow(level);
        h.assertTrue(h.getBlockState(then.above()).isAir(), "put away: " + h.getBlockState(then.above()));
        TestPlayers.leave(p);
        h.setBlock(left, Glow.LIGHT.get());
        h.succeedWhen(() -> h.assertTrue(h.getBlockState(left).isAir(), "one nothing asks for is still alight"));
    }

    private static void glow(ServerLevel level) {
        Relics.look(level.getServer(), false);
        Glow.follow(level.getServer().getAllLevels());
    }

    /**
     * A companion's do what a player's do: what they do to her, to those near her, to the place and the anomalies there; in
     * hand and not; and nothing once she has none, or is gone. A pig's do nothing.
     */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_companion")
    public static void companionsCarryThemToo(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer p = TestPlayers.join(h, new Vec3(5.5, 2, 3.5));
        // #apoc:gametest/companions: a companion, here.
        Mob her = h.spawnWithNoFreeWill(EntityType.POLAR_BEAR, new BlockPos(3, 2, 3)), pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(12, 2, 12));
        Relic does = new Relic(List.of(
                new Relic.Working(Set.of(Relic.Where.CARRIED), Relic.Whom.HOLDER, 0, new Effects.Attributed(Attributes.KNOCKBACK_RESISTANCE, 0.25, AttributeModifier.Operation.ADD_VALUE)),
                new Relic.Working(Set.of(Relic.Where.HELD), Relic.Whom.OTHERS, 5, new Effects.Potion(MobEffects.GLOWING, 0, 60, false)),
                new Relic.Working(Set.of(Relic.Where.CARRIED), Relic.Whom.ALL, 0, new Effects.Noise(20, 1))));
        List<NoiseEvent> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<NoiseEvent> listen = heard::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listen);
        Relics.setForTests(Items.NETHER_STAR, does);
        double before = her.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        try {
            ItemStack relic = new ItemStack(RelicItems.GLOW_ICOSAHEDRON.get());
            pig.setItemSlot(EquipmentSlot.MAINHAND, relic.copy());
            her.setItemSlot(EquipmentSlot.MAINHAND, relic.copy());
            glow(level);
            h.assertTrue(dose(h, her.position()) > 0 && dose(h, p.position()) > 0, "hers: " + dose(h, her.position()) + ", beside her " + dose(h, p.position()));
            h.assertTrue(h.getBlockState(new BlockPos(3, 2, 3)).is(Glow.LIGHT), "no light in her hand: " + h.getBlockState(new BlockPos(3, 2, 3)));
            h.assertTrue(dose(h, pig.position()) == 0, "a pig's: " + dose(h, pig.position()));
            her.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHER_STAR));
            Relics.look(level.getServer(), true);
            h.assertTrue(dose(h, her.position()) == 0, "put down: " + dose(h, her.position()));
            h.assertTrue(her.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == before + 0.25 && !p.hasEffect(MobEffects.GLOWING), "not in hand: " + her.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            h.assertTrue(heard.size() == 1 && heard.getFirst().source() == her, "it makes a noise, hers: " + heard);
            her.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            her.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.NETHER_STAR));
            Relics.look(level.getServer(), true);
            h.assertTrue(p.hasEffect(MobEffects.GLOWING) && !her.hasEffect(MobEffects.GLOWING), "in hand: others near, not her");
            her.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            Relics.look(level.getServer(), true);
            h.assertTrue(her.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == before, "given away: " + her.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            her.setItemSlot(EquipmentSlot.MAINHAND, relic.copy());
            Relics.look(level.getServer(), true);
            Vec3 there = her.position();
            her.discard();
            Relics.look(level.getServer(), true);
            h.assertTrue(dose(h, there) == 0, "she is gone: " + dose(h, there));
        } finally {
            Relics.setForTests(Items.NETHER_STAR, null);
            NeoForge.EVENT_BUS.unregister(listen);
            her.discard();
            pig.discard();
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** What changes an attribute, or keeps an effect on, begins as it is taken up and ends as it is put away. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_holder")
    public static void whatItDoesEndsWithIt(GameTestHelper h) {
        var server = h.getLevel().getServer();
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        Relic does = new Relic(List.of(
                new Relic.Working(Set.of(Relic.Where.HELD), Relic.Whom.HOLDER, 0, new Effects.Attributed(Attributes.JUMP_STRENGTH, 0.5, AttributeModifier.Operation.ADD_VALUE)),
                new Relic.Working(Set.of(Relic.Where.CARRIED), Relic.Whom.OTHERS, 5, new Effects.Potion(MobEffects.GLOWING, 0, 60, false))));
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new net.minecraft.core.BlockPos(5, 2, 3)), away = h.spawnWithNoFreeWill(EntityType.PIG, new net.minecraft.core.BlockPos(12, 2, 12));
        double before = p.getAttributeValue(Attributes.JUMP_STRENGTH);
        Relics.setForTests(Items.NETHER_STAR, does);
        try {
            p.getInventory().setItem(20, new ItemStack(Items.NETHER_STAR));
            Relics.look(server, true);
            h.assertTrue(p.getAttributeValue(Attributes.JUMP_STRENGTH) == before, "in the pack it does what it does in hand");
            h.assertTrue(pig.hasEffect(MobEffects.GLOWING) && !p.hasEffect(MobEffects.GLOWING) && !away.hasEffect(MobEffects.GLOWING), "others near, not its holder, not those far off");
            p.getInventory().setItem(20, ItemStack.EMPTY);
            p.getInventory().setItem(p.getInventory().selected, new ItemStack(Items.NETHER_STAR, 2));
            Relics.look(server, false);
            h.assertTrue(p.getAttributeValue(Attributes.JUMP_STRENGTH) == before + 0.5, "in hand: " + p.getAttributeValue(Attributes.JUMP_STRENGTH));
            p.getInventory().setItem(20, new ItemStack(Items.NETHER_STAR));
            Relics.look(server, true);
            h.assertTrue(p.getAttributeValue(Attributes.JUMP_STRENGTH) == before + 0.5, "two are twice one: " + p.getAttributeValue(Attributes.JUMP_STRENGTH));
            p.getInventory().clearContent();
            Relics.look(server, false);
            h.assertTrue(p.getAttributeValue(Attributes.JUMP_STRENGTH) == before, "put away: " + p.getAttributeValue(Attributes.JUMP_STRENGTH));
        } finally {
            Relics.setForTests(Items.NETHER_STAR, null);
        }
        TestPlayers.leave(p);
        h.succeed();
    }

    /** One makes noises near it quieter; one makes some itself; one rouses the anomalies near. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_place")
    public static void whatItDoesToThePlace(GameTestHelper h) {
        var server = h.getLevel().getServer();
        Vec3 at = h.absoluteVec(new Vec3(8.5, 2, 8.5));
        Relic does = new Relic(List.of(
                new Relic.Working(Set.of(Relic.Where.LYING), Relic.Whom.ALL, 4, new Effects.Quiet(0.5f)),
                new Relic.Working(Set.of(Relic.Where.LYING), Relic.Whom.ALL, 0, new Effects.Noise(20, 1)),
                new Relic.Working(Set.of(Relic.Where.LYING), Relic.Whom.ALL, 3, new Effects.Rouse())));
        List<NoiseEvent> heard = new java.util.ArrayList<>();
        java.util.function.Consumer<NoiseEvent> listen = heard::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listen);
        AnomalyEntity near = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("crusher"), at.add(4, 1, 0), Placement.NONE, null), far = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("crusher"), at.add(-6, 1, 0), Placement.NONE, null);
        h.getLevel().addFreshEntity(near);
        h.getLevel().addFreshEntity(far);
        Relics.setForTests(Items.NETHER_STAR, does);
        ItemEntity lies = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.NETHER_STAR), 0, 0, 0);
        try {
            h.getLevel().addFreshEntity(lies);
            Relics.look(server, true);
            h.assertTrue(heard.size() == 1 && heard.getFirst().loudness() == 10, "its own noise, itself halved: " + heard.stream().map(NoiseEvent::loudness).toList());
            heard.clear();
            NoiseEvent.post(h.getLevel(), at.add(3, 0, 0), 40, ApocAnomaly.id("gametest"), null);
            NoiseEvent.post(h.getLevel(), at.add(7, 0, 0), 40, ApocAnomaly.id("gametest"), null);
            h.assertTrue(heard.get(0).loudness() == 20 && heard.get(1).loudness() == 40, "near and far: " + heard.stream().map(NoiseEvent::loudness).toList());
            h.assertTrue(near.phase() == AnomalyEntity.Phase.DISCHARGING && far.phase() == AnomalyEntity.Phase.CALM, "roused: " + near.phase() + ", " + far.phase());
        } finally {
            Relics.setForTests(Items.NETHER_STAR, null);
            NeoForge.EVENT_BUS.unregister(listen);
            lies.discard();
            near.discard();
            far.discard();
            Relics.look(server, false);
        }
        h.succeed();
    }
}
