package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Recruitment;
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
import org.slf4j.Logger;

/**
 * Taking a companion on, in the way her data says ({@link Recruitment}; design doc: companions, 入队). Asked ({@link #enlist};
 * the lead, 2026-12-20): one waiting aboard the ark ({@link Candidates}) joins the player who talks to her and asks, as the
 * checks below let him, with nothing to pay. Hired, as 千两:
 *
 * <p>Taking 千两 on (design doc: the trader, and companions; the lead, 2026-12-18): a player at her stall pays her price
 * ({@code [recruit] price} of the server config, 30,000 by default) and she joins him. The server checks, in order: she keeps shop and is
 * nobody's; he has no 千两 of his own yet ({@link Hires}: one each; the one he has counts whether she is well, waiting to be
 * rescued, in the infirmary or resting); he is near her; his squad has a place for her (raid's cap counts players and
 * their companions); he can pay. Then the lib's {@link PlayerActionEvent} (others may refuse it), and the wallet. Refused,
 * nothing is taken and he is told why.
 *
 * <p>Taken on ({@link #join}), she is his: she leaves her shop (and the stall's mark, so it leaves her when it moves),
 * changes into her field clothes, takes her apron's lining off, keeps the gun in her hands as it is, and carries a small
 * kit in a daypack: two magazines' worth of rounds for that gun and the basic medicine she kept shop with. The stall goes
 * on as ever (the lead, 2026-12-19: 千两屋照常刷新): wherever it moves it brings a 千两 keeping shop, for whoever has none.
 */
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
        HIRED, NOT_FOR_HIRE, HAS_ONE, FAR, SQUAD_FULL, POOR, REFUSED;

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

    /**
     * Opens her screen for {@code player}: keeping shop, her greeting, her price and his balance, her shop if there is one;
     * waiting to be asked ({@link CompanionEntity#candidate()}), one of her own greetings and the word to join.
     */
    public static void open(ServerPlayer player, CompanionEntity her) {
        long price = price(), balance = balance(player);
        boolean trades = Shopfront.get().present();
        boolean ask = !her.keepsShop() && her.candidate();
        String greeting = ask ? Lines.key(her.persona().lines(), Lines.GREETING, false, 1 + her.getRandom().nextInt(Lines.GREETINGS))
                : "apoc_companion.recruit.greeting";
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RecruitMenu(id, inventory, her, price, balance, trades, ask, greeting),
                her.getDisplayName()), buf -> {
                    buf.writeVarInt(her.getId());
                    buf.writeVarLong(price);
                    buf.writeVarLong(balance);
                    buf.writeBoolean(trades);
                    buf.writeBoolean(ask);
                    buf.writeUtf(greeting);
                });
    }

    /** Who she is, as {@link Hires} notes her: her character's id path ({@link Hires#SENRYOU} for 千两). */
    public static String who(CompanionEntity her) {
        return her.character().getPath();
    }

    /** Why {@code player} cannot pay for {@code her} now, keeping shop, before anything is paid; null if he can. */
    public static @Nullable Outcome check(ServerPlayer player, CompanionEntity her) {
        if (!her.keepsShop()) return Outcome.NOT_FOR_HIRE;
        Outcome no = common(player, her);
        if (no != null) return no;
        if (Wallet.get().balance(player.getUUID()) < price()) return Outcome.POOR;
        return null;
    }

    /** Why {@code player} cannot ask {@code her} along now, waiting aboard; null if he can. */
    public static @Nullable Outcome checkAsk(ServerPlayer player, CompanionEntity her) {
        if (!her.candidate() || her.keepsShop()) return Outcome.NOT_FOR_HIRE;
        return common(player, her);
    }

    /** What every way of taking her on checks: she is up and nobody's; he has no one of her yet; he is near; his squad has room. */
    private static @Nullable Outcome common(ServerPlayer player, CompanionEntity her) {
        if (!her.isAlive() || her.downed() || her.getOwnerUUID() != null) return Outcome.NOT_FOR_HIRE;
        if (Hires.of(player.server).has(player.getUUID(), who(her))) return Outcome.HAS_ONE;
        if (player.level() != her.level() || player.distanceToSqr(her) > NEAR * NEAR) return Outcome.FAR;
        if (SquadView.get().room(player) < 1) return Outcome.SQUAD_FULL;
        return null;
    }

    /**
     * {@code player} asks {@code her} along, as she waits aboard ({@link Recruitment#ASK}): if {@link #checkAsk} lets him and
     * nobody refuses ({@link PlayerActionEvent}), she joins him, glad of it.
     */
    public static Outcome enlist(ServerPlayer player, CompanionEntity her) {
        Outcome no = checkAsk(player, her);
        if (no != null) return no;
        PlayerActionEvent action = PlayerActionEvent.check(player, ACTION);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return Outcome.REFUSED;
        }
        join(her, player.getUUID());
        her.act("act_greet", 30);
        her.say(dev.apoc.companion.Lines.RECRUITED);
        LOG.info("{} asked {} ({}, {}) along", player.getGameProfile().getName(), her.getDisplayName().getString(), who(her), her.getUUID());
        return Outcome.HIRED;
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
        // The money in her hand: 见钱眼开 (coins in her eyes), then glad to be along.
        her.act("act_greedy", 35);
        her.say(dev.apoc.companion.Lines.RECRUITED);
        LOG.info("{} took on {} ({}) for {}", player.getGameProfile().getName(), her.getDisplayName().getString(), her.getUUID(), price);
        return Outcome.HIRED;
    }

    /**
     * {@code her} is {@code owner}'s from now on (paid for, asked along, or by an operator's command): out of her shop and
     * its mark, or no longer waiting aboard; into her field clothes, her apron's lining off, her kit on her, and noted as
     * taken on, as who she is.
     */
    public static void join(CompanionEntity her, UUID owner) {
        her.setOwnerUUID(owner);
        her.leaveShop();
        her.setCandidate(false);
        her.setOutfit(Outfit.FIELD);
        if (her.getItemBySlot(EquipmentSlot.CHEST).is(ApocCompanion.SHOP_LINING.get())) her.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        her.getNavigation().stop();
        kit(her);
        MinecraftServer server = her.getServer();
        if (server != null) Hires.of(server).note(her.getUUID(), owner, who(her));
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
}
