package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.log.ViolationLog;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.HealthWrites;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The damage pipeline's GameTests (design doc, testing: absorption, reconciliation, downed, totems). Each runs in one
 * tick unless it says otherwise, so the pack rules a test sets cannot leak into another.
 * Run with {@code ./gradlew :apoc-medical:runGameTestServer}, or {@code /test runall} in a dev client.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class MedicalGameTests {
    private static final String EMPTY = "gametest/empty";
    /** Health per point of part health, for a player with the vanilla 20. */
    private static final float PER_POINT = Body.BASE_HEALTH / Part.BASE_TOTAL;
    /** The abdomen's share of what an empty limb passes on: its size against the chest's. */
    private static final float ABDOMEN_SHARE = 12f / 26f;

    /** The mod loads with the lib it embeds. */
    @GameTest(template = EMPTY)
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMedical.MODID), "apoc-medical is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-medical");
        h.succeed();
    }

    /** Alone, the mod plays as plain survival: both pack rules start off. */
    @GameTest(template = EMPTY)
    public static void packRulesOffByDefault(GameTestHelper h) {
        h.assertFalse(MedicalConfig.totemsDisabled(), "totems are disabled without the pack");
        h.assertFalse(MedicalConfig.ignoreMaxHealthBonuses(), "max health bonuses are ignored without the pack");
        h.succeed();
    }

    /** apoc-medical provides the lib's MedicalApi: injuries go on the body; an entity without one gets the fallback. */
    @GameTest(template = EMPTY)
    public static void providesMedicalApi(GameTestHelper h) {
        h.assertTrue(ApocServices.present(MedicalApi.KEY), "apoc-medical does not provide MedicalApi");
        ServerPlayer player = survivor(h);
        MedicalApi api = MedicalApi.get();
        ResourceLocation bleed = ApocMedical.id("gametest/bleed");
        h.assertFalse(api.isDowned(player), "a fresh player is downed");
        api.injure(player, bleed, 0.4f, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100));
        // Nothing has hit this player yet, so an injury without a part goes on the chest.
        Wound wound = Bodies.of(player).wound(Part.CHEST, bleed);
        h.assertTrue(wound != null && wound.severity() == 0.4f, "the injury was not kept on the chest: " + Bodies.of(player));
        h.assertFalse(player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "the fallback was applied with apoc-medical installed");
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        api.injure(zombie, bleed, 0.4f, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100));
        h.assertTrue(zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "an entity without a body did not get the fallback");
        leave(player);
        h.succeed();
    }

    /** Absorption soaks damage first, as in vanilla; only what gets past it reaches the body. */
    @GameTest(template = EMPTY)
    public static void absorptionSoaksFirst(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
        h.assertTrue(player.getAbsorptionAmount() == 4, "expected 4 absorption, have " + player.getAbsorptionAmount());
        hurt(player, player.damageSources().generic(), 3);
        Body body = Bodies.of(player);
        h.assertTrue(close(player.getAbsorptionAmount(), 1), "absorption should be down to 1, is " + player.getAbsorptionAmount());
        h.assertTrue(player.getHealth() == Body.BASE_HEALTH, "health dropped behind absorption: " + player.getHealth());
        h.assertTrue(body.total() == Part.BASE_TOTAL, "absorbed damage reached the body: " + body);
        hurt(player, player.damageSources().generic(), 5);
        h.assertTrue(player.getAbsorptionAmount() == 0, "absorption should be used up, is " + player.getAbsorptionAmount());
        h.assertTrue(close(body.total(), Part.BASE_TOTAL - 4), "the 4 past absorption should be booked: " + body);
        expectAgree(h, player, (Part.BASE_TOTAL - 4) * PER_POINT);
        leave(player);
        h.succeed();
    }

    /** Falls land on the legs, drowning on the chest and abdomen, arrows where they strike; health is the share left. */
    @GameTest(template = EMPTY)
    public static void partsBookWhereHit(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().fall(), 4);
        expectPart(h, body, Part.LEFT_LEG, 8);
        expectPart(h, body, Part.RIGHT_LEG, 8);
        expectAgree(h, player, 20);
        hurt(player, player.damageSources().drown(), 2.6f);
        expectPart(h, body, Part.CHEST, 12.6f);
        expectPart(h, body, Part.ABDOMEN, 10.8f);
        hurt(player, arrowAt(player, 1.6, 0, null), 3);
        expectPart(h, body, Part.HEAD, 4);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 2);
        expectPart(h, body, Part.LEFT_ARM, 7);
        hurt(player, arrowAt(player, 1.2, 0, null), 1);
        expectPart(h, body, Part.CHEST, 11.6f);
        expectPart(h, body, Part.RIGHT_ARM, 9);
        // Health follows the emptier of the head (4 of 7) and the chest (11.6 of 14).
        expectAgree(h, player, 20 * 4 / 7f);
        leave(player);
        h.succeed();
    }

    /** Heals fill each part in proportion to what it is missing. */
    @GameTest(template = EMPTY)
    public static void healsFillWhatIsMissing(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().fall(), 6);
        hurt(player, player.damageSources().drown(), 2.6f);
        // Missing: 3 from each leg, 1.4 from the chest, 1.2 from the abdomen.
        player.heal(2);
        expectPart(h, body, Part.LEFT_LEG, 7 + 2 * 3 / 8.6f);
        expectPart(h, body, Part.CHEST, 12.6f + 2 * 1.4f / 8.6f);
        expectPart(h, body, Part.HEAD, 7);
        expectAgree(h, player, 20 * (12.6f + 2 * 1.4f / 8.6f) / 14);
        leave(player);
        h.succeed();
    }

    /** The combat tracker and kill credit work as in vanilla, since vanilla still applies the damage. */
    @GameTest(template = EMPTY)
    public static void combatRecordAndKillCredit(GameTestHelper h) {
        Zombie shooter = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        ServerPlayer player = survivor(h);
        // On the arm: vanilla health does not move, so apoc-medical keeps the combat record itself.
        hurt(player, arrowAt(player, 1.2, -0.5, shooter), 2);
        expectAgree(h, player, 20);
        h.assertTrue(player.getLastHurtByMob() == shooter, "the shooter is not the last attacker");
        h.assertTrue(player.getCombatTracker().getDeathMessage().getContents() instanceof TranslatableContents t
                && t.getKey().equals("death.attack.arrow"), "the combat tracker did not record the arrow: " + player.getCombatTracker().getDeathMessage());
        // Head at zero kills outright when downed is disabled; see RescueGameTests for coma when downed is on.
        MedicalConfig.without(Subsystem.DOWNED, () -> hurt(player, arrowAt(player, 1.6, 0, shooter), 7));
        h.assertTrue(player.isDeadOrDying(), "the head gave out and the player lives: " + Bodies.of(player));
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null, "the player died without a death event going ahead");
        h.assertTrue(death.message().equals("death.attack.arrow"), "expected death by the arrow, the death message is " + death.message());
        h.assertTrue(death.killer() == shooter, "the death is not credited to the shooter but to " + death.killer());
        h.assertFalse(Bodies.of(player).downed(), "a player killed outright is downed");
        leave(player);
        h.succeed();
    }

    /** The chest giving out downs the player rather than killing; a downed player who then dies is a final death. */
    @GameTest(template = EMPTY)
    public static void chestDowns(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().magic(), 30);
        Body body = Bodies.of(player);
        h.assertTrue(body.downed(), "an empty chest did not down the player: " + body);
        h.assertTrue(MedicalApi.get().isDowned(player), "MedicalApi does not see the player downed");
        h.assertFalse(player.isDeadOrDying(), "a downed player is dead");
        expectPart(h, body, Part.ABDOMEN, 0);
        expectPart(h, body, Part.CHEST, 0);
        expectAgree(h, player, Body.DOWNED_HEALTH);
        h.assertTrue(TestEvents.seen(player).equals(List.of("down")), "expected one Down event, saw " + TestEvents.seen(player));
        player.kill();
        h.assertTrue(player.isDeadOrDying(), "a downed player survived /kill");
        h.assertTrue(TestEvents.seen(player).equals(List.of("down", "die")), "expected Down then Die, saw " + TestEvents.seen(player));
        leave(player);
        h.succeed();
    }

    /** A death apoc-medical did not decide (a direct die(), health set to zero) downs the player instead. */
    @GameTest(template = EMPTY)
    public static void unexplainedDeathDowns(GameTestHelper h) {
        ServerPlayer direct = survivor(h);
        long refused = count(DamagePipeline.UNEXPLAINED_DEATH);
        direct.die(direct.damageSources().generic());
        h.assertFalse(direct.isDeadOrDying(), "a die() past the body killed the player");
        h.assertTrue(Bodies.of(direct).downed(), "a die() past the body did not down the player");
        expectAgree(h, direct, Body.DOWNED_HEALTH);
        h.assertTrue(count(DamagePipeline.UNEXPLAINED_DEATH) > refused, "the unexplained death was not logged");

        // A write of zero is refused as it comes, so no client is ever told zero; the player is downed next settle.
        ServerPlayer zeroed = survivor(h);
        refused = count(DamagePipeline.UNEXPLAINED_DEATH);
        zeroed.setHealth(0);
        h.assertTrue(zeroed.getHealth() == Body.BASE_HEALTH, "a write of zero landed: health is " + zeroed.getHealth());
        h.assertTrue(!HealthWrites.TRACING || HealthWrites.peekTrace(zeroed) != null, "the refused write was not traced");
        Reconciler.settle(zeroed);
        h.assertFalse(zeroed.isDeadOrDying(), "health set to zero killed the player");
        h.assertTrue(Bodies.of(zeroed).downed(), "health set to zero did not down the player");
        expectAgree(h, zeroed, Body.DOWNED_HEALTH);
        h.assertTrue(count(DamagePipeline.UNEXPLAINED_DEATH) > refused, "the refused death was not logged");

        // The server's own pass downs them without anyone settling by hand.
        ServerPlayer later = survivor(h);
        later.setHealth(0);
        h.runAfterDelay(1, () -> {
            h.assertTrue(Bodies.of(later).downed(), "a refused write of zero did not down the player by the next tick");
            expectAgree(h, later, Body.DOWNED_HEALTH);
            leave(direct);
            leave(zeroed);
            leave(later);
            h.succeed();
        });
    }

    /** A write that is not a number is refused; the body and health stay numbers. */
    @GameTest(template = EMPTY)
    public static void nanWritesRefused(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, arrowAt(player, 1.6, 0, null), 3.5f);
        player.setHealth(Float.NaN);
        h.assertTrue(player.getHealth() == 10, "a NaN write changed health to " + player.getHealth());
        Body body = Reconciler.settle(player);
        h.assertTrue(Float.isFinite(body.total()), "the body took a NaN: " + body);
        expectAgree(h, player, 10);
        player.kill();
        h.assertTrue(player.isDeadOrDying(), "the player can no longer be killed");
        leave(player);
        h.succeed();
    }

    /**
     * Downed from under the downed health (1): the damage vanilla is told is never less than the absorption, apoc-medical
     * writes the rise itself, absorption is used up properly and nothing is left over for the reconciliation.
     */
    @GameTest(template = EMPTY)
    public static void downedFromUnderOneHealth(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 6.7f);
        h.assertTrue(player.getHealth() < 1, "expected health under 1, have " + player.getHealth());
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
        hurt(player, player.damageSources().magic(), 30);
        h.assertTrue(body.downed(), "the player was not downed: " + body);
        h.assertTrue(player.getHealth() == Body.DOWNED_HEALTH, "a player downed from under 1 has health " + player.getHealth());
        h.assertTrue(player.getAbsorptionAmount() == 0, "absorption should be used up, is " + player.getAbsorptionAmount());
        expectPart(h, body, Part.HEAD, 0.3f);
        long reconciled = count(Reconciler.GUARD);
        Reconciler.settle(player);
        h.assertTrue(count(Reconciler.GUARD) == reconciled, "the downing left a difference for the reconciliation");
        expectPart(h, body, Part.HEAD, 0.3f);
        leave(player);
        h.succeed();
    }

    /** The downed clock: a downed player who is not got up in time bleeds out, a final death. */
    @GameTest(template = EMPTY)
    public static void downedBleedOut(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().magic(), 30);
        Body body = Bodies.of(player);
        h.assertTrue(body.downedTicks() == MedicalConfig.downedTicks() && MedicalConfig.downedTicks() == 90 * 20,
                "expected a 90-second clock, have " + body.downedTicks() + " ticks");
        body.setDownedTicks(3);
        h.runAfterDelay(5, () -> {
            h.assertTrue(player.isDeadOrDying(), "the clock ran out and the player lives: " + body);
            TestEvents.Death death = TestEvents.death(player);
            h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.bleed_out"),
                    "expected to bleed out, died of " + (death == null ? "nothing" : death.message()));
            h.assertTrue(TestEvents.seen(player).equals(List.of("down", "die")), "expected Down then Die, saw " + TestEvents.seen(player));
            leave(player);
            h.succeed();
        });
    }

    /**
     * Drowning is a direct death (design doc): drowning that empties the chest kills rather than downs, and a downed
     * player who takes any drowning damage dies. Drowning that leaves the chest alone only books into the body.
     */
    @GameTest(template = EMPTY)
    public static void drowningKills(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().drown(), 2);
        h.assertFalse(player.isDeadOrDying(), "drowning damage killed a player who was up");
        hurt(player, player.damageSources().drown(), 30);
        h.assertTrue(player.isDeadOrDying(), "drowning that emptied the chest did not kill");
        h.assertFalse(Bodies.of(player).downed(), "drowning that emptied the chest downed instead of killing");
        ServerPlayer downed = survivor(h);
        hurt(downed, downed.damageSources().magic(), 30);
        h.assertTrue(Bodies.of(downed).downed() && !downed.isDeadOrDying(), "magic that emptied the chest should down");
        hurt(downed, downed.damageSources().drown(), 0.5f);
        h.assertTrue(downed.isDeadOrDying(), "drowning while downed did not kill");
        leave(player);
        leave(downed);
        h.succeed();
    }

    /** An empty limb passes a share of what it cannot take, now and later, on to the abdomen and the chest. */
    @GameTest(template = EMPTY)
    public static void emptyLimbsPassDamageToTheTrunk(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float ratio = MedicalConfig.limbOverflow();
        hurt(player, arrowAt(player, 1.2, -0.5, null), 12);
        expectPart(h, body, Part.LEFT_ARM, 0);
        expectPart(h, body, Part.ABDOMEN, 12 - 3 * ratio * ABDOMEN_SHARE);
        expectPart(h, body, Part.CHEST, 14 - 3 * ratio * (1 - ABDOMEN_SHARE));
        hurt(player, arrowAt(player, 1.2, -0.5, null), 2);
        expectPart(h, body, Part.CHEST, 14 - 5 * ratio * (1 - ABDOMEN_SHARE));
        expectAgree(h, player, 20 * (14 - 5 * ratio * (1 - ABDOMEN_SHARE)) / 14);
        leave(player);
        h.succeed();
    }

    /** A fall whose damage reaches an empty chest kills outright; a fall the legs and trunk can take does not. */
    @GameTest(template = EMPTY)
    public static void fallsThatEmptyTheChestKill(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float ratio = MedicalConfig.limbOverflow();
        hurt(player, player.damageSources().fall(), 30);
        expectPart(h, body, Part.LEFT_LEG, 0);
        expectPart(h, body, Part.CHEST, 14 - 10 * ratio * (1 - ABDOMEN_SHARE));
        h.assertFalse(player.isDeadOrDying(), "a fall the trunk could take killed");
        hurt(player, player.damageSources().fall(), 100);
        h.assertTrue(player.isDeadOrDying(), "a fall that emptied the chest did not kill: " + body);
        h.assertFalse(body.downed(), "a fall that emptied the chest downed instead of killing");
        leave(player);
        h.succeed();
    }

    /** {@code /kill} and falling out of the world kill as in vanilla; the void drains the body evenly on the way. */
    @GameTest(template = EMPTY)
    public static void killAndVoidStillKill(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer killed = survivor(h);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "kill " + killed.getStringUUID());
        h.assertTrue(killed.isDeadOrDying(), "/kill did not kill");
        h.assertFalse(Bodies.of(killed).downed(), "/kill downed the player");

        ServerPlayer fell = survivor(h);
        hurt(fell, fell.damageSources().fellOutOfWorld(), 4);
        Body body = Bodies.of(fell);
        expectAgree(h, fell, 16);
        expectPart(h, body, Part.HEAD, 7 * 0.8f);
        expectPart(h, body, Part.LEFT_LEG, 10 * 0.8f);
        hurt(fell, fell.damageSources().fellOutOfWorld(), 100);
        h.assertTrue(fell.isDeadOrDying(), "falling out of the world did not kill");
        h.assertFalse(Bodies.of(fell).downed(), "falling out of the world downed the player");
        leave(killed);
        leave(fell);
        h.succeed();
    }

    /** Health written past the events is booked into the body, logged, and in development traced to the writer. */
    @GameTest(template = EMPTY)
    public static void reconcileBooksDirectWrites(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().fall(), 4);
        long reconciled = count(Reconciler.GUARD);
        player.setHealth(10);
        h.assertTrue(!HealthWrites.TRACING || HealthWrites.peekTrace(player) != null, "the direct write was not traced");
        Reconciler.settle(player);
        h.assertTrue(count(Reconciler.GUARD) > reconciled, "the reconciliation was not logged");
        expectAgree(h, player, 10);
        // From 20 to 10: every part halves.
        expectPart(h, body, Part.HEAD, 3.5f);
        expectPart(h, body, Part.LEFT_LEG, 4);
        h.assertFalse(body.downed(), "a drop the player survives downed them");

        player.setHealth(14);
        Reconciler.settle(player);
        expectAgree(h, player, 14);
        // Up to 14 of 20: every part below seven tenths comes up to it, but no further than its cap: the legs, halved to
        // 4 of 10, are heavily hurt and stop at half.
        expectPart(h, body, Part.HEAD, 4.9f);
        expectPart(h, body, Part.LEFT_LEG, 5);

        // The server's own pass, at the end of the tick.
        player.setHealth(12);
        h.runAfterDelay(1, () -> {
            expectAgree(h, player, 12);
            leave(player);
            h.succeed();
        });
    }

    /**
     * Health written up past the events cannot get round the caps: a disabled arm stays at zero and a heavily hurt head
     * stops at half, and vanilla health is written back to what the body then shows.
     */
    @GameTest(template = EMPTY)
    public static void reconcileKeepsCaps(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 4);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 9);
        body.removeWoundsIf((id, w) -> true);
        player.setHealth(20);
        Reconciler.settle(player);
        expectPart(h, body, Part.LEFT_ARM, 0);
        expectPart(h, body, Part.HEAD, 3.5f);
        expectAgree(h, player, 10);
        leave(player);
        h.succeed();
    }

    /**
     * A killing blow vanilla refuses (the three seconds of invulnerability after joining) is tried again until it lands;
     * meanwhile the reconciliation leaves the dead body alone.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void refusedKillIsRetried(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.HEAD, 0.1f);
        body.setLethal(true);
        body.setStabilized(true);
        Bodies.apply(player, body);
        body.addWound(Part.HEAD, Injuries.HEAVY_BLEED, 1);
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 60, "spawnInvulnerableTime");
        Conditions.bleed(player);
        h.assertFalse(player.isDeadOrDying(), "the blow landed through the invulnerability after joining");
        h.assertTrue(body.dead() && DamagePipeline.killing(player), "the refused kill was not kept for another try: " + body);
        Reconciler.settle(player);
        h.assertTrue(body.dead(), "the reconciliation brought a body being killed back to life: " + body);
        h.runAfterDelay(5, () -> {
            h.assertFalse(player.isDeadOrDying(), "the blow landed through the invulnerability after joining");
            ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        });
        h.runAfterDelay(8, () -> {
            h.assertTrue(player.isDeadOrDying(), "the kill was not tried again once it could land");
            h.assertFalse(DamagePipeline.killing(player), "a kill that landed is still pending");
            leave(player);
            h.succeed();
        });
    }

    /** By default a totem still saves a player whose head gives out, and the body comes back with it. */
    @GameTest(template = EMPTY)
    public static void totemsWorkByDefault(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        MedicalConfig.without(Subsystem.DOWNED, () -> hurt(player, arrowAt(player, 1.6, 0, null), 10));
        h.assertFalse(player.isDeadOrDying(), "the totem did not save the player");
        h.assertTrue(player.getMainHandItem().isEmpty(), "the totem was not used up");
        Body body = Bodies.of(player);
        h.assertFalse(body.dead(), "the body stayed dead after the totem: " + body);
        long reconciled = count(Reconciler.GUARD);
        Reconciler.settle(player);
        h.assertTrue(count(Reconciler.GUARD) == reconciled, "the totem's health was taken for a bypass");
        h.assertTrue(close(player.getHealth(), 1) && player.getHealth() == body.health(), "expected health 1 after the totem, have "
                + player.getHealth() + " for " + body);
        leave(player);
        h.succeed();
    }

    /** Pack rule disableTotems: the totem does nothing. */
    @GameTest(template = EMPTY)
    public static void packRuleDisablesTotems(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        MedicalConfig.without(Subsystem.DOWNED, () -> MedicalConfig.withPackRules(true, false, () -> hurt(player, arrowAt(player, 1.6, 0, null), 10)));
        h.assertTrue(player.isDeadOrDying(), "a disabled totem saved the player");
        // The inventory has been dropped by now; the statistic says whether the totem went off.
        h.assertTrue(player.getStats().getValue(Stats.ITEM_USED.get(Items.TOTEM_OF_UNDYING)) == 0, "a disabled totem was used up");
        leave(player);
        h.succeed();
    }

    /** Max health bonuses make the parts bigger, unless the pack rule ignoreMaxHealthBonuses is on. */
    @GameTest(template = EMPTY)
    public static void maxHealthBonuses(GameTestHelper h) {
        AttributeModifier bonus = new AttributeModifier(ApocMedical.id("gametest/bonus"), 20, AttributeModifier.Operation.ADD_VALUE);
        ServerPlayer player = survivor(h);
        player.getAttribute(Attributes.MAX_HEALTH).addTransientModifier(bonus);
        player.heal(100);
        Body body = Bodies.of(player);
        h.assertTrue(player.getHealth() == 40, "with the bonus, health should fill to 40, is " + player.getHealth());
        expectPart(h, body, Part.HEAD, 14);
        h.assertTrue(close(body.max(Part.HEAD), 14), "the head did not grow with max health: " + body.max(Part.HEAD));

        ServerPlayer capped = survivor(h);
        MedicalConfig.withPackRules(false, true, () -> {
            capped.getAttribute(Attributes.MAX_HEALTH).addTransientModifier(bonus);
            capped.heal(100);
            h.assertTrue(capped.getMaxHealth() == 40, "the bonus is not on");
            h.assertTrue(capped.getHealth() == 20, "an ignored bonus still filled to " + capped.getHealth());
            h.assertTrue(close(Bodies.of(capped).max(Part.HEAD), 7), "the head grew with an ignored bonus");
        });
        leave(player);
        leave(capped);
        h.succeed();
    }

    /** The operator command downs a player and gets them up, posting the events. */
    @GameTest(template = EMPTY)
    public static void commandDownsAndRevives(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = survivor(h);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical down " + player.getScoreboardName());
        Body body = Bodies.of(player);
        h.assertTrue(body.downed(), "the command did not down the player");
        expectAgree(h, player, Body.DOWNED_HEALTH);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical revive " + player.getScoreboardName());
        h.assertFalse(body.downed(), "the command did not get the player up");
        expectPart(h, body, Part.CHEST, 1.4f);
        expectAgree(h, player, 2);
        h.assertTrue(TestEvents.seen(player).equals(List.of("down", "revive")), "expected Down then Revive, saw " + TestEvents.seen(player));
        leave(player);
        h.succeed();
    }

    private static void expectPart(GameTestHelper h, Body body, Part part, float hp) {
        h.assertTrue(close(body.hp(part), hp), "expected " + part.id() + " at " + hp + ", have " + body.hp(part) + " in " + body);
    }

    /** Health is {@code health}, and vanilla and the body agree on it. */
    private static void expectAgree(GameTestHelper h, ServerPlayer player, float health) {
        Body body = Bodies.of(player);
        h.assertTrue(close(player.getHealth(), health), "expected health " + health + ", have " + player.getHealth() + " for " + body);
        h.assertTrue(close(player.getHealth(), body.health()), "vanilla health " + player.getHealth() + " and the body's " + body.health() + " disagree");
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) <= Bodies.EPSILON;
    }

    private static long count(ResourceLocation guard) {
        return ViolationLog.counts().getOrDefault(guard, 0L);
    }
}
