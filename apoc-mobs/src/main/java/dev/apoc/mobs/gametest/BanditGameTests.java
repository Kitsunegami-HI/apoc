package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import com.google.gson.JsonElement;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Bandits, with no gun mod: what they have, whom they fight, and how they go about it. Those with players or fights run in batches of their own. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class BanditGameTests {
    private static final List<ResourceLocation> TIERS = List.of(BanditTier.THUG, ApocMobs.id("gunman"), ApocMobs.id("veteran"));
    private static final Senses SHARP = new Senses(48, 360, new Senses.Notice(0.05F, 0), 1, 10, Senses.Modifiers.DEFAULT);

    private BanditGameTests() {}

    // --- gear

    /** An outfit of armour from a mod that is not there (apoc-guns' here) is left out; the tier and its other outfits stay. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void outfitsOfAbsentModsAreLeftOut(GameTestHelper h) {
        h.assertTrue(!net.neoforged.fml.ModList.get().isLoaded("apoc_guns"), "apoc-guns is here");
        BanditTier veteran = BanditTier.LOADER.get(ApocMobs.id("veteran")).orElseThrow();
        h.assertTrue(veteran.armor().size() == 2, "a veteran may wear " + veteran.armor().size() + " outfits");
        h.assertTrue(veteran.armor().stream().flatMap(o -> o.worn().values().stream()).noneMatch(ItemStack::isEmpty), "an outfit has nothing in it");
        h.succeed();
    }

    /** One has the weapon, armour and health of the tier it is spawned with, and keeps what it has when it is saved. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void itHasWhatItsTierHas(GameTestHelper h) {
        for (ResourceLocation tier : TIERS) {
            for (int i = 0; i < 10; i++) {
                Bandit b = bandit(h, new Vec3(8.5, 0, 8.5), tier);
                h.assertTrue(b.tier() == BanditTier.LOADER.get(tier).orElse(null), "one of " + tier + " is of " + b.tier());
                h.assertTrue(!b.getMainHandItem().isEmpty(), "one of " + tier + " has no weapon");
                h.assertTrue(b.getMaxHealth() == b.tier().health() && b.getHealth() == b.getMaxHealth(), "one of " + tier + " has " + b.getHealth() + "/" + b.getMaxHealth());
                if (tier.getPath().equals("veteran")) h.assertTrue(b.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "a veteran wears " + b.getItemBySlot(EquipmentSlot.CHEST));
                Bandit copy = Bandits.BANDIT.get().create(h.getLevel());
                copy.load(b.saveWithoutId(new CompoundTag()));
                b.discard();
                copy.setUUID(UUID.randomUUID());
                h.getLevel().addFreshEntity(copy);
                h.assertTrue(copy.tier() == b.tier() && copy.skin() == b.skin(), "saved, it is of another tier or looks another way");
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    h.assertTrue(ItemStack.matches(copy.getItemBySlot(slot), b.getItemBySlot(slot)), "saved, its " + slot + " is " + copy.getItemBySlot(slot) + ", not " + b.getItemBySlot(slot));
                }
                copy.discard();
            }
        }
        h.succeed();
    }

    /** Its gun, and what it wears that wears as guns do, are as worn as its tier's guns are, if a mod wears guns; each tier's are worn, and the better the less. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-guns")
    public static void itsGunIsWorn(GameTestHelper h) {
        Map<Item, Double> worn = new HashMap<>();
        List<Double> means = new ArrayList<>();
        Bandit.setWearForTests(new GunWear() {
            @Override
            public boolean wears(ItemStack stack) {
                return true;
            }

            @Override
            public double left(ItemStack stack) {
                return 1;
            }

            @Override
            public double most(ItemStack stack) {
                return 1;
            }

            @Override
            public double repair(ItemStack stack, double amount, double loss) {
                return 0;
            }

            @Override
            public void wearTo(ItemStack stack, double left) {
                worn.put(stack.getItem(), left);
            }
        });
        try {
            for (ResourceLocation tier : TIERS) {
                BanditTier.Share gun = BanditTier.LOADER.get(tier).orElseThrow().gun();
                h.assertTrue(gun.max() < 1 && gun.min() > 0, "those of " + tier + " have guns with " + gun);
                means.add(gun.min() + gun.max());
                for (int i = 0; i < 10; i++) {
                    worn.clear();
                    Bandit b = bandit(h, new Vec3(8.5, 0, 8.5), tier);
                    Double left = worn.get(b.getMainHandItem().getItem());
                    h.assertTrue(left != null && left >= gun.min() && left <= gun.max(), "one of " + tier + " has a gun with " + left + " left");
                    // What it wears is as worn as its gun, where it wears as guns do (here, all).
                    for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                        ItemStack piece = b.getItemBySlot(slot);
                        if (piece.isEmpty()) continue;
                        Double pieceLeft = worn.get(piece.getItem());
                        h.assertTrue(pieceLeft != null && pieceLeft >= gun.min() && pieceLeft <= gun.max(), "one of " + tier + " wears " + piece + " with " + pieceLeft + " left");
                    }
                    b.discard();
                }
            }
        } finally {
            Bandit.setWearForTests(null);
        }
        h.assertTrue(means.equals(means.stream().sorted().toList()), "they have " + means);
        h.succeed();
    }

    /** The pools the strongpoint, the base and the mall draw bandits from (raid's to read) ask for nothing but bandits, of tiers there are. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theBuildingsPoolsAskForTiersThereAre(GameTestHelper h) {
        var pools = h.getLevel().getServer().getResourceManager().listResources("apoc_raid/spawn_pool/bandits", id -> id.getNamespace().equals(ApocMobs.MODID));
        h.assertTrue(pools.size() == 3, "the pools are " + pools.keySet());
        pools.forEach((id, pool) -> {
            try (Reader in = pool.openAsReader()) {
                for (JsonElement entry : GsonHelper.getAsJsonArray(GsonHelper.parse(in), "entries")) {
                    String entity = GsonHelper.getAsString(entry.getAsJsonObject(), "entity");
                    String tier = GsonHelper.getAsString(GsonHelper.getAsJsonObject(entry.getAsJsonObject(), "nbt"), "tier");
                    h.assertTrue(entity.equals("apoc_mobs:bandit") && TIERS.contains(ResourceLocation.parse(tier)), id + " asks for " + entry);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        h.succeed();
    }

    /** Dead, it drops its weapon and all it wears, as they were; and it is one that leaves a corpse for them to be in. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-drops")
    public static void itDropsAllItHas(GameTestHelper h) {
        Bandit b = bandit(h, new Vec3(8.5, 0, 8.5), ApocMobs.id("veteran"));
        List<ItemStack> had = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) if (!b.getItemBySlot(slot).isEmpty()) had.add(b.getItemBySlot(slot).copy());
        List<ItemStack> dropped = new ArrayList<>();
        Consumer<LivingDropsEvent> see = e -> {
            if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
        };
        NeoForge.EVENT_BUS.addListener(see);
        b.hurt(h.getLevel().damageSources().generic(), 1000);
        NeoForge.EVENT_BUS.unregister(see);
        for (ItemStack item : had) h.assertTrue(dropped.stream().anyMatch(d -> ItemStack.matches(d, item)), "it had " + item + " and dropped " + dropped);
        h.assertTrue(b.getType().is(ApocTags.Entities.LEAVES_CORPSE), "it leaves no corpse");
        h.succeed();
    }

    // --- friend and foe

    /** It goes for players, unless they are in creative, and for the infected, unless they lie dormant; the infected for it. Not for villagers. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-foes")
    public static void whomItFights(GameTestHelper h) {
        Bandit b = bandit(h, new Vec3(8.5, 0, 8.5), BanditTier.THUG);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 3.5));
        try {
            h.assertTrue(b.isFoe(p), "a player is none of its foes");
            p.setGameMode(GameType.CREATIVE);
            h.assertFalse(b.isFoe(p), "one in creative is its foe");
        } finally {
            TestPlayers.leave(p);
        }
        Infected awake = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 0, 8.5));
        h.assertTrue(b.isFoe(awake), "the infected are none of its foes");
        h.assertTrue(Targets.best(awake) == b, "the infected are not after it, but " + Targets.best(awake));
        Infected dormant = DormancyGameTests.spawned(h, new Vec3(12.5, 0, 8.5), MobSpawnType.NATURAL);
        h.assertFalse(b.isFoe(dormant), "it shoots at what lies dormant");
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 12.5));
        h.assertFalse(b.isFoe(villager), "a villager is its foe");
        h.succeed();
    }

    /**
     * A companion someone has taken on is on the players' side and one of its foes; one nobody has taken on (the
     * shopkeeper keeping her shop) is not. Villagers stand in for companions here ({@link TestCompanions}).
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-foes")
    public static void aCompanionTakenOnIsAFoe(GameTestHelper h) {
        Bandit b = bandit(h, new Vec3(8.5, 0, 8.5), BanditTier.THUG);
        Villager hired = h.spawn(EntityType.VILLAGER, new Vec3(4.5, 0, 8.5)), keeping = h.spawn(EntityType.VILLAGER, new Vec3(12.5, 0, 8.5));
        TestCompanions.hire(hired, UUID.randomUUID());
        try {
            h.assertTrue(b.isFoe(hired), "a companion someone has taken on is none of its foes");
            h.assertFalse(b.isFoe(keeping), "one nobody has taken on is its foe");
            TestCompanions.let(hired);
            h.assertFalse(b.isFoe(hired), "a companion let go is still its foe");
        } finally {
            TestCompanions.let(hired);
        }
        h.succeed();
    }

    /** They do not turn on each other, nor hurt each other. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theyDoNotFightEachOther(GameTestHelper h) {
        Bandit a = bandit(h, new Vec3(6.5, 0, 8.5), BanditTier.THUG), b = bandit(h, new Vec3(10.5, 0, 8.5), BanditTier.THUG);
        h.assertFalse(a.isFoe(b) || a.canAttack(b) && !a.isAlliedTo(b), "one is the other's foe");
        h.assertFalse(a.hurt(h.getLevel().damageSources().mobAttack(b), 5), "one hurt the other");
        Arrow arrow = new Arrow(h.getLevel(), b, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        h.assertFalse(a.hurt(h.getLevel().damageSources().arrow(arrow, b), 5), "one shot the other");
        h.assertTrue(a.hurt(h.getLevel().damageSources().generic(), 1), "nothing hurts it");
        h.succeed();
    }

    /** Hit by one it was not after, it and those about it go for them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-hurt", timeoutTicks = 400)
    public static void hitOneAndAllComeForYou(GameTestHelper h) {
        Bandit a = rooted(h, new Vec3(6.5, 0, 8.5)), b = rooted(h, new Vec3(10.5, 0, 8.5));
        Villager other = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 3.5));
        other.setNoAi(true);
        h.runAfterDelay(5, () -> a.hurt(h.getLevel().damageSources().mobAttack(other), 1));
        h.succeedWhen(() -> h.assertTrue(a.getTarget() == other && b.getTarget() == other, "they are after " + a.getTarget() + " and " + b.getTarget()));
    }

    /** Called to someone who is dead by then, it lets them be. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-called", timeoutTicks = 400)
    public static void theDeadItForgets(GameTestHelper h) {
        Bandit b = rooted(h, new Vec3(8.5, 0, 8.5));
        Villager other = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 3.5));
        b.setTarget(other);
        other.kill();
        h.succeedWhen(() -> h.assertTrue(b.getTarget() == null, "it is after the dead"));
    }

    /** It leaves the downed for those who are up. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-downed", timeoutTicks = 400)
    public static void theDownedComeLast(GameTestHelper h) {
        Bandit b = rooted(h, new Vec3(8.5, 0, 8.5));
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
        ServerPlayer down = TestPlayers.fighter(h, new Vec3(8.5, 0, 5.5));
        ServerPlayer up = TestPlayers.fighter(h, new Vec3(8.5, 0, 1.5));
        // It sees all round, at once: whom it goes for is the point. By its own eyes it sees a third of the way round, and
        // with nobody to go for it looks about: looking away before it noticed them (slower in the dark, and the time of
        // day carries on from run to run in the kept GameTest world), it could turn away for good.
        h.onEachTick(() -> b.awareness().update(SHARP, b::isFoe, 24));
        List<Predicate<LivingEntity>> was = new ArrayList<>();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.getTarget() == down, "it did not take the nearer first: " + b.getTarget()))
                .thenExecute(() -> was.add(Targets.setDownedForTests(e -> e == down)))
                .thenIdle(30)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(b.getTarget() == up, "it kept at the downed with another in reach: " + b.getTarget());
                    } finally {
                        Targets.setDownedForTests(was.getFirst());
                        TestPlayers.leave(down);
                        TestPlayers.leave(up);
                    }
                })
                .thenSucceed();
    }

    // --- shooting

    /** At someone standing 20 blocks off, three rounds in ten of the lower tiers' hit, a veteran's more; at 40 far fewer. Few of those that hit, hit the head. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void itIsAPoorShot(GameTestHelper h) {
        for (ResourceLocation tier : TIERS) {
            double spread = BanditTier.of(tier).shooting().spread();
            double near = hits(h, spread, 10, 0), mid = hits(h, spread, 20, 0), far = hits(h, spread, 40, 0);
            boolean best = tier.getPath().equals("veteran");
            h.assertTrue(best ? mid > 0.38 && mid < 0.5 : mid > 0.24 && mid < 0.36, "at 20 blocks " + mid + " of the rounds of " + tier + " hit");
            h.assertTrue(near > mid * 1.4 && far < mid * 0.6, "of the rounds of " + tier + ", " + near + " hit at 10 blocks, " + mid + " at 20 and " + far + " at 40");
            double head = hits(h, spread, 20, 0.75) / mid;
            h.assertTrue(head < 0.2, head + " of the hits of " + tier + " are to the head");
        }
        h.succeed();
    }

    /** The share of rounds that hit one of a player's size so far off, above {@code from} of its height. */
    private static double hits(GameTestHelper h, double spread, double distance, double from) {
        Bandit at = Bandits.BANDIT.get().create(h.getLevel());
        at.setPos(0, 0, distance);
        Vec3 eye = new Vec3(0, 1.62, 0);
        AABB box = at.getBoundingBox();
        RandomSource random = RandomSource.create(20);
        int hit = 0, rounds = 8000;
        for (int i = 0; i < rounds; i++) {
            Vec3 way = Gunhand.aim(eye, at.getBoundingBox().getCenter(), spread, random);
            if (box.clip(eye, eye.add(way.scale(distance * 2))).filter(p -> p.y >= box.getYsize() * from).isPresent()) hit++;
        }
        return hit / (double) rounds;
    }

    /** It brings its gun up half a second before it fires, and then fires a few rounds at a time, with a rest between. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-bursts", timeoutTicks = 900)
    public static void itFiresInBursts(GameTestHelper h) {
        Bandit b = rooted(h, new Vec3(8.5, 0, 14.5));
        TestGun gun = TestGun.give(b, 1000, 40);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        b.setTarget(p); // so as not to wait on its looking about: this is of its shooting, not its seeing
        long[] raised = {-1};
        h.onEachTick(() -> {
            if (raised[0] < 0 && b.hands().doing() == Gunhand.Doing.RAISING) raised[0] = h.getLevel().getGameTime();
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(gun.fired.size() >= 12, "it has fired " + gun.fired.size()))
                .thenExecute(() -> {
                    TestPlayers.leave(p);
                    Marksmanship tier = b.tier().shooting();
                    long first = gun.fired.getFirst() - raised[0];
                    h.assertTrue(raised[0] >= 0 && first >= tier.raise() - 1 && first <= tier.raise() + 20, "it fired " + first + " ticks after raising its gun");
                    List<Integer> bursts = new ArrayList<>(List.of(1));
                    for (int i = 1; i < gun.fired.size(); i++) {
                        long gap = gun.fired.get(i) - gun.fired.get(i - 1);
                        if (gap <= 2) bursts.set(bursts.size() - 1, bursts.getLast() + 1);
                        else {
                            h.assertTrue(gap >= tier.pause().min() - 1, "it rested only " + gap + " ticks");
                            bursts.add(1);
                        }
                    }
                    bursts.removeLast(); // not over, maybe
                    h.assertTrue(bursts.stream().allMatch(n -> n >= tier.burst().min() && n <= tier.burst().max()), "it fired bursts of " + bursts);
                })
                .thenSucceed();
    }

    /** At someone right in front of it, it fires as well. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-near", timeoutTicks = 400)
    public static void itFiresPointBlank(GameTestHelper h) {
        Bandit b = rooted(h, new Vec3(8.5, 0, 8.5));
        TestGun gun = TestGun.give(b, 1000, 40);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 7.7));
        b.setTarget(p); // so as not to wait on its looking about: this is of its shooting, not its seeing
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(gun.fired.size() >= 4, "it has fired " + gun.fired.size()))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    /** Empty, it reloads, to be heard, and out of the sight of whom it is shooting at; then it fires again. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-reload", timeoutTicks = 900)
    public static void itReloadsBehindCover(GameTestHelper h) {
        for (int x = 6; x <= 10; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 12), Blocks.STONE);
        Bandit b = bandit(h, new Vec3(4.5, 0, 11.5), BanditTier.THUG);
        TestGun gun = TestGun.give(b, 2, 100);
        b.setLoads(20); // it may take more than its two or three magazines to find a place to hide
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        b.setTarget(p); // so as not to wait on its looking about: this is of its shooting, not its seeing
        int[] heard = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> hear = e -> {
            if (e.getSound() != null && e.getSound().value() == MobsSounds.BANDIT_RELOAD.get()) heard[0]++;
        };
        NeoForge.EVENT_BUS.addListener(hear);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hands().reloading(), "it has not run out"))
                // It may not think of a place to hide, one time: but it would stay where it is if it did not try.
                .thenWaitUntil(() -> h.assertTrue(b.hands().reloading() && unseen(p, b), "it reloads in sight"))
                .thenExecute(gun.fired::clear)
                .thenWaitUntil(() -> h.assertTrue(!gun.fired.isEmpty(), "it has not fired since"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(hear);
                    TestPlayers.leave(p);
                    h.assertTrue(heard[0] >= 1, "it was not heard reloading");
                })
                .thenSucceed();
    }

    private static boolean unseen(ServerPlayer p, Bandit b) {
        return p.level().clip(new ClipContext(p.getEyePosition(), b.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.BLOCK;
    }

    /** With no gun mod it shoots with a crossbow, and reloads it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-crossbow", timeoutTicks = 900)
    public static void itShootsACrossbow(GameTestHelper h) {
        Bandit b = rooted(h, new Vec3(8.5, 0, 14.5));
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 8.5));
        b.setTarget(p); // so as not to wait on its looking about: this is of its shooting, not its seeing
        p.setHealth(20);
        float[] lost = {0};
        h.onEachTick(() -> {
            lost[0] += 20 - p.getHealth();
            p.setHealth(20);
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(lost[0] > 0, "it has not hit"))
                .thenExecute(() -> lost[0] = 0)
                .thenWaitUntil(() -> h.assertTrue(lost[0] > 0, "it has not hit again"))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    /** One with a blade goes and uses it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-blade", timeoutTicks = 600)
    public static void oneWithABladeComesUpClose(GameTestHelper h) {
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), BanditTier.THUG);
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        b.setTarget(p); // so as not to wait on its looking about: this is of its shooting, not its seeing
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(p.getLastHurtByMob() == b, "it has not struck"))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    // --- getting about

    /** It opens a door to get at someone behind it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "bandit-door", timeoutTicks = 600)
    public static void itOpensDoors(GameTestHelper h) {
        for (int x = 0; x < 17; x++) for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        h.setBlock(new BlockPos(8, 0, 8), door);
        h.setBlock(new BlockPos(8, 1, 8), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        Bandit b = bandit(h, new Vec3(8.5, 0, 13.5), BanditTier.THUG);
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(4.5, 0, 2.5));
        boolean[] opened = {false};
        h.onEachTick(() -> {
            if (b.getTarget() == null) b.setTarget(p);
            opened[0] |= h.getBlockState(new BlockPos(8, 0, 8)).getValue(DoorBlock.OPEN);
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(opened[0] && h.relativeVec(b.position()).z < 8.5, "it is at " + h.relativeVec(b.position()) + (opened[0] ? ", the door open" : "")))
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    // --- helpers

    /** One of {@code tier}, come into the world as the director's do: told its tier before it does. */
    static Bandit bandit(GameTestHelper h, Vec3 at, ResourceLocation tier) {
        Bandit b = Bandits.BANDIT.get().create(h.getLevel());
        CompoundTag tag = b.saveWithoutId(new CompoundTag());
        tag.putString("tier", tier.toString());
        b.load(tag);
        Vec3 where = h.absoluteVec(at);
        b.moveTo(where.x, where.y, where.z, 180, 0);
        // As those the helper spawns: with a player anywhere in the world, some other test's, the game would take it away at once.
        b.setPersistenceRequired();
        h.getLevel().addFreshEntity(b);
        return b;
    }

    /** A thug that stays where it is. */
    private static Bandit rooted(GameTestHelper h, Vec3 at) {
        Bandit b = bandit(h, at, BanditTier.THUG);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return b;
    }

    /** A gun that only notes when it is fired, by game time. */
    private static final class TestGun implements Firearm {
        private static final Item ITEM = Items.DEBUG_STICK;
        private static final Map<Bandit, TestGun> GUNS = new HashMap<>();

        static {
            Firearms.register(stack -> stack.is(ITEM) ? BY_BANDIT : null);
        }

        final List<Long> fired = new ArrayList<>();
        private final int magazine, time;
        private int rounds;

        private TestGun(int magazine, int time) {
            this.magazine = rounds = magazine;
            this.time = time;
        }

        static TestGun give(Bandit b, int magazine, int time) {
            TestGun gun = new TestGun(magazine, time);
            GUNS.put(b, gun);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
            return gun;
        }

        @Override
        public boolean loaded(Mob by) {
            return rounds > 0;
        }

        @Override
        public boolean fire(Mob by, Vec3 aim, double distance) {
            rounds--;
            fired.add(by.level().getGameTime());
            return true;
        }

        @Override
        public int reload(Mob by) {
            return time;
        }

        @Override
        public void load(Mob by) {
            rounds = magazine;
        }
    }

    /** The kind of them all: each bandit's is its own. */
    private static final Firearm BY_BANDIT = new Firearm() {
        @Override
        public boolean loaded(Mob by) {
            return TestGun.GUNS.get(by).loaded(by);
        }

        @Override
        public boolean fire(Mob by, Vec3 aim, double distance) {
            return TestGun.GUNS.get(by).fire(by, aim, distance);
        }

        @Override
        public int reload(Mob by) {
            return TestGun.GUNS.get(by).reload(by);
        }

        @Override
        public void load(Mob by) {
            TestGun.GUNS.get(by).load(by);
        }
    };
}
