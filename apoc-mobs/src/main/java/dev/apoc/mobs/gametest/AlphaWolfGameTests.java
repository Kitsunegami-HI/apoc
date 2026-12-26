package dev.apoc.mobs.gametest;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.event.NearMissEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Hounds;
import dev.apoc.mobs.bandit.gun.SniperShots;
import dev.apoc.mobs.npc.Senses;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Alpha Wolf ({@code apoc_mobs:alpha_wolf}) GameTests: stats/gear, biome camouflage selection, escalating instant-hit
 * sniper with red aiming laser and cover blocking, three-range weapon switching (sniper -> shotgun -> axe), and
 * companion hound respawning until a foe closes in.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class AlphaWolfGameTests {
    private static final ResourceLocation ALPHA_WOLF = ApocMobs.id("alpha_wolf");
    private static final ResourceLocation SNIPER = ApocMobs.id("gametest/sniper");
    private static final ResourceLocation THREE_ARMS = ApocMobs.id("gametest/three_arms");
    private static final ResourceLocation HOUND_MASTER = ApocMobs.id("gametest/hound_master");
    private static final long NOON = 6000;

    private AlphaWolfGameTests() {}

    /** He is a boss of his tier: skin, name, health, speed, spawn egg, four armour slots, sidearm, and axe. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void heIsWhatHisTierSays(GameTestHelper h) {
        Bandit a = BossGameTests.boss(h, new Vec3(8.5, 0, 8.5), ALPHA_WOLF);
        h.assertTrue(a.getType() == Bandits.BOSS.get() && a.getType().is(ApocTags.Entities.BOSS), "not a boss: " + a.getType());
        h.assertTrue(a.getType().is(ApocTags.Entities.LEAVES_CORPSE), "leaves no corpse");
        h.assertTrue(ApocMobs.id("textures/entity/boss/alpha_wolf.png").equals(a.ownSkin()), "wrong skin: " + a.ownSkin());
        h.assertTrue(a.getName().getContents() instanceof TranslatableContents t && t.getKey().equals("boss.apoc_mobs.alpha_wolf"),
                "wrong name: " + a.getName());
        h.assertTrue(a.getMaxHealth() == 55 && a.getHealth() == 55, "health is " + a.getHealth() + "/" + a.getMaxHealth());
        h.assertTrue(Math.abs(a.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) - 0.30) < 1e-6,
                "speed is " + a.getAttributeBaseValue(Attributes.MOVEMENT_SPEED));
        Senses senses = a.tier().sensing();
        h.assertTrue(senses.sight() == 128 && senses.noticeSeconds(0) < 0.21 && senses.noticeSeconds(100) < 0.61, "senses are " + senses);
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            h.assertFalse(a.getItemBySlot(slot).isEmpty(), "missing fallback armour on " + slot.getName());
        }
        h.assertTrue(a.getMainHandItem().is(Items.CROSSBOW), "primary is " + a.getMainHandItem());
        h.assertTrue(a.stowed().is(Items.CROSSBOW), "sidearm is " + a.stowed());
        h.assertTrue(a.meleeStowed().is(Items.IRON_AXE), "melee is " + a.meleeStowed());
        ItemStack egg = Bandits.bossEgg("alpha_wolf");
        h.assertTrue(egg.getItem() instanceof SpawnEggItem item && item.getType(egg) == Bandits.BOSS.get(), "egg type " + egg);
        CustomData data = egg.get(DataComponents.ENTITY_DATA);
        h.assertTrue(data != null && data.copyTag().getString("tier").equals(ALPHA_WOLF.toString()), "egg tier " + data);
        Wolf hound = a.hound(h.getLevel());
        if (hound != null) hound.discard();
        SquadBossGameTests.gone(a);
        h.succeed();
    }

    /** Camouflage pattern matches snow, desert, and woodland biomes. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void hisCamoMatchesTheBiome(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        BlockPos pos = new BlockPos(0, 64, 0);
        h.assertTrue("snow".equals(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.SNOWY_PLAINS), pos)), "snowy plains not snow");
        h.assertTrue("snow".equals(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.FROZEN_PEAKS), pos)), "frozen peaks not snow");
        h.assertTrue("desert".equals(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.DESERT), pos)), "desert not desert");
        h.assertTrue("desert".equals(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.BADLANDS), pos)), "badlands not desert");
        h.assertTrue("desert".equals(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.SAVANNA), pos)), "the game's own savanna not desert");
        h.assertTrue(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.PLAINS), pos) == null, "plains not woodland");
        h.assertTrue(Bandit.camoFor(biomes.getHolderOrThrow(Biomes.WINDSWEPT_HILLS), pos) == null, "hills not woodland");
        h.succeed();
    }

    /**
     * His camo goes on through the pattern component's own codec, as it reads a name: a component of another type is left
     * as it was (a value of the wrong type put in would break the stack as it is saved), one that is not there is no matter.
     */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void hisCamoGoesOnAsTheComponentReadsIt(GameTestHelper h) {
        ItemStack stone = new ItemStack(Items.STONE);
        Bandit.setComponent(stone, ResourceLocation.withDefaultNamespace("max_stack_size"), "snow");
        h.assertTrue(stone.getMaxStackSize() == 64 && stone.getComponentsPatch().isEmpty(), "a number component took a name: " + stone.getComponentsPatch());
        ItemStack block = new ItemStack(Items.PLAYER_HEAD);
        Bandit.setComponent(block, ResourceLocation.withDefaultNamespace("note_block_sound"), "snow");
        h.assertTrue(ResourceLocation.withDefaultNamespace("snow").equals(block.get(DataComponents.NOTE_BLOCK_SOUND)),
                "a component that reads names did not take it: " + block.get(DataComponents.NOTE_BLOCK_SOUND));
        Bandit.setComponent(block, ResourceLocation.withDefaultNamespace("note_block_sound"), null);
        h.assertTrue(block.get(DataComponents.NOTE_BLOCK_SOUND) == null, "not taken off");
        Bandit.setComponent(block, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "no_such_component"), "snow");
        h.succeed();
    }

    /**
     * Laser comes up while aiming, Shot 1 is a guaranteed zero-damage near miss, later guaranteed shots hit
     * instantaneously with zero arrow entities, and solid cover blocks the shot.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-sniper", timeoutTicks = 300)
    public static void hisSniperWarnsFirstEscalatesInstantlyAndStopsAtCover(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), SNIPER);
        b.setPersistenceRequired();
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 13.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        b.setTarget(p);

        int[] nearMisses = {0};
        Consumer<NearMissEvent> listener = e -> {
            if (e.shooter() == b && e.target() == p && SniperShots.ROUND_ID.equals(e.round())) nearMisses[0]++;
        };
        NeoForge.EVENT_BUS.addListener(listener);

        float[] beforeShot5 = {0};
        int[] shotsAtCover = {0};
        AABB box = new AABB(h.absoluteVec(new Vec3(0, 0, 0)), h.absoluteVec(new Vec3(17, 6, 17)));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.laserTo() != null, "aiming laser never turned on"))
                .thenWaitUntil(() -> h.assertTrue(b.sniperShotsOn(p) >= 1, "did not fire warning shot"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == p.getMaxHealth(), "warning shot dealt damage: " + p.getHealth());
                    h.assertTrue(nearMisses[0] >= 1, "warning shot posted no NearMissEvent");
                    h.assertTrue(h.getLevel().getEntitiesOfClass(Arrow.class, box).isEmpty(), "sniper spawned projectile arrows");
                })
                .thenWaitUntil(() -> h.assertTrue(b.sniperShotsOn(p) >= 4, "did not reach 4 shots"))
                .thenExecute(() -> {
                    p.setHealth(p.getMaxHealth());
                    p.invulnerableTime = 0;
                    beforeShot5[0] = p.getHealth();
                })
                .thenWaitUntil(() -> h.assertTrue(b.sniperShotsOn(p) >= 5, "did not fire 5th shot"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() < beforeShot5[0], "100% sniper shot did not hit instantly: " + p.getHealth());
                    h.assertTrue(p.getLastDamageSource() != null && Severing.of(p.getLastDamageSource()) == 2, "against a limb the shot is not worth 2: " + p.getLastDamageSource());
                    h.assertTrue(p.getLastDamageSource().is(DamageTypeTags.IS_PROJECTILE) && p.getLastDamageSource().is(DamageTypeTags.NO_KNOCKBACK),
                            "the shot is no projectile, or it knocks back: " + p.getLastDamageSource());
                    h.assertTrue(h.getLevel().getEntitiesOfClass(Arrow.class, box).isEmpty(), "instant shot spawned projectile");
                    p.setHealth(p.getMaxHealth());
                    p.invulnerableTime = 0;
                })
                .thenWaitUntil(() -> h.assertTrue(b.laserTo() != null, "did not aim again for cover test"))
                .thenExecute(() -> {
                    shotsAtCover[0] = b.sniperShotsOn(p);
                    for (int x = 1; x <= 15; x++) {
                        for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(b.sniperShotsOn(p) > shotsAtCover[0], "did not fire into cover"))
                .thenExecute(() -> {
                    h.assertTrue(p.getHealth() == p.getMaxHealth(), "shot hit through stone cover: " + p.getHealth());
                    NeoForge.EVENT_BUS.unregister(listener);
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    SquadBossGameTests.gone(b);
                })
                .thenSucceed();
    }

    /** Switches sniper -> shotgun -> axe as a foe closes, reverses as they back away, saves/loads all 3, and drops all 3. */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-three-arms", timeoutTicks = 120)
    public static void heSwitchesAcrossThreeRangesAndLeavesAllThree(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 1.0), THREE_ARMS);
        b.setPersistenceRequired();
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 16.0));
        b.setTarget(p);

        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(!b.sidearmOut() && !b.meleeOut() && SidearmGameTests.StackGun.name(b.getMainHandItem()).equals("sniper"),
                            "at 15 blocks held " + b.getMainHandItem());
                    moveTold(h, b, p, new Vec3(8.5, 0, 9.0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.sidearmOut() && !b.meleeOut() && SidearmGameTests.StackGun.name(b.getMainHandItem()).equals("shotgun"),
                            "at 8 blocks held " + b.getMainHandItem());
                    moveTold(h, b, p, new Vec3(8.5, 0, 3.5));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.meleeOut() && !b.sidearmOut() && b.getMainHandItem().is(Items.IRON_AXE),
                            "at 2.5 blocks held " + b.getMainHandItem());
                    moveTold(h, b, p, new Vec3(8.5, 0, 7.0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.meleeOut(), "dropped axe too soon at 6 blocks (hysteresis is 6.5)");
                    moveTold(h, b, p, new Vec3(8.5, 0, 9.0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(!b.meleeOut() && b.sidearmOut() && SidearmGameTests.StackGun.name(b.getMainHandItem()).equals("shotgun"),
                            "did not return to shotgun at 8 blocks: " + b.getMainHandItem());
                    moveTold(h, b, p, new Vec3(8.5, 0, 16.0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(!b.meleeOut() && !b.sidearmOut() && SidearmGameTests.StackGun.name(b.getMainHandItem()).equals("sniper"),
                            "did not return to sniper at 15 blocks: " + b.getMainHandItem());
                    moveTold(h, b, p, new Vec3(8.5, 0, 3.5));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.meleeOut(), "did not re-draw axe for save check");
                    Bandit copy = Bandits.BANDIT.get().create(h.getLevel());
                    copy.load(b.saveWithoutId(new CompoundTag()));
                    h.assertTrue(copy.meleeOut() && copy.getMainHandItem().is(Items.IRON_AXE)
                            && SidearmGameTests.StackGun.name(copy.meleeStowed()).equals("sniper")
                            && SidearmGameTests.StackGun.name(copy.stowed()).equals("shotgun"),
                            "save/load broke three weapons");
                    List<ItemStack> dropped = new ArrayList<>();
                    Consumer<LivingDropsEvent> see = e -> {
                        if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
                    };
                    NeoForge.EVENT_BUS.addListener(see);
                    b.hurt(h.getLevel().damageSources().generic(), 1000);
                    NeoForge.EVENT_BUS.unregister(see);
                    h.assertTrue(dropped.stream().filter(s -> s.is(SidearmGameTests.StackGun.ITEM)
                            && SidearmGameTests.StackGun.name(s).equals("sniper")).count() == 1, "missing sniper drop: " + dropped);
                    h.assertTrue(dropped.stream().filter(s -> s.is(SidearmGameTests.StackGun.ITEM)
                            && SidearmGameTests.StackGun.name(s).equals("shotgun")).count() == 1, "missing shotgun drop: " + dropped);
                    h.assertTrue(dropped.stream().filter(s -> s.is(Items.IRON_AXE)).count() == 1, "missing axe drop: " + dropped);
                    h.assertTrue(dropped.stream().anyMatch(s -> s.is(Items.GOLD_NUGGET) && s.getCount() == 3), "missing primary ammo drop");
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Companion hound spawns at 1.25x scale, avoids friendly fire, respawns on interval, and stops when a foe closes in. */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-hound", timeoutTicks = 120)
    public static void hisHoundRespawnsUntilFoeClosesIn(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), HOUND_MASTER);
        b.setPersistenceRequired();
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 13.5));
        b.setTarget(p);

        UUID[] firstId = {null};
        Wolf[] second = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hound(h.getLevel()) != null, "initial hound never spawned"))
                .thenExecute(() -> {
                    Wolf first = b.hound(h.getLevel());
                    h.assertTrue(Math.abs(first.getAttributeValue(Attributes.SCALE) - 1.25) < 1e-4,
                            "hound scale is " + first.getAttributeValue(Attributes.SCALE));
                    h.assertTrue(SpawnOrigin.get(first).kind() == SpawnOrigin.Kind.SUMMONED, "hound origin " + SpawnOrigin.get(first));
                    h.assertTrue(b.isAlliedTo(first), "boss not allied to hound");
                    h.assertFalse(first.hurt(h.getLevel().damageSources().mobAttack(b), 5), "boss hurt hound");
                    h.assertFalse(b.hurt(h.getLevel().damageSources().mobAttack(first), 5), "hound hurt boss");
                    firstId[0] = first.getUUID();
                    first.kill();
                })
                .thenIdle(15)
                .thenExecute(() -> {
                    Wolf w = b.hound(h.getLevel());
                    h.assertTrue(w != null && w.isAlive() && !w.getUUID().equals(firstId[0]), "hound did not respawn after interval");
                    h.assertTrue(w.getTarget() == p, "respawned hound did not target foe");
                    second[0] = w;
                    moveTold(h, b, p, new Vec3(8.5, 0, 6.5));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(b.houndStopped(), "closing in within 6 blocks did not stop hounds");
                    moveTold(h, b, p, new Vec3(8.5, 0, 13.5));
                    second[0].kill();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(b.hound(h.getLevel()) == null, "hound still respawned after close-in stopped it");
                    TestPlayers.leave(p);
                    SquadBossGameTests.gone(b);
                })
                .thenSucceed();
    }

    /** A foe already within his stop distance as he comes: he still comes with his hound, and sends no more after it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-hound-near", timeoutTicks = 100)
    public static void heComesWithHisHoundThoughAFoeIsNear(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), HOUND_MASTER);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 5.5));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hound(h.getLevel()) != null, "came without his hound, a foe 3 blocks off"))
                .thenExecute(() -> {
                    h.assertTrue(b.houndStopped(), "a foe 3 blocks off did not stop the hounds after the first");
                    TestPlayers.leave(p);
                    b.hound(h.getLevel()).discard();
                    SquadBossGameTests.gone(b);
                })
                .thenSucceed();
    }

    /**
     * He keeps one hound: one back that he had given up for gone he takes up again; given another, the first goes. With him
     * gone and no player near, his hound goes too (a wolf never goes of itself).
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-hound-one", timeoutTicks = 200)
    public static void hisHoundIsOneAndGoesWithHim(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), HOUND_MASTER);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Wolf[] first = {null}, second = {null};
        Bandit[] again = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hound(h.getLevel()) != null, "his hound never came"))
                .thenExecute(() -> {
                    first[0] = b.hound(h.getLevel());
                    first[0].getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                    // As if loaded again having given his hound up for gone, with the next not due for a while.
                    CompoundTag tag = b.saveWithoutId(new CompoundTag());
                    tag.remove("hound");
                    tag.putLong("next_hound", h.getLevel().getGameTime() + 150);
                    b.discard();
                    Bandit copy = Bandits.BANDIT.get().create(h.getLevel());
                    copy.load(tag);
                    h.getLevel().addFreshEntity(copy);
                    again[0] = copy;
                })
                .thenWaitUntil(() -> h.assertTrue(again[0].hound(h.getLevel()) == first[0], "did not take his hound up again"))
                .thenExecute(() -> {
                    h.assertTrue(first[0].isAlive(), "his hound went while he was there");
                    second[0] = Hounds.summon(h.getLevel(), again[0], again[0].tier().hound().orElseThrow());
                })
                .thenWaitUntil(() -> h.assertTrue(first[0].isRemoved(), "a second hound of his, and the first stays"))
                .thenExecute(() -> {
                    h.assertTrue(again[0].hound(h.getLevel()) == second[0] && second[0].isAlive(), "the second is not his");
                    SquadBossGameTests.gone(again[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(second[0].isRemoved(), "his hound stays with him gone and no player near"))
                .thenSucceed();
    }

    /** Loaded again with his hound not there (gone while he was not loaded): he does not wait for it, another comes. */
    @GameTest(template = MobsGameTests.ARENA, batch = "alpha-hound-lost", timeoutTicks = 120)
    public static void heSendsAnotherForAHoundLostWhileUnloaded(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), HOUND_MASTER);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        UUID[] lost = {null};
        Bandit[] again = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(b.hound(h.getLevel()) != null, "his hound never came"))
                .thenExecute(() -> {
                    Wolf hound = b.hound(h.getLevel());
                    lost[0] = hound.getUUID();
                    CompoundTag tag = b.saveWithoutId(new CompoundTag());
                    hound.discard();
                    b.discard();
                    Bandit copy = Bandits.BANDIT.get().create(h.getLevel());
                    copy.load(tag);
                    h.getLevel().addFreshEntity(copy);
                    again[0] = copy;
                })
                .thenWaitUntil(() -> {
                    Wolf w = again[0].hound(h.getLevel());
                    h.assertTrue(w != null && !w.getUUID().equals(lost[0]), "no other hound came");
                })
                .thenExecute(() -> {
                    again[0].hound(h.getLevel()).discard();
                    SquadBossGameTests.gone(again[0]);
                })
                .thenSucceed();
    }

    private static void moveTold(GameTestHelper h, Bandit b, ServerPlayer p, Vec3 rel) {
        Vec3 abs = h.absoluteVec(rel);
        p.moveTo(abs.x, abs.y, abs.z, 0, 0);
        b.awareness().tell(p, p.position(), 1);
    }
}
