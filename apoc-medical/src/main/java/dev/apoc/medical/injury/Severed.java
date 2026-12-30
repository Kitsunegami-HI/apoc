package dev.apoc.medical.injury;

import dev.apoc.lib.body.Severing;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Carry;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.net.BodySync;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ClientInformationUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.joml.Vector3f;

/**
 * Arms and legs that come off (design doc, medical: a limb severed; the lead, 2026-12-26). An arm or a leg already at zero
 * comes off when one blow's damage to it, after armour, times what the blow is worth against a limb (lib's
 * {@link Severing}) comes to {@code severAt} times its maximum. The pellets of a shot, and the goes a bullet deals its
 * damage in, are one blow, and the limb must have been at zero before the first of them.
 *
 * <p>What it leaves is a hemorrhage ({@link Injuries#HEMORRHAGE}), which only cautery or a surgery bed stops. Without a leg
 * one crawls ({@link Limbs#cannotStand}). Without an arm one has the other hand: it is the main hand whatever the player
 * chose, there is no off hand, and nothing that takes two is used or swung, nor a long gun fired ({@code compat.tacz}). Without
 * either there is no hand to use anything with.
 *
 * <p>Players only: a companion's clothes and motions have no missing limb yet ({@link #canLose}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Severed {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMedical.MODID);
    private static final Supplier<SoundEvent> SOUND = SOUNDS.register("severed", () -> SoundEvent.createVariableRangeEvent(ApocMedical.id("severed")));
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.35F, 0.03F, 0.04F), 1);
    /** How often a stump that still bleeds drips, in ticks. */
    private static final int DRIP = 8;
    /** How long a blow is remembered for the rest of it, in ticks: the pellets of a shot come within a tick or two. */
    private static final int REMEMBERED = 5;
    private static final float ROUNDING = 1e-3f;

    /**
     * One blow still landing: who dealt it, and when what flew was let go (the server's tick for anything else, and the
     * source itself, so no two blows by hand are one); which limbs were at zero before it, and what it has come to on each.
     */
    private record Blow(Object by, long launched, int tick, boolean[] spent, float[] force) {}

    private static final Map<LivingEntity, List<Blow>> BLOWS = Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * The main arm those chose whose main hand is the one they have left instead. By who they are, not by the entity: one who
     * dies comes back as another, in a whole body, whose main arm vanilla copies from the dead one's.
     */
    private static final Map<UUID, HumanoidArm> CHOSEN = new ConcurrentHashMap<>();

    private Severed() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    /** Whether {@code entity}'s limbs come off at all: a player's. */
    public static boolean canLose(LivingEntity entity) {
        return entity instanceof Player;
    }

    // --- coming off

    /** Which limbs of {@code body} are there and at zero, before a blow is booked. */
    public static boolean[] spent(Body body) {
        boolean[] spent = new boolean[Part.COUNT];
        for (Part p : Part.ALL) spent[p.ordinal()] = p.limb() && body.disabled(p) && !body.severed(p);
        return spent;
    }

    /**
     * A blow has been booked: {@code perPart} of damage came to each part, whose limbs in {@code spent} were at zero before
     * it. Takes off those it is enough for.
     */
    public static void struck(LivingEntity entity, Body body, DamageSource source, boolean[] spent, float[] perPart) {
        if (!(entity instanceof ServerPlayer player) || !canLose(player) || !Subsystem.PARTS.on()) return;
        double at = MedicalConfig.value(MedicalConfig.SEVER_AT);
        float worth = at > 0 ? Severing.of(source) : 0;
        if (!(worth > 0)) return;
        Blow blow = blow(player, source, spent);
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            if (!p.limb() || body.severed(p) || !(perPart[i] > 0)) continue;
            blow.force[i] += perPart[i] * worth;
            if (blow.spent[i] && blow.force[i] + ROUNDING >= at * body.max(p)) sever(player, body, p);
        }
    }

    /** The blow {@code source} is part of, or the first of: the same shooter's shot, let go in the same tick. */
    private static Blow blow(ServerPlayer player, DamageSource source, boolean[] spent) {
        int now = player.server.getTickCount();
        Object by = source;
        long launched = now;
        if (source.getDirectEntity() instanceof Projectile shot) {
            Entity shooter = source.getEntity();
            by = shooter != null ? shooter.getUUID() : shot.getUUID();
            launched = now - shot.tickCount;
        }
        List<Blow> blows = BLOWS.computeIfAbsent(player, p -> new ArrayList<>());
        blows.removeIf(b -> now - b.tick > REMEMBERED);
        for (Blow b : blows) if (b.by.equals(by) && b.launched == launched) return b;
        Blow blow = new Blow(by, launched, now, spent, new float[Part.COUNT]);
        blows.add(blow);
        return blow;
    }

    /** {@code limb} comes off {@code player}: what its hand held falls, and the stump bleeds. */
    public static void sever(ServerPlayer player, Body body, Part limb) {
        if (!limb.limb() || body.severed(limb)) return;
        InteractionHand hand = limb == Part.LEFT_ARM || limb == Part.RIGHT_ARM
                ? Limbs.arm(player, InteractionHand.MAIN_HAND) == limb ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND : null;
        body.sever(limb);
        if (Injuries.on(Injuries.HEMORRHAGE)) body.addWound(limb, Injuries.HEMORRHAGE, 1);
        if (hand != null) {
            ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty()) {
                player.stopUsingItem();
                player.setItemInHand(hand, ItemStack.EMPTY);
                player.drop(held, true, true);
            }
        }
        if (lostArms(player) == 2) Carry.drop(player);
        hold(player, body);
        Limbs.apply(player, body);
        Bodies.sync(player);
        BodySync.send(player, false);
        Vec3 at = stump(player, limb);
        player.serverLevel().sendParticles(BLOOD, at.x, at.y, at.z, 30, 0.12, 0.12, 0.12, 0);
        player.level().playSound(null, at.x, at.y, at.z, SOUND.get(), player.getSoundSource(), 1, 0.9f + 0.2f * player.getRandom().nextFloat());
        player.displayClientMessage(Component.translatable("apoc_medical.severed", Component.translatable("apoc_medical.part." + limb.id())), true);
    }

    /** About where the stump of {@code limb} is. */
    private static Vec3 stump(ServerPlayer player, Part limb) {
        boolean arm = limb == Part.LEFT_ARM || limb == Part.RIGHT_ARM, left = limb == Part.LEFT_ARM || limb == Part.LEFT_LEG;
        float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
        double side = (arm ? 0.38 : 0.13) * (left ? 1 : -1), up = player.getBbHeight() * (arm ? 0.68 : 0.35);
        return player.position().add(Mth.cos(yaw) * side, up, Mth.sin(yaw) * side);
    }

    /** Every server tick, from {@link Limbs}: tells clients which stumps bleed when that changes, and has those drip. */
    static void tick(LivingEntity entity, Body body) {
        int raw = 0;
        for (Part p : Part.ALL) if (body.severed(p) && body.wound(p, Injuries.HEMORRHAGE) != null) raw |= 1 << p.ordinal();
        if (body.noteRaw(raw)) Bodies.sync(entity);
        if (!(entity instanceof ServerPlayer player)) return;
        hold(player, body);
        if (raw == 0 || player.tickCount % DRIP != 0 || Drugs.wholeBleedFactor(body) == 0) return;
        for (Part p : Part.ALL) {
            if (!body.raw(p)) continue;
            Vec3 at = stump(player, p);
            player.serverLevel().sendParticles(BLOOD, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0);
        }
    }

    // --- hands

    /** How many of {@code player}'s arms are off. Either side. */
    public static int lostArms(Player player) {
        Body body = Bodies.peek(player);
        return body == null ? 0 : (body.severed(Part.LEFT_ARM) ? 1 : 0) + (body.severed(Part.RIGHT_ARM) ? 1 : 0);
    }

    /** Whether {@code player} has nothing to hold with: both arms off, or one and the other round whom he carries ({@link Carry}). Either side. */
    public static boolean noHand(Player player) {
        int lost = lostArms(player);
        return lost == 2 || lost == 1 && Carry.oneHanded(player);
    }

    /** Whether {@code hand} is not there to be used: the off hand with one arm off, either with none. Either side. */
    public static boolean gone(Player player, InteractionHand hand) {
        return noHand(player) || hand == InteractionHand.OFF_HAND && lostArms(player) > 0;
    }

    /**
     * With one arm, the other's hand is the main one, whatever the player chose; both back, it is as chosen. The off hand
     * holds nothing without its arm: what is put there goes into the inventory, or falls.
     */
    private static void hold(ServerPlayer player, Body body) {
        boolean left = body.severed(Part.LEFT_ARM), right = body.severed(Part.RIGHT_ARM);
        if (left != right) {
            HumanoidArm main = left ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
            // Every tick: his client may tell the server his choice anew (chosen).
            if (player.getMainArm() != main) {
                CHOSEN.putIfAbsent(player.getUUID(), player.getMainArm());
                player.setMainArm(main);
            }
        } else {
            HumanoidArm chosen = CHOSEN.remove(player.getUUID());
            if (chosen != null) player.setMainArm(chosen);
        }
        ItemStack off = player.getOffhandItem();
        if (!left && !right || off.isEmpty()) return;
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (!player.getInventory().add(off)) player.drop(off, false);
    }

    /** A new choice of main hand while he has not that one to use: for when he has. */
    @SubscribeEvent
    static void chosen(ClientInformationUpdatedEvent event) {
        CHOSEN.computeIfPresent(event.getEntity().getUUID(), (player, was) -> event.getUpdatedInformation().mainHand());
    }

    /** Whoever leaves says his choice anew when he comes back. */
    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        CHOSEN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        CHOSEN.clear();
    }

    @SubscribeEvent
    static void swap(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof Player player && lostArms(player) > 0) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void attack(AttackEntityEvent event) {
        if (cannotSwing(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void mine(PlayerInteractEvent.LeftClickBlock event) {
        // He may leave off what he began with something else in his hand: or its cracks would stay.
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.ABORT && cannotSwing(event.getEntity())) event.setCanceled(true);
    }

    /** Whether {@code player} can neither strike nor dig with what he holds: with no hand at all, or one, the other gone or round whom he carries, for what takes two. */
    private static boolean cannotSwing(Player player) {
        return noHand(player) || (lostArms(player) > 0 || Carry.oneHanded(player)) && player.getMainHandItem().is(Carry.TWO_HANDED);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useItem(PlayerInteractEvent.RightClickItem event) {
        if (!cannotUse(event.getEntity(), event.getHand(), event.getItemStack())) return;
        event.setCancellationResult(InteractionResult.FAIL);
        event.setCanceled(true);
    }

    /** A block is still used (a door shouldered open), what is in the hand is not. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void useOnBlock(PlayerInteractEvent.RightClickBlock event) {
        if (cannotUse(event.getEntity(), event.getHand(), event.getItemStack())) event.setUseItem(TriState.FALSE);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void startUsing(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player
                && cannotUse(player, event.getItem() == player.getOffhandItem() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, event.getItem())) event.setCanceled(true);
    }

    private static boolean cannotUse(Player player, InteractionHand hand, ItemStack stack) {
        return gone(player, hand) || lostArms(player) > 0 && stack.is(Carry.TWO_HANDED);
    }
}
