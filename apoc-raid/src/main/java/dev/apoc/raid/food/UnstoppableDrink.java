package dev.apoc.raid.food;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.raid.ApocRaid;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * True hand-lock drinking state for {@link RaidFoods#UNSTOPPABLE_WATER}: once a player takes the first sip, releasing
 * right-click does not stop it — the player keeps chugging for {@link #DURATION_TICKS} (18 seconds) while slowed and
 * locked out of swapping slots, attacking, tossing, or mod actions until the jug is drained (or they fall downed/die).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class UnstoppableDrink {
    public static final int DURATION_TICKS = 360;
    public static final float NOISE_LOUDNESS = 8.0f;
    public static final ResourceLocation ACTION = ApocRaid.id("unstoppable_drink");

    public record State(int ticksLeft, int slot) {
        public static final State IDLE = new State(0, -1);

        public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("ticks_left").forGetter(State::ticksLeft),
                Codec.INT.fieldOf("slot").forGetter(State::slot)
        ).apply(i, State::new));

        public boolean active() {
            return ticksLeft > 0 && slot >= 0 && slot < 9;
        }
    }

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    public static final Supplier<AttachmentType<State>> STATE = ATTACHMENTS.register("unstoppable_drink",
            () -> AttachmentType.builder(() -> State.IDLE).serialize(State.CODEC, State::active).build());

    private UnstoppableDrink() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static boolean isDrinking(Player player) {
        return player.hasData(STATE) && player.getData(STATE).active();
    }

    public static int ticksLeft(Player player) {
        return isDrinking(player) ? player.getData(STATE).ticksLeft() : 0;
    }

    /** Begins the forced chug if allowed; returns whether it started. */
    public static boolean start(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || isDrinking(player)) return false;
        if (!player.isAlive() || MedicalApi.get().isDowned(player)) return false;
        if (!PlayerActionEvent.allowed(player, ACTION)) return false;
        int slot = player.getInventory().selected;
        if (slot < 0 || slot >= 9) return false;
        if (!player.getInventory().getItem(slot).is(RaidFoods.UNSTOPPABLE_WATER.get())) return false;
        player.setData(STATE, new State(DURATION_TICKS, slot));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        if (player instanceof ServerPlayer server) {
            server.displayClientMessage(Component.translatable("apoc_raid.unstoppable_water.started"), true);
        }
        return true;
    }

    public static void clear(Player player) {
        if (player.hasData(STATE)) player.setData(STATE, State.IDLE);
        if (player.isUsingItem() && player.getUseItem().is(RaidFoods.UNSTOPPABLE_WATER.get())) {
            player.stopUsingItem();
        }
    }

    /** Advances the forced drinking state by one tick; exposed so GameTests can step it deterministically. */
    public static void step(Player player) {
        if (!isDrinking(player)) return;
        State state = player.getData(STATE);
        ItemStack jug = player.getInventory().getItem(state.slot());
        if (!player.isAlive() || MedicalApi.get().isDowned(player) || !jug.is(RaidFoods.UNSTOPPABLE_WATER.get())) {
            clear(player);
            return;
        }
        if (player.getInventory().selected != state.slot()) {
            player.getInventory().selected = state.slot();
            if (player instanceof ServerPlayer server) {
                server.connection.send(new ClientboundSetCarriedItemPacket(state.slot()));
            }
        }
        if (!player.isUsingItem()) {
            player.startUsingItem(InteractionHand.MAIN_HAND);
        }
        int next = state.ticksLeft() - 1;
        if (player.level() instanceof ServerLevel level) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 1, false, false, false));
            if (next % 10 == 0) {
                float pitch = 0.9f + level.random.nextFloat() * 0.2f;
                level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.7f, pitch);
            }
            if (next % 40 == 0) {
                NoiseEvent.post(level, player.position(), NOISE_LOUDNESS, ACTION, player);
            }
            if (next > 0 && next % 20 == 0 && player instanceof ServerPlayer server) {
                server.displayClientMessage(Component.translatable("apoc_raid.unstoppable_water.drinking", (next + 19) / 20), true);
            }
        }
        if (next <= 0) {
            finish(player, state.slot());
        } else {
            player.setData(STATE, new State(next, state.slot()));
        }
    }

    private static void finish(Player player, int slot) {
        player.setData(STATE, State.IDLE);
        player.stopUsingItem();
        if (!player.getAbilities().instabuild) {
            ItemStack jug = player.getInventory().getItem(slot);
            if (jug.is(RaidFoods.UNSTOPPABLE_WATER.get())) jug.shrink(1);
        }
        player.getFoodData().eat(20, 1.0f);
        if (player.level() instanceof ServerLevel level) {
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 300, 0));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 300, 0));
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.9f, 0.9f);
            if (player instanceof ServerPlayer server) {
                server.displayClientMessage(Component.translatable("apoc_raid.unstoppable_water.finished"), true);
            }
        }
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Pre event) {
        step(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onAction(PlayerActionEvent event) {
        if (isDrinking(event.player())) {
            event.deny(Component.translatable("apoc_raid.unstoppable_water.busy"));
        }
    }

    @SubscribeEvent
    static void onStopUse(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() instanceof Player player && isDrinking(player)
                && event.getItem().is(RaidFoods.UNSTOPPABLE_WATER.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isDrinking(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (isDrinking(event.getEntity()) && !event.getItemStack().is(RaidFoods.UNSTOPPABLE_WATER.get())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (isDrinking(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (isDrinking(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onAttack(AttackEntityEvent event) {
        if (isDrinking(event.getEntity())) event.setCanceled(true);
    }

    /**
     * Nothing is thrown away mid-chug. The jug goes back into the slot it is drunk from (in any other slot the chug
     * would end with the jug still full); anything else goes back into the inventory, and what does not fit falls as
     * usual (a cancelled toss is gone for good).
     */
    @SubscribeEvent
    static void onToss(ItemTossEvent event) {
        Player player = event.getPlayer();
        if (!isDrinking(player)) return;
        ItemStack dropped = event.getEntity().getItem();
        Inventory inventory = player.getInventory();
        int slot = player.getData(STATE).slot();
        if (dropped.is(RaidFoods.UNSTOPPABLE_WATER.get()) && inventory.getItem(slot).isEmpty()) {
            inventory.setItem(slot, dropped.copy());
            event.setCanceled(true);
        } else if (inventory.add(dropped)) {
            event.setCanceled(true);
        }
    }
}
