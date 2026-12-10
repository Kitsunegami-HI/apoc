package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Preset;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Bleeding;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodySync;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The difficulty presets, and switching each subsystem off, in the middle of a world as it would be. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class PresetGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A setting goes by the preset as it is now; one written in the config goes by that. */
    @GameTest(template = EMPTY)
    public static void settingsGoByThePreset(GameTestHelper h) {
        is(h, 90, MedicalConfig.downedTicks() / 20, "seconds downed, out of the box");
        MedicalConfig.with(MedicalConfig.PRESET, Preset.CASUAL, () -> is(h, 180, MedicalConfig.downedTicks() / 20, "seconds downed, casual"));
        MedicalConfig.with(MedicalConfig.PRESET, Preset.HARDCORE, () -> {
            is(h, 60, MedicalConfig.downedTicks() / 20, "seconds downed, hardcore");
            h.assertTrue(MedicalConfig.totemsDisabled() && MedicalConfig.ignoreMaxHealthBonuses(), "hardcore should have the pack rules");
            MedicalConfig.with(MedicalConfig.LETHAL_WOUND_SECONDS, 75, () -> is(h, 75, MedicalConfig.lethalWoundTicks() / 20, "seconds of a lethal wound, written"));
            // A whole number will do for one that need not be.
            MedicalConfig.with(MedicalConfig.BITE_CHANCE.written(), (Object) 1, () -> is(h, 1, MedicalConfig.value(MedicalConfig.BITE_CHANCE), "bite chance, written"));
        });
        is(h, 90, MedicalConfig.downedTicks() / 20, "seconds downed, back again");
        h.succeed();
    }

    /** Parts off: damage, armour and healing are vanilla's, no part is the worse for it, and it still ends in going down. */
    @GameTest(template = EMPTY)
    public static void withoutParts(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        MedicalConfig.without(Subsystem.PARTS, () -> {
            h.assertFalse(body.disabled(Part.LEFT_LEG) || body.heavy(Part.LEFT_LEG), "a leg was still disabled");
            h.assertFalse(BodySync.part(body, Part.LEFT_LEG).disabled(), "the client was told of a disabled leg");
            hurt(player, arrowAt(player, 0.2, 0.1, null), 12);
            is(h, 8, player.getHealth(), "health after an arrow of 12 in the leg");
            is(h, 8, body.health(), "the body's");
            h.assertFalse(body.heavy(Part.CHEST), "the chest was heavily hurt");
            player.heal(5);
            is(h, 13, player.getHealth(), "health after healing 5");
            is(h, 1, body.regen(body.totalMax() / body.maxHealth(), 0.25f) * body.maxHealth() / body.totalMax(), "a heart's half of recovery, past half");
            is(h, 14, body.health(), "health after recovering 1");
            Bodies.apply(player, body);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            // The attribute follows on the player's next tick; the test's players get none.
            player.doTick();
            hurt(player, player.damageSources().mobAttack(new net.minecraft.world.entity.monster.Husk(net.minecraft.world.entity.EntityType.HUSK, h.getLevel())), 5);
            float left = player.getHealth();
            h.assertTrue(left > 9 && left < 9.8f, "a helmet alone should take a little off a blow of 5 anywhere; left " + left);
            hurt(player, player.damageSources().magic(), 30);
            h.assertTrue(body.downed() && player.isAlive(), "should have gone down: " + body);
        });
        leave(player);
        h.succeed();
    }

    /** Downed off: what would down a player kills them. */
    @GameTest(template = EMPTY)
    public static void withoutDowned(GameTestHelper h) {
        ServerPlayer player = survivor(h), written = survivor(h);
        MedicalConfig.without(Subsystem.DOWNED, () -> {
            hurt(player, player.damageSources().magic(), 30);
            h.assertTrue(player.isDeadOrDying() && TestEvents.seen(player).isEmpty(), "a blow to the chest should have killed, not downed: " + Bodies.of(player));
            written.setHealth(0);
            Reconciler.settle(written);
            h.assertTrue(written.isDeadOrDying() && TestEvents.seen(written).isEmpty(), "health written to zero should kill, not down");
        });
        leave(player);
        leave(written);
        h.succeed();
    }

    /** Left to another mod, which calls the death off: apoc-medical goes along, pack rules or not. */
    @GameTest(template = EMPTY)
    public static void downedLeftToAnotherMod(GameTestHelper h) {
        ServerPlayer hit = survivor(h), killed = survivor(h);
        Subsystem.yielding(Subsystem.DOWNED, () -> MedicalConfig.withPackRules(true, false, () -> {
            for (ServerPlayer p : List.of(hit, killed)) p.addTag(TestEvents.OVERTURN);
            hurt(hit, hit.damageSources().magic(), 30);
            // A death of apoc-medical's own (an overdose, the infection), which it would see through.
            DamagePipeline.kill(killed, killed.damageSources().generic());
            for (ServerPlayer p : List.of(hit, killed)) {
                Reconciler.settle(p);
                h.assertTrue(p.isAlive() && TestEvents.seen(p).isEmpty() && !Bodies.of(p).dead() && !DamagePipeline.killing(p),
                        "the other mod should have kept them alive: " + Bodies.of(p));
            }
        }));
        leave(hit);
        leave(killed);
        h.succeed();
    }

    /** Bleeding and fractures off: none are given, and those there do nothing. */
    @GameTest(template = EMPTY)
    public static void withoutWounds(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float[] perPart = {8, 8, 8, 8, 8, 8, 8};
        MedicalConfig.without(Subsystem.BLEEDING, () -> MedicalConfig.without(Subsystem.FRACTURES, () -> {
            for (int i = 0; i < 100; i++) {
                Injuries.inflict(body, arrowAt(player, 1, 0, null), perPart, player.getRandom());
                Injuries.inflict(body, player.damageSources().fall(), perPart, player.getRandom());
            }
            MedicalApi.get().injure(player, Injuries.LIGHT_BLEED, 1, null);
            h.assertFalse(body.wounded(), "wounds were given: " + body);
            body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
            body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
            Conditions.bleed(player);
            is(h, body.totalMax(), body.total(), "health with a heavy bleed switched off");
            h.assertTrue(Bleeding.worst(body) == Bleeding.NONE && Injuries.pain(body) == 0 && Injuries.debuff(body, Part.LEFT_LEG) == 0, "they still did something");
        }));
        Conditions.bleed(player);
        h.assertTrue(body.total() < body.totalMax() && Injuries.debuff(body, Part.LEFT_LEG) > 0, "switched back on, they should do something again");
        leave(player);
        h.succeed();
    }

    /** The infection and overdoses off: none come, and what there was is gone. */
    @GameTest(template = EMPTY)
    public static void withoutInfectionOrOverdose(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setInfection(Infection.end() - 1);
        MedicalConfig.without(Subsystem.INFECTION, () -> Infection.tick(player, body));
        h.assertTrue(player.isAlive() && !body.infected(), "the infection went on: " + body.infection());
        MedicalConfig.without(Subsystem.OVERDOSE, () -> new ItemStack(MedicalItems.PAINKILLER.get()).finishUsingItem(h.getLevel(), player));
        is(h, 0, body.drugLoad(), "drug load with overdoses off");
        new ItemStack(MedicalItems.PAINKILLER.get()).finishUsingItem(h.getLevel(), player);
        is(h, 15, body.drugLoad(), "drug load with them on again");
        leave(player);
        h.succeed();
    }

    private static void is(GameTestHelper h, double expected, double actual, String what) {
        h.assertTrue(Math.abs(expected - actual) < 1e-2, what + ": " + actual + ", expected " + expected);
    }
}
