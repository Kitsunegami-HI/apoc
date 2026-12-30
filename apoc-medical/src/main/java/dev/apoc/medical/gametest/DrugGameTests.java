package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.DrugSounds;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.drug.UseClock;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodySync;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * The drug framework and the M1 drugs (design: 医疗 药品与用药 v0.1). A use is finished with
 * {@code ItemStack#finishUsingItem}, as vanilla does once the use time is up; doses that need time are aged by hand
 * where waiting would only make the test slow.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class DrugGameTests {
    private static final String EMPTY = "gametest/empty";

    /** Every drug loads. Of the nine player-only drugs, only lifesaving ones can be used while downed. */
    @GameTest(template = EMPTY)
    public static void drugDataLoads(GameTestHelper h) {
        for (DeferredItem<?> item : MedicalItems.ALL) {
            h.assertTrue(Drugs.idOf(item.get()) != null, "no drug data for " + item.getId());
            Drug drug = Drugs.get(Drugs.idOf(item.get()));
            boolean allowed = !drug.playerOnly() || drug.tier() == Drug.Tier.LIFESAVING;
            h.assertTrue(new ItemStack(item.get()).is(ApocTags.Items.USABLE_WHILE_DOWNED) == allowed, "downed use of " + item.getId());
        }
        h.succeed();
    }

    /** A bandage stops one light bleed, on the part that needs it most; with none left there is nothing to use it on. */
    @GameTest(template = EMPTY)
    public static void bandageStopsALightBleed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED, 0.5f);
        ItemStack bandages = new ItemStack(MedicalItems.BANDAGE.get(), 3);
        bandages.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) == null && body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) != null,
                "the bandage did not go on the worse bleed first: " + body);
        bandages.finishUsingItem(h.getLevel(), player);
        h.assertFalse(body.wounded(), "the second bandage did not stop the other bleed: " + body);
        h.assertTrue(bandages.getCount() == 1, "two uses should leave one bandage, left " + bandages.getCount());
        bandages.finishUsingItem(h.getLevel(), player);
        h.assertTrue(bandages.getCount() == 1, "a bandage with nothing to use it on was spent");
        player.setItemInHand(InteractionHand.MAIN_HAND, bandages);
        h.assertFalse(bandages.use(h.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction(), "a use with nothing to treat started");
        h.assertFalse(player.isUsingItem(), "a use with nothing to treat started");
        leave(player);
        h.succeed();
    }

    /**
     * A hemostatic dressing stops one bleed, heavy or light (the lead, 2026-12-19): a heavy one first, on the part and
     * across the body; with both on one part, one use takes the heavy one off and the next the light one.
     */
    @GameTest(template = EMPTY)
    public static void dressingStopsEitherBleed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        ItemStack dressings = new ItemStack(MedicalItems.HEMOSTATIC_DRESSING.get(), 4);
        dressings.finishUsingItem(h.getLevel(), player);
        h.assertFalse(body.wounded(), "a dressing did not stop a light bleed: " + body);
        h.assertTrue(dressings.getCount() == 3, "the dressing was not spent");
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 0.5f);
        body.addWound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED, 1);
        dressings.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED) == null && body.wound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED) != null
                && body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null, "the first dressing should take the heavy bleed alone: " + body);
        dressings.finishUsingItem(h.getLevel(), player);
        dressings.finishUsingItem(h.getLevel(), player);
        h.assertFalse(body.wounded(), "two more dressings did not stop both light bleeds: " + body);
        h.assertTrue(dressings.isEmpty(), "four dressings should be spent, left " + dressings.getCount());
        leave(player);
        h.succeed();
    }

    /**
     * Using a medical item takes its use time, half as long again while downed; being hurt does not stop the use (the lead,
     * 2026-12-19), whatever the drug: a bandage, or a surgery kit on a bed.
     */
    @GameTest(template = EMPTY)
    public static void useTimeAndBeingHurt(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get());
        h.assertTrue(bandage.getUseDuration(player) == 60, "a bandage should take 60 ticks, takes " + bandage.getUseDuration(player));
        Bodies.of(player).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, bandage);
        bandage.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem(), "the bandage could not be used on a bleeding leg");
        hurt(player, arrowAt(player, 1.2, -0.5, null), 1);
        hurt(player, player.damageSources().generic(), 1);
        h.assertTrue(player.isUsingItem() && player.getUseItem() == bandage, "being hurt stopped the bandaging");
        player.stopUsingItem();
        ServerPlayer lying = SurgeryGameTests.lying(h);
        Bodies.of(lying).set(Part.LEFT_LEG, 0);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        lying.setItemInHand(InteractionHand.MAIN_HAND, kit);
        kit.use(h.getLevel(), lying, InteractionHand.MAIN_HAND);
        hurt(lying, lying.damageSources().generic(), 1);
        h.assertTrue(lying.isUsingItem(), "being hurt stopped surgery in hand on the bed");
        kit.finishUsingItem(h.getLevel(), lying);
        h.assertTrue(!Bodies.of(lying).disabled(Part.LEFT_LEG) && kit.getDamageValue() == 1, "hurt, the surgery in hand did not bring the leg back: " + Bodies.of(lying));
        lying.stopUsingItem();
        leave(lying);
        ServerPlayer downed = survivor(h);
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        h.assertTrue(bandage.getUseDuration(downed) == 90, "a downed player's bandage should take 90 ticks, takes " + bandage.getUseDuration(downed));
        leave(player);
        leave(downed);
        h.succeed();
    }

    /**
     * A tourniquet holds back all of a limb's bleeding while it is on, and starves the limb slowly; used again with no
     * other limb to go on, it comes off and goes back to the player (the one in hand is not spent).
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void tourniquet(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        ItemStack tourniquets = new ItemStack(MedicalItems.TOURNIQUET.get(), 2);
        tourniquets.finishUsingItem(h.getLevel(), player);
        h.assertTrue(Drugs.bleedFactor(body, Part.LEFT_LEG) == 0, "the tourniquet did not hold the bleeding back");
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.HEAVY_BLEED) != null, "a tourniquet treated the bleed instead of holding it back");
        Conditions.bleed(player);
        h.runAtTickTime(40, () -> {
            h.assertTrue(body.hp(Part.LEFT_LEG) < 10 - 0.02f, "the tourniquet did not starve the leg: " + body.hp(Part.LEFT_LEG));
            h.assertTrue(body.hp(Part.LEFT_LEG) > 10 - 0.1f, "the leg lost more than the tourniquet takes: " + body.hp(Part.LEFT_LEG));
            tourniquets.finishUsingItem(h.getLevel(), player);
            h.assertTrue(body.drugs().isEmpty(), "using it again did not take the tourniquet off: " + body.drugs());
            h.assertTrue(tourniquets.getCount() == 1, "taking a tourniquet off spent one");
            h.assertTrue(player.getInventory().countItem(MedicalItems.TOURNIQUET.get()) == 1, "the tourniquet taken off was not given back");
            leave(player);
            h.succeed();
        });
    }

    /**
     * With only one tourniquet: once the bleed it holds back is treated (a hemostatic dressing), it comes off by itself and
     * goes back to the player, so the limb is not starved for good.
     */
    @GameTest(template = EMPTY, timeoutTicks = 20)
    public static void tourniquetComesOffOnceTreated(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        ItemStack tourniquet = new ItemStack(MedicalItems.TOURNIQUET.get());
        tourniquet.finishUsingItem(h.getLevel(), player);
        h.assertTrue(tourniquet.isEmpty() && body.drugs().size() == 1, "the tourniquet did not go on");
        new ItemStack(MedicalItems.HEMOSTATIC_DRESSING.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED) == null, "the dressing did not treat the bleed");
        h.succeedWhen(() -> {
            h.assertTrue(body.drugs().isEmpty(), "the tourniquet stayed on with nothing to hold back");
            h.assertTrue(player.getInventory().countItem(MedicalItems.TOURNIQUET.get()) == 1, "the tourniquet was not given back");
            leave(player);
        });
    }

    /** A field kit never goes on a lethally wounded chest: only surgery fills that. */
    @GameTest(template = EMPTY)
    public static void fieldKitLeavesTheLethalChest(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().magic(), 30);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        ItemStack kit = new ItemStack(MedicalItems.FIELD_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 0 && body.drugs().isEmpty(), "a field kit was used on a lethal chest: " + body.drugs());
        h.assertTrue(body.treat(Part.CHEST, 5, true) == 0, "treatment filled a lethal chest");
        hurt(player, player.damageSources().fall(), 4);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.drugs().size() == 1 && body.drugs().getFirst().part() != Part.CHEST, "the field kit did not go on a leg: " + body.drugs());
        leave(player);
        h.succeed();
    }

    /**
     * A splint treats a fracture: still broken and still hurting, but its debuffs gone (the lead, 2026-12-19: splinted, it
     * only hurts and makes falls worse). Wounds it does not treat stay.
     */
    @GameTest(template = EMPTY)
    public static void splintTreatsAFracture(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1);
        body.addWound(Part.RIGHT_LEG, Injuries.BURN, 1);
        new ItemStack(MedicalItems.SPLINT.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null && body.wound(Part.RIGHT_LEG, Injuries.FRACTURE).treated(),
                "the splint did not treat the fracture: " + body);
        h.assertTrue(Injuries.debuff(body, Part.RIGHT_LEG) == 0, "a splinted fracture should have no debuff, has " + Injuries.debuff(body, Part.RIGHT_LEG));
        h.assertTrue(Injuries.pain(body) > 0 && Injuries.grade(body, Part.RIGHT_LEG) == 0, "a splinted fracture should still hurt, and add no level: " + body);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.BURN) != null, "the splint took off a burn");
        new ItemStack(MedicalItems.BURN_DRESSING.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.BURN) == null, "the burn dressing did not take the burn off");
        leave(player);
        h.succeed();
    }

    /** A field kit heals the emptiest part over its curve, past the half-way cap of a heavily hurt one, and loses a use. */
    @GameTest(template = EMPTY, timeoutTicks = 260)
    public static void fieldKitHealsPastHalf(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        hurt(player, arrowAt(player, 1.6, 0, null), 4);
        body.removeWoundsIf((id, w) -> true);
        ItemStack kit = new ItemStack(MedicalItems.FIELD_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 1, "the field kit did not lose a use");
        h.assertTrue(body.drugs().size() == 1 && body.drugs().getFirst().part() == Part.HEAD, "the field kit did not go on the head: " + body.drugs());
        h.succeedWhen(() -> {
            h.assertTrue(body.drugs().isEmpty(), "the field kit is still working");
            h.assertTrue(Math.abs(body.hp(Part.HEAD) - 7) < 1e-3, "the field kit should fill the head past half, it is at " + body.hp(Part.HEAD));
            h.assertFalse(body.heavy(Part.HEAD), "a head filled by the field kit is still heavily hurt");
            h.assertTrue(Math.abs(player.getHealth() - 20) < 1e-3, "vanilla health did not follow: " + player.getHealth());
            leave(player);
        });
    }

    /**
     * Painkillers take pain away after their delay, make the player drowsy, and add drug load; a second dose refreshes
     * the first rather than adding to it, while its load adds up.
     */
    @GameTest(template = EMPTY)
    public static void painkillers(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        body.addWound(Part.CHEST, Injuries.BURN, 1);
        ItemStack pills = new ItemStack(MedicalItems.PAINKILLER.get(), 4);
        pills.finishUsingItem(h.getLevel(), player);
        h.assertTrue(Math.abs(Conditions.pain(body) - 3.5f) < 1e-3, "painkillers worked before their delay: " + Conditions.pain(body));
        Dose dose = body.drugs().getFirst();
        dose.setAge(1000);
        h.assertTrue(Math.abs(Conditions.pain(body) - 1.5f) < 1e-3, "at full strength painkillers should take 2 off 3.5, pain is " + Conditions.pain(body));
        h.assertTrue(BodySync.state(player, body).feel().symptoms().drowsy() > 0.9f, "painkillers did not make the player drowsy");
        pills.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.drugs().size() == 1, "a second dose added up instead of refreshing: " + body.drugs());
        h.assertTrue(dose.age() == 160, "a refresh should put the dose back to full strength's start, age is " + dose.age());
        h.assertTrue(Math.abs(body.drugLoad() - 30) < 1e-3, "two doses should load 30, load is " + body.drugLoad());
        leave(player);
        h.succeed();
    }

    /** A herbal dressing holds a light bleed back more and more as it comes on, and stops it once at full strength. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void herbalDressingStopsSlowly(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        new ItemStack(MedicalItems.HERBAL_DRESSING.get()).finishUsingItem(h.getLevel(), player);
        Dose dose = body.drugs().getFirst();
        dose.setAge(299);
        h.assertTrue(Math.abs(Drugs.bleedFactor(body, Part.LEFT_ARM) - 0.5f) < 1e-3, "half way up the dressing should hold back half: " + Drugs.bleedFactor(body, Part.LEFT_ARM));
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null, "the bleed stopped before the dressing was at full strength");
        dose.setAge(598);
        h.succeedWhen(() -> {
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "the bleed did not stop at full strength");
            leave(player);
        });
    }

    /** Drug load halves every half-life. */
    @GameTest(template = EMPTY)
    public static void loadMetabolises(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setDrugLoad(40);
        Drugs.metabolise(body, 20 * MedicalConfig.LOAD_HALF_LIFE.get());
        h.assertTrue(Math.abs(body.drugLoad() - 20) < 1e-2, "after one half-life 40 should be 20, is " + body.drugLoad());
        leave(player);
        h.succeed();
    }

    /**
     * The overdose stages: nausea halves food, vomiting costs food and the abdomen, a faltering heart the chest, and the
     * lethal load kills by overdose.
     */
    @GameTest(template = EMPTY)
    public static void overdose(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        h.assertTrue(Overdose.stage(39) == Overdose.NONE && Overdose.stage(40) == Overdose.MILD && Overdose.stage(70) == Overdose.MODERATE
                && Overdose.stage(100) == Overdose.SEVERE && Overdose.stage(130) == Overdose.LETHAL, "the stages are off");
        body.setDrugLoad(50);
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().setSaturation(0);
        ItemStack bread = new ItemStack(Items.BREAD);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Tick(player, bread, 1));
        player.eat(player.level(), bread);
        NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, bread, 0, ItemStack.EMPTY));
        h.assertTrue(player.getFoodData().getFoodLevel() == 13, "nausea should halve the bread's 5 food, food is " + player.getFoodData().getFoodLevel());
        body.setDrugLoad(0);
        Suffering.vomit(player);
        h.assertTrue(player.getFoodData().getFoodLevel() == 9 && Math.abs(body.hp(Part.ABDOMEN) - 11) < 1e-3, "vomiting should cost 4 food and a point of the abdomen: " + body);
        Suffering.falter(player);
        h.assertTrue(Math.abs(body.hp(Part.CHEST) - 12.5f) < 1e-3, "a faltering heart should take 1.5 off the chest: " + body);
        ServerPlayer dying = survivor(h);
        Bodies.of(dying).setDrugLoad(131);
        h.runAfterDelay(2, () -> {
            h.assertTrue(dying.isDeadOrDying(), "a lethal load did not kill");
            TestEvents.Death death = TestEvents.death(dying);
            h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.overdose"), "expected an overdose, died of " + death);
            leave(player);
            leave(dying);
            h.succeed();
        });
    }

    /** Drug data the tests rely on: a sample of the format's fields read as written. */
    @GameTest(template = EMPTY)
    public static void dataFormat(GameTestHelper h) {
        Drug painkiller = Drugs.get(ApocMedical.id("painkiller"));
        h.assertTrue(painkiller != null && painkiller.tier() == Drug.Tier.STANDARD && painkiller.target() == Drug.Target.SELF
                && painkiller.curve().equals(new Drug.Curve(100, 60, 6000, 600)) && painkiller.load() == 15
                && painkiller.classes().contains("analgesic"), "the painkiller's data did not read as written: " + painkiller);
        Drug tourniquet = Drugs.get(ResourceLocation.fromNamespaceAndPath(ApocMedical.MODID, "tourniquet"));
        h.assertTrue(tourniquet != null && tourniquet.curve().indefinite() && !tourniquet.allows(Part.CHEST), "the tourniquet's data did not read as written");
        h.succeed();
    }

    /**
     * Each drug moves as #132's table says, and its own motions have their own sounds (the sound events exist, so the
     * client finds them in sounds.json); a drink still drinks as vanilla does, with apoc-medical's own sound event.
     */
    @GameTest(template = EMPTY)
    public static void useMotions(GameTestHelper h) {
        Map<String, Drug.Animation> table = Map.ofEntries(
                Map.entry("bandage", Drug.Animation.WRAP),
                Map.entry("herbal_dressing", Drug.Animation.WRAP),
                Map.entry("hemostatic_dressing", Drug.Animation.WRAP),
                Map.entry("hemostatic_gel", Drug.Animation.WRAP),
                Map.entry("burn_dressing", Drug.Animation.WRAP),
                Map.entry("tourniquet", Drug.Animation.TIGHTEN),
                Map.entry("splint", Drug.Animation.SPLINT),
                Map.entry("wooden_splint", Drug.Animation.SPLINT),
                Map.entry("painkiller", Drug.Animation.PILL),
                Map.entry("herbal_tea", Drug.Animation.DRINK),
                Map.entry("field_kit", Drug.Animation.KIT),
                Map.entry("civilian_kit", Drug.Animation.KIT),
                Map.entry("tactical_kit", Drug.Animation.KIT),
                Map.entry("medic_bag", Drug.Animation.KIT),
                Map.entry("first_aid_case", Drug.Animation.KIT),
                Map.entry("suture_kit", Drug.Animation.KIT),
                Map.entry("surgery_kit", Drug.Animation.KIT),
                Map.entry("trauma_kit", Drug.Animation.KIT),
                Map.entry("rad_kit", Drug.Animation.KIT),
                Map.entry("chelating_injector", Drug.Animation.INJECT));
        table.forEach((name, animation) -> {
            Drug drug = Drugs.get(ApocMedical.id(name));
            h.assertTrue(drug != null && drug.animation() == animation, name + " should move as " + animation + ", moves as "
                    + (drug == null ? "nothing" : drug.animation()));
            if (animation.custom()) h.assertTrue(DrugSounds.of(animation) != null, animation + " has no sound");
        });
        h.assertTrue(new ItemStack(MedicalItems.BANDAGE.get()).getUseAnimation() == UseAnim.NONE, "a bandage still uses a vanilla motion");
        h.assertTrue(new ItemStack(MedicalItems.HERBAL_TEA.get()).getUseAnimation() == UseAnim.DRINK, "herbal tea does not drink");
        h.assertTrue(MedicalItems.HERBAL_TEA.get().getDrinkingSound() == DrugSounds.DRINK.get(), "herbal tea drinks with vanilla's sound event");
        h.succeed();
    }

    /**
     * A use keeps the length it started with ({@link UseClock}): a downed player's bandage (half as long again) still
     * takes its 90 ticks after they are helped up halfway, its motion carries on from where it was, and each of its
     * three beats sounds once. Ticked by hand, as test players are not ticked by a connection: the tick count first, as the
     * level does, then the player's own tick.
     */
    @GameTest(template = EMPTY)
    public static void useKeepsItsLength(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        Bodies.of(player).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get(), 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, bandage);
        bandage.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem() && player.getUseItemRemainingTicks() == 90,
                "a downed player's bandaging should start with 90 ticks, has " + player.getUseItemRemainingTicks());
        SoundEvent wrap = DrugSounds.of(Drug.Animation.WRAP);
        List<Integer> beats = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> heard = e -> {
            if (e.getLevel() == h.getLevel() && e.getSound() != null && e.getSound().value() == wrap
                    && e.getPosition().distanceToSqr(player.position()) < 1) beats.add(90 - player.getUseItemRemainingTicks());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition.class, heard);
        try {
            for (int t = 0; t < 45; t++) tick(player);
            Downed.revive(player, null);
            h.assertTrue(player.isUsingItem() && bandage.getUseDuration(player) == 60,
                    "helped up, the bandaging should go on and a new one would take 60 ticks");
            h.assertTrue(UseClock.length(player, -1) == 90, "the use's length changed when helped up: " + UseClock.length(player, -1));
            for (int t = 0; t < 60 && player.isUsingItem(); t++) {
                tick(player);
                if (player.isUsingItem()) h.assertTrue(UseClock.length(player, -1) == 90,
                        "the use's length changed halfway: " + UseClock.length(player, -1));
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(heard);
        }
        h.assertFalse(player.isUsingItem(), "the bandaging did not end when its 90 ticks were up");
        h.assertTrue(beats.size() == 3, "a bandaging should sound 3 beats, sounded at " + beats);
        leave(player);
        h.succeed();
    }

    /**
     * A use that starts on the tick after another stopped is a use of its own, even when it takes just the ticks the other
     * would have had left (a painkiller's 40 after a bandage stopped with 41 to go).
     */
    @GameTest(template = EMPTY)
    public static void nextUseHasItsOwnLength(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Bodies.of(player).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get()), painkiller = new ItemStack(MedicalItems.PAINKILLER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, bandage);
        bandage.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        int length = painkiller.getUseDuration(player);
        for (int t = 0; t < 60 && player.getUseItemRemainingTicks() > length; t++) tick(player);
        h.assertTrue(player.getUseItemRemainingTicks() == length && UseClock.length(player, -1) == 60,
                "the bandage should have " + length + " of its 60 ticks left, has " + player.getUseItemRemainingTicks());
        player.stopUsingItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, painkiller);
        painkiller.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        tick(player);
        h.assertTrue(UseClock.length(player, -1) == length, "the painkiller's use took the bandage's length: " + UseClock.length(player, -1));
        leave(player);
        h.succeed();
    }

    /**
     * Kits with {@code also_treats} heal non-bleeding hurt parts, and also cure/treat matching wounds in one charge once full.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void alsoTreatsHealsAndTreatsWounds(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_ARM, 4);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        ItemStack fieldKit = new ItemStack(MedicalItems.FIELD_KIT.get());
        fieldKit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(fieldKit.getDamageValue() == 1, "field kit did not lose 1 durability");
        ItemStack traumaCase = new ItemStack(MedicalItems.FIRST_AID_CASE.get());
        h.runAtTickTime(25, () -> {
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "field kit did not stop light bleed");
            body.set(Part.RIGHT_LEG, 5);
            body.addWound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED, 1);
            body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1);
            body.addWound(Part.RIGHT_LEG, Injuries.BURN, 1);
            traumaCase.finishUsingItem(h.getLevel(), player);
            h.assertTrue(traumaCase.getDamageValue() == 1, "first_aid_case did not lose 1 durability");
        });
        h.runAtTickTime(50, () -> {
            h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED) == null && body.wound(Part.RIGHT_LEG, Injuries.BURN) == null,
                    "first_aid_case did not clear light bleed and burn: " + body);
            h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null && body.wound(Part.RIGHT_LEG, Injuries.FRACTURE).treated(),
                    "first_aid_case did not splint fracture: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** New bleeding, surgery, and wooden splint items and recipes work with expected uses and effects. */
    @GameTest(template = EMPTY)
    public static void expandedKitsAndWoodenSplint(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        ItemStack gel = new ItemStack(MedicalItems.HEMOSTATIC_GEL.get());
        gel.finishUsingItem(h.getLevel(), player);
        h.assertTrue(gel.getDamageValue() == 1 && gel.getMaxDamage() == 4, "hemostatic gel durability off: " + gel.getDamageValue() + "/" + gel.getMaxDamage());
        h.assertTrue(body.wound(Part.CHEST, Injuries.HEAVY_BLEED) == null && Math.abs(body.drugLoad() - 12) < 1e-3, "gel did not stop bleed or load 12");

        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        new ItemStack(MedicalItems.WOODEN_SPLINT.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE).treated(), "wooden splint did not splint fracture");

        body.addWound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        ItemStack trauma = new ItemStack(MedicalItems.TRAUMA_KIT.get());
        trauma.finishUsingItem(h.getLevel(), player);
        h.assertTrue(trauma.getDamageValue() == 1 && trauma.getMaxDamage() == 10 && body.wounds(Part.RIGHT_ARM).isEmpty(),
                "trauma kit did not cure all wounds on arm");

        ItemStack surgery = new ItemStack(MedicalItems.SURGERY_KIT.get());
        h.assertTrue(surgery.isDamageableItem() && surgery.getMaxDamage() == 4, "surgery kit should have 4 durability");
        body.addWound(Part.ABDOMEN, Injuries.HEAVY_BLEED, 1);
        new ItemStack(MedicalItems.SUTURE_KIT.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wound(Part.ABDOMEN, Injuries.HEAVY_BLEED) == null, "suture kit did not cure bleed");

        var recipe = h.getLevel().getRecipeManager().byKey(ApocMedical.id("wooden_splint"));
        var bandageRecipe = h.getLevel().getRecipeManager().byKey(ApocMedical.id("wooden_splint_from_bandage"));
        h.assertTrue(recipe.isPresent() && bandageRecipe.isPresent(), "wooden splint crafting recipes missing");
        leave(player);
        h.succeed();
    }

    /** One server tick of a player: the level counts it, and the connection runs it. */
    private static void tick(ServerPlayer player) {
        player.tickCount++;
        player.doTick();
    }
}
