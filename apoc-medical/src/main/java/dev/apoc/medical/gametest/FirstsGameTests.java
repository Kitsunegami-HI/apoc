package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The milestones (#234): each comes of what it is for, and of nothing else. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class FirstsGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final List<ResourceLocation> ALL = List.of(Firsts.STOP_BLEEDING, Firsts.SET_BONE, Firsts.GOT_UP, Firsts.HELP_UP, Firsts.SURGERY, Firsts.CURE);

    @GameTest(template = EMPTY)
    public static void treating(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.BURN, 1);
        use(h, player, MedicalItems.BURN_DRESSING.get());
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        use(h, player, MedicalItems.TOURNIQUET.get());
        has(h, player, "a burn dressed and a bleed held back");
        use(h, player, MedicalItems.HEMOSTATIC_DRESSING.get());
        has(h, player, "a bleed stopped", Firsts.STOP_BLEEDING);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        use(h, player, MedicalItems.SPLINT.get());
        has(h, player, "and a fracture splinted", Firsts.STOP_BLEEDING, Firsts.SET_BONE);
        use(h, player, MedicalItems.SURGERY_KIT.get());
        has(h, player, "and operated on", Firsts.STOP_BLEEDING, Firsts.SET_BONE, Firsts.SURGERY);
        ServerPlayer other = survivor(h);
        Bodies.of(other).addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        use(h, other, MedicalItems.SURGERY_KIT.get());
        has(h, other, "a fracture operated on", Firsts.SET_BONE, Firsts.SURGERY);
        leave(player);
        leave(other);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void gettingUp(GameTestHelper h) {
        ServerPlayer player = survivor(h), rescuer = survivor(h);
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        Downed.revive(player, null);
        has(h, player, "getting up unaided");
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        Downed.revive(player, rescuer);
        has(h, player, "being got up", Firsts.GOT_UP);
        has(h, rescuer, "getting someone up", Firsts.HELP_UP);
        leave(player);
        leave(rescuer);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void curing(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        use(h, player, MedicalItems.DISINFECTANT.get());
        body.setInfection(1000);
        use(h, player, MedicalItems.INHIBITOR.get());
        body.setInfection(10000);
        use(h, player, MedicalItems.ANTIBIOTICS.get());
        has(h, player, "nothing to cure, one held back, and one too late");
        use(h, player, MedicalItems.PURIFYING_CORE.get());
        has(h, player, "one cured", Firsts.CURE);
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void operating(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        BlockPos bed = new BlockPos(0, 1, 0);
        h.setBlock(bed, MedicalItems.SURGERY_BED.get());
        Bodies.of(player).set(Part.LEFT_LEG, 0);
        MedicalConfig.with(MedicalConfig.SURGERY_SECONDS, 1, () -> Treatments.operate(player, h.absolutePos(bed), Part.LEFT_LEG));
        has(h, player, "surgery begun");
        h.runAtTickTime(25, () -> {
            has(h, player, "surgery done", Firsts.SURGERY);
            leave(player);
            h.succeed();
        });
    }

    private static void use(GameTestHelper h, ServerPlayer player, Item drug) {
        new ItemStack(drug).finishUsingItem(h.getLevel(), player);
    }

    /** Exactly these milestones. */
    static void has(GameTestHelper h, ServerPlayer player, String what, ResourceLocation... expected) {
        Set<ResourceLocation> found = new HashSet<>();
        for (ResourceLocation id : ALL) {
            AdvancementHolder advancement = player.server.getAdvancements().get(id);
            h.assertTrue(advancement != null, "no advancement " + id);
            if (player.getAdvancements().getOrStartProgress(advancement).isDone()) found.add(id);
        }
        h.assertTrue(found.equals(Set.of(expected)), what + ": milestones " + found + ", expected " + Set.of(expected));
    }
}
