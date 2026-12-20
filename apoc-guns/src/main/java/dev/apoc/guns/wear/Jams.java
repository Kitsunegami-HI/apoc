package dev.apoc.guns.wear;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Guns that jam ({@link ApocGuns#JAMMED}): a player's, or a hired companion's ({@link Wears#wornBy}), does not fire until it
 * has been cleared, which takes a moment, and the round that was in the way comes out. Nor does one that is worn out. A
 * player clears his with a key; a companion's clearing is hers to time ({@link #clear(LivingEntity, ItemStack, IItemHandler)}).
 */
public final class Jams {
    /** The player wants the gun in their hand cleared. */
    public record Payload() implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocGuns.id("clear_jam"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.unit(new Payload());

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    public static final ResourceLocation ACTION = ApocGuns.id("clear_jam");
    /** How long it takes, in ticks. */
    public static final int CLEARING = 30;

    /** A gun being cleared, and when that is done, by its holder's own ticks. */
    private record Clearing(ItemStack gun, int done) {}

    private static final Map<ServerPlayer, Clearing> CLEARED = new WeakHashMap<>();

    private Jams() {}

    public static boolean jammed(ItemStack gun) {
        return gun.has(ApocGuns.JAMMED);
    }

    /** {@code gun} jams, if there is anything in it to jam. */
    public static void jam(ItemStack gun) {
        if (Loads.holdsRounds(gun)) gun.set(ApocGuns.JAMMED, Unit.INSTANCE);
    }

    /** Whether {@code gun} does not fire for {@code shooter}. */
    public static boolean stuck(ItemStack gun, LivingEntity shooter) {
        return Wears.wornBy(shooter) && (jammed(gun) || Wears.of(gun).left() <= 0);
    }

    static void listen() {
        Tacz.listen(EventPriority.NORMAL, GunShootEvent.class, event -> {
            if (stuck(event.getGunItemStack(), event.getShooter())) event.setCanceled(true);
        });
        // The rest of a burst.
        Tacz.listen(EventPriority.HIGHEST, GunFireEvent.class, event -> {
            if (stuck(event.getGunItemStack(), event.getShooter())) event.setCanceled(true);
        });
        Tacz.listen(EventPriority.NORMAL, PlayerTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) tick(player);
        });
    }

    /** {@code player} sets about clearing the gun in their hand. */
    public static void clear(ServerPlayer player) {
        ItemStack gun = player.getMainHandItem();
        Clearing already = CLEARED.get(player);
        if (!jammed(gun) || already != null && already.gun == gun || !PlayerActionEvent.allowed(player, ACTION)) return;
        CLEARED.put(player, new Clearing(gun, player.tickCount + CLEARING));
        player.level().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
    }

    /** A tick of {@code player}'s. */
    public static void tick(ServerPlayer player) {
        Clearing clearing = CLEARED.get(player);
        if (clearing == null) return;
        boolean held = player.getMainHandItem() == clearing.gun && !IGunOperator.fromLivingEntity(player).getDataHolder().reloadStateType.isReloading();
        if (held && player.tickCount < clearing.done) return;
        CLEARED.remove(player);
        if (!held) return;
        clearing.gun.remove(ApocGuns.JAMMED);
        Loads.eject(player, clearing.gun);
        player.level().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
    }

    /**
     * {@code by}, not a player (a companion), has cleared {@code gun}, as a player's clearing ends (lib 1.35.0
     * {@code GunWear#clearJam}; she took {@link #CLEARING} over it first): it fires again, and the round that was in the
     * way comes out, into {@code into} (what she carries) where it fits, the rest at her feet. Whether it was jammed.
     */
    public static boolean clear(LivingEntity by, ItemStack gun, IItemHandler into) {
        if (!jammed(gun) || by.level().isClientSide()) return false;
        gun.remove(ApocGuns.JAMMED);
        Loads.eject(by, gun, round -> {
            ItemStack rest = ItemHandlerHelper.insertItemStacked(into, round, false);
            if (!rest.isEmpty()) by.spawnAtLocation(rest);
        });
        by.level().playSound(null, by.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(), by.getSoundSource(), 0.8F, 1.4F);
        return true;
    }
}
