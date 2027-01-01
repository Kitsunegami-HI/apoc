package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.hub.Who;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.companion.squad.Squads;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.RevivalFee;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.Wallet;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A hired companion's fall, rescue and revival (design doc: companions, 倒下、待救和复活; the lead, 2026-12-18), on the
 * server. Kept with her hire ({@link Hires}, {@link Plight}), so it goes on while she is not loaded.
 *
 * <ul>
 *   <li><b>待救 instead of death.</b> When apoc-medical lets a death of hers go ahead (her downed or coma clock run out, a
 *   killing blow while she is down, any death at all) it asks first ({@code DownedEvent.Dying}, lib 1.27.0), and for a
 *   hired companion the answer is no: she is held where she lies (apoc-medical: still, out of every clock, past harm, not
 *   got up by hand), limp, a ragdoll on her clients. Nothing goes for her, nothing hurts her; what she carries stays on
 *   her. Not with {@code [rescue] permadeath} on (she dies as before, and her hire with her), not for {@code /kill}, not
 *   for one nobody has taken on. One who falls out of the world lies where she last stood on the ground. What leaves
 *   nothing to save ({@code #apoc:beyond_rescue}: crushed by an anomaly) makes her count as dead at once.</li>
 *   <li><b>Saved.</b> Anyone (as apoc-medical's rescue rule has it) holding a surgery kit on her, or her lying on a surgery
 *   bed, brings her round where she is, up with a lethal wound ({@code DownedEvent.Revive}): she is well again, and back
 *   on duty if her owner's squad has a place for her.</li>
 *   <li><b>Not saved by the map's refresh</b> (the region's epoch where she lies moves on: a surge over, the region long
 *   empty): she counts as dead. What she carried stays where she lay in a corpse, the one a player leaves (lib
 *   {@code CorpseQuery#leave}: her owner's to run back for, gone in time); she is taken to the ark's infirmary
 *   ({@link Travel}) and lies there, held, until her owner pays her revival fee (lib {@code RevivalFee}, by his trust)
 *   from his integrated screen ({@link #pay}). Paid, she wakes heavily hurt and rests ({@code [rescue] restMinutes}, real
 *   time) before she may go on duty again.</li>
 *   <li><b>Given up</b> ({@link #giveUp}, from the integrated screen, while she waits to be rescued): she wakes in the
 *   infirmary at once, everything she carried left in her corpse where she lay; she owes no fee, but rests as long. It
 *   costs her affection for him ({@link Affection}: a hook, there is none yet).</li>
 *   <li><b>Recalled out of the danger zone</b> ({@link #abandon}; the lead, 2026-12-24): as given up, though she is on her
 *   feet. Everything she carries stays in her corpse, and she wakes in the infirmary heavily hurt and rests.</li>
 *   <li><b>Her owner dead while she lives</b> (on duty, near him as he died): she keeps watch by his corpse
 *   ({@link WaitGoal}), out of her squad's brain (she starts nothing, and defends herself), until he comes back for her
 *   (within {@link #FETCHED} of her) or the map refreshes where she is: then she goes back to the ark's arrivals hall on her
 *   own, with her own things and nothing of his. Downed meanwhile, she falls and waits as ever.</li>
 * </ul>
 *
 * Through all of it she is still hired, so 千两's stall brings no second 千两; waiting, in the infirmary and resting she is
 * off duty (no place in the squad, no trips with him) and cannot act. Once a second, each hire is looked at
 * ({@link #look}): what is due is done to her if she is loaded, and her chunk is loaded for a while if she is not.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Rescues {
    /** What her revival fee is taken for: {@code apoc_companion:revival}. */
    public static final ResourceLocation REVIVAL = ApocCompanion.id("revival");
    /** The integrated screen's two buttons, the actions posted before them. */
    public static final ResourceLocation GIVE_UP = ApocCompanion.id("hub/give_up"), PAY = ApocCompanion.id("hub/revive");
    /** Ticks between two looks at each hire. */
    static final int EVERY = 20;
    /** How near her owner must come back for her to end her watch (blocks); how near him she must have been as he died to keep it. */
    public static final double FETCHED = 32, WITH_HIM = 64;
    /** How long a chunk is kept loaded for one of them to be found in it (ticks), and before it is asked for again. */
    private static final int FETCH = 200;
    /** The share of her health one recalled out of the danger zone wakes with: heavily hurt, as one given up ({@code MedicalApi#release}). */
    private static final float HURT = 0.3F;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_companion_rescue", Comparator.comparingLong(ChunkPos::toLong), FETCH);
    /** When each was last asked to be loaded (server tick). */
    private static final Map<UUID, Integer> ASKED = new HashMap<>();
    /** Where each hired companion last stood on the ground: for one who falls out of the world. */
    private static final Map<UUID, GlobalPos> GROUND = new HashMap<>();

    private Rescues() {}

    /** Drops transient tracking for {@code companion} (used by apoc-rltrainer when discarding a simulated companion). */
    public static void forget(UUID companion) {
        ASKED.remove(companion);
        GROUND.remove(companion);
    }

    // --- into 待救

    /** apoc-medical is about to let a death go ahead: hers it calls off ({@link #spare}). */
    @SubscribeEvent
    static void dying(DownedEvent.Dying event) {
        if (event.entity() instanceof CompanionEntity her && !her.level().isClientSide() && spare(her, event.cause())) event.setCanceled(true);
    }

    /**
     * Whether {@code her} death by {@code cause} is called off: hired, permanent death off, and not {@code /kill}. She waits
     * to be rescued from now on, where she lies (where she last stood on the ground, for a fall out of the world), unless she
     * already waits (for rescue or her fee).
     */
    public static boolean spare(CompanionEntity her, DamageSource cause) {
        MinecraftServer server = her.getServer();
        if (server == null || her.getOwnerUUID() == null || her.reserve() || SquadConfig.permadeath() || cause.is(DamageTypes.GENERIC_KILL)) return false;
        Hires hires = Hires.of(server);
        Hires.Hire hire = hires.of(her.getUUID()).orElse(null);
        if (hire == null) return false;
        if (cause.is(DamageTypes.FELL_OUT_OF_WORLD)) toGround(her);
        if (!hire.plight().limp()) {
            her.getUpFromBench();
            GlobalPos at = GlobalPos.of(her.level().dimension(), her.blockPosition());
            hires.seen(her.getUUID(), at);
            // Nothing of her left to save: she counts as dead at once, as if the map had refreshed where she lies.
            boolean beyond = cause.is(ApocTags.DamageTypes.BEYOND_RESCUE);
            if (beyond) hires.setWaiting(her.getUUID(), Optional.empty());
            hires.setPlight(her.getUUID(), beyond ? Plight.INFIRMARY : Plight.AWAITING, beyond ? 0 : epoch(server, at), 0, false);
            hires.setLies(her.getUUID(), at, epoch(server, at));
        }
        her.getNavigation().stop();
        her.setAwaitingRescue(true);
        return true;
    }

    /** Back where she last stood on the ground, in this world, if she has: one who falls out of the world lies there. */
    private static void toGround(CompanionEntity her) {
        GlobalPos ground = GROUND.get(her.getUUID());
        if (ground == null || !ground.dimension().equals(her.level().dimension())) return;
        her.teleportTo(ground.pos().getX() + 0.5, ground.pos().getY(), ground.pos().getZ() + 0.5);
        her.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        her.resetFallDistance();
    }

    // --- saved where she lies

    /** Someone got her up: if she was waiting to be rescued (a surgery kit, a surgery bed), she is saved. */
    @SubscribeEvent
    static void revived(DownedEvent.Revive event) {
        if (event.entity() instanceof CompanionEntity her && !her.level().isClientSide()) saved(her);
    }

    /** {@code her}, waiting to be rescued, has been brought round where she lies: well again. */
    static void saved(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        Hires.Hire hire = server == null ? null : Hires.of(server).of(her.getUUID()).orElse(null);
        if (hire == null || hire.plight() != Plight.AWAITING) return;
        well(server, hire);
        her.setAwaitingRescue(false);
    }

    /**
     * {@code hire} is well again: on duty by her owner's switch if his squad has a place for her (none was kept for her
     * while she was out of it), off duty if it has not.
     */
    static void well(MinecraftServer server, Hires.Hire hire) {
        Hires hires = Hires.of(server);
        if (hire.onDuty()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
            if (owner != null && SquadView.get().room(owner) < 1) hires.setOnDuty(hire.companion(), false);
        }
        hires.setPlight(hire.companion(), Plight.FINE, 0, 0, false);
    }

    /**
     * In the infirmary for her fee she is not to be brought round with a kit: the use key on her does nothing there but
     * tell why (before apoc-medical's rescue sees it).
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void noKitForTheDead(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof CompanionEntity her) || event.getLevel().isClientSide()) return;
        if (event.getEntity().isShiftKeyDown() && !event.getEntity().getMainHandItem().isEmpty()
                && event.getEntity().getUUID().equals(her.getOwnerUUID())) return;
        MinecraftServer server = her.getServer();
        if (server == null || Hires.of(server).plight(her.getUUID()) != Plight.INFIRMARY) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        event.getEntity().displayClientMessage(Component.translatable("apoc_companion.rescue.waits_for_fee", her.getDisplayName()), true);
    }

    // --- her owner dead while she lives

    /** Her owner's final death: his companions near him, on duty and well, keep watch by his corpse. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void ownerDied(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer owner) || owner.level().isClientSide()) return;
        Hires hires = Hires.of(owner.server);
        GlobalPos at = GlobalPos.of(owner.level().dimension(), owner.blockPosition());
        for (UUID companion : hires.companionsOf(owner.getUUID())) {
            Hires.Hire hire = hires.of(companion).orElse(null);
            CompanionEntity her = Whereabouts.find(owner.server, companion);
            if (hire == null || her == null || !hire.active() || her.level() != owner.level() || her.distanceTo(owner) > WITH_HIM) continue;
            her.getUpFromBench();
            hires.setWaiting(companion, Optional.of(new Hires.Watch(at, epoch(owner.server, GlobalPos.of(her.level().dimension(), her.blockPosition())))));
        }
    }

    /** Whether {@code her} keeps watch by her owner's corpse now: well, and he has not come back for her. */
    public static boolean watching(CompanionEntity her) {
        return watch(her) != null;
    }

    /** Her watch by her owner's corpse, if she keeps one and is well; null otherwise. */
    public static @Nullable Hires.Watch watch(CompanionEntity her) {
        MinecraftServer server = her.getServer();
        Hires.Hire hire = server == null ? null : Hires.of(server).of(her.getUUID()).orElse(null);
        return hire == null || hire.plight() != Plight.FINE ? null : hire.waiting().orElse(null);
    }

    // --- once a second

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        Hires hires = Hires.of(server);
        for (Hires.Hire hire : hires.all()) {
            if (hires.parked(hire.companion())) {
                if (hire.plight() == Plight.RESTING && hire.aboard() && restLeft(hire) == 0) well(server, hire);
                continue;
            }
            CompanionEntity her = Whereabouts.find(server, hire.companion());
            if (her != null && her.onGround() && !hire.plight().limp()) GROUND.put(hire.companion(), GlobalPos.of(her.level().dimension(), her.blockPosition()));
            look(server, hire, her);
        }
    }

    /**
     * One hire, each second, and as a button acts on it: whatever is due. Waiting to be rescued, the map refreshed where she
     * lies: she counts as dead. Counted dead or her rescue given up, not yet aboard: she is brought aboard, her things left
     * behind (her chunk loaded for it if it is not). Resting, aboard: woken; her rest over: well. Keeping watch: her
     * owner back, or the map refreshed. Her clients told whether she lies limp.
     */
    public static void look(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        Hires hires = Hires.of(server);
        UUID id = hire.companion();
        if (hire.plight() == Plight.AWAITING) {
            if (her != null && ApocServices.present(MedicalApi.KEY) && !MedicalApi.get().isHeld(her) && her.isAlive()) {
                // Brought round some way the revival did not tell of: saved all the same.
                saved(her);
                return;
            }
            // Where she lies, with the epoch of its region: where she fell, or where she has been carried to since (not where
            // she was last seen, which follows her as she is carried, while the epoch stayed that of where she fell).
            Optional<GlobalPos> lies = hire.lies().isPresent() ? hire.lies() : hire.seen();
            if (!refreshed(server, lies, hire.epoch())) {
                if (her != null) {
                    her.setAwaitingRescue(true);
                    // Moved (carried on, put down, laid on a bed): she lies there now, and its region's refresh is what counts.
                    GlobalPos at = GlobalPos.of(her.level().dimension(), her.blockPosition());
                    if (lies.filter(at::equals).isEmpty()) hires.setLies(id, at, epoch(server, at));
                }
                return;
            }
            hires.admit(id, false);
            hire = hires.of(id).orElseThrow();
        }
        if ((hire.plight() == Plight.INFIRMARY || hire.plight() == Plight.RESTING) && !hire.aboard()) {
            if (her == null) {
                fetch(server, id, hire.seen());
                return;
            }
            her = bringAboard(her, hire.owner());
            if (her == null) return;
            hires.setPlight(id, hire.plight(), 0, hire.restUntil(), true);
            hire = hires.of(id).orElseThrow();
            if (hire.plight() == Plight.RESTING && !MedicalApi.get().isHeld(her)) {
                // Recalled on her feet: nobody releases her, so her lethal wound and bleeding go here. As hurt as one released.
                MedicalApi.get().extracted(her);
                her.setHealth(Math.min(her.getHealth(), her.getMaxHealth() * HURT));
            }
        }
        if (hire.plight() == Plight.RESTING && hire.aboard() && hires.care(id) != null) {
            if (her != null && MedicalApi.get().isHeld(her)) MedicalApi.get().release(her);
            if (her != null) her.setAwaitingRescue(false);
            Ward.tick(server, hire, her);
            return;
        }
        if (hire.plight() == Plight.RESTING && hire.aboard() && System.currentTimeMillis() >= hire.restUntil()) {
            if (her != null && MedicalApi.get().isHeld(her)) MedicalApi.get().release(her);
            well(server, hire);
            hire = hires.of(id).orElseThrow();
        }
        if (her == null) {
            // Keeping watch where nobody is: she is fetched once the map refreshes there, to go home.
            Hires.Hire now = hire;
            if (now.plight() == Plight.FINE && now.waiting().filter(w -> refreshed(server, now.seen(), w.epoch())).isPresent()) fetch(server, id, now.seen());
            return;
        }
        if (hire.plight() == Plight.RESTING && MedicalApi.get().isHeld(her)) MedicalApi.get().release(her);
        her.setAwaitingRescue(hire.plight().limp());
        if (hire.plight() == Plight.FINE && hire.waiting().isPresent()) keepWatch(server, hire, her);
    }

    /** Her watch, each second: over if her owner has come back for her; if the map has refreshed where she is, she goes home. */
    private static void keepWatch(MinecraftServer server, Hires.Hire hire, CompanionEntity her) {
        Hires.Watch watch = hire.waiting().orElseThrow();
        ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
        if (owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == her.level() && owner.distanceTo(her) <= FETCHED) {
            Hires.of(server).setWaiting(hire.companion(), Optional.empty());
            return;
        }
        if (!refreshed(server, Optional.of(GlobalPos.of(her.level().dimension(), her.blockPosition())), watch.epoch())) return;
        Hires.of(server).setWaiting(hire.companion(), Optional.empty());
        Travel.to(her, Travel.point(server, ArkQuery.Return.EXTRACTED));
    }

    /** Whether the map has refreshed at {@code at} since {@code epoch}: its region's epoch has moved on. Never for nowhere. */
    static boolean refreshed(MinecraftServer server, Optional<GlobalPos> at, long epoch) {
        return at.isPresent() && epoch(server, at.get()) != epoch;
    }

    /** The region's epoch at {@code at} (lib {@code RegionQuery}; 0 everywhere without apoc-raid). */
    public static long epoch(MinecraftServer server, GlobalPos at) {
        ServerLevel level = server.getLevel(at.dimension());
        return level == null ? 0 : RegionQuery.get().at(level, at.pos()).epoch();
    }

    /** Loads the chunk where {@code companion} was last seen a while, to find her; not again until that has passed. */
    private static void fetch(MinecraftServer server, UUID companion, Optional<GlobalPos> seen) {
        if (seen.isEmpty()) return;
        ServerLevel level = server.getLevel(seen.get().dimension());
        if (level == null) return;
        int now = server.getTickCount();
        Integer asked = ASKED.get(companion);
        if (asked != null && now - asked >= 0 && now - asked < FETCH) return;
        ASKED.put(companion, now);
        ChunkPos chunk = new ChunkPos(seen.get().pos());
        level.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
    }

    /**
     * {@code her}, counted dead or her rescue given up: everything she carries is left where she lies, in a corpse that is
     * {@code owner}'s (lib {@code CorpseQuery#leave}; without apoc-raid, or with corpses off, on the ground there), and
     * she is taken to the ark's infirmary. Herself there (rebuilt, from another world); null if the trip failed.
     */
    static @Nullable CompanionEntity bringAboard(CompanionEntity her, UUID owner) {
        MinecraftServer server = her.getServer();
        if (server == null) return null;
        if (her.bed() != null) her.getUpFromBed();
        if (her.isPassenger()) her.stopRiding();
        List<ItemStack> things = takeAll(her);
        if (CorpseQuery.get().leave(her, owner, things).isEmpty()) for (ItemStack s : things) her.spawnAtLocation(s);
        return Travel.to(her, Travel.point(server, ArkQuery.Return.CASUALTY));
    }

    /**
     * Everything {@code her} carries, taken off her: her hands and armour (not her apron's lining, part of her clothes),
     * then apoc-gear's four slots, the rig and backpack with what is in them. What may not be left (curse of vanishing)
     * goes.
     */
    static List<ItemStack> takeAll(CompanionEntity her) {
        List<ItemStack> out = new ArrayList<>();
        for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.BODY)) {
            ItemStack stack = her.getItemBySlot(slot);
            if (stack.isEmpty() || stack.is(ApocCompanion.SHOP_LINING.get())) continue;
            her.setItemSlot(slot, ItemStack.EMPTY);
            if (!EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) out.add(stack);
        }
        Gear gear = Gear.of(her);
        gear.flush();
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.take(slot);
            if (!stack.isEmpty()) out.add(stack);
        }
        return out;
    }

    // --- the integrated screen's two buttons

    /**
     * {@code owner} gives up rescuing {@code companion}, who waits to be rescued: she wakes in the infirmary at once (as soon
     * as she is found, if she is not loaded), everything she carried left in her corpse where she lay; no fee, but the same
     * rest; her affection for him drops ({@link Affection}).
     */
    public static SquadControl.Outcome giveUp(ServerPlayer owner, UUID companion) {
        Hires hires = Hires.of(owner.server);
        Hires.Hire hire = hires.of(companion).filter(h -> h.owner().equals(owner.getUUID())).orElse(null);
        if (hire == null) return SquadControl.Outcome.no(Component.translatable("apoc_companion.duty.not_yours"));
        Component name = name(owner.server, hire);
        if (hire.plight() != Plight.AWAITING) return SquadControl.Outcome.no(Component.translatable("apoc_companion.rescue.not_awaiting", name));
        leaveBehind(owner, companion, Whereabouts.find(owner.server, companion));
        return SquadControl.Outcome.done(Component.translatable("apoc_companion.rescue.gave_up", name));
    }

    /** Her things to be left where she is, and she to rest in the infirmary: now, or as soon as she is found. */
    private static void leaveBehind(ServerPlayer owner, UUID companion, @Nullable CompanionEntity her) {
        Hires hires = Hires.of(owner.server);
        Affection.gaveUp(companion, owner.getUUID());
        hires.admit(companion, true);
        look(owner.server, hires.of(companion).orElseThrow(), her);
    }

    /**
     * {@code owner} recalls {@code companion}, who stands in the danger zone ({@link #inDanger}), and has been told what it
     * costs (the lead, 2026-12-24): the same as giving her up. {@code her}, if she is loaded; else her chunk is loaded for it.
     */
    public static void abandon(ServerPlayer owner, UUID companion, @Nullable CompanionEntity her) {
        Hires.of(owner.server).setOnDuty(companion, false);
        Squads.recalled(owner.server, owner.getUUID(), companion);
        leaveBehind(owner, companion, her);
    }

    /** Whether {@code hire}'s companion is in the danger zone (lib {@code RegionQuery#risk}): {@code her}, or where she was last seen. */
    public static boolean inDanger(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        GlobalPos at = her != null ? GlobalPos.of(her.level().dimension(), her.blockPosition()) : hire.seen().orElse(null);
        ServerLevel level = at == null ? null : server.getLevel(at.dimension());
        return level != null && RegionQuery.get().risk(level, at.pos());
    }

    /** Whether {@code owner} is in the danger zone himself, alive. */
    public static boolean inDanger(ServerPlayer owner) {
        return owner.isAlive() && RegionQuery.get().risk(owner.serverLevel(), owner.blockPosition());
    }

    /**
     * {@code owner} pays the revival fee of {@code companion}, who counts as dead (lib {@code RevivalFee}, by his trust;
     * taken from his account as {@link #REVIVAL}): she wakes in the infirmary, heavily hurt, and rests before she may go on
     * duty again. Not without the money: nothing is taken, and he is told how much he is short.
     */
    public static SquadControl.Outcome pay(ServerPlayer owner, UUID companion) {
        Hires hires = Hires.of(owner.server);
        Hires.Hire hire = hires.of(companion).filter(h -> h.owner().equals(owner.getUUID())).orElse(null);
        if (hire == null) return SquadControl.Outcome.no(Component.translatable("apoc_companion.duty.not_yours"));
        Component name = name(owner.server, hire);
        if (hire.plight() != Plight.INFIRMARY) return SquadControl.Outcome.no(Component.translatable("apoc_companion.rescue.not_dead", name));
        long fee = fee(owner);
        if (fee > 0 && !Wallet.get().withdraw(owner.getUUID(), fee, REVIVAL)) {
            return SquadControl.Outcome.no(Component.translatable("apoc_companion.rescue.short", name, Math.max(1, fee - Wallet.get().balance(owner.getUUID()))));
        }
        hires.admit(companion, false);
        hires.setPlight(companion, Plight.RESTING, 0, hires.of(companion).orElseThrow().restUntil(), hire.aboard());
        look(owner.server, hires.of(companion).orElseThrow(), Whereabouts.find(owner.server, companion));
        return SquadControl.Outcome.done(Component.translatable("apoc_companion.rescue.paid", name, fee));
    }

    /** Her revival fee for {@code owner} now (lib {@code RevivalFee}: 0 without apoc-trade). */
    public static long fee(ServerPlayer owner) {
        return Math.max(0, RevivalFee.get().fee(owner));
    }

    /** How long {@code companion}'s rest has left, in seconds; 0 for none. */
    public static int restLeft(Hires.Hire hire) {
        if (hire.plight() != Plight.RESTING) return 0;
        return (int) Math.max(0, (hire.restUntil() - System.currentTimeMillis() + 999) / 1000);
    }

    /** {@code seconds} as a clock, minutes and seconds ({@code 29:05}); hours as minutes. */
    public static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static Component name(MinecraftServer server, Hires.Hire hire) {
        CompanionEntity her = Whereabouts.find(server, hire.companion());
        return her != null ? her.getName() : Who.name(hire);
    }
}
