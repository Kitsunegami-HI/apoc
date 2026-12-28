package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Injuries and the three stages of injury (design doc, medical: parts and injuries). Injuries come from the shipped
 * injury data; the hits here are big enough that every chance in play is certain, so nothing depends on a roll.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class InjuryGameTests {
    private static final String EMPTY = "gametest/empty";

    /** apoc-medical's own injuries load from its data. */
    @GameTest(template = EMPTY)
    public static void injuryDataLoads(GameTestHelper h) {
        for (ResourceLocation id : List.of(Injuries.LIGHT_BLEED, Injuries.HEAVY_BLEED, Injuries.FRACTURE, Injuries.BURN, Injuries.PAIN)) {
            h.assertTrue(Injuries.get(id) != null, "the injury " + id + " did not load");
        }
        // A tag with an entry that does not exist fails to load as a whole; check each kind tag kept its entries.
        var types = h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        h.assertTrue(types.getHolderOrThrow(DamageTypes.FALLING_ANVIL).is(ApocTags.DamageTypes.BLUNT), "#apoc:blunt did not load");
        h.assertTrue(types.getHolderOrThrow(DamageTypes.ARROW).is(ApocTags.DamageTypes.PIERCING), "#apoc:piercing did not load");
        // Vanilla's melee damage types stay out of the shared kind tags: melee goes by the weapon (HitKinds).
        h.assertFalse(types.getHolderOrThrow(DamageTypes.MOB_ATTACK).is(ApocTags.DamageTypes.SLASHING), "mob_attack is in #apoc:slashing");
        h.assertFalse(types.getHolderOrThrow(DamageTypes.PLAYER_ATTACK).is(ApocTags.DamageTypes.SLASHING), "player_attack is in #apoc:slashing");
        h.assertTrue(new ItemStack(Items.IRON_SWORD).is(ApocTags.Items.SLASHING), "the item tag #apoc:slashing did not load");
        h.succeed();
    }

    /** An infected's claw makes a part bleed ten points more often than its bite (#126); a frozen one's as often as any. */
    @GameTest(template = EMPTY)
    public static void clawsBleedMoreThanBites(GameTestHelper h) {
        for (float damage : new float[] {1, 2.5f, 3, 4.5f}) {
            float bite = lightBleedChance("apoc:bite", damage), claw = lightBleedChance("apoc_mobs:claw", damage);
            h.assertTrue(Math.abs(claw - bite - 0.1f) < 1e-5f, "for " + damage + " damage a claw bleeds " + claw + ", a bite " + bite);
            h.assertTrue(lightBleedChance("apoc_mobs:frost_claw", damage) == claw, "for " + damage + " damage a frozen one's claw bleeds " + lightBleedChance("apoc_mobs:frost_claw", damage));
        }
        h.succeed();
    }

    /** A light bleed stops by itself after 25 seconds; struck again meanwhile it begins anew. A heavy one never does. */
    @GameTest(template = EMPTY)
    public static void aLightBleedStopsByItself(GameTestHelper h) {
        Body body = new Body();
        for (Part part : List.of(Part.LEFT_ARM, Part.RIGHT_ARM)) body.addWound(part, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        for (int i = 0; i < 499; i++) Injuries.age(body);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null && body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) != null, "one stopped too soon: " + body);
        body.addWound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED, 0.5f);
        Injuries.age(body);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "it bleeds on: " + body);
        h.assertTrue(body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) != null, "struck again it stopped all the same: " + body);
        for (int i = 0; i < 499; i++) Injuries.age(body);
        h.assertTrue(body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) == null, "the second bleeds on: " + body);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) != null, "the heavy bleed stopped by itself: " + body);
        h.succeed();
    }

    /** The chance the light bleed's data gives {@code cause} (a damage type or tag) that deals {@code damage}. */
    private static float lightBleedChance(String cause, float damage) {
        return Injuries.get(Injuries.LIGHT_BLEED).causes().stream().filter(c -> c.damage().id().equals(ResourceLocation.parse(cause)))
                .findFirst().orElseThrow().chance(damage);
    }

    /** A fall breaks the legs it lands on (10 on each leg: the fracture's chance is certain). */
    @GameTest(template = EMPTY)
    public static void fallsBreakLegs(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().fall(), 20);
        Body body = Bodies.of(player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null && body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null,
                "a hard fall did not break both legs: " + body);
        h.assertTrue(body.wounds(Part.CHEST).isEmpty(), "a fall hurt the chest: " + body);
        leave(player);
        h.succeed();
    }

    /** An arrow hard enough bleeds the part it strikes, lightly and heavily (lib tag {@code #apoc:piercing}). */
    @GameTest(template = EMPTY)
    public static void piercingBleeds(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 40);
        Body body = Bodies.of(player);
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null && body.wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) != null,
                "the arrow did not bleed the arm: " + body);
        h.assertTrue(body.wounds(Part.CHEST).isEmpty(), "damage passed on from the arm gave the chest a wound: " + body);
        h.assertTrue(body.lastHit() == Part.LEFT_ARM, "the last hit is not on the arm: " + body.lastHit());
        leave(player);
        h.succeed();
    }

    /** Fire burns every part it reaches ({@code #minecraft:is_fire}). */
    @GameTest(template = EMPTY)
    public static void fireBurns(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().inFire(), 50);
        Body body = Bodies.of(player);
        for (Part p : Part.ALL) h.assertTrue(body.wound(p, Injuries.BURN) != null, "the fire did not burn the " + p.id() + ": " + body);
        h.assertTrue(Injuries.pain(body) >= 7 * 1.5f - 1e-3, "seven burns should hurt at least 10.5, pain is " + Injuries.pain(body));
        leave(player);
        h.succeed();
    }

    /** Bleeding takes what its wounds bleed from the part, once a second; vanilla health follows the body. */
    @GameTest(template = EMPTY)
    public static void bleedingDrainsThePart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.CHEST, Injuries.LIGHT_BLEED, 0.5f);
        Conditions.bleed(player);
        expectPart(h, body, Part.LEFT_LEG, 10 - 0.18f);
        expectPart(h, body, Part.CHEST, 14 - 0.015f);
        expectAgree(h, player, 20 * (14 - 0.015f) / 14);
        leave(player);
        h.succeed();
    }

    /** Bleeding that empties the chest downs the player. */
    @GameTest(template = EMPTY)
    public static void bleedingTheChestDowns(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.CHEST, 0.1f);
        Bodies.apply(player, body);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        Conditions.bleed(player);
        h.assertTrue(body.downed() && !player.isDeadOrDying(), "bleeding that emptied the chest did not down: " + body);
        expectAgree(h, player, Body.DOWNED_HEALTH);
        leave(player);
        h.succeed();
    }

    /** Bleeding that empties the head kills once lethal (or without downed), by bleeding. */
    @GameTest(template = EMPTY)
    public static void bleedingTheHeadKills(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.HEAD, 0.1f);
        body.setLethal(true);
        Bodies.apply(player, body);
        body.addWound(Part.HEAD, Injuries.HEAVY_BLEED, 1);
        Conditions.bleed(player);
        h.assertTrue(player.isDeadOrDying(), "bleeding that emptied the head did not kill: " + body);
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.bleeding"),
                "expected to bleed to death, died of " + (death == null ? "nothing" : death.message()));
        leave(player);
        h.succeed();
    }

    /** A downed player does not bleed: the downed clock is the bleeding then. */
    @GameTest(template = EMPTY)
    public static void noBleedingWhileDowned(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().magic(), 30);
        Body body = Bodies.of(player);
        h.assertTrue(body.downed(), "the player was not downed");
        body.addWound(Part.HEAD, Injuries.HEAVY_BLEED, 1);
        Conditions.bleed(player);
        expectPart(h, body, Part.HEAD, 7);
        leave(player);
        h.succeed();
    }

    /**
     * A part below half is heavily hurt: general healing fills it only to half (and every other part fully), and it
     * stays heavily hurt at half. Treatment can take it past half, and then it is lightly hurt again (decision 30).
     */
    @GameTest(template = EMPTY)
    public static void heavyPartsHealOnlyToHalf(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 4);
        hurt(player, player.damageSources().fall(), 4);
        h.assertTrue(body.heavy(Part.HEAD) && !body.heavy(Part.LEFT_LEG), "expected the head heavily hurt and the legs not: " + body);
        player.heal(100);
        expectPart(h, body, Part.HEAD, 3.5f);
        expectPart(h, body, Part.LEFT_LEG, 10);
        h.assertTrue(body.heavy(Part.HEAD), "a head healed to half is no longer heavily hurt");
        expectAgree(h, player, 10);
        h.assertTrue(body.treat(Part.HEAD, 2, false) == 0, "treatment that keeps to the cap went past half");
        body.treat(Part.HEAD, 0.5f, true);
        Bodies.apply(player, body);
        expectPart(h, body, Part.HEAD, 4);
        h.assertFalse(body.heavy(Part.HEAD), "a head treated past half is still heavily hurt");
        player.heal(100);
        expectPart(h, body, Part.HEAD, 7);
        leave(player);
        h.succeed();
    }

    /** A disabled part (at zero) heals by nothing but surgery. */
    @GameTest(template = EMPTY)
    public static void disabledPartsDoNotHeal(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 9);
        h.assertTrue(body.disabled(Part.LEFT_ARM), "an emptied arm is not disabled: " + body);
        player.heal(100);
        expectPart(h, body, Part.LEFT_ARM, 0);
        h.assertTrue(body.treat(Part.LEFT_ARM, 5, true) == 0, "treatment filled a disabled arm");
        leave(player);
        h.succeed();
    }

    /**
     * Fed (food 20, saturated), the body recovers on vanilla's clock: lightly hurt parts at full rate, heavily hurt ones at
     * a quarter, and food is spent for it. One step of 5 saturation is 5/6 health: 71/20 × 5/6 points.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void naturalRecovery(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().fall(), 4);
        hurt(player, arrowAt(player, 1.6, 0, null), 6);
        body.removeWoundsIf((id, w) -> true);
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5);
        float points = 71 / 20f * 5 / 6;
        h.succeedWhen(() -> {
            h.assertTrue(body.hp(Part.LEFT_LEG) > 8, "the legs have not recovered yet: " + body);
            // Light pool: both legs miss 2, so each gets half of the step. Heavy pool: a quarter of the step, head only.
            expectPart(h, body, Part.LEFT_LEG, 8 + points / 2);
            expectPart(h, body, Part.HEAD, 1 + points * MedicalConfig.heavyRegenRate());
            h.assertTrue(player.getFoodData().getExhaustionLevel() > 0 || player.getFoodData().getSaturationLevel() < 5, "recovery cost no food");
            leave(player);
        });
    }

    /** Hurt arms slow attacks, hurt legs slow walking; a fracture doubles its part's, a splint brings it back to once. */
    @GameTest(template = EMPTY)
    public static void debuffs(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 6);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Conditions.ARM_DEBUFF, true, -0.15);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Conditions.ARM_DEBUFF, true, -0.3);
        body.wound(Part.LEFT_ARM, Injuries.FRACTURE).setTreated(true);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Conditions.ARM_DEBUFF, true, -0.15);
        // A fracture on a sound part makes it count as heavily hurt; a disabled part counts as heavily hurt too (its
        // limp and tremor come on top: LimbGameTests).
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1);
        body.set(Part.LEFT_LEG, 0);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Conditions.LEG_DEBUFF, false, -0.1 - 0.1 * 2);
        body.set(Part.RIGHT_LEG, 0);
        Conditions.applyDebuffs(player);
        h.assertFalse(Conditions.canSprint(player), "two disabled legs still let the player sprint");
        h.assertFalse(BodySync.state(player, body).canSprint(), "the client is not told the player cannot sprint");
        body.removeWoundsIf((id, w) -> true);
        body.set(Part.LEFT_ARM, 9);
        body.set(Part.LEFT_LEG, 10);
        body.set(Part.RIGHT_LEG, 10);
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getAttribute(Attributes.ATTACK_SPEED).getModifier(Conditions.ARM_DEBUFF) == null, "a sound body kept the arm debuff");
        h.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(Conditions.LEG_DEBUFF) == null, "a sound body kept the leg debuff");
        leave(player);
        h.succeed();
    }

    /** With the chest heavily hurt, sprinting five seconds in a row leaves the player out of breath. */
    @GameTest(template = EMPTY, timeoutTicks = 140)
    public static void breathless(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.CHEST, 5);
        Bodies.apply(player, body);
        h.onEachTick(() -> {
            if (Conditions.canSprint(player)) player.setSprinting(true);
        });
        h.succeedWhen(() -> {
            h.assertTrue(Conditions.breathless(player), "the player is not out of breath yet");
            h.assertFalse(player.isSprinting() && !Conditions.canSprint(player), "an out-of-breath player kept sprinting");
            h.assertTrue(BodySync.state(player, body).breathless() && !BodySync.state(player, body).canSprint(),
                    "the client is not told the player is out of breath");
            leave(player);
        });
    }

    /** A hurt abdomen makes food go faster; a disabled one also halves what eating gives. */
    @GameTest(template = EMPTY)
    public static void abdomenHunger(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.ABDOMEN, 5);
        player.getFoodData().setExhaustion(0);
        player.causeFoodExhaustion(1);
        h.assertTrue(close(player.getFoodData().getExhaustionLevel(), 1.5f), "a heavily hurt abdomen should make 1 exhaustion 1.5, made " + player.getFoodData().getExhaustionLevel());
        body.set(Part.ABDOMEN, 0);
        player.getFoodData().setExhaustion(0);
        player.causeFoodExhaustion(1);
        h.assertTrue(close(player.getFoodData().getExhaustionLevel(), 3), "a disabled abdomen should make 1 exhaustion 3, made " + player.getFoodData().getExhaustionLevel());
        // Eating bread (5 food, 6 saturation), as vanilla does it: the last use tick, the food, then the finish.
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().setSaturation(0);
        ItemStack bread = new ItemStack(Items.BREAD);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Tick(player, bread, 1));
        player.eat(player.level(), bread);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, bread, 0, ItemStack.EMPTY));
        h.assertTrue(player.getFoodData().getFoodLevel() == 13, "bread with a disabled abdomen should give 3 of 5 food (rounded), food is " + player.getFoodData().getFoodLevel());
        h.assertTrue(close(player.getFoodData().getSaturationLevel(), 3), "bread should give half its 6 saturation, saturation is " + player.getFoodData().getSaturationLevel());
        leave(player);
        h.succeed();
    }

    /** An injury given through MedicalApi goes on the part the last hit landed on. */
    @GameTest(template = EMPTY)
    public static void apiInjuryGoesWhereLastHit(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, arrowAt(player, 0.3, 0.2, null), 1);
        MedicalApi.get().injure(player, Injuries.FRACTURE, 0.5f, null);
        Wound wound = Bodies.of(player).wound(Part.RIGHT_LEG, Injuries.FRACTURE);
        h.assertTrue(wound != null && close(wound.severity(), 0.5f), "the fracture did not go on the leg just hit: " + Bodies.of(player));
        leave(player);
        h.succeed();
    }

    /** An injury with a duration (pain given directly) goes by itself; the rest wait for treatment. */
    @GameTest(template = EMPTY)
    public static void woundsWithADurationGo(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.CHEST, Injuries.PAIN, 1);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        for (int i = 0; i < Injuries.get(Injuries.PAIN).duration(); i++) Injuries.age(body);
        h.assertTrue(body.wound(Part.CHEST, Injuries.PAIN) == null, "pain outlasted its duration");
        h.assertTrue(body.wound(Part.CHEST, Injuries.HEAVY_BLEED) != null, "a heavy bleed went by itself");
        leave(player);
        h.succeed();
    }

    /** The operator commands give a part an injury and take every wound off. */
    @GameTest(template = EMPTY)
    public static void commandInjuresAndCures(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = survivor(h);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical injure " + player.getScoreboardName() + " left_leg apoc_medical:fracture 0.5");
        Body body = Bodies.of(player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null, "the command did not break the leg: " + body);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical cure " + player.getScoreboardName());
        h.assertFalse(body.wounded(), "the command did not take the wounds off: " + body);
        leave(player);
        h.succeed();
    }

    /** What the client is sent: each part's health, state and wounds, and the pain. */
    @GameTest(template = EMPTY)
    public static void stateForTheClient(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 4);
        body.addWound(Part.HEAD, Injuries.LIGHT_BLEED, 1);
        BodyState state = BodySync.state(player, body);
        BodyState.PartState head = state.parts().get(Part.HEAD.ordinal());
        h.assertTrue(close(head.hp(), 3) && close(head.max(), 7) && head.heavy(), "the head is sent wrong: " + head);
        h.assertTrue(head.wounds().size() == 1 && head.wounds().getFirst().injury().equals(Injuries.LIGHT_BLEED), "the head's wound is sent wrong: " + head);
        h.assertTrue(close(state.pain(), 0.5f), "the pain is sent wrong: " + state.pain());
        h.assertTrue(state.canSprint() && !state.downed(), "a standing player is sent as unable to sprint or downed");
        leave(player);
        h.succeed();
    }

    private static void expectModifier(GameTestHelper h, ServerPlayer player, ResourceLocation id, boolean attack, double amount) {
        AttributeModifier m = player.getAttribute(attack ? Attributes.ATTACK_SPEED : Attributes.MOVEMENT_SPEED).getModifier(id);
        h.assertTrue(m != null && Math.abs(m.amount() - amount) < 1e-4, "expected " + id + " at " + amount + ", have " + (m == null ? "none" : m.amount()));
    }

    private static void expectPart(GameTestHelper h, Body body, Part part, float hp) {
        h.assertTrue(close(body.hp(part), hp), "expected " + part.id() + " at " + hp + ", have " + body.hp(part) + " in " + body);
    }

    private static void expectAgree(GameTestHelper h, ServerPlayer player, float health) {
        Body body = Bodies.of(player);
        h.assertTrue(close(player.getHealth(), health), "expected health " + health + ", have " + player.getHealth() + " for " + body);
        h.assertTrue(close(player.getHealth(), body.health()), "vanilla health " + player.getHealth() + " and the body's " + body.health() + " disagree");
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) <= Bodies.EPSILON;
    }
}
