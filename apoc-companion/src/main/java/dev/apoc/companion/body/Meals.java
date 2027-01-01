package dev.apoc.companion.body;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.speech.Speech;
import dev.apoc.companion.brain.Aiming;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.squad.Downtime;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.companion.squad.Squads;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

/** Server-owned appetite. The prop is a visual copy; a ration stays in its real slot until the last bite. */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Meals {
    public static final TagKey<Item> RATIONS = TagKey.create(Registries.ITEM, ApocCompanion.id("rations"));
    public static final int PERIOD = 500, HUNGRY = 40, DURATION = 44;
    private static final int OFF_HAND = -1, NONE = -2;
    private final CompanionEntity her;
    private int clock, chewing, slot = NONE;
    private long retry, lastMeal = -10000, lastInvitation = Long.MIN_VALUE;
    private @Nullable Downtime.Place seated, startedAt;
    private boolean settled, missing;

    public Meals(CompanionEntity her) { this.her = her; }

    public int clock() { return clock; }

    public void restore(int ticks) {
        clock = Math.clamp(ticks, 0, PERIOD - 1);
        interrupt();
    }

    public void atRest(@Nullable Downtime.Place place) {
        seated = place;
        settled = true;
    }

    public void interrupt() {
        clear(false);
    }

    private void clear(boolean relaxed) {
        if (!her.meal().isEmpty()) her.showMeal(ItemStack.EMPTY);
        chewing = 0;
        slot = NONE;
        seated = startedAt = null;
        settled = false;
        her.setRelaxed(relaxed);
    }

    public static int points(ItemStack food) {
        if (!food.is(RATIONS)) return 0;
        var properties = food.get(DataComponents.FOOD);
        if (properties == null || !properties.effects().isEmpty() || properties.usingConvertsTo().isPresent()) return 0;
        return Math.clamp(properties.nutrition(), 0, 20) * 5;
    }

    /** Explicit hand-off only, to the companion the player is actually pointing at. */
    public static void offer(ServerPlayer player, CompanionEntity her) {
        if (her.reserve()) return;
        if (!player.getUUID().equals(her.getOwnerUUID()) || !Duty.free(her) || player.distanceToSqr(her) > 16
                || !player.hasLineOfSight(her)) {
            player.displayClientMessage(Component.translatable("apoc_companion.downtime.near"), true);
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (points(held) == 0) {
            player.displayClientMessage(Component.translatable("apoc_companion.downtime.food"), true);
            return;
        }
        ItemStack one = held.copyWithCount(1);
        if (!Carried.put(her, one.copy()).isEmpty()) {
            if (!her.getOffhandItem().isEmpty()) {
                player.displayClientMessage(Component.translatable("apoc_companion.downtime.full"), true);
                return;
            }
            her.setItemInHand(InteractionHand.OFF_HAND, one);
        }
        if (!player.getAbilities().instabuild) held.shrink(1);
        Carried.flush(her);
        her.meals().retry = 0;
        if (her.satiety() <= HUNGRY || her.meals().missing && her.satiety() < 100)
            her.rapport().record(player, Bond.Event.FOOD);
        if (her.meals().missing) {
            her.meals().missing = false;
            her.meals().lastInvitation = Long.MIN_VALUE;
        }
        player.displayClientMessage(Component.translatable("apoc_companion.downtime.given", her.getDisplayName(), one.getHoverName()), true);
    }

    @SubscribeEvent
    static void ate(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()) return;
        ItemStack eaten = event.getItem();
        if (eaten.has(DataComponents.FOOD) && eaten.getUseAnimation() == UseAnim.EAT)
            Squads.orders(p).downtime().invite(p, null, p.position(), true);
    }

    public void tick() {
        if (her.getOwnerUUID() == null || her.keepsShop() || !Duty.on(her) || !Duty.free(her) || !(her.getOwner() instanceof ServerPlayer owner)) {
            interrupt();
            return;
        }
        if (++clock >= PERIOD) {
            clock = 0;
            her.setSatiety(her.satiety() - 1);
        }
        long now = her.level().getGameTime();
        var brain = SquadBrains.of(her);
        Job job = her.body().job();
        var orders = Squads.orders(owner);
        // A reserved cushion already checks safety and owns rest. Do not erase the relaxed bit on the next tick.
        if (her.together().music().active() || her.together().sofa().active() || her.together().room().active()) {
            clear(orders.downtime().relaxed());
            return;
        }
        if (her.together().engaged() || brain == null || !brain.quietFor(her, now) || Aiming.aiming(owner) || her.isPassenger() || her.isInWater()
                || !owner.isAlive() || owner.isSpectator() || orders.standing(her.getUUID()).kind() != OrderKind.FOLLOW
                || orders.help(her.getUUID()) != null || orders.bed(her.getUUID()) != null || orders.supplies().going(her.getUUID())
                || job.kind() != Job.Kind.SOCIAL && job.kind() != Job.Kind.FORMATION) {
            interrupt();
            return;
        }
        var leisure = orders.downtime();
        boolean social = job.kind() == Job.Kind.SOCIAL;
        Downtime.Place table = leisure.place(owner, her.getUUID(), now);
        boolean invited = social && table != null && table == seated;
        boolean easy = leisure.relaxed() || social && table != null;
        if (!settled || her.stance() != Doing.Stance.SIT || social && !easy || table != null && !invited
                || her.getDeltaMovement().horizontalDistanceSqr() > .008) {
            clear(easy);
            return;
        }
        settled = false;
        seated = null;
        her.setRelaxed(easy);
        if (slot != NONE && table != startedAt) {
            interrupt();
            return;
        }
        if (invited && !table.table().ready(her.getUUID(), now)) return;
        if (slot == NONE) {
            if (invited && her.satiety() >= 100 && lastInvitation != table.invited()) {
                owner.displayClientMessage(Component.translatable("apoc_companion.downtime.satisfied", her.getDisplayName()), true);
                lastInvitation = table.invited();
            }
            if (now < retry || now - lastMeal < 200 || her.satiety() >= 100
                    || (invited ? lastInvitation == table.invited() : her.satiety() > HUNGRY)) return;
            slot = find();
            if (slot == NONE) {
                if (invited && lastInvitation != table.invited()) {
                    owner.displayClientMessage(Component.translatable("apoc_companion.downtime.empty", her.getDisplayName()), true);
                    lastInvitation = table.invited();
                    missing = true;
                }
                retry = now + 100;
                return;
            }
            startedAt = table;
            her.showMeal(current().copyWithCount(1));
        }
        ItemStack stack = current();
        int bonus = points(stack);
        if (bonus == 0 || !ItemStack.isSameItemSameComponents(stack, her.meal())) {
            interrupt();
            return;
        }
        if (++chewing < DURATION) return;
        if (slot == OFF_HAND) stack.shrink(1);
        else if (Carried.of(her).extractItem(slot, 1, false).isEmpty()) {
            interrupt();
            return;
        }
        Carried.flush(her);
        her.setSatiety(her.satiety() + bonus);
        boolean shared = invited && owner.distanceToSqr(her) <= 64 && her.hasLineOfSight(owner)
                && her.rapport().record(owner, Bond.Event.MEAL);
        if (!shared) her.enjoyedMeal();
        if (invited && !shared && !Speech.busy(her)
                && !orders.engagement().quiet())
            her.say(Lines.AFTER_MEAL);
        if (invited) lastInvitation = table.invited();
        missing = false;
        lastMeal = now;
        clear(easy);
        if (invited) owner.displayClientMessage(Component.translatable("apoc_companion.downtime.ate", her.getDisplayName(), her.satiety()), true);
    }

    private int find() {
        if (points(her.getOffhandItem()) > 0) return OFF_HAND;
        var bag = Carried.of(her);
        for (int i = 0; i < bag.getSlots(); i++) if (points(bag.getStackInSlot(i)) > 0) return i;
        return NONE;
    }

    private ItemStack current() {
        if (slot == OFF_HAND) return her.getOffhandItem();
        var bag = Carried.of(her);
        return slot >= 0 && slot < bag.getSlots() ? bag.getStackInSlot(slot) : ItemStack.EMPTY;
    }
}
