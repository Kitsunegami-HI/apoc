package dev.apoc.mobs.gametest;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Instead;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Where the game puts one of its own monsters, one of ours comes. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class InsteadGameTests {
    private static final Vec3 AT = new Vec3(8.5, 0, 8.5);

    private InsteadGameTests() {}

    /** One it spawns by itself does not come, and an infected stands there, asleep as any that nature brings; for a siege, awake. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aZombieIsAShambler(GameTestHelper h) {
        for (MobSpawnType how : List.of(MobSpawnType.NATURAL, MobSpawnType.EVENT)) {
            Mob zombie = put(h, EntityType.ZOMBIE, how, null);
            List<Mob> here = here(h);
            h.assertTrue(!zombie.isAddedToLevel() && here.size() == 1 && here.getFirst().getType() == InfectedTypes.SHAMBLER.get(), "for a zombie (" + how + ") came " + here);
            Infected one = (Infected) here.getFirst();
            h.assertTrue(one.position().equals(zombie.position()), "it stands elsewhere");
            h.assertTrue(one.isDormant() == (how == MobSpawnType.NATURAL), "come by " + how + " it is " + (one.isDormant() ? "asleep" : "awake"));
            one.discard();
        }
        h.succeed();
    }

    /** Nothing comes for a witch; other monsters come as ever. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void noWitchAndNoOther(GameTestHelper h) {
        put(h, EntityType.WITCH, MobSpawnType.NATURAL, null);
        h.assertTrue(here(h).isEmpty(), "for a witch came " + here(h));
        put(h, EntityType.ENDERMAN, MobSpawnType.NATURAL, null);
        h.assertTrue(here(h).size() == 1 && here(h).getFirst().getType() == EntityType.ENDERMAN, "for an enderman came " + here(h));
        here(h).forEach(Mob::discard);
        h.succeed();
    }

    /** A spawner's, a structure's, an egg's, a command's and another mod's own stay what they are. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void whatSomebodyPutThereStays(GameTestHelper h) {
        for (MobSpawnType how : List.of(MobSpawnType.SPAWNER, MobSpawnType.STRUCTURE, MobSpawnType.SPAWN_EGG, MobSpawnType.COMMAND, MobSpawnType.TRIAL_SPAWNER)) {
            Mob zombie = put(h, EntityType.ZOMBIE, how, null);
            h.assertTrue(zombie.isAddedToLevel(), "one come by " + how + " was turned away");
            zombie.discard();
        }
        Mob directors = put(h, EntityType.ZOMBIE, MobSpawnType.NATURAL, SpawnOrigin.of(SpawnOrigin.Kind.DIRECTOR, ApocMobs.id("gametest")));
        h.assertTrue(directors.isAddedToLevel(), "a director's was turned away");
        directors.discard();
        h.succeed();
    }

    /** What comes for each, by the threat level. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void whatComesForWhich(GameTestHelper h) {
        Map<EntityType<?>, List<Set<String>>> expected = Map.of(
                EntityType.ZOMBIE, List.of(Set.of("shambler"), Set.of("shambler")), EntityType.HUSK, List.of(Set.of("shambler"), Set.of("shambler")),
                EntityType.SKELETON, List.of(Set.of("shambler"), Set.of("spitter", "gunner")),
                EntityType.STRAY, List.of(Set.of("shambler"), Set.of("spitter", "gunner")),
                EntityType.BOGGED, List.of(Set.of("shambler"), Set.of("spitter", "gunner")),
                EntityType.SPIDER, List.of(Set.of("shambler"), Set.of("runner")),
                EntityType.CREEPER, List.of(Set.of("shambler"), Set.of("lunger", "bloater", "festerer")),
                EntityType.WITCH, List.of(Set.of(), Set.of()));
        RandomSource random = RandomSource.create(5);
        expected.forEach((type, came) -> {
            Instead instead = Instead.ALL.of(type);
            h.assertTrue(instead != null, "nothing is said of " + type);
            for (int i = 0; i < 2; i++) {
                float threat = i == 0 ? 0 : 60;
                Set<String> kinds = IntStream.range(0, 200).mapToObj(n -> instead.draw(threat, id -> true, random)).filter(Objects::nonNull)
                        .map(id -> id.getPath()).collect(Collectors.toSet());
                h.assertTrue(kinds.equals(came.get(i)), "for " + type + " at threat " + threat + " come " + kinds);
            }
        });
        h.succeed();
    }

    /** One skeleton in six from threat 60, none before. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void armedSkeletonStandIns(GameTestHelper h) {
        Instead instead = Instead.ALL.of(EntityType.SKELETON);
        RandomSource random = RandomSource.create(5);
        int armed = 0;
        for (int n = 0; n < 6000; n++) {
            h.assertTrue(ApocMobs.id("spitter").equals(instead.draw(59, id -> true, random)), "something else came at 59");
            if (ApocMobs.id("gunner").equals(instead.draw(60, id -> true, random))) armed++;
        }
        h.assertTrue(Math.abs(armed - 1000) < 150, "of 6000 skeletons " + armed + " carried guns");
        h.succeed();
    }

    private static Mob put(GameTestHelper h, EntityType<? extends Mob> type, MobSpawnType how, @Nullable SpawnOrigin origin) {
        Mob mob = type.create(h.getLevel());
        Vec3 at = h.absoluteVec(AT);
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        if (origin != null) SpawnOrigin.mark(mob, origin);
        EventHooks.finalizeMobSpawn(mob, h.getLevel(), h.getLevel().getCurrentDifficultyAt(mob.blockPosition()), how, null);
        h.getLevel().addFreshEntityWithPassengers(mob);
        return mob;
    }

    private static List<Mob> here(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(Mob.class, new AABB(h.absolutePos(BlockPos.containing(AT))).inflate(2));
    }
}
