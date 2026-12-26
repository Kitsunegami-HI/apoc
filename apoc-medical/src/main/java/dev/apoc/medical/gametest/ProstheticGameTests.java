package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import io.netty.buffer.Unpooled;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** Mechanical arms and legs in the place of those that came off ({@link Body#fit}). */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ProstheticGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation ARM = ApocMedical.id("mechanical_arm");

    private ProstheticGameTests() {}

    private static void is(GameTestHelper h, @Nullable Component refusal, @Nullable String key, String what) {
        String was = refusal != null && refusal.getContents() instanceof TranslatableContents t ? t.getKey() : null;
        h.assertTrue(java.util.Objects.equals(was, key), what + ": " + refusal + ", not " + key);
    }

    /** Fitted on a surgery bed, where the limb is off, an arm for an arm: whole, its stump closed, the item gone. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void fittedOnASurgeryBed(GameTestHelper h) {
        ServerPlayer up = survivor(h);
        Severed.sever(up, Bodies.of(up), Part.LEFT_ARM);
        up.getInventory().setItem(3, new ItemStack(MedicalItems.MECHANICAL_ARM.get()));
        is(h, Treatments.request(up, up.getId(), 3, Part.LEFT_ARM), "apoc_medical.drug.needs_bed", "off a bed");
        leave(up);

        ServerPlayer player = SurgeryGameTests.lying(h);
        Body body = Bodies.of(player);
        ItemStack arm = new ItemStack(MedicalItems.MECHANICAL_ARM.get());
        player.getInventory().setItem(3, arm);
        is(h, Treatments.request(player, player.getId(), 3, Part.LEFT_ARM), "apoc_medical.drug.not_severed", "an arm that is there");
        Severed.sever(player, body, Part.RIGHT_LEG);
        is(h, Treatments.request(player, player.getId(), 3, Part.RIGHT_LEG), "apoc_medical.drug.wrong_part", "an arm for a leg");
        Severed.sever(player, body, Part.LEFT_ARM);
        is(h, Treatments.request(player, player.getId(), 3, Part.LEFT_ARM), null, "an arm for an arm, on a bed");
        h.runAtTickTime(Drugs.get(ARM).useTicks() + 10, () -> {
            h.assertTrue(body.prosthetic(Part.LEFT_ARM) && !body.severed(Part.LEFT_ARM) && body.hp(Part.LEFT_ARM) == body.fullMax(Part.LEFT_ARM), "it was not fitted: " + body);
            h.assertTrue(body.wounds(Part.LEFT_ARM).isEmpty() && arm.isEmpty(), "the stump still bleeds, or the arm is not spent: " + body);
            h.assertTrue(body.severed(Part.RIGHT_LEG) && !body.prosthetic(Part.RIGHT_LEG), "the leg came with it: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** With it everything is as with the limb it stands for (the lead, 2026-12-26): both hands, standing; and it is hurt, broken, mended and lost as that was. */
    @GameTest(template = EMPTY)
    public static void itIsAsTheLimbWas(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (Part p : new Part[] {Part.RIGHT_ARM, Part.LEFT_LEG}) {
            Severed.sever(player, body, p);
            body.fit(p);
        }
        Conditions.applyDebuffs(player);
        h.assertTrue(Severed.lostArms(player) == 0 && player.getMainArm() == HumanoidArm.RIGHT && !body.cannotStand() && Conditions.canSprint(player), "it does not do what the limb did: " + body);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        Conditions.applyDebuffs(player);
        h.assertTrue(player.getOffhandItem().is(Items.SHIELD), "the off hand holds nothing");

        DamagePipeline.hurtDirectly(player, body, player.damageSources().generic(), HitLocation.only(Part.RIGHT_ARM), 4);
        h.assertTrue(body.hp(Part.RIGHT_ARM) == 5 && body.treat(Part.RIGHT_ARM, 1, true) == 1, "it is not hurt and mended as an arm is: " + body);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        h.assertTrue(Injuries.bleed(body, Part.RIGHT_ARM, 1) > 0, "it does not bleed as an arm does");
        body.set(Part.RIGHT_ARM, 0);
        h.assertTrue(body.disabled(Part.RIGHT_ARM) && Surgery.needed(Part.RIGHT_ARM, BodySync.part(body, Part.RIGHT_ARM), false, false), "at zero it is not disabled as an arm is");
        DamagePipeline.hurtDirectly(player, body, player.damageSources().mobAttack(player), HitLocation.only(Part.RIGHT_ARM), 9);
        h.assertTrue(body.severed(Part.RIGHT_ARM) && !body.prosthetic(Part.RIGHT_ARM) && body.wound(Part.RIGHT_ARM, Injuries.HEMORRHAGE) != null, "it does not come off as an arm does: " + body);
        leave(player);
        h.succeed();
    }

    /** Kept through death, in a body otherwise new; a limb that was off and had none is there again. Saved, loaded and sent as well. */
    @GameTest(template = EMPTY)
    public static void keptThroughDeath(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Severed.sever(player, body, Part.LEFT_LEG);
        body.fit(Part.LEFT_LEG);
        Severed.sever(player, body, Part.RIGHT_ARM);
        body.set(Part.LEFT_LEG, 2);

        Body loaded = new Body(), seen = new Body();
        loaded.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(loaded.prosthetic(Part.LEFT_LEG) && !loaded.severed(Part.LEFT_LEG) && loaded.severed(Part.RIGHT_ARM) && loaded.hp(Part.LEFT_LEG) == 2, "loaded: " + loaded);
        seen.setStumps(body.stumps());
        h.assertTrue(seen.prosthetic(Part.LEFT_LEG) && !seen.severed(Part.LEFT_LEG) && seen.severed(Part.RIGHT_ARM) && !seen.prosthetic(Part.RIGHT_ARM), "others see " + seen);
        BodyState state = BodySync.state(player, body);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        BodyState.STREAM_CODEC.encode(buf, state);
        BodyState back = BodyState.STREAM_CODEC.decode(buf);
        h.assertTrue(back.equals(state) && !buf.isReadable() && back.parts().get(Part.LEFT_LEG.ordinal()).prosthetic(), "the body came out as " + back);

        hurt(player, player.damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(player.isDeadOrDying(), "the player did not die");
        ServerPlayer again = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        Body anew = Bodies.of(again);
        h.assertTrue(anew.prosthetic(Part.LEFT_LEG) && anew.hp(Part.LEFT_LEG) == anew.max(Part.LEFT_LEG), "the mechanical leg did not outlive death: " + anew);
        h.assertTrue(!anew.severed(Part.RIGHT_ARM) && !anew.prosthetic(Part.RIGHT_ARM) && anew.hp(Part.RIGHT_ARM) == anew.max(Part.RIGHT_ARM) && anew.health() == again.getHealth(), "the new body is not whole: " + anew);
        leave(again);
        h.succeed();
    }
}
