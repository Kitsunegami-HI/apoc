package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.downed.Carry;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.injury.Bleeding;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Limbs;
import dev.apoc.medical.injury.Mending;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import io.netty.buffer.Unpooled;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Arms and legs that come off ({@link Severed}): by what, what it does to the player, and what stops the bleeding. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class SeveredGameTests {
    private static final String EMPTY = "gametest/empty";

    private SeveredGameTests() {}

    /**
     * One of the tests' bullets, worth against a limb what a sword is: apoc-guns, which says what its rounds are worth, is
     * not there, so it is taken for a blow by hand.
     */
    private static final class Bullet extends DamageSource {
        Bullet(Holder<DamageType> type, Entity bullet, @Nullable Entity shooter) {
            super(type, bullet, shooter);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return tag == ApocTags.DamageTypes.MELEE || super.is(tag);
        }
    }

    /** One bullet, or a pellet of a shot of {@code shooter}'s let go {@code age} ticks ago, at the player's right arm. */
    private static Arrow bullet(ServerPlayer target, @Nullable Entity shooter, int age) {
        Arrow bullet = new Arrow(EntityType.ARROW, target.level());
        bullet.setPos(target.getX() - 0.4, target.getY() + 1.2, target.getZ() + 30);
        bullet.setDeltaMovement(0, 0, -40);
        bullet.setOwner(shooter);
        bullet.tickCount = age;
        return bullet;
    }

    private static DamageSource source(GameTestHelper h, String type, Arrow bullet) {
        return new Bullet(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("gametest/" + type))), bullet, bullet.getOwner());
    }

    private static void shoot(GameTestHelper h, ServerPlayer player, float damage) {
        hurt(player, source(h, "bullet", bullet(player, null, 0)), damage);
    }

    /** Off, at once. */
    private static Body without(ServerPlayer player, Part... limbs) {
        Body body = Bodies.of(player);
        for (Part limb : limbs) Severed.sever(player, body, limb);
        return body;
    }

    private static boolean close(float a, float b) {
        return Math.abs(a - b) < 1e-3f;
    }

    // --- coming off

    /** A blow that empties an arm, however hard, leaves it on; at zero, one of less than its maximum does too; one of as much takes it off. */
    @GameTest(template = EMPTY)
    public static void aLimbAtZeroComesOff(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        shoot(h, player, 12);
        h.assertTrue(body.disabled(Part.RIGHT_ARM) && !body.severed(Part.RIGHT_ARM), "12 on a sound arm should leave it at zero, and on: " + body);
        shoot(h, player, 8.9f);
        h.assertFalse(body.severed(Part.RIGHT_ARM), "8.9 took off an arm of 9");
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        body.drugs().add(new Dose(ApocMedical.id("tourniquet"), Part.RIGHT_ARM));
        heal(player, body);
        shoot(h, player, 9);
        h.assertTrue(body.severed(Part.RIGHT_ARM) && body.hp(Part.RIGHT_ARM) == 0, "9 on an arm of 9 at zero left it on: " + body);
        h.assertTrue(body.wounds(Part.RIGHT_ARM).keySet().equals(java.util.Set.of(Injuries.HEMORRHAGE)), "it should leave a hemorrhage and nothing else: " + body);
        h.assertTrue(body.drugs().isEmpty(), "the tourniquet stayed on an arm that is not there");
        h.assertTrue(Bleeding.worst(body) == Bleeding.HEMORRHAGE, "it bleeds as " + Bleeding.worst(body));
        leave(player);
        h.succeed();
    }

    /** The trunk full again, so that what a limb passes on does not end the test. */
    private static void heal(ServerPlayer player, Body body) {
        for (Part p : new Part[] {Part.CHEST, Part.ABDOMEN}) body.set(p, body.max(p));
        Bodies.apply(player, body);
    }

    /** The two goes of a bullet are one blow, and so are the pellets of a shot; shots of two people, or one after another, are not. */
    @GameTest(template = EMPTY)
    public static void oneShotIsOneBlow(GameTestHelper h) {
        ServerPlayer player = survivor(h), shooter = survivor(h), other = survivor(h);
        Body body = Bodies.of(player);
        // What empties the arm is no blow on an arm at zero, in its second go either.
        Arrow bullet = bullet(player, shooter, 0);
        hurt(player, source(h, "bullet", bullet), 9);
        hurt(player, source(h, "bullet_through", bullet), 9);
        h.assertTrue(body.disabled(Part.RIGHT_ARM) && !body.severed(Part.RIGHT_ARM), "the rest of the shot that emptied the arm took it off");
        heal(player, body);
        hurt(player, source(h, "bullet", bullet(player, shooter, 3)), 5);
        hurt(player, source(h, "bullet", bullet(player, other, 3)), 5);
        hurt(player, source(h, "bullet", bullet(player, shooter, 1)), 3);
        h.assertFalse(body.severed(Part.RIGHT_ARM), "three shots of 5, 5 and 3 counted as one");
        heal(player, body);
        hurt(player, source(h, "bullet", bullet(player, shooter, 3)), 4);
        h.assertTrue(body.severed(Part.RIGHT_ARM), "pellets of 5 and 4 of one shot did not add up: " + body);
        for (ServerPlayer p : List.of(player, shooter, other)) leave(p);
        h.succeed();
    }

    /** What is worth nothing against a limb (a fall, an arrow nobody spoke for) never takes one off, nor does anything take off the trunk. */
    @GameTest(template = EMPTY)
    public static void notByEverything(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (Part p : Part.ALL) if (p.limb()) body.set(p, 0);
        for (DamageSource source : List.of(player.damageSources().fall(), player.damageSources().explosion(null, null), TestPlayers.arrowAt(player, 1.2, 0.4, null))) {
            heal(player, body);
            DamagePipeline.hurtDirectly(player, body, source, HitLocation.only(Part.LEFT_LEG), 10);
            h.assertFalse(body.severed(Part.LEFT_LEG), source.getMsgId() + " took a leg off");
        }
        heal(player, body);
        Severed.sever(player, body, Part.ABDOMEN);
        h.assertFalse(body.severed(Part.ABDOMEN), "the abdomen came off");
        DamagePipeline.hurtDirectly(player, body, player.damageSources().mobAttack(player), HitLocation.only(Part.LEFT_LEG), 10);
        h.assertTrue(body.severed(Part.LEFT_LEG), "a blow by hand of 10 did not take a leg off");
        leave(player);
        h.succeed();
    }

    /** {@code severAt} is how many times the limb's maximum it takes; at 0 nothing comes off. */
    @GameTest(template = EMPTY)
    public static void howMuchItTakes(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.RIGHT_ARM, 0);
        MedicalConfig.with(MedicalConfig.SEVER_AT, 0.0, () -> shoot(h, player, 12));
        heal(player, body);
        MedicalConfig.with(MedicalConfig.SEVER_AT, 2.0, () -> shoot(h, player, 12));
        h.assertFalse(body.severed(Part.RIGHT_ARM), "the arm came off, set never to or at twice its maximum");
        heal(player, body);
        MedicalConfig.with(MedicalConfig.SEVER_AT, 0.5, () -> shoot(h, player, 4.6f));
        h.assertTrue(body.severed(Part.RIGHT_ARM), "4.6 did not take an arm of 9 off at half its maximum");
        leave(player);
        h.succeed();
    }

    /** A companion's limbs stay on. */
    @GameTest(template = EMPTY)
    public static void aCompanionLosesNone(GameTestHelper h) {
        LivingEntity companion = h.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(1, 1, 1));
        Body body = Bodies.of(companion);
        body.set(Part.LEFT_LEG, 0);
        DamagePipeline.hurtDirectly(companion, body, companion.damageSources().mobAttack(companion), HitLocation.only(Part.LEFT_LEG), 12);
        h.assertFalse(body.severed(Part.LEFT_LEG), "a companion lost a leg");
        companion.discard();
        h.succeed();
    }

    // --- without them

    /** Without a leg one crawls, painkiller or not, and neither sprints nor jumps. */
    @GameTest(template = EMPTY)
    public static void withoutALegOneCrawls(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = without(player, Part.LEFT_LEG);
        Dose painkiller = new Dose(ApocMedical.id("painkiller"), null);
        painkiller.setAge(Drugs.get(ApocMedical.id("painkiller")).curve().full());
        body.drugs().add(painkiller);
        Conditions.applyDebuffs(player);
        h.assertTrue(Drugs.painRelief(body) > 0 && body.cannotStand() && Downed.crawls(player) && !body.downed(), "without a leg, on a painkiller, the player stands: " + body);
        h.assertFalse(Conditions.canSprint(player), "without a leg the player sprints");
        h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) <= 0, "without a leg the player jumps");
        float before = body.hp(Part.CHEST);
        Limbs.strain(player);
        h.assertTrue(body.hp(Part.CHEST) == before, "a leg that is not there was strained");
        leave(player);
        h.succeed();
    }

    /**
     * Without the main arm the other's hand is the main one: what the lost one held falls, there is no off hand, and a bow
     * is not drawn. It does not tremble. The arm back, the main hand is as the player chose.
     */
    @GameTest(template = EMPTY)
    public static void withoutAnArmTheOtherHandDoes(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        h.assertTrue(player.getMainArm() == HumanoidArm.RIGHT, "a new player's main arm is the left");
        Body body = without(player, Part.RIGHT_ARM);
        h.assertTrue(player.getMainArm() == HumanoidArm.LEFT, "without the right arm the main hand is still the right");
        h.assertTrue(!player.getMainHandItem().is(Items.IRON_SWORD) && fallen(h, player, Items.IRON_SWORD), "the sword did not fall with the arm that held it");
        h.assertTrue(player.getOffhandItem().isEmpty() && player.getInventory().contains(new ItemStack(Items.SHIELD)), "the off hand still holds its shield");
        h.assertTrue(Limbs.tremor(body) == 0 && Limbs.dropChance(body, Part.LEFT_ARM) == 0 && Limbs.dropChance(body, Part.RIGHT_ARM) == 0, "an arm that is not there trembles");
        h.assertFalse(Severed.noHand(player), "with one arm there is no hand");
        h.assertFalse(attacks(player), "with one arm one cannot strike");
        h.assertTrue(uses(player, InteractionHand.MAIN_HAND, Items.BREAD) && !uses(player, InteractionHand.MAIN_HAND, Items.BOW)
                && !uses(player, InteractionHand.OFF_HAND, Items.BREAD), "with one arm one should use bread, not a bow, and nothing in the off hand");
        for (net.minecraft.world.item.Item item : List.of(Items.IRON_SWORD, Items.TRIDENT)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            h.assertTrue(attacks(player) == (item == Items.TRIDENT) && digs(player) == (item == Items.IRON_SWORD), "with one arm " + item + " is swung: " + !attacks(player) + ", " + digs(player));
        }
        h.assertTrue(NeoForge.EVENT_BUS.post(new LivingSwapItemsEvent.Hands(player)).isCanceled(), "the hands were swapped");
        // The other one at zero: it shakes as if both were.
        body.set(Part.LEFT_ARM, 0);
        h.assertTrue(Limbs.tremor(body) == MedicalConfig.value(MedicalConfig.TREMOR_BOTH_ARMS), "the arm left, at zero, trembles at " + Limbs.tremor(body));
        body.regrow(Part.RIGHT_ARM);
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getMainArm() == HumanoidArm.RIGHT, "the right arm back, the main hand is still the left");
        // Neither shaking: one that does may let go of it.
        body.set(Part.LEFT_ARM, body.max(Part.LEFT_ARM));
        body.set(Part.RIGHT_ARM, body.max(Part.RIGHT_ARM));
        h.assertTrue(!attacks(player) && digs(player), "with both arms a trident is not swung");
        // Off again, then the other in its place at once; and a choice made meanwhile counts once both are back.
        without(player, Part.RIGHT_ARM);
        body.regrow(Part.RIGHT_ARM);
        without(player, Part.LEFT_ARM);
        h.assertTrue(player.getMainArm() == HumanoidArm.RIGHT, "without the left arm the main hand is the left");
        net.minecraft.server.level.ClientInformation now = player.clientInformation();
        player.connection.handleClientInformation(new net.minecraft.network.protocol.common.ServerboundClientInformationPacket(
                new net.minecraft.server.level.ClientInformation(now.language(), now.viewDistance(), now.chatVisibility(), now.chatColors(),
                        now.modelCustomisation(), HumanoidArm.LEFT, now.textFilteringEnabled(), now.allowsListing())));
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getMainArm() == HumanoidArm.RIGHT, "the player chose the hand that is not there, and has it");
        body.regrow(Part.LEFT_ARM);
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getMainArm() == HumanoidArm.LEFT, "both arms back, the main hand is not the one chosen meanwhile");
        leave(player);
        h.succeed();
    }

    /**
     * One who dies without the right arm is back in a whole body, his main hand the right one again; one who comes back from
     * the End is in the body he had, and has the choice yet when the arm is there again.
     */
    @GameTest(template = EMPTY)
    public static void theMainHandOutlivesDeath(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        without(player, Part.RIGHT_ARM);
        ServerPlayer back = player.server.getPlayerList().respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
        Conditions.applyDebuffs(back);
        h.assertTrue(Bodies.of(back).severed(Part.RIGHT_ARM) && back.getMainArm() == HumanoidArm.LEFT, "back from the End: " + Bodies.of(back) + ", main arm " + back.getMainArm());
        Bodies.of(back).regrow(Part.RIGHT_ARM);
        Conditions.applyDebuffs(back);
        h.assertTrue(back.getMainArm() == HumanoidArm.RIGHT, "back from the End, the choice of hand was forgotten");
        without(back, Part.RIGHT_ARM);
        hurt(back, back.damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(back.isDeadOrDying(), "the player did not die");
        ServerPlayer again = back.server.getPlayerList().respawn(back, false, Entity.RemovalReason.KILLED);
        Conditions.applyDebuffs(again);
        h.assertTrue(!Bodies.of(again).severed(Part.RIGHT_ARM) && again.getMainArm() == HumanoidArm.RIGHT, "after death the main arm is the " + again.getMainArm());
        leave(again);
        h.succeed();
    }

    /** Without either there is nothing to strike, use, treat or swing with; a door is still pushed open. */
    @GameTest(template = EMPTY)
    public static void withoutArmsNothingIsUsed(GameTestHelper h) {
        ServerPlayer player = survivor(h), down = survivor(h);
        Downed.enter(down, Bodies.of(down), down.damageSources().generic());
        without(player, Part.LEFT_ARM);
        h.assertTrue(Carry.pickUp(player, down) && Severed.noHand(player), "with one arm, that one round whom he carries, there should be no hand left");
        without(player, Part.RIGHT_ARM);
        h.assertTrue(Carry.carried(player) == null && !Carry.pickUp(player, down), "without arms one carries somebody");
        leave(down);
        h.assertTrue(Severed.noHand(player) && attacks(player), "without arms one strikes");
        h.assertFalse(uses(player, InteractionHand.MAIN_HAND, Items.BREAD), "without arms one eats");
        BlockPos at = player.blockPosition();
        PlayerInteractEvent.RightClickBlock block = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, at,
                new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.UP, at, false));
        NeoForge.EVENT_BUS.post(block);
        h.assertTrue(!block.isCanceled() && block.getUseItem() == TriState.FALSE, "without arms one should use the block and not the item");
        player.getInventory().setItem(3, new ItemStack(dev.apoc.medical.drug.MedicalItems.CAUTERY_IRON.get()));
        h.assertTrue(dev.apoc.medical.drug.Treatments.request(player, player.getId(), 3, Part.LEFT_ARM) != null, "without arms one sears oneself");
        leave(player);
        h.succeed();
    }

    /** Whether an attack of {@code player}'s is refused. */
    private static boolean attacks(ServerPlayer player) {
        return NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, player)).isCanceled();
    }

    private static boolean digs(ServerPlayer player) {
        return !NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, player.blockPosition().below(), net.minecraft.core.Direction.UP,
                PlayerInteractEvent.LeftClickBlock.Action.START)).isCanceled();
    }

    private static boolean uses(ServerPlayer player, InteractionHand hand, net.minecraft.world.item.Item item) {
        ItemStack was = player.getItemInHand(hand);
        player.setItemInHand(hand, new ItemStack(item));
        boolean refused = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, hand)).isCanceled();
        player.setItemInHand(hand, was);
        return !refused;
    }

    private static boolean fallen(GameTestHelper h, ServerPlayer player, net.minecraft.world.item.Item item) {
        List<ItemEntity> fallen = h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3), e -> e.getItem().is(item));
        fallen.forEach(Entity::discard);
        return !fallen.isEmpty();
    }

    // --- the bleeding

    /** 0.45 a second, and no tourniquet holds it; what stops other bleeding does not go on it. */
    @GameTest(template = EMPTY)
    public static void nothingElseStopsIt(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = without(player, Part.LEFT_ARM);
        h.assertTrue(close(Injuries.bleed(body, Part.LEFT_ARM, 1), 0.45f) && close(Injuries.bleed(body, Part.LEFT_ARM, 0), 0.45f),
                "it bleeds " + Injuries.bleed(body, Part.LEFT_ARM, 1) + " a second, " + Injuries.bleed(body, Part.LEFT_ARM, 0) + " held back");
        float before = body.total();
        Conditions.bleed(player);
        h.assertTrue(body.total() < before, "a second of it took nothing: " + body);
        for (String name : List.of("bandage", "tourniquet", "hemostatic_dressing", "hemostatic_gel", "surgery_kit", "trauma_kit", "field_kit")) {
            ResourceLocation id = ApocMedical.id(name);
            h.assertTrue(Drugs.chooseOn(body, id, Drugs.get(id), Part.LEFT_ARM, Surgery.Site.FIELD) instanceof Drugs.Nothing, "a " + name + " goes on the stump");
        }
        leave(player);
        h.succeed();
    }

    /** A cautery iron stops it, and leaves the burn and 3 of pain; a torch or a flint and steel 5, enough to faint of. */
    @GameTest(template = EMPTY)
    public static void searingStopsIt(GameTestHelper h) {
        for (String name : List.of("cautery_iron", "torch", "flint_and_steel")) {
            ServerPlayer player = survivor(h);
            Body body = without(player, Part.LEFT_LEG);
            ResourceLocation id = ApocMedical.id(name);
            h.assertTrue(Drugs.administer(player, player, id, Part.LEFT_LEG) == Drugs.Result.USED, name + " did not go on the stump");
            h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.HEMORRHAGE) == null && body.severed(Part.LEFT_LEG), name + " did not stop it: " + body);
            h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.BURN) != null, name + " left no burn");
            float pain = Injuries.effects(Injuries.STUMP_PAIN, body.wound(Part.LEFT_LEG, Injuries.STUMP_PAIN)).pain() * body.wound(Part.LEFT_LEG, Injuries.STUMP_PAIN).severity();
            h.assertTrue(close(pain, name.equals("cautery_iron") ? 3 : 5), name + " left " + pain + " of pain");
            h.assertTrue(Drugs.chooseOn(body, id, Drugs.get(id), Part.LEFT_LEG, Surgery.Site.NONE) instanceof Drugs.Nothing, name + " goes on again");
            Drug dressing = Drugs.get(ApocMedical.id("burn_dressing"));
            h.assertTrue(Drugs.chooseOn(body, ApocMedical.id("burn_dressing"), dressing, Part.LEFT_LEG, Surgery.Site.NONE) instanceof Drugs.On, "no dressing goes on the burn");
            leave(player);
        }
        h.succeed();
    }

    /** On a surgery bed a surgery kit stops it, with no burn; nothing gives the limb back: no surgery, no healing, no treatment paid for. */
    @GameTest(template = EMPTY)
    public static void theLimbStaysOff(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = without(player, Part.RIGHT_LEG);
        BodyState.PartState state = BodySync.part(body, Part.RIGHT_LEG);
        h.assertTrue(state.severed() && Surgery.needed(Part.RIGHT_LEG, state, false, true) && !Surgery.needed(Part.RIGHT_LEG, state, false, false), "surgery should be for a bed: " + state);
        h.assertTrue(Mending.of(player).map(t -> t.wounds() == 1 && t.disabled() == 0 && t.missing() == 0).orElse(false), "a treatment lists " + Mending.of(player));
        Mending.mend(player);
        h.assertTrue(body.severed(Part.RIGHT_LEG) && body.wounds(Part.RIGHT_LEG).isEmpty() && Mending.of(player).isEmpty(), "after a treatment: " + body);
        h.assertFalse(Surgery.needed(Part.RIGHT_LEG, BodySync.part(body, Part.RIGHT_LEG), false, true), "surgery is for a stump that is closed");
        body.set(Part.RIGHT_LEG, 5);
        player.heal(20);
        body.fitTo(20);
        body.fitWithin(20);
        body.treat(Part.RIGHT_LEG, 5, true);
        h.assertTrue(body.hp(Part.RIGHT_LEG) == 0 && body.severed(Part.RIGHT_LEG), "something filled a leg that is not there: " + body);
        leave(player);
        h.succeed();
    }

    // --- kept and told

    /** Saved and loaded, it is still off; what its own client and those who see it are sent says so, and whether the stump bleeds. */
    @GameTest(template = EMPTY)
    public static void itIsKeptAndTold(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = without(player, Part.LEFT_ARM, Part.RIGHT_LEG);
        CompoundTag saved = body.serializeNBT(h.getLevel().registryAccess());
        Body loaded = new Body();
        loaded.deserializeNBT(h.getLevel().registryAccess(), saved);
        h.assertTrue(loaded.severed(Part.LEFT_ARM) && loaded.severed(Part.RIGHT_LEG) && !loaded.severed(Part.RIGHT_ARM) && loaded.hp(Part.LEFT_ARM) == 0, "loaded: " + loaded);
        body.removeWound(Part.RIGHT_LEG, Injuries.HEMORRHAGE);
        Conditions.applyDebuffs(player);
        Body seen = new Body();
        seen.setStumps(body.stumps());
        h.assertTrue(seen.severed(Part.LEFT_ARM) && seen.raw(Part.LEFT_ARM) && seen.severed(Part.RIGHT_LEG) && !seen.raw(Part.RIGHT_LEG) && !seen.severed(Part.LEFT_LEG), "others see " + seen);
        BodyState state = BodySync.state(player, body);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        BodyState.STREAM_CODEC.encode(buf, state);
        BodyState back = BodyState.STREAM_CODEC.decode(buf);
        h.assertTrue(back.equals(state) && back.parts().get(Part.LEFT_ARM.ordinal()).severed(), "the body came out as " + back);
        leave(player);
        h.succeed();
    }
}
