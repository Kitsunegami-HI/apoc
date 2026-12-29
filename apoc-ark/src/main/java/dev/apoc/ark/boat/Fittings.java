package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.voyage.Fuel;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CompanionQuery;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/** What is aboard a boat besides the deck: her doors, switches, lockers and engine, and the bench one is laid on. The server's. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Fittings {
    /** How far the engine is heard: with way on her, or working against what holds her; and idling. */
    static final float UNDER_WAY = 48, IDLING = 16;
    /** Ticks between two noises of it, as of other things that go on. */
    static final int HEARD = 100;
    static final ResourceLocation ENGINE = ApocArk.id("boat_engine");
    private static final ResourceLocation REPAIR = ApocArk.id("boat_repair"), REFUEL = ApocArk.id("boat_refuel");
    private static final TagKey<Item> MATERIALS = TagKey.create(Registries.ITEM, REPAIR);
    private static final DataMapType<Item, Fuel.Amount> AMOUNTS = DataMapType.builder(REPAIR, Registries.ITEM, Fuel.Amount.CODEC).build();
    /** What the heater adds to how warm it feels in the cabin ({@link ClimateEvent}). */
    public static final ResourceLocation HEATER = ApocArk.id("boat_heater");

    private Fittings() {}

    @SubscribeEvent
    static void register(RegisterDataMapTypesEvent event) {
        event.register(AMOUNTS);
    }

    /** A repair uses one piece at a time. Fuel goes in by as many whole items as will fit. */
    private static void hatch(CabinBoat boat, ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        Fuel.Amount repair = stack.is(MATERIALS) ? stack.getItemHolder().getData(AMOUNTS) : null;
        int each = Fuel.each(stack);
        if (boat.sinking() || repair == null && (each == 0 || boat.derelict())) {
            player.displayClientMessage(boat.state(), true);
            return;
        }
        PlayerActionEvent check = PlayerActionEvent.check(player, repair != null ? REPAIR : REFUEL);
        if (check.isCanceled()) {
            if (check.reason() != null) player.displayClientMessage(check.reason(), true);
            return;
        }
        if (repair != null) {
            if (boat.hull() == Hull.WHOLE) {
                player.displayClientMessage(Component.translatable("apoc_ark.boat.whole"), true);
                return;
            }
            if (player.getCooldowns().isOnCooldown(stack.getItem())) return;
            player.getCooldowns().addCooldown(stack.getItem(), 10);
            stack.shrink(1);
            boat.hull(boat.hull() + repair.amount());
            play(boat, SoundEvents.SMITHING_TABLE_USE, Fixture.HATCH, 0.8f, 0.7f);
            NoiseEvent.post(player.serverLevel(), boat.now.out(Fixture.HATCH.box.getCenter()), 16, REPAIR, player);
            player.displayClientMessage(boat.state(), true);
        } else {
            int tank = CabinBoat.tank();
            int count = Math.min(stack.getCount(), Hull.fits(boat.fuel(), tank, each));
            if (count == 0) {
                player.displayClientMessage(Component.translatable("apoc_ark.boat.full"), true);
                return;
            }
            stack.shrink(count);
            boat.fuel(boat.fuel() + count * each * (tank / 4));
            player.displayClientMessage(Component.translatable("apoc_ark.boat.refueled", count * each, boat.fuelPercent()), true);
            player.level().playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.8f, 0.8f);
        }
    }

    /** One of her two lockers: 27 places, open to whoever is near it, to several at once. */
    static final class Locker extends SimpleContainer {
        private final CabinBoat boat;
        final Fixture fixture;

        Locker(CabinBoat boat, Fixture fixture) {
            super(27);
            this.boat = boat;
            this.fixture = fixture;
        }

        Vec3 at() {
            return boat.now.out(fixture.box.getCenter());
        }

        @Override
        public boolean stillValid(Player player) {
            return boat.hasLockers() && player.level() == boat.level() && player.position().closerThan(at(), player.blockInteractionRange() + 4);
        }

        @Override
        public void startOpen(Player player) {
            play(boat, SoundEvents.COPPER_TRAPDOOR_OPEN, fixture, 0.4f, 0.8f);
            boat.level().gameEvent(player, GameEvent.CONTAINER_OPEN, at());
        }

        @Override
        public void stopOpen(Player player) {
            play(boat, SoundEvents.COPPER_TRAPDOOR_CLOSE, fixture, 0.4f, 0.8f);
            boat.level().gameEvent(player, GameEvent.CONTAINER_CLOSE, at());
        }
    }

    /** {@code player} uses {@code fixture}, at {@code at} on her. */
    static void use(CabinBoat boat, ServerPlayer player, Fixture fixture, Vec3 at) {
        // As far as vanilla lets one reach for what moves.
        if (player.getEyePosition().distanceTo(boat.now.out(at)) > player.blockInteractionRange() + 3) return;
        if (fixture == Fixture.HATCH) {
            hatch(boat, player);
            return;
        }
        for (Locker locker : boat.lockers) {
            if (locker.fixture != fixture) continue;
            if (!boat.hasLockers()) return;
            player.openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.threeRows(id, inventory, locker), Component.translatable("apoc_ark.boat." + fixture.key())));
            return;
        }
        boolean on = !boat.on(fixture);
        if (fixture.isDoor() && !on && stands(boat, fixture, null)) {
            player.displayClientMessage(Component.translatable("apoc_ark.boat.in_the_door"), true);
            return;
        }
        boat.set(fixture, on);
        if (boat.on(fixture) != on) {
            player.displayClientMessage(Component.translatable(boat.derelict() || boat.sinking() ? "apoc_ark.boat.engine_dead" : "apoc_ark.boat.no_fuel"), true);
            play(boat, SoundEvents.LEVER_CLICK, fixture, 0.4f, 0.6f);
            return;
        }
        // Whatever listens hears a door of hers as it does one of blocks.
        if (fixture.isDoor()) boat.level().gameEvent(player, on ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, boat.now.out(fixture.box.getCenter()));
        switch (fixture) {
            case DOOR_AFT, DOOR_FORE -> play(boat, on ? SoundEvents.COPPER_DOOR_OPEN : SoundEvents.COPPER_DOOR_CLOSE, fixture, 0.8f, 0.8f);
            case ENGINE -> play(boat, on ? Boats.ENGINE_START.get() : Boats.ENGINE_STOP.get(), fixture, 1, 1);
            default -> play(boat, SoundEvents.LEVER_CLICK, fixture, 0.4f, on ? 0.7f : 0.6f);
        }
    }

    /** Throws open whichever shut door {@code reach}, in the boat's space, comes to; whether there was one. */
    static boolean force(CabinBoat boat, AABB reach, Entity who) {
        for (Fixture door : new Fixture[] {Fixture.DOOR_AFT, Fixture.DOOR_FORE}) {
            if (boat.on(door) || !door.box.intersects(reach)) continue;
            if (CompanionQuery.get().ownerOf(who) != null && stands(boat, door, who)) return false;
            boat.set(door, true);
            play(boat, SoundEvents.COPPER_DOOR_OPEN, door, 1.4f, 0.6f);
            return true;
        }
        return false;
    }

    /** Whether somebody is where the door's leaf would be. */
    private static boolean stands(CabinBoat boat, Fixture door, @Nullable Entity except) {
        AABB leaf = door.box.inflate(0.02);
        Vec3 at = boat.now.out(leaf.getCenter());
        return !boat.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, 4, 4, 4), e -> e != except && !e.isSpectator() && Carrying.box(e, boat.now.in(e.position())).intersects(leaf)).isEmpty();
    }

    /** The engine is heard by whatever listens for people: the further, the faster it works. */
    static void heard(CabinBoat boat, ServerLevel level) {
        NoiseEvent.post(level, boat.position(), boat.working() ? UNDER_WAY : IDLING, ENGINE, boat.helmsman());
    }

    /** The heater takes its warmth from the engine: with a door open half of it is lost. */
    static float warmth(Entity e) {
        CabinBoat boat = Aboard.boat(e);
        if (boat == null || !boat.on(Fixture.ENGINE) || !boat.inCabin(e.position())) return 0;
        return boat.on(Fixture.DOOR_AFT) || boat.on(Fixture.DOOR_FORE) ? ArkConfig.boatWarmth() / 2 : ArkConfig.boatWarmth();
    }

    @SubscribeEvent
    static void felt(ClimateEvent event) {
        float warmth = warmth(event.entity());
        if (warmth != 0) event.add(HEATER, warmth);
    }

    // ---- The bench.

    /** Where somebody lifted off a shoulder rests, on either half of the bench. */
    static boolean onBench(Vec3 at) {
        return at.closerThan(BoatShape.lying(true), 0.1) || at.closerThan(BoatShape.lying(false), 0.1);
    }

    /** Whether somebody lies, or stands, on that place of the bench. */
    static boolean lies(CabinBoat boat, BoatShape.Place place) {
        if (!place.onBench()) return false;
        for (Entity e : boat.aboard) {
            if (!(e instanceof LivingEntity)) continue;
            Vec3 at = boat.now.in(e.position());
            if (at.x > 1.5 && at.y > place.seat.y - 0.1 && at.y < place.seat.y + 1 && Math.abs(at.z - place.seat.z) < 0.8) return true;
        }
        return false;
    }

    /** {@code player} lays whom they carry on their shoulder along the bench, on that half of it: there they lie as they would on the deck, and go with the boat. */
    static void lay(CabinBoat boat, ServerPlayer player, LivingEntity carried, BoatShape.Place place) {
        boolean aft = place.ordinal() <= BoatShape.Place.BENCH_2.ordinal();
        for (BoatSeat seat : boat.seats()) {
            if (seat.place().onBench() && seat.place().ordinal() <= BoatShape.Place.BENCH_2.ordinal() == aft && (seat.isVehicle() || lies(boat, seat.place()))) {
                player.displayClientMessage(Component.translatable("apoc_ark.boat.bench_taken"), true);
                return;
            }
        }
        carried.stopRiding();
        if (carried.isPassenger()) return;
        // Their feet to the middle of it.
        Carrying.set(carried, boat, BoatShape.lying(aft), aft ? 180 : 0);
    }

    static void play(CabinBoat boat, SoundEvent sound, Fixture from, float volume, float pitch) {
        Vec3 at = boat.now.out(from.box.getCenter());
        boat.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
