package dev.apoc.companion.gametest;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.GunSkill;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.brain.CombatProfile;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.character.Aptitudes;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.SkillReport;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.npc.Marksmanship;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Companions with apoc-skills there ({@link CompatTests}): when she learns, that it stays hers whatever becomes of her body, and what the data makes of her aim. */
@PrefixGameTestTemplate(false)
public final class SkillCompatGameTests {
    private static final String ARENA = "gametest/arena";

    private SkillCompatGameTests() {}

    private static CompanionEntity hired(GameTestHelper h, ServerPlayer owner) {
        h.assertTrue(Recruiting.enlist(owner, AskGameTests.candidate(h, "kotoba", 8.5, 8.5)).ok(), "she does not join");
        return RecruitGameTests.follower(owner);
    }

    /** She learns while her owner is out on a sortie, and only then; and keeps it in other clothes, in another world, in the roster and out of it. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, batch = "skills")
    public static void sheLearnsOnSortiesAndKeepsIt(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        CompanionEntity her = hired(h, owner);
        UUID id = her.getUUID();
        try {
            Skills.get().did(her, Skills.RIFLE, 5000);
            h.assertTrue(Skills.get().level(her, Skills.RIFLE) == 0, "she learns with nobody on a sortie");
            UUID sortie = UUID.randomUUID();
            NeoForge.EVENT_BUS.post(new SortieEvent.Start(owner, sortie, owner.blockPosition()));
            Skills.get().did(her, Skills.RIFLE, 5000);
            int level = Skills.get().level(her, Skills.RIFLE);
            h.assertTrue(level >= 2 && level < 10, "5000 damage with a rifle makes her level " + level);
            h.assertTrue(Skills.get().level(owner, Skills.RIFLE) == 0, "her owner learns by what she does");
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(owner, sortie, dev.apoc.companion.ApocCompanion.id("test")));
            Skills.get().did(her, Skills.RIFLE, 1e6);
            is(h, her, level, "back from it");

            her.setOutfit(Outfit.FIELD);
            is(h, her, level, "in her field clothes");
            ServerLevel nether = owner.server.getLevel(Level.NETHER);
            CompanionEntity there = to(her, nether, new Vec3(8.5, 200, 8.5));
            h.assertTrue(there != her && there.level() == nether, "she is not another body in another world");
            is(h, there, level, "in another world");
            to(there, h.getLevel(), owner.position());

            h.assertTrue(Duty.set(owner, id, false).done() && dev.apoc.companion.hub.Whereabouts.find(owner.server, id) == null, "not recalled");
            List<SkillReport.Entry> kept = SkillReport.of(owner).of().get(id);
            // And what a medic is born to.
            h.assertTrue(kept.size() == 3 && kept.stream().allMatch(e -> !e.gives().isEmpty() && e.level() == (e.skill().equals(Skills.RIFLE) ? level
                    : Aptitudes.of(her.persona()).get(e.skill()).start())), "in the roster his screen has her at " + kept);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            SkillReport.STREAM_CODEC.encode(buf, SkillReport.of(owner));
            h.assertTrue(SkillReport.STREAM_CODEC.decode(buf).equals(SkillReport.of(owner)), "the report is not read as it was written");
            h.assertTrue(Duty.set(owner, id, true).done(), "not summoned");
            is(h, RecruitGameTests.follower(owner), level, "out of the roster again");
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    private static CompanionEntity to(CompanionEntity her, ServerLevel level, Vec3 at) {
        return (CompanionEntity) her.changeDimension(new DimensionTransition(level, at, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
    }

    private static void is(GameTestHelper h, CompanionEntity her, int level, String when) {
        h.assertTrue(Skills.get().level(her, Skills.RIFLE) == level, when + " she is level " + Skills.get().level(her, Skills.RIFLE) + ", not " + level);
    }

    /** A marksman comes with what her specialty gives her with a sniper's rifle, and with nothing with a pistol; recalled and called out again too; and it shows on his screen. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, batch = "skills")
    public static void herTradeIsWhereSheStarts(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        try {
            h.assertTrue(Recruiting.enlist(owner, AskGameTests.candidate(h, "nekoyashiki", 8.5, 8.5)).ok(), "she does not join");
            CompanionEntity her = RecruitGameTests.follower(owner);
            Skills.Grade born = Aptitudes.of(her.persona()).get(Skills.SNIPER);
            h.assertTrue(born != null && born.start() > 0 && born.cap() == 12, "a marksman is born to " + born);
            starts(h, her, born.start(), "as she joins");
            h.assertTrue(SkillReport.of(owner).of().get(her.getUUID()).stream().anyMatch(e -> e.skill().equals(Skills.SNIPER) && e.level() == born.start()), "his screen does not have it");
            h.assertTrue(Duty.set(owner, her.getUUID(), false).done(), "not recalled");
            h.assertTrue(SkillReport.of(owner).of().get(her.getUUID()).stream().anyMatch(e -> e.skill().equals(Skills.SNIPER) && e.level() == born.start()), "in the roster his screen does not have it");
            h.assertTrue(Duty.set(owner, her.getUUID(), true).done(), "not summoned");
            starts(h, RecruitGameTests.follower(owner), born.start(), "called out again");
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    private static void starts(GameTestHelper h, CompanionEntity her, int at, String when) {
        h.assertTrue(Skills.get().level(her, Skills.SNIPER) == at && Skills.get().level(her, Skills.PISTOL) == 0,
                when + " she is level " + Skills.get().level(her, Skills.SNIPER) + " with a sniper's rifle and " + Skills.get().level(her, Skills.PISTOL) + " with a pistol");
    }

    /** By apoc-skills' data an ordinary one at the highest level strays 0.7° for 1.7°, reloads in four fifths of the time and aims at the head one time in four. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, batch = "skills")
    public static void theHighestIsAsDecided(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 10.5);
        CompanionEntity her = hired(h, owner);
        try {
            her.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.RIFLE));
            Marksmanship plain = CombatProfile.shooting(her.persona().specialty());
            h.assertTrue(GunSkill.with(her, plain) == plain, "unpractised, she shoots otherwise than she did");
            owner.server.getCommands().performPrefixedCommand(owner.server.createCommandSourceStack(), "apoc_skills " + her.getUUID() + " apoc:rifle 10");
            Marksmanship hers = GunSkill.with(her, plain);
            double heads = hers.aim().get(Marksmanship.Part.HEAD) / (double) hers.aim().values().stream().mapToInt(Integer::intValue).sum();
            h.assertTrue(Math.abs(hers.spread() - 0.7) < 1e-3 && Math.abs(hers.settle() - 0.8) < 1e-3 && hers.raise() == 5 && Math.abs(heads - 0.25) < 1e-3,
                    "at level " + Skills.get().level(her, Skills.RIFLE) + ": " + hers);
            h.assertTrue(GunSkill.ticks(her, 60, Skills.RELOAD_TIME) == 48, "she reloads in " + GunSkill.ticks(her, 60, Skills.RELOAD_TIME) + " ticks of 60");
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }
}
