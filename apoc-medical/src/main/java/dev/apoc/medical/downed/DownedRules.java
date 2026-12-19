package dev.apoc.medical.downed;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * What a downed player may do: apoc-medical's call alone, everything refused but the whitelist (design doc, medical:
 * what a downed player can do). Other mods never check for downed; they only make their actions cancellable.
 *
 * <ul>
 *   <li>Right-clicking a block: the held item's use goes ahead if it is in {@code #apoc:usable_while_downed}; the
 *       block's own use if it is in {@code #apoc:interactable_while_downed} and the hand is empty or holds a
 *       whitelisted item (a block also acts on what is in the hand); otherwise the click is cancelled.</li>
 *   <li>Using an item (right-click in the air, or starting to eat, draw, block): only items in
 *       {@code #apoc:usable_while_downed}.</li>
 *   <li>Right-clicking an entity: only entity types in {@code #apoc:interactable_while_downed}.</li>
 *   <li>Attacking (melee), hitting or breaking a block, placing a block, swapping hands: never.</li>
 *   <li>Containers: shut as they open (and when the player goes down).</li>
 *   <li>Mounts: got off when going down, and no mounting while down (a mount the rider steers, such as a dragon or a
 *       broom, would carry them about); but for those in {@code #apoc:carries_downed}, on which they do not crawl, and a
 *       player's shoulder ({@link Carry}).</li>
 *   <li>Dropping items: allowed.</li>
 *   <li>A mod's own action ({@link PlayerActionEvent}): only ids in the {@link DownedActions} data.</li>
 * </ul>
 *
 * apoc-medical's own medical items are in {@code #apoc:usable_while_downed} by default, through
 * {@code #apoc_medical:medical_supplies}; a pack adds its weapons (a one-handed pistol, say) to the same tag. Firing a
 * third-party gun goes through that mod's own fire event, hooked in {@code compat/} after the audits (#8, #11).
 *
 * The vanilla interactions are refused on both sides (clients know the downed mark and the tags), so a client does not
 * play an animation the server then refuses; the server's answer is the one that counts. Highest priority, so nobody
 * acts on what is refused.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class DownedRules {
    private DownedRules() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (Downed.out(event.getEntity())) {
            event.setCanceled(true);
            return;
        }
        if (!Downed.is(event.getEntity())) return;
        boolean block = event.getLevel().getBlockState(event.getPos()).is(ApocTags.Blocks.INTERACTABLE_WHILE_DOWNED);
        boolean item = event.getItemStack().is(ApocTags.Items.USABLE_WHILE_DOWNED);
        // A whitelisted block still works on whatever is in the hand (a bucket into a cauldron, a disc into a jukebox):
        // with an item off the whitelist in hand, it is refused too. Empty-handed it is let through.
        if (!item && (!block || !event.getItemStack().isEmpty())) {
            event.setCanceled(true);
            return;
        }
        if (!block) event.setUseBlock(TriState.FALSE);
        if (!item) event.setUseItem(TriState.FALSE);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void rightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (Downed.out(player) || Downed.is(player) && !event.getItemStack().is(ApocTags.Items.USABLE_WHILE_DOWNED)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void startUsing(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player && (Downed.out(player)
                || Downed.is(player) && !event.getItem().is(ApocTags.Items.USABLE_WHILE_DOWNED))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void interactEntity(PlayerInteractEvent.EntityInteract event) {
        if (refusesEntity(event.getEntity(), event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void interactEntityAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (refusesEntity(event.getEntity(), event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void attack(AttackEntityEvent event) {
        if (blocked(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void hitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (blocked(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void breakBlock(BlockEvent.BreakEvent event) {
        if (blocked(event.getPlayer())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player && blocked(player)) event.setCanceled(true);
    }

    /** Swapping hands: never while downed or out cold. The client holds the key back as well. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void swapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof Player player && blocked(player)) event.setCanceled(true);
    }

    /**
     * No containers while downed or out cold. Opening one cannot be cancelled, so one that opens anyway (a whitelisted
     * block, a mod's own screen) is shut at once. The player's own inventory is not a container here.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void openContainer(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && blocked(player) && player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
    }

    /**
     * The crawl or flat lie, on both sides and for every player a client can see, before the player's tick picks their
     * pose: forced while downed, out cold, or unable to stand, let go once up or dead.
     */
    @SubscribeEvent
    static void holdCrawl(PlayerTickEvent.Pre event) {
        Downed.pose(event.getEntity());
    }

    /**
     * After the player's tick, on both sides: the pose forced again (another mod's own crawl, such as TaCZ's, lets go
     * of a forced pose when it stops), no sprinting, and, for the downed/fainted, off any mount that does not carry them.
     */
    @SubscribeEvent
    static void afterTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!player.isAlive()) return;
        Downed.pose(player);
        if ((Downed.crawls(player) || Downed.out(player)) && player.isSprinting()) player.setSprinting(false);
        if (player.isPassenger() && blocked(player) && !Downed.carried(player) && !dev.apoc.medical.drug.Lying.is(player)) player.stopRiding();
    }

    @SubscribeEvent
    static void flatSize(EntityEvent.Size event) {
        if (event.getPose() == Pose.SLEEPING && event.getEntity() instanceof Player player && Downed.liesFlat(player)) {
            event.setNewSize(Downed.FLAT_SIZE);
        }
    }

    /**
     * No mounting while downed or out cold, on either side, but what carries the downed, a player's shoulder (carried,
     * {@link Carry}), and a surgery bed's seat (laid on it by whoever carried them). Getting off is always allowed.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void mount(EntityMountEvent event) {
        if (event.isMounting() && event.getEntityMounting() instanceof Player player && blocked(player) && !(event.getEntityBeingMounted() instanceof Player)
                && !(event.getEntityBeingMounted() instanceof dev.apoc.medical.drug.SurgeryBedSeat)
                && !event.getEntityBeingMounted().getType().is(ApocTags.Entities.CARRIES_DOWNED)) event.setCanceled(true);
    }

    /** A final death lets go of any forced pose before vanilla lays the player down to die. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) Downed.pose(player);
    }

    /** Server side only: clients do not have the action whitelist, so a client-side post is left to the server. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void action(PlayerActionEvent event) {
        if (event.player() instanceof ServerPlayer player && (Downed.out(player) || Downed.is(player) && !DownedActions.allowed(event.action()))) {
            event.deny(Component.translatable("apoc_medical.downed.refused"));
        }
    }

    private static boolean blocked(Player player) {
        return Downed.is(player) || Downed.out(player);
    }

    private static boolean refusesEntity(Player player, Entity target) {
        return Downed.out(player) || Downed.is(player) && !target.getType().is(ApocTags.Entities.INTERACTABLE_WHILE_DOWNED);
    }
}
