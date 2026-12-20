package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Limbs;
import dev.apoc.medical.net.BodySync;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The abdomen's overflow (decision 15) and disabled arms and legs (#112): the limp and its strain, crawling on two
 * disabled legs, the tremor and the hand letting go, and a fracture's extra level.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class LimbGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final float ABDOMEN_SHARE = 12f / 26f;
    private static final ResourceLocation PAINKILLER = ApocMedical.id("painkiller");

    /**
     * What an empty abdomen cannot take reaches the chest ×{@code abdomenOverflow} (1.5): its own hits, and its share of
     * what an empty limb passes on.
     */
    @GameTest(template = EMPTY)
    public static void abdomenOverflowGrows(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float belly = MedicalConfig.abdomenOverflow(), ratio = MedicalConfig.limbOverflow();
        h.assertTrue(belly == 1.5f, "abdomenOverflow should be 1.5 by default, is " + belly);
        hurt(player, arrowAt(player, 0.85, 0, null), 15);
        expectPart(h, body, Part.ABDOMEN, 0);
        expectPart(h, body, Part.CHEST, 14 - 3 * belly);
        body.set(Part.LEFT_ARM, 0);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 2);
        float passed = 2 * ratio;
        float chest = 14 - 3 * belly - passed * (1 - ABDOMEN_SHARE) - passed * ABDOMEN_SHARE * belly;
        expectPart(h, body, Part.CHEST, chest);
        h.assertTrue(close(player.getHealth(), 20 * chest / 14), "vanilla health " + player.getHealth() + " does not follow the chest " + body);
        leave(player);
        h.succeed();
    }

    /**
     * One disabled leg limps (slowness I) and may still sprint and jump, but each jump and each second of sprinting strains
     * it: half a point that goes on to the trunk, and pain on the leg.
     */
    @GameTest(template = EMPTY)
    public static void oneDisabledLegLimps(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.MOVEMENT_SPEED, Limbs.LIMP, -0.15);
        expectModifier(h, player, Attributes.MOVEMENT_SPEED, Conditions.LEG_DEBUFF, -0.1);
        h.assertTrue(Conditions.canSprint(player) && BodySync.state(player, body).canSprint(), "one disabled leg still stops sprinting");
        h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) > 0, "one disabled leg stops jumping");
        h.assertFalse(body.cannotStand() || Downed.crawls(player), "one disabled leg makes the player crawl");

        float passed = 0.5f * MedicalConfig.limbOverflow();
        float abdomen = body.hp(Part.ABDOMEN), chest = body.hp(Part.CHEST);
        player.jumpFromGround();
        expectPart(h, body, Part.ABDOMEN, abdomen - passed * ABDOMEN_SHARE);
        expectPart(h, body, Part.CHEST, chest - passed * (1 - ABDOMEN_SHARE));
        Wound pain = body.wound(Part.LEFT_LEG, Injuries.PAIN);
        h.assertTrue(pain != null && close(pain.severity(), 0.25f), "a jump on the disabled leg should add 0.5 pain (a quarter of the pain wound): " + body);
        player.jumpFromGround();
        h.assertTrue(close(body.wound(Part.LEFT_LEG, Injuries.PAIN).severity(), 0.5f), "the strain's pain does not build up: " + body);

        float before = body.hp(Part.CHEST);
        player.setSprinting(true);
        h.succeedWhen(() -> {
            h.assertTrue(player.isSprinting(), "the player was stopped sprinting on one disabled leg");
            expectPart(h, body, Part.CHEST, before - passed * (1 - ABDOMEN_SHARE));
            leave(player);
        });
    }

    /**
     * Both legs disabled: the player crawls (the crawling pose, one block high) without being downed, and cannot sprint
     * or jump. A painkiller at work stands them up at slowness III, still without sprinting or jumping; once it wears
     * off, they crawl again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void twoDisabledLegsCrawl(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.RIGHT_LEG, 0);
        h.runAfterDelay(3, () -> {
            h.assertTrue(body.cannotStand() && Downed.crawls(player), "two disabled legs do not make the player crawl: " + body);
            h.assertTrue(player.getPose() == Pose.SWIMMING && player.getBbHeight() < 1, "not in the crawling pose: " + player.getPose());
            h.assertFalse(body.downed() || Downed.is(player), "crawling on two disabled legs downed the player");
            h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "a crawling player can jump");
            h.assertFalse(Conditions.canSprint(player) || BodySync.state(player, body).canSprint(), "a crawling player can sprint");
            h.assertTrue(Limbs.limp(body) == 0, "the crawl should be the only slowness, the limp is " + Limbs.limp(body));
            // Not downed: what the downed may not do, a crawling player still may.
            Pig pig = h.spawn(EntityType.PIG, 3, 1, 3);
            h.assertFalse(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, pig)).isCanceled(), "a crawling player may not attack");

            Dose painkiller = new Dose(PAINKILLER, null);
            painkiller.setAge(200);
            body.drugs().add(painkiller);
            h.runAfterDelay(3, () -> {
                h.assertFalse(body.cannotStand() || Downed.crawls(player), "a painkiller did not stand the player up");
                h.assertTrue(player.getPose() == Pose.STANDING, "a painkiller did not stand the player up: " + player.getPose());
                expectModifier(h, player, Attributes.MOVEMENT_SPEED, Limbs.LIMP, -0.45);
                h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "a player on two disabled legs can jump");
                h.assertFalse(Conditions.canSprint(player), "a player on two disabled legs can sprint");
                body.drugs().clear();
                h.runAfterDelay(3, () -> {
                    h.assertTrue(player.getPose() == Pose.SWIMMING, "the player did not go back down when the painkiller wore off");
                    leave(player);
                    h.succeed();
                });
            });
        });
    }

    /**
     * A disabled arm trembles (weakness and mining fatigue I; both arms IV). Its hand may let go: the main hand (by the
     * player's main hand setting) on an attack, which then does not land; the off hand when used.
     */
    @GameTest(template = EMPTY)
    public static void tremblingHandsLetGo(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        body.set(Part.RIGHT_ARM, 0);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.ATTACK_DAMAGE, Limbs.TREMOR, -4);
        expectModifier(h, player, Attributes.ATTACK_SPEED, Limbs.TREMOR, -0.1);
        expectModifier(h, player, Attributes.BLOCK_BREAK_SPEED, Limbs.TREMOR, 0.3 - 1);
        h.assertTrue(close(Limbs.dropChance(body, Part.RIGHT_ARM), 0.1f) && Limbs.dropChance(body, Part.LEFT_ARM) == 0,
                "one disabled arm should drop at 10% from its own hand only");

        Pig pig = h.spawn(EntityType.PIG, 3, 1, 3);
        float pigHealth = pig.getHealth();
        MedicalConfig.with(MedicalConfig.DROP_ONE_ARM, 1.0, () -> {
            // Right-handed: the disabled right arm holds the sword.
            player.attack(pig);
            h.assertTrue(player.getMainHandItem().isEmpty(), "the trembling main hand kept its sword");
            h.assertTrue(pig.getHealth() == pigHealth, "the blow landed though the sword slipped");
            h.assertTrue(dropped(h, player, Items.IRON_SWORD), "the slipped sword is not on the ground");
            h.assertFalse(useOffHand(player), "the sound off hand let go of the shield");
            h.assertTrue(player.getOffhandItem().is(Items.SHIELD), "the sound off hand let go of the shield");

            // Left-handed: the sword is in the sound left hand, the shield in the disabled right one.
            player.setMainArm(HumanoidArm.LEFT);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            h.assertTrue(Limbs.arm(player, InteractionHand.MAIN_HAND) == Part.LEFT_ARM, "the main hand ignores the main hand setting");
            h.assertFalse(NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, pig)).isCanceled(), "the sound main hand let go");
            h.assertTrue(player.getMainHandItem().is(Items.IRON_SWORD), "the sound main hand let go of its sword");
            h.assertTrue(useOffHand(player), "using the trembling off hand did not fail");
            h.assertTrue(player.getOffhandItem().isEmpty() && dropped(h, player, Items.SHIELD), "the trembling off hand kept its shield");
        });

        body.set(Part.LEFT_ARM, 0);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.ATTACK_DAMAGE, Limbs.TREMOR, -16);
        h.assertTrue(close(Limbs.dropChance(body, Part.LEFT_ARM), 0.4f) && close(Limbs.dropChance(body, Part.RIGHT_ARM), 0.4f),
                "both disabled arms should drop at 40%");
        leave(player);
        h.succeed();
    }

    /**
     * A fracture on a disabled limb puts its limp or tremor one level up (once, however many), a splint takes the level off
     * again; a fracture on a sound limb does not.
     */
    @GameTest(template = EMPTY)
    public static void fracturesAddALevelUntilSplinted(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.MOVEMENT_SPEED, Limbs.LIMP, -0.3);
        body.wound(Part.LEFT_LEG, Injuries.FRACTURE).setTreated(true);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.MOVEMENT_SPEED, Limbs.LIMP, -0.15);

        body.set(Part.LEFT_ARM, 0);
        body.set(Part.RIGHT_ARM, 0);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        Conditions.applyDebuffs(player);
        h.assertTrue(Limbs.tremor(body) == 5, "two broken disabled arms should tremble at IV + 1, not " + Limbs.tremor(body));
        expectModifier(h, player, Attributes.ATTACK_DAMAGE, Limbs.TREMOR, -20);
        expectModifier(h, player, Attributes.BLOCK_BREAK_SPEED, Limbs.TREMOR, 8.1e-4 - 1);
        body.wound(Part.LEFT_ARM, Injuries.FRACTURE).setTreated(true);
        body.wound(Part.RIGHT_ARM, Injuries.FRACTURE).setTreated(true);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.ATTACK_DAMAGE, Limbs.TREMOR, -16);

        // The right arm whole again, its fracture fresh: only the disabled left arm trembles, at I.
        body.set(Part.RIGHT_ARM, 9);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        Conditions.applyDebuffs(player);
        expectModifier(h, player, Attributes.ATTACK_DAMAGE, Limbs.TREMOR, -4);
        leave(player);
        h.succeed();
    }

    /**
     * Jumping or falling on a fractured leg strains the leg, multiplies fall damage, adds pain, and posts a fracture
     * noise event. Splinted (the lead, 2026-12-19), a jump does none of it; a fall still does, less and more quietly.
     */
    @GameTest(template = EMPTY)
    public static void fracturedLegJumpAndFall(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        List<NoiseEvent> heard = new ArrayList<>();
        Consumer<NoiseEvent> listener = e -> {
            if (e.source() == player && e.kind().equals(Limbs.FRACTURE_NOISE)) heard.add(e);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            float legBefore = body.hp(Part.LEFT_LEG);
            player.jumpFromGround();
            h.assertTrue(body.hp(Part.LEFT_LEG) < legBefore, "jumping on a fractured leg did not hurt it");
            h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.PAIN) != null, "jumping on a fractured leg did not add pain");
            h.assertTrue(heard.size() == 1 && heard.getFirst().loudness() >= 13f, "jump fracture noise missing: " + heard);

            float hpBefore = body.hp(Part.LEFT_LEG);
            hurt(player, player.damageSources().fall(), 4);
            // 4 * 1.5 = 6 split evenly between both legs -> 3 on each leg.
            expectPart(h, body, Part.LEFT_LEG, hpBefore - 3f);
            h.assertTrue(heard.size() == 2, "fall fracture noise missing: " + heard);

            body.removeWound(Part.RIGHT_LEG, Injuries.FRACTURE);
            body.wound(Part.LEFT_LEG, Injuries.FRACTURE).setTreated(true);
            body.removeWound(Part.LEFT_LEG, Injuries.PAIN);
            float jumpedOn = body.hp(Part.LEFT_LEG), chest = body.hp(Part.CHEST);
            player.jumpFromGround();
            h.assertTrue(close(body.hp(Part.LEFT_LEG), jumpedOn) && close(body.hp(Part.CHEST), chest) && body.wound(Part.LEFT_LEG, Injuries.PAIN) == null,
                    "a jump on a splinted leg strained it: " + body);
            h.assertTrue(heard.size() == 2, "a jump on a splinted leg made the fracture's noise: " + heard);
            float splintedBefore = body.hp(Part.LEFT_LEG);
            hurt(player, player.damageSources().fall(), 4);
            // Splinted: multiplier = 1 + 0.5 * 0.4 = 1.2 -> 4.8 split between both legs = 2.4 each.
            expectPart(h, body, Part.LEFT_LEG, splintedBefore - 2.4f);
            h.assertTrue(heard.size() == 3 && heard.getLast().loudness() < heard.getFirst().loudness(),
                    "splinted fracture should be quieter: " + heard);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        leave(player);
        h.succeed();
    }

    /**
     * A splinted fracture only hurts and makes falls worse (the lead, 2026-12-19): on a sound arm or leg it slows neither
     * attacks nor walking, and splinted on the chest it does not leave the player out of breath from sprinting; an
     * unsplinted one on the chest does.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void aSplintedFractureOnlyHurts(GameTestHelper h) {
        ServerPlayer player = survivor(h), unsplinted = survivor(h);
        Body body = Bodies.of(player);
        for (Part part : List.of(Part.LEFT_ARM, Part.RIGHT_LEG, Part.CHEST)) {
            body.addWound(part, Injuries.FRACTURE, 1);
            body.wound(part, Injuries.FRACTURE).setTreated(true);
        }
        Bodies.of(unsplinted).addWound(Part.CHEST, Injuries.FRACTURE, 1);
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getAttribute(Attributes.ATTACK_SPEED).getModifier(Conditions.ARM_DEBUFF) == null, "a splinted arm slows attacks");
        h.assertTrue(player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(Conditions.LEG_DEBUFF) == null, "a splinted leg slows walking");
        h.assertTrue(Conditions.pain(body) > 2.9f, "three splinted fractures should hurt 3, hurt " + Conditions.pain(body));
        long start = h.getTick();
        h.onEachTick(() -> {
            for (ServerPlayer p : List.of(player, unsplinted)) if (Conditions.canSprint(p)) p.setSprinting(true);
        });
        int after = 20 * MedicalConfig.value(MedicalConfig.BREATHLESS_AFTER);
        h.succeedWhen(() -> {
            h.assertTrue(Conditions.breathless(unsplinted), "an unsplinted chest fracture has not left him out of breath yet");
            h.assertTrue(h.getTick() - start >= after, "out of breath too soon");
            h.assertFalse(Conditions.breathless(player), "sprinting on a splinted chest fracture left him out of breath");
            leave(player);
            leave(unsplinted);
        });
    }

    /** Fires a right-click with the off hand as vanilla would; whether apoc-medical refused it. */
    private static boolean useOffHand(Player player) {
        return NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.OFF_HAND)).isCanceled();
    }

    private static boolean dropped(GameTestHelper h, ServerPlayer player, Item item) {
        return !h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4), e -> e.getItem().is(item)).isEmpty();
    }

    private static void expectModifier(GameTestHelper h, ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount) {
        AttributeModifier m = player.getAttribute(attribute).getModifier(id);
        h.assertTrue(m != null && Math.abs(m.amount() - amount) < 1e-4, "expected " + id + " at " + amount + ", have " + (m == null ? "none" : m.amount()));
    }

    private static void expectPart(GameTestHelper h, Body body, Part part, float hp) {
        h.assertTrue(close(body.hp(part), hp), "expected " + part.id() + " at " + hp + ", have " + body.hp(part) + " in " + body);
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) <= Bodies.EPSILON;
    }
}
