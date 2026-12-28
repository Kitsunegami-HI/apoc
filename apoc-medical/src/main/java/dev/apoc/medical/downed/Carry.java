package dev.apoc.medical.downed;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.drug.SurgeryBedSeat;
import dev.apoc.medical.injury.Severed;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Carrying one down on the shoulder (design doc: companions, 倒下、待救和复活, 背人; the lead, 2026-12-19). A player who is up
 * picks up one down (a player, or a non-player with a body: a companion down or held) with the use key while sneaking
 * with an empty main hand ({@link #wantsToPickUp}; with anything in it, sneaking or not, the key is the rescue), on
 * the same terms as getting them up ({@link Rescue#canRescue}); his own companion ({@link #own}) he picks up so up too
 * (one who cannot walk, say), and she stays on his shoulder up: they ride him ({@link #carrier}), on his left shoulder
 * ({@link #ridingPosition}), small ({@link #CARRIED}: nothing of them sticks into a ceiling over his head, nor in front of
 * his eyes). Sneaking and the use key again puts them down beside him ({@link #putDown}); the use key on a surgery bed
 * lays them on it ({@link #lay}), where a surgery kit may bring one held round ({@link Rescue}). Their downed clock keeps
 * running (one held has none).
 *
 * <p>Carrying, he has one hand: nothing in his off hand is used, nor a two-handed item ({@link #TWO_HANDED}: bows and the
 * like; long guns in the TaCZ compat, a pistol is fine); he walks at {@code carrySpeed} of his pace and does not sprint,
 * jump or climb a ladder ({@code LivingEntityMixin}). He drops them where he is on going down or out, dying, leaving, or
 * changing dimension (vanilla puts riders off a player who leaves his world); they are put down too once up again (got up
 * by someone, released) or dead. Picking up, putting down and laying on a bed are mod actions ({@link PlayerActionEvent}:
 * {@link #PICK_UP}, {@link #PUT_DOWN}, {@link #LAY}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Carry {
    /** The actions posted before each. */
    public static final ResourceLocation PICK_UP = ApocMedical.id("carry"), PUT_DOWN = ApocMedical.id("put_down"), LAY = ApocMedical.id("lay_on_bed");
    /** What takes both hands, so not while carrying, neither used nor swung ({@code injury.Severed}): {@code #apoc_medical:two_handed} (bows, crossbows, tridents; apoc-gear's bat and fire axe). */
    public static final TagKey<Item> TWO_HANDED = TagKey.create(Registries.ITEM, ApocMedical.id("two_handed"));
    /** The size of one carried: within the carrier's own space, below his eyes (and so off his crosshair). */
    public static final EntityDimensions CARRIED = EntityDimensions.fixed(0.4f, 0.5f).withEyeHeight(0.25f);
    /** Where the carried one's feet are on the carrier: this far to his left, at this share of his height. */
    public static final double SIDE = 0.35, SHOULDER = 0.7;
    /** How near a bed the carrier must be to lay one on it (blocks, from its middle); one lying down on it by herself too. */
    public static final double BED_REACH = 5;
    static final ResourceLocation SLOW = ApocMedical.id("carrying_slow");
    static final AttributeModifier NO_JUMP = new AttributeModifier(ApocMedical.id("carrying_no_jump"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Whose size is to be worked out again next tick (they were just picked up or put down), one set for each side. */
    private static final Set<Entity> RESIZE_SERVER = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Entity> RESIZE_CLIENT = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    /** Each carrier's riders as his own client was last told of them. */
    private static final java.util.Map<ServerPlayer, List<Entity>> RIDERS = new WeakHashMap<>();

    private Carry() {}

    // --- who carries whom (either side)

    /** The one {@code carrier} carries, if any: a rider of his with a body. Either side. */
    public static @Nullable LivingEntity carried(Player carrier) {
        for (Entity e : carrier.getPassengers()) if (e instanceof LivingEntity l && Bodies.has(l)) return l;
        return null;
    }

    /** Who carries {@code entity}, if anyone: the player it rides, it having a body. Either side. */
    public static @Nullable Player carrier(Entity entity) {
        return entity.getVehicle() instanceof Player p && entity instanceof LivingEntity l && Bodies.has(l) ? p : null;
    }

    /**
     * Where {@code passenger}, carried by {@code carrier}, rides: its feet on his left shoulder, by his body's facing, less
     * nothing; plus its own vehicle attachment, which vanilla takes off again ({@code Entity#positionRider}).
     */
    public static Vec3 ridingPosition(Player carrier, Entity passenger) {
        return feet(carrier, 1).add(passenger.getVehicleAttachmentPoint(carrier));
    }

    /** Where the carried one's feet are on {@code carrier}, at {@code partialTick} (his body's turn and his place between ticks). */
    public static Vec3 feet(Player carrier, float partialTick) {
        float yaw = Mth.rotLerp(partialTick, carrier.yBodyRotO, carrier.yBodyRot) * Mth.DEG_TO_RAD;
        double x = Mth.lerp(partialTick, carrier.xo, carrier.getX()), y = Mth.lerp(partialTick, carrier.yo, carrier.getY()),
                z = Mth.lerp(partialTick, carrier.zo, carrier.getZ());
        // Facing yaw 0 (south, +z), his left hand is to the east (+x).
        return new Vec3(x + Mth.cos(yaw) * SIDE, y + carrier.getBbHeight() * SHOULDER, z + Mth.sin(yaw) * SIDE);
    }

    // --- picking up, putting down, laying on a bed (the server)

    /**
     * Whether {@code player}'s use key on {@code target} is a pick-up rather than a rescue: sneaking, his main hand empty, and
     * {@code target} down, or his own companion with a body, up or not ({@link #own}). Anything in his hand (a gun, a surgery
     * kit) keeps it a rescue, crouched or not. Either side.
     */
    public static boolean wantsToPickUp(Player player, Entity target) {
        return player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && target instanceof LivingEntity l
                && (Downed.is(l) || Bodies.has(l) && own(player, l));
    }

    /**
     * Whether {@code target} is {@code player}'s own companion: on the server by the lib's {@code CompanionQuery} (apoc-companion
     * says whose she is), on a client by the owner it shows ({@link net.minecraft.world.entity.OwnableEntity}).
     */
    public static boolean own(Player player, Entity target) {
        java.util.UUID owner = target.level().isClientSide()
                ? target instanceof net.minecraft.world.entity.OwnableEntity owned ? owned.getOwnerUUID() : null
                : dev.apoc.lib.service.CompanionQuery.get().ownerOf(target);
        return player.getUUID().equals(owner);
    }

    /**
     * {@code carrier} picks {@code target} up: one down he could get up ({@link Rescue#canRescue}), or his own companion up
     * ({@link #own}), within reach, not on someone else's shoulder, while he is up, has an arm, carries nobody and rides nothing. Off a
     * bed too (a surgery bed, or an ordinary one she lies in). Whether he did.
     */
    public static boolean pickUp(ServerPlayer carrier, LivingEntity target) {
        if (carrier.level().isClientSide() || target == carrier || !Bodies.has(target) || !target.isAlive()) return false;
        if (!Downed.is(target) && !own(carrier, target) || Severed.lostArms(carrier) == 2) return false;
        if (carried(carrier) != null || carrier.isPassenger() || target.isVehicle() || carrier(target) != null) return false;
        if (!Rescue.canRescue(carrier, target) || carrier.level() != target.level() || carrier.distanceTo(target) > Rescue.reach(target)) return false;
        PlayerActionEvent action = PlayerActionEvent.check(carrier, PICK_UP);
        if (action.isCanceled()) {
            if (action.reason() != null) carrier.displayClientMessage(action.reason(), true);
            return false;
        }
        if (target.isPassenger()) target.stopRiding();
        // Picked up out of a bed: out of it (the bed free again).
        if (target.isSleeping()) target.stopSleeping();
        if (!target.startRiding(carrier, true)) return false;
        Rescue.forget(target);
        if (target instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
        tellCarrier(carrier);
        RESIZE_SERVER.add(target);
        target.refreshDimensions();
        return true;
    }

    /** {@code carrier} puts down whom he carries, beside him (a mod action). Whether he did. */
    public static boolean putDown(ServerPlayer carrier) {
        if (carried(carrier) == null) return false;
        PlayerActionEvent action = PlayerActionEvent.check(carrier, PUT_DOWN);
        if (action.isCanceled()) {
            if (action.reason() != null) carrier.displayClientMessage(action.reason(), true);
            return false;
        }
        drop(carrier);
        return true;
    }

    /** {@code carrier} drops whom he carries where he stands: beside him on his left, else in front, else where he is. */
    public static void drop(Player carrier) {
        LivingEntity carried = carried(carrier);
        if (carried == null || carrier.level().isClientSide()) return;
        float yaw = carrier.yBodyRot;
        carried.stopRiding();
        carried.refreshDimensions();
        RESIZE_SERVER.add(carried);
        Vec3 at = carrier.position();
        double rad = yaw * Mth.DEG_TO_RAD;
        Vec3 left = new Vec3(Mth.cos((float) rad), 0, Mth.sin((float) rad)), ahead = new Vec3(-Mth.sin((float) rad), 0, Mth.cos((float) rad));
        Vec3 spot = at;
        for (Vec3 tryAt : List.of(at.add(left.scale(0.8)), at.add(ahead.scale(0.9)))) {
            if (carrier.level().noCollision(carried, carried.getDimensions(carried.getPose()).makeBoundingBox(tryAt))) {
                spot = tryAt;
                break;
            }
        }
        place(carried, spot, yaw);
        if (carrier instanceof ServerPlayer player) tellCarrier(player);
    }

    /**
     * {@code carrier} lays whom he carries on the surgery bed at {@code bedPos} (either half), if he is near it and nobody
     * lies there (he is told if somebody does). Whether he did.
     */
    public static boolean lay(ServerPlayer carrier, BlockPos bedPos) {
        LivingEntity carried = carried(carrier);
        if (carried != null && carrier.level().getBlockState(bedPos).getBlock() instanceof net.minecraft.world.level.block.BedBlock) return layInBed(carrier, carried, bedPos);
        BlockPos head = SurgeryBedBlock.headOf(carrier.level(), bedPos);
        if (carried == null || head == null || carrier.distanceToSqr(Vec3.atCenterOf(bedPos)) > BED_REACH * BED_REACH) return false;
        if (SurgeryBedSeat.occupied(carrier.level(), head)) {
            carrier.displayClientMessage(Component.translatable("apoc_medical.surgery_bed.occupied"), true);
            return false;
        }
        PlayerActionEvent action = PlayerActionEvent.check(carrier, LAY);
        if (action.isCanceled()) {
            if (action.reason() != null) carrier.displayClientMessage(action.reason(), true);
            return false;
        }
        Direction facing = SurgeryBedBlock.facing(carrier.level(), head);
        carried.stopRiding();
        carried.refreshDimensions();
        RESIZE_SERVER.add(carried);
        place(carried, Vec3.atBottomCenterOf(head).add(0, 0.6875, 0), facing.toYRot());
        if (!SurgeryBedSeat.lie(carried, head, facing)) {
            // The bed would not take them: back on his shoulder, and he is told.
            carried.startRiding(carrier, true);
            carried.refreshDimensions();
            tellCarrier(carrier);
            carrier.displayClientMessage(Component.translatable("apoc_medical.carry.cannot_lay", carried.getDisplayName()), true);
            return false;
        }
        tellCarrier(carrier);
        return true;
    }

    /**
     * {@code carrier} lays {@code carried} in the ordinary bed at {@code bedPos} (either half, {@code #minecraft:beds}): as
     * one sleeps in it (vanilla's {@code startSleeping}: on the bed, its head at the pillow, the bed taken), there until she
     * is up again, picked up, or the bed goes. Only one who is not a player: a player in a vanilla bed sleeps (the night would
     * pass), so a downed player goes only onto a surgery bed, and he is told. Not if somebody is in it. Whether he did.
     */
    private static boolean layInBed(ServerPlayer carrier, LivingEntity carried, BlockPos bedPos) {
        net.minecraft.world.level.block.state.BlockState state = carrier.level().getBlockState(bedPos);
        BlockPos head = state.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD
                ? bedPos : bedPos.relative(state.getValue(net.minecraft.world.level.block.BedBlock.FACING));
        net.minecraft.world.level.block.state.BlockState there = carrier.level().getBlockState(head);
        if (!(there.getBlock() instanceof net.minecraft.world.level.block.BedBlock) || carrier.distanceToSqr(Vec3.atCenterOf(bedPos)) > BED_REACH * BED_REACH) return false;
        if (carried instanceof Player) {
            carrier.displayClientMessage(Component.translatable("apoc_medical.carry.surgery_bed_only", carried.getDisplayName()), true);
            return false;
        }
        if (there.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) {
            carrier.displayClientMessage(Component.translatable("apoc_medical.surgery_bed.occupied"), true);
            return false;
        }
        PlayerActionEvent action = PlayerActionEvent.check(carrier, LAY);
        if (action.isCanceled()) {
            if (action.reason() != null) carrier.displayClientMessage(action.reason(), true);
            return false;
        }
        carried.stopRiding();
        carried.refreshDimensions();
        RESIZE_SERVER.add(carried);
        carried.setDeltaMovement(Vec3.ZERO);
        carried.resetFallDistance();
        carried.startSleeping(head);
        tellCarrier(carrier);
        return true;
    }

    /**
     * Sneaking empty-handed onto his own companion who is up: he picks her up (one down is {@link Rescue}'s to see to). Both
     * sides, so that his client does not use her as well (her own screen).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void pickUpOwn(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof LivingEntity target) || Downed.is(target) || Downed.fainted(target) || !wantsToPickUp(event.getEntity(), target)) return;
        Player player = event.getEntity();
        if (player.isSpectator() || player instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (player instanceof ServerPlayer carrier && target.getVehicle() != carrier) pickUp(carrier, target);
    }

    /**
     * Using an ordinary bed ({@code #minecraft:beds}, either half) while carrying someone lays them in it instead: he does
     * not go to sleep with them on his shoulder. (A surgery bed does the same of itself.)
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useBed(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || carried(player) == null) return;
        if (!event.getLevel().getBlockState(event.getPos()).is(net.minecraft.tags.BlockTags.BEDS)) return;
        event.setCanceled(true);
        if (player instanceof ServerPlayer carrier) lay(carrier, event.getPos());
    }

    private static void place(LivingEntity carried, Vec3 spot, float yaw) {
        carried.setDeltaMovement(Vec3.ZERO);
        carried.resetFallDistance();
        if (carried instanceof ServerPlayer player) {
            player.connection.teleport(spot.x, spot.y, spot.z, yaw, player.getXRot());
        } else {
            carried.moveTo(spot.x, spot.y, spot.z, yaw, carried.getXRot());
            carried.setYBodyRot(yaw);
            carried.setYHeadRot(yaw);
        }
    }

    /**
     * His own client hears of his riders too: vanilla tells only those who watch him, never himself (no player carries
     * anyone in vanilla).
     */
    private static void tellCarrier(ServerPlayer carrier) {
        if (carrier.connection != null) carrier.connection.send(new ClientboundSetPassengersPacket(carrier));
    }

    // --- carrying, each tick

    /**
     * Each tick, for every player: carrying one still down and alive (or his own companion), he is slowed and cannot jump;
     * one carried who is up again (or dead) is put down, but for his own companion; carrying nobody, he is as he was.
     */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            // His own client hears of every change of his riders, however it came (one carried who got off by himself).
            List<Entity> riders = player.getPassengers();
            if (!riders.equals(RIDERS.getOrDefault(player, List.of()))) {
                if (riders.isEmpty()) RIDERS.remove(player);
                else RIDERS.put(player, List.copyOf(riders));
                tellCarrier(player);
            }
            LivingEntity carried = carried(player);
            // His own companion stays on his shoulder up; anyone else is put down once up.
            if (carried != null && (!carried.isAlive() || carried.isDeadOrDying() || !Downed.is(carried) && !own(player, carried))) {
                drop(player);
                carried = null;
            }
            boolean on = carried != null;
            slow(player.getAttribute(Attributes.MOVEMENT_SPEED), on);
            hold(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, on);
        }
    }

    private static void slow(@Nullable AttributeInstance speed, boolean on) {
        if (speed == null) return;
        double amount = MedicalConfig.value(MedicalConfig.CARRY_SPEED) - 1;
        AttributeModifier had = speed.getModifier(SLOW);
        if (!on) {
            if (had != null) speed.removeModifier(SLOW);
            return;
        }
        if (had != null && had.amount() == amount) return;
        if (had != null) speed.removeModifier(SLOW);
        speed.addTransientModifier(new AttributeModifier(SLOW, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void hold(@Nullable AttributeInstance attribute, AttributeModifier modifier, boolean on) {
        if (attribute == null || attribute.hasModifier(modifier.id()) == on) return;
        if (on) attribute.addTransientModifier(modifier);
        else attribute.removeModifier(modifier.id());
    }

    /** No sprint while carrying, on both sides (the client starts it; it also will not, {@code LocalPlayerMixin}). */
    @SubscribeEvent
    static void noSprint(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.isSprinting() && carried(player) != null) player.setSprinting(false);
    }

    /**
     * Whoever gets on or off a player is sized again next tick (small on him, as before off him). Both sides. A carrier who
     * gets on something drops whom he carries first, but for what carries the downed ({@code #apoc:carries_downed}: the
     * ferry's seat), where he keeps them on his shoulder (and so extracts with them).
     */
    @SubscribeEvent
    static void mount(EntityMountEvent event) {
        if (event.getEntityBeingMounted() instanceof Player) {
            (event.getLevel().isClientSide() ? RESIZE_CLIENT : RESIZE_SERVER).add(event.getEntityMounting());
        } else if (event.isMounting() && event.getEntityMounting() instanceof Player carrier && !carrier.level().isClientSide() && carried(carrier) != null
                && !event.getEntityBeingMounted().getType().is(dev.apoc.lib.tag.ApocTags.Entities.CARRIES_DOWNED)) {
            drop(carrier);
        }
    }

    @SubscribeEvent
    static void resize(LevelTickEvent.Post event) {
        Set<Entity> resize = event.getLevel().isClientSide() ? RESIZE_CLIENT : RESIZE_SERVER;
        if (resize.isEmpty()) return;
        synchronized (resize) {
            for (Entity e : List.copyOf(resize)) {
                if (e.level() != event.getLevel()) continue;
                resize.remove(e);
                if (!e.isRemoved()) e.refreshDimensions();
            }
        }
    }

    /** Small while carried. */
    @SubscribeEvent
    static void size(EntityEvent.Size event) {
        if (carrier(event.getEntity()) != null) event.setNewSize(CARRIED);
    }

    // --- one hand

    /** Whether {@code player} carries someone and so has only the hand that is not his off hand for {@code stack}. */
    public static boolean oneHanded(Player player) {
        return carried(player) != null;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useItem(PlayerInteractEvent.RightClickItem event) {
        if (oneHanded(event.getEntity()) && (event.getHand() == InteractionHand.OFF_HAND || event.getItemStack().is(TWO_HANDED))) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useOnBlock(PlayerInteractEvent.RightClickBlock event) {
        if (oneHanded(event.getEntity()) && event.getHand() == InteractionHand.OFF_HAND) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useOnEntity(PlayerInteractEvent.EntityInteract event) {
        if (oneHanded(event.getEntity()) && event.getHand() == InteractionHand.OFF_HAND) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useOnEntityAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (oneHanded(event.getEntity()) && event.getHand() == InteractionHand.OFF_HAND) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void startUsing(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !oneHanded(player)) return;
        ItemStack item = event.getItem();
        if (item.is(TWO_HANDED) || item == player.getOffhandItem()) event.setCanceled(true);
    }

    // --- harm

    /**
     * Carried, one is not hurt by the wall his carrier brushes past (her box on his shoulder reaches past his own) nor by
     * the carrier himself (a shot that goes through what it hits, fired as he turns).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void harm(LivingIncomingDamageEvent event) {
        Player carrier = carrier(event.getEntity());
        if (carrier == null) return;
        if (event.getSource().is(DamageTypes.IN_WALL) || event.getSource().getEntity() == carrier) event.setCanceled(true);
    }

    // --- dropped

    /** A carrier's final death: whom he carried stays where he fell. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void died(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof Player carrier && !carrier.level().isClientSide()) drop(carrier);
    }

    /** Leaving, he leaves whom he carried behind, where he stood. */
    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        drop(event.getEntity());
        // One carried who leaves gets off first, or the save would have him riding someone who is not there.
        if (carrier(event.getEntity()) != null) event.getEntity().stopRiding();
    }

}
