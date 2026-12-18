package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.Wallet;
import dev.apoc.mobs.bandit.gun.Firearm;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.slf4j.Logger;

/**
 * Taking 千两 on (design doc: the trader, and companions; the lead, 2026-12-18): a player at her stall pays her price
 * ({@code [recruit] price} of the server config, 30,000 by default) and she joins him. The server checks, in order: she keeps shop and is
 * nobody's; no one else has taken her on ({@link Hires}: she is one of a kind); he is near her; his squad has a place for
 * her (raid's cap counts players and their companions); he can pay. Then the lib's {@link PlayerActionEvent} (others may
 * refuse it), and the wallet. Refused, nothing is taken and he is told why.
 *
 * <p>Taken on ({@link #join}), she is his: she leaves her shop (and the stall's mark, so it leaves her when it moves),
 * changes into her field clothes, takes her apron's lining off, keeps the gun in her hands as it is, and carries a small
 * kit in a daypack: two magazines' worth of rounds for that gun and the basic medicine she kept shop with. From then on
 * the stall's marker brings no other 千两 ({@link #onJoin}).
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Recruiting {
    private static final Logger LOG = LogUtils.getLogger();
    /** The action posted before she is paid, and the reason her price is taken for. */
    public static final ResourceLocation ACTION = ApocCompanion.id("recruit");
    /** How near her a player must be to take her on (blocks); her screen closes further off. */
    public static final double NEAR = 8;
    /** Magazines' worth of rounds for her gun in her kit. */
    static final int KIT_MAGAZINES = 2;

    /** How it went: a translation key under {@code apoc_companion.recruit.}; {@link #HIRED} alone went through. */
    public enum Outcome {
        HIRED, NOT_FOR_HIRE, TAKEN, FAR, SQUAD_FULL, POOR, REFUSED;

        public String key() {
            return "apoc_companion.recruit." + name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean ok() {
            return this == HIRED;
        }

        static Outcome byOrdinal(int i) {
            return i >= 0 && i < values().length ? values()[i] : NOT_FOR_HIRE;
        }
    }

    private Recruiting() {}

    /** Her price now. */
    public static long price() {
        return dev.apoc.companion.squad.SquadConfig.recruitPrice();
    }

    /** What {@code player} has to pay with. */
    public static long balance(ServerPlayer player) {
        return Wallet.get().balance(player.getUUID());
    }

    /** Opens her screen for {@code player}: her greeting, her price and his balance, her shop if there is one. */
    public static void open(ServerPlayer player, CompanionEntity her) {
        long price = price(), balance = balance(player);
        boolean trades = Shopfront.get().present();
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RecruitMenu(id, inventory, her, price, balance, trades), her.getDisplayName()),
                buf -> {
                    buf.writeVarInt(her.getId());
                    buf.writeVarLong(price);
                    buf.writeVarLong(balance);
                    buf.writeBoolean(trades);
                });
    }

    /** Why {@code player} cannot take {@code her} on now, before anything is paid; null if he can. */
    public static @Nullable Outcome check(ServerPlayer player, CompanionEntity her) {
        if (!her.isAlive() || her.downed() || !her.keepsShop() || her.getOwnerUUID() != null) return Outcome.NOT_FOR_HIRE;
        if (Hires.of(player.server).taken(Hires.SENRYOU)) return Outcome.TAKEN;
        if (player.level() != her.level() || player.distanceToSqr(her) > NEAR * NEAR) return Outcome.FAR;
        if (SquadView.get().room(player) < 1) return Outcome.SQUAD_FULL;
        if (Wallet.get().balance(player.getUUID()) < price()) return Outcome.POOR;
        return null;
    }

    /** {@code player} takes {@code her} on for her price, if {@link #check} lets him, nobody refuses, and the wallet pays. */
    public static Outcome hire(ServerPlayer player, CompanionEntity her) {
        Outcome no = check(player, her);
        if (no != null) return no;
        PlayerActionEvent action = PlayerActionEvent.check(player, ACTION);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return Outcome.REFUSED;
        }
        long price = price();
        if (price > 0 && !Wallet.get().withdraw(player.getUUID(), price, ACTION)) return Outcome.POOR;
        join(her, player.getUUID());
        her.say(dev.apoc.companion.Lines.RECRUITED);
        LOG.info("{} took on {} ({}) for {}", player.getGameProfile().getName(), her.getDisplayName().getString(), her.getUUID(), price);
        return Outcome.HIRED;
    }

    /**
     * {@code her} is {@code owner}'s from now on (paid for, or by an operator's command): out of her shop and its mark,
     * into her field clothes, her apron's lining off, her kit on her, and noted as taken on.
     */
    public static void join(CompanionEntity her, UUID owner) {
        her.setOwnerUUID(owner);
        her.leaveShop();
        her.setOutfit(Outfit.FIELD);
        if (her.getItemBySlot(EquipmentSlot.CHEST).is(ApocCompanion.SHOP_LINING.get())) her.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        her.getNavigation().stop();
        kit(her);
        MinecraftServer server = her.getServer();
        if (server != null) Hires.of(server).note(her.getUUID(), owner, Hires.SENRYOU);
    }

    /**
     * Her kit: {@link #KIT_MAGAZINES} magazines' worth of rounds for the gun in her hand (none without one) and the basic
     * medicine she kept shop with, in a daypack (apoc-gear's smallest backpack) if she wears none yet; else in what she
     * carries, as far as it goes.
     */
    static void kit(CompanionEntity her) {
        List<ItemStack> kit = new ArrayList<>();
        Firearm gun = her.firearm();
        if (gun != null) {
            try {
                kit.addAll(gun.ammo(her, KIT_MAGAZINES * gun.magazineRounds(her)));
            } catch (LinkageError e) {
                dev.apoc.mobs.bandit.gun.Firearms.unlinked(e);
            }
        }
        kit.addAll(ShopGear.supplies());
        Gear gear = Gear.of(her);
        if (gear.get(GearSlot.BACKPACK).isEmpty()) gear.set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        for (ItemStack stack : kit) {
            ItemStack left = Carried.put(her, stack);
            if (!left.isEmpty()) LOG.info("No room on {} for {} of her kit", her.getUUID(), left);
        }
    }

    /** {@code player}'s answer, told as {@code key} with its arguments. */
    public static Component told(Outcome outcome, ServerPlayer player) {
        return switch (outcome) {
            case POOR -> Component.translatable(outcome.key(), price() - balance(player));
            default -> Component.translatable(outcome.key());
        };
    }

    /**
     * Once someone has taken 千两 on, the stall's marker ({@code open_shop}) brings no other: one about to open shop where it
     * put her does not come into the world, whether just put there or read from a chunk before her first tick.
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof CompanionEntity her) || !her.opensShopHere()) return;
        MinecraftServer server = event.getLevel().getServer();
        if (server != null && Hires.of(server).taken(Hires.SENRYOU)) event.setCanceled(true);
    }
}
