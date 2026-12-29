package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatCrate;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.gametest.BoatTests.Sea;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.WalkableBoats;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What happens to a boat on the water, in a basin of her own as in {@link BoatTests}. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class BoatHullTests {
    private static final String ROOM = BoatTests.ROOM;
    private static final Vec3 AFT = new Vec3(0, BoatShape.DECK, -3.8);

    private BoatHullTests() {}

    /** As with a blast that hits no entities at all. */
    private static void blast(CabinBoat boat, double beyondBow) {
        Vec3 at = boat.pose().out(new Vec3(0, 0, BoatShape.BOW + beyondBow));
        Explosion explosion = new Explosion(boat.level(), null, at.x, at.y, at.z, 2, false, Explosion.BlockInteraction.KEEP, List.of());
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(boat.level(), explosion, new ArrayList<>()));
    }

    @GameTest(template = ROOM, batch = "boat_blast", timeoutTicks = 600)
    public static void aBlastReachesTheBowAlone(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.after(10, () -> {
            CabinBoat boat = sea.boat();
            blast(boat, 4.1);
            sea.near(200, boat.hull(), 0, "her hull out of reach");
            blast(boat, 2);
            sea.near(200 - 11.5, boat.hull(), 1e-5, "her hull half way out");
            h.assertTrue(boat.hullPercent() == 95 && boat.isInvulnerable(), "her hull is rounded down or open to a second blow");
            sea.done();
        });
    }

    @GameTest(template = ROOM, batch = "boat_claws", timeoutTicks = 600)
    public static void aHuskClawsAtWhatItHolds(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            Husk husk = sea.husk(new Vec3(3, -0.8, 0));
            Entity other = h.spawn(EntityType.ARMOR_STAND, new Vec3(1, 1, 1));
            other.moveTo(boat.position().add(-3, -0.8, 0));
            Sea.Task claws = sea.each(() -> {
                WalkableBoats.get().hold(boat, husk, 0.6f);
                WalkableBoats.get().hold(boat, other, 1);
            });
            sea.after(21, () -> {
                sea.near(199, boat.hull(), 0.001, "only the husk should claw at her hull");
                sea.tasks().remove(claws);
                husk.discard();
                other.discard();
                sea.done();
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_knock", timeoutTicks = 700)
    public static void knocksOnceAtFullSpeed(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        sea.rows(Blocks.STONE, 10, 12, 0);
        sea.after(10, () -> {
            ServerPlayer player = sea.steers(1, 0, 180);
            sea.after(160, () -> {
                sea.near(170, sea.boat().hull(), 0.01, "her hull after running into the stone and pushing on");
                sea.done(player);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_creeps", timeoutTicks = 600)
    public static void creepsUpToStoneUnhurt(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.rows(Blocks.STONE, 8, 10, 0);
        sea.after(10, () -> {
            ServerPlayer player = sea.steers(1, 0, 80);
            sea.after(60, () -> {
                sea.near(sea.middle().getZ() + 8, sea.boat().getZ() + BoatShape.BOW, 0.02, "her bow");
                sea.near(200, sea.boat().hull(), 0, "her hull");
                sea.done(player);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_pace_hurt", timeoutTicks = 700)
    public static void damageLimitsHerPaceWithoutStrainingTheEngine(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            boat.hull(120);
            ServerPlayer player = sea.steers(1, 0, 130);
            sea.after(65, () -> {
                sea.near(6.4, boat.speed() * 20, 0.01, "her pace battered");
                h.assertTrue(!boat.labours(), "her engine labours");
                boat.hull(60);
            });
            sea.after(100, () -> {
                sea.near(4, boat.speed() * 20, 0.01, "her pace holed");
                h.assertTrue(!boat.labours(), "her engine labours");
                sea.done(player);
            });
        });
    }

    private static Arrow arrow(Sea sea, Vec3 from, Vec3 way) {
        Arrow arrow = EntityType.ARROW.create(sea.level());
        arrow.setPos(sea.boat().pose().out(from));
        arrow.setDeltaMovement(sea.boat().pose().turnOut(way));
        arrow.setNoGravity(true);
        sea.level().addFreshEntity(arrow);
        return arrow;
    }

    @GameTest(template = ROOM, batch = "boat_arrows", timeoutTicks = 600)
    public static void windowsAndAnOpenDoorLetArrowsThrough(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            boat.set(Fixture.DOOR_AFT, true);
            Arrow wall = arrow(sea, new Vec3(3, 2, -0.61), new Vec3(-2, 0, 0));
            Arrow pane = arrow(sea, new Vec3(3, 2, 0), new Vec3(-2, 0, 0));
            Arrow fore = arrow(sea, new Vec3(0.4, 2, 3), new Vec3(0, 0, -2));
            Arrow aft = arrow(sea, new Vec3(1.1, 2, -3), new Vec3(0, 0, 2));
            Arrow door = arrow(sea, new Vec3(0, 2, -3), new Vec3(0, 0, 2));
            Arrow shut = arrow(sea, new Vec3(1.4, 2, 3), new Vec3(0, 0, -2));
            Arrow inside = arrow(sea, new Vec3(2.3, 2, -0.61), new Vec3(1, 0, 0));
            // Through the aftermost port pane and into the sheet on the other side.
            Arrow sheet = arrow(sea, new Vec3(3, 2, -1), new Vec3(-6, 0, 0));
            sea.after(1, () -> {
                h.assertTrue(wall.isRemoved() && sheet.isRemoved() && shut.isRemoved(), "a wall or shut door let an arrow through");
                h.assertTrue(fore.isAlive() && sea.on(fore).z < 2 && aft.isAlive() && sea.on(aft).z > -2, "the fore or aft pane stopped an arrow");
                h.assertTrue(pane.isAlive() && sea.on(pane).x < 2 && door.isAlive() && sea.on(door).z > -2, "a pane or an open door stopped an arrow");
                h.assertTrue(inside.isAlive() && sea.on(inside).x > 3, "a wall stopped a shot that began inside it");
                sea.near(194, boat.hull(), 0, "her hull after three hits");
                pane.discard();
                fore.discard();
                aft.discard();
                door.discard();
                inside.discard();
                sea.done();
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_shot_seen", timeoutTicks = 700)
    public static void herOwnWallIsWhereTheShooterSawIt(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        sea.after(10, () -> {
            ServerPlayer helm = sea.steers(1, 0, 100);
            Vec3 beside = new Vec3(0, BoatShape.DECK, -0.61);
            ServerPlayer shooter = sea.player(beside);
            sea.each(() -> sea.walks(shooter, beside, 7));
            sea.after(75, () -> {
                Arrow arrow = BoatTests.shoot(sea, shooter, -90);
                h.assertTrue(sea.on(arrow).z < -3, "the shot started alongside the cabin as the server has it");
                sea.after(2, () -> {
                    h.assertTrue(arrow.isRemoved() && sea.boat().hull() == 198, "the shot missed the post between the panes");
                    sea.done(helm, shooter);
                });
            });
        });
    }

    private static Entity saved(Entity entity) {
        CompoundTag tag = new CompoundTag();
        if (!entity.save(tag)) throw new AssertionError("not saved: " + entity);
        return EntityType.loadEntityRecursive(tag, entity.level(), e -> e);
    }

    @GameTest(template = ROOM, batch = "boat_sinks", timeoutTicks = 900)
    public static void herLockersComeUpTogetherAndSheBreaksUp(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        ServerLevel level = sea.level();
        sea.after(10, () -> {
            ServerPlayer one = sea.player(AFT), two = sea.player(new Vec3(1, BoatShape.DECK, -3));
            ServerPlayer helm = sea.steers(0, 0, 1);
            boat.locker(Fixture.LOCKER_LIFESAVING).setItem(0, new ItemStack(Items.BREAD, 5));
            boat.locker(Fixture.LOCKER_TOOLS).setItem(26, new ItemStack(Items.IRON_AXE));
            boat.set(Fixture.LAMP, true);
            boat.set(Fixture.LIGHTS, true);
            boat.set(Fixture.ENGINE, true);
            boat.hull(0);
            h.assertTrue(boat.sinking() && !boat.asleep() && !boat.on(Fixture.ENGINE) && !boat.on(Fixture.LAMP) && !boat.on(Fixture.LIGHTS), "she sleeps or something is still on");
            one.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT));
            sea.uses(one, Fixture.HATCH);
            h.assertTrue(boat.sinking() && !one.getMainHandItem().isEmpty(), "she was mended as she sank");
            sea.after(59, () -> {
                sea.near(sea.middle().getY() - 1.3, boat.getY(), 0.02, "where she came to rest");
                h.assertTrue(!boat.locker(Fixture.LOCKER_TOOLS).isEmpty() && Aboard.boat(one) == boat, "she lost her lockers or her crew early");
            });
            sea.after(60, () -> {
                List<BoatCrate> crates = level.getEntitiesOfClass(BoatCrate.class, boat.getBoundingBox().inflate(6));
                h.assertTrue(crates.size() == 1 && boat.locker(Fixture.LOCKER_TOOLS).isEmpty() && boat.locker(Fixture.LOCKER_LIFESAVING).isEmpty(), "the lockers did not make one crate");
                BoatCrate crate = crates.getFirst();
                sea.near(sea.surface() - 0.35, crate.getY(), 0.1, "the crate");
                BoatCrate read = (BoatCrate) saved(crate);
                crate.discard();
                read.setUUID(UUID.randomUUID());
                level.addFreshEntity(read);
                read.interact(one, InteractionHand.MAIN_HAND);
                read.interact(two, InteractionHand.MAIN_HAND);
                h.assertTrue(one.containerMenu instanceof ChestMenu a && two.containerMenu instanceof ChestMenu b && a.getContainer() == b.getContainer() && a.getContainer().getContainerSize() == 54, "not looking into one crate");
                h.assertTrue(one.containerMenu.getSlot(0).getItem().getCount() == 5 && two.containerMenu.getSlot(53).getItem().is(Items.IRON_AXE), "something was lost");
                one.containerMenu.quickMoveStack(one, 0);
                two.containerMenu.quickMoveStack(two, 53);
                one.closeContainer();
                sea.after(3, () -> {
                    h.assertTrue(read.isAlive(), "the crate went away with somebody looking in");
                    two.closeContainer();
                });
                sea.after(6, () -> h.assertTrue(read.isRemoved(), "the empty crate stayed"));
            });
            sea.after(299, () -> h.assertTrue(boat.isAlive() && !boat.asleep(), "she broke up early or fell asleep"));
            sea.after(300, () -> {
                h.assertTrue(boat.isRemoved() && Aboard.boat(one) == null && Aboard.boat(two) == null && !helm.isPassenger(), "she or her deck is still there");
                h.assertTrue(one.getY() < sea.surface() && two.getY() < sea.surface() && level.isWaterAt(one.blockPosition()) && level.isWaterAt(two.blockPosition()), "the crew were not left in the water");
                sea.done(one, two, helm);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_mend", timeoutTicks = 600)
    public static void ironMendsThreePointsAtATime(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            ServerPlayer player = sea.player(AFT);
            ItemStack iron = new ItemStack(Items.IRON_INGOT, 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, iron);
            boat.hull(194);
            List<Float> heard = new ArrayList<>();
            Consumer<NoiseEvent> hears = e -> {
                if (e.kind().equals(ApocArk.id("boat_repair"))) heard.add(e.loudness());
            };
            NeoForge.EVENT_BUS.addListener(NoiseEvent.class, hears);
            sea.uses(player, Fixture.HATCH);
            sea.uses(player, Fixture.HATCH);
            NeoForge.EVENT_BUS.unregister(hears);
            h.assertTrue(heard.equals(List.of(16f)), "the hammer was heard " + heard);
            h.assertTrue(iron.getCount() == 2 && boat.hull() == 197 && player.getCooldowns().isOnCooldown(Items.IRON_INGOT), "a repair took or gave the wrong amount");
            sea.after(12, () -> {
                rested(player);
                sea.uses(player, Fixture.HATCH);
                h.assertTrue(boat.hull() == 200 && iron.getCount() == 1, "she was not made whole");
            });
            sea.after(24, () -> {
                rested(player);
                sea.uses(player, Fixture.HATCH);
                h.assertTrue(boat.hull() == 200 && iron.getCount() == 1, "a whole boat took iron");
                sea.done(player);
            });
        });
    }

    /** The ten ticks between two blows: a player without a client does not tick. */
    private static void rested(ServerPlayer player) {
        for (int i = 0; i < 10; i++) player.getCooldowns().tick();
    }

    @GameTest(template = ROOM, batch = "boat_shot_first", timeoutTicks = 600)
    public static void whoStandsBeforeTheWallIsHitFirst(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            Husk husk = sea.husk(new Vec3(-1, BoatShape.DECK, -3.2));
            Arrow arrow = arrow(sea, new Vec3(-1, 1.6, -5), new Vec3(0, 0, 3));
            Vec3 from = boat.pose().out(new Vec3(3, 2, -0.61));
            ThrownTrident trident = new ThrownTrident(sea.level(), from.x, from.y, from.z, new ItemStack(Items.TRIDENT));
            trident.setDeltaMovement(-2, 0, 0);
            sea.level().addFreshEntity(trident);
            sea.after(1, () -> {
                h.assertTrue(husk.getHealth() < husk.getMaxHealth(), "the wall behind him took the arrow");
                h.assertTrue(trident.isAlive(), "the trident is gone");
                sea.near(200, boat.hull(), 0, "her hull");
                arrow.discard();
                trident.discard();
                husk.discard();
                sea.done();
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_hatch_refused", timeoutTicks = 600)
    public static void aRefusedRepairOrRefuelingTakesNothing(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = Boats.launch(sea.level(), Vec3.atCenterOf(sea.middle()), 0, 180, 0, false).orElseThrow();
        sea.after(10, () -> {
            ServerPlayer player = sea.player(AFT);
            Carrying.put(player, boat, AFT, 0);
            Consumer<PlayerActionEvent> refuse = e -> {
                if (e.player() == player && (e.action().equals(ApocArk.id("boat_repair")) || e.action().equals(ApocArk.id("boat_refuel")))) e.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(PlayerActionEvent.class, refuse);
            ItemStack iron = new ItemStack(Items.IRON_INGOT), fuel = new ItemStack(ArkItems.FUEL_CANISTER.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, iron);
            boat.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            player.setItemInHand(InteractionHand.MAIN_HAND, fuel);
            boat.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            NeoForge.EVENT_BUS.unregister(refuse);
            h.assertTrue(boat.hull() == 180 && boat.fuel() == 0 && !iron.isEmpty() && !fuel.isEmpty(), "a refused action changed the boat or took an item");
            boat.discard();
            sea.done(player);
        });
    }

    @GameTest(template = ROOM, batch = "boat_derelict", timeoutTicks = 600)
    public static void aDerelictTakesNoHarmAndNeedsMendingBeforeFuel(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat wreck = Boats.launch(sea.level(), Vec3.atCenterOf(sea.middle()), 0, 10, 0, true).orElseThrow();
        sea.after(10, () -> {
            ServerPlayer player = sea.player(AFT);
            Carrying.put(player, wreck, new Vec3(0, BoatShape.DECK, 1), 0);
            blast(wreck, 0);
            CabinBoat read = (CabinBoat) saved(wreck);
            h.assertTrue(read.derelict() && read.hull() == 10 && read.fuel() == 0, "the derelict was hurt or not saved");
            for (Fixture switchOn : List.of(Fixture.ENGINE, Fixture.LIGHTS, Fixture.LAMP)) {
                wreck.interactAt(player, switchOn.handle(false), InteractionHand.MAIN_HAND);
                h.assertTrue(!wreck.on(switchOn), "the derelict turned on " + switchOn);
            }
            Carrying.put(player, wreck, AFT, 0);
            ItemStack fuel = new ItemStack(ArkItems.FUEL_CANISTER.get(), 6);
            player.setItemInHand(InteractionHand.MAIN_HAND, fuel);
            wreck.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            h.assertTrue(fuel.getCount() == 6 && wreck.fuel() == 0, "the derelict took fuel");
            wreck.hull(197);
            h.assertTrue(wreck.derelict(), "she is ready before she is whole");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT));
            wreck.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            h.assertTrue(!wreck.derelict() && wreck.hull() == 200 && wreck.fuel() == 0, "she did not mend, or gained fuel");
            player.setItemInHand(InteractionHand.MAIN_HAND, fuel);
            wreck.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            wreck.interactAt(player, Fixture.HATCH.handle(false), InteractionHand.MAIN_HAND);
            h.assertTrue(wreck.fuelPercent() == 100 && fuel.getCount() == 2, "she did not take exactly four canisters");
            blast(wreck, 0);
            h.assertTrue(wreck.hull() < 200, "a mended boat still takes no harm");
            wreck.discard();
            sea.done(player);
        });
    }

    @GameTest(template = ROOM, batch = "boat_burn", timeoutTicks = 600)
    public static void burnsFourTimesAsMuchUnderWay(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            boat.set(Fixture.ENGINE, true);
            int full = boat.fuel();
            h.assertTrue(full == CabinBoat.tank() && boat.fuelPercent() == 100, "she was launched short of fuel");
            sea.after(20, () -> {
                h.assertTrue(full - boat.fuel() == 20, "she did not idle for twenty ticks");
                ServerPlayer player = sea.steers(1, 0, 90);
                sea.after(25, () -> {
                    int running = boat.fuel();
                    sea.after(20, () -> {
                        h.assertTrue(running - boat.fuel() == 80, "she did not burn four times as much under way");
                        boat.hull(135.25f);
                        CabinBoat read = (CabinBoat) saved(boat);
                        h.assertTrue(read.hull() == 135.25f && read.fuel() == boat.fuel() && read.on(Fixture.ENGINE), "only the rounded amounts were saved");
                        sea.done(player);
                    });
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_dry", timeoutTicks = 600)
    public static void theLastDropStopsTheEngine(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CabinBoat boat = Boats.launch(sea.level(), Vec3.atCenterOf(sea.middle()), 0, 200, 10, false).orElseThrow();
        sea.after(10, () -> {
            ServerPlayer player = sea.player(AFT);
            Carrying.put(player, boat, new Vec3(0, BoatShape.DECK, 1), 0);
            boat.interactAt(player, Fixture.ENGINE.handle(false), InteractionHand.MAIN_HAND);
            sea.after(9, () -> h.assertTrue(boat.on(Fixture.ENGINE) && boat.fuelPercent() == 1, "she did not run to the last drop"));
            sea.after(10, () -> {
                h.assertTrue(!boat.on(Fixture.ENGINE) && boat.fuelPercent() == 0, "her engine did not stop");
                boat.interactAt(player, Fixture.ENGINE.handle(false), InteractionHand.MAIN_HAND);
                h.assertTrue(!boat.on(Fixture.ENGINE), "she started without fuel");
                boat.discard();
                sea.done(player);
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_sink_saved", timeoutTicks = 900)
    public static void anEmptyBoatGoesOnSinkingAfterLoading(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(10, () -> {
            boat.hull(0);
            sea.after(25, () -> {
                CabinBoat read = (CabinBoat) saved(boat);
                boat.discard();
                read.setUUID(UUID.randomUUID());
                sea.level().addFreshEntity(read);
                h.assertTrue(read.sinking() && !read.asleep(), "the loss of the boat was forgotten");
                sea.after(40, () -> {
                    h.assertTrue(read.getY() < boat.getY(), "she stopped going down");
                    h.assertTrue(sea.level().getEntitiesOfClass(BoatCrate.class, read.getBoundingBox().inflate(6)).isEmpty(), "empty lockers came up");
                });
                sea.after(274, () -> h.assertTrue(read.isAlive(), "she broke up early"));
                sea.after(275, () -> {
                    h.assertTrue(read.isRemoved(), "she started counting anew");
                    sea.done();
                });
            });
        });
    }

    /** As a structure puts her there: turned with it, by vanilla's word alone; and only so often as it says. */
    @GameTest(template = ROOM, batch = "boat_at_pier", timeoutTicks = 600)
    public static void liesAtAPierAsThatIsTurned(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "apoc_ark:cabin_boat");
        tag.putBoolean("derelict", true);
        tag.putFloat("hull", 10);
        tag.putDouble("heading", 180);
        ListTag turned = new ListTag();
        turned.add(FloatTag.valueOf(180));
        turned.add(FloatTag.valueOf(0));
        tag.put("Rotation", turned);
        sea.after(10, () -> {
            List<CabinBoat> boats = new ArrayList<>();
            for (float chance : new float[] {0, 0.9999f}) {
                tag.putFloat("chance", chance);
                Entity boat = EntityType.create(tag, sea.level()).orElseThrow();
                Vec3 at = sea.boat().pose().out(new Vec3(0, 0, chance == 0 ? 10 : -10));
                boat.moveTo(at.x, at.y, at.z, boat.rotate(Rotation.CLOCKWISE_90), 0);
                // A world that is being made saves her with its chunk before anybody sees her.
                boat = saved(boat);
                sea.level().addFreshEntity(boat);
                boats.add((CabinBoat) boat);
            }
            sea.after(5, () -> {
                CabinBoat never = boats.getFirst(), lies = boats.getLast();
                h.assertTrue(never.isRemoved(), "she is there though she never should be");
                h.assertTrue(lies.isAlive() && lies.derelict() && lies.hullPercent() == 5 && lies.fuel() == 0, "she is not there as she was left");
                sea.near(0, Mth.wrapDegrees(lies.pose().yaw() - 270), 0.01, "her heading");
                CabinBoat read = (CabinBoat) saved(lies);
                h.assertTrue(read.derelict() && !((CabinBoat) saved(read)).isRemoved(), "she was not saved as she is");
                lies.discard();
                sea.done();
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_key", timeoutTicks = 600)
    public static void aKeyPutsHerOnTheWaterOnce(GameTestHelper h) {
        Sea sea = Sea.with(h, 16);
        sea.after(10, () -> {
            sea.boat().discard();
            ServerPlayer player = BoatTests.hears(TestPlayers.join(sea.level(), p -> {}));
            Vec3 middle = Vec3.atCenterOf(sea.middle());
            player.teleportTo(sea.level(), middle.x, sea.surface() + 6, middle.z - 9, 0, 0);
            ItemStack key = ArkItems.BOAT_KEY.toStack();
            player.setItemInHand(InteractionHand.MAIN_HAND, key);
            player.setYRot(90);
            key.use(sea.level(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(key.getCount() == 1, "the key is gone and there was no water that way");
            player.setYRot(0);
            key.use(sea.level(), player, InteractionHand.MAIN_HAND);
            CabinBoat boat = Boats.nearest(sea.level(), middle, 20).orElse(null);
            h.assertTrue(key.isEmpty() && boat != null && boat.hullPercent() == 100 && boat.fuelPercent() == 100 && !boat.derelict(), "no whole boat for the key");
            boat.discard();
            sea.done(player);
        });
    }
}
