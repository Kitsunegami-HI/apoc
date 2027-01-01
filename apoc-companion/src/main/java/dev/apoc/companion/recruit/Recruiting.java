package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Recruitment;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.reserve.Contract;
import dev.apoc.companion.reserve.Desk;
import dev.apoc.companion.reserve.Kit;
import dev.apoc.companion.shop.ShopGear;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ordnance.Ordnance;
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
 * Recruitment is scoped to a player and a character. The public representative (including
 * the trader) stays available for other players. Only a new hire receives the starter kit.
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
        HIRED, NOT_FOR_HIRE, HAS_ONE, FAR, SQUAD_FULL, POOR, REFUSED, NO_SPACE, NOT_TRUSTED;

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
        boolean desk = her.reserve() && her.candidate();
        long price = price(), balance = balance(player);
        boolean trades = Shopfront.get().present();
        Desk offers = desk ? Desk.of(player) : Desk.CLOSED;
        boolean ask = !desk && !her.keepsShop() && her.candidate();
        String greeting = ask ? Lines.key(her.persona().lines(), Lines.GREETING, false, 1 + her.getRandom().nextInt(Lines.GREETINGS))
                : "apoc_companion.recruit.greeting";
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RecruitMenu(id, inventory, her, price, balance, trades, ask, greeting, offers),
                her.getDisplayName()), buf -> {
                    buf.writeVarInt(her.getId());
                    buf.writeVarLong(price);
                    buf.writeVarLong(balance);
                    buf.writeBoolean(trades);
                    buf.writeBoolean(ask);
                    buf.writeUtf(greeting);
                    offers.write(buf);
                });
    }

    /** Who she is, as {@link Hires} notes her: her character's id path ({@link Hires#SENRYOU} for 千两). */
    public static String who(CompanionEntity her) {
        return her.character().getPath();
    }

    /** Why {@code player} cannot pay for {@code her} now, keeping shop, before anything is paid; null if he can. */
    public static @Nullable Outcome check(ServerPlayer player, CompanionEntity her) {
        if (her.reserve() || !her.keepsShop()) return Outcome.NOT_FOR_HIRE;
        Outcome no = common(player, her, who(her));
        if (no != null) return no;
        if (Wallet.get().balance(player.getUUID()) < price()) return Outcome.POOR;
        return null;
    }

    /** Why {@code player} cannot ask {@code her} along now, waiting aboard; null if he can. */
    public static @Nullable Outcome checkAsk(ServerPlayer player, CompanionEntity her) {
        if (her.reserve() || !her.candidate() || her.keepsShop()) return Outcome.NOT_FOR_HIRE;
        return common(player, her, who(her));
    }

    /** What every way of taking her on checks: she is up and nobody's; he has no one of her yet; he is near; his squad has room. */
    private static @Nullable Outcome common(ServerPlayer player, CompanionEntity her, String actor) {
        if (!her.isAlive() || her.downed() || her.getOwnerUUID() != null) return Outcome.NOT_FOR_HIRE;
        if (Hires.of(player.server).has(player.getUUID(), actor)) return Outcome.HAS_ONE;
        if (player.level() != her.level() || player.distanceToSqr(her) > NEAR * NEAR) return Outcome.FAR;
        if (SquadView.get().room(player) < 1) return Outcome.SQUAD_FULL;
        return null;
    }

    /**
     * {@code player} asks {@code her} along, as she waits aboard ({@link Recruitment#ASK}): if {@link #checkAsk} lets him and
     * nobody refuses ({@link PlayerActionEvent}), she joins him, glad of it.
     */
    public static Outcome enlist(ServerPlayer player, CompanionEntity her) {
        return recruit(player, her, false);
    }

    public static Outcome hire(ServerPlayer player, CompanionEntity her) {
        return recruit(player, her, true);
    }

    private static Outcome recruit(ServerPlayer player, CompanionEntity post, boolean paid) {
        Outcome no = paid ? check(player, post) : checkAsk(player, post);
        if (no != null) return no;
        PlayerActionEvent action = PlayerActionEvent.check(player, ACTION);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return Outcome.REFUSED;
        }
        no = paid ? check(player, post) : checkAsk(player, post);
        if (no != null) return no;
        return createFollower(player, post, paid ? price() : 0);
    }

    /** {@link #grant(ServerPlayer, CompanionEntity, boolean)}, with her kit. */
    public static Outcome grant(ServerPlayer player, CompanionEntity source) {
        return grant(player, source, false);
    }

    /**
     * Operator grant: bypass price and proximity, but never steal an owned entity or consume a public post.
     *
     * @param bare one who is nobody's joins him with what she has on her, no kit given
     */
    public static Outcome grant(ServerPlayer player, CompanionEntity source, boolean bare) {
        if (source instanceof dev.apoc.companion.rescue.Fallen || !source.isAlive() || source.getOwnerUUID() != null || source.downed()) return Outcome.NOT_FOR_HIRE;
        if (Hires.of(player.server).has(player.getUUID(), who(source))) return Outcome.HAS_ONE;
        if (source.candidate() || source.keepsShop()) return createFollower(player, source, 0);
        join(source, player.getUUID(), bare);
        return Outcome.HIRED;
    }

    /** Whether {@code player} may go on dealing at the desk {@code post} keeps. */
    public static boolean atDesk(ServerPlayer player, CompanionEntity post) {
        return post.isAlive() && !post.downed() && post.getOwnerUUID() == null && Candidates.atDesk(post) && player.level() == post.level()
                && player.distanceToSqr(post) < NEAR * NEAR;
    }

    private static @Nullable Outcome checkReserve(ServerPlayer player, CompanionEntity post, Specialty role, Desk desk, int choice, long fee) {
        if (!player.isAlive() || player.isSpectator() || !Candidates.atDesk(post) || !Reserves.available(role)) return Outcome.NOT_FOR_HIRE;
        if (desk.wanting(choice) > 0) return Outcome.NOT_TRUSTED;
        Outcome no = common(player, post, Reserves.id(role).getPath());
        if (no != null) return no;
        return balance(player) < fee ? Outcome.POOR : null;
    }

    /** {@code player} takes on what {@code choice} says of {@code desk}, for what it says ({@link Desk#choice}). */
    public static Outcome contract(ServerPlayer player, CompanionEntity post, Desk desk, int choice) {
        if (choice < 0 || choice >= desk.choices()) return Outcome.NOT_FOR_HIRE;
        Specialty role = Reserves.ROLES.get(desk.role(choice));
        long fee = desk.total(desk.role(choice), desk.kit(choice), desk.rank(choice));
        Outcome no = checkReserve(player, post, role, desk, choice, fee);
        if (no != null) return no;
        PlayerActionEvent action = PlayerActionEvent.check(player, ACTION);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return Outcome.REFUSED;
        }
        no = checkReserve(player, post, role, desk, choice, fee);
        return no != null ? no : createFollower(player, post, fee, Reserves.id(role),
                new Contract(desk.ranks().get(desk.rank(choice)).id(), desk.kits().get(desk.kit(choice)).id()));
    }

    private static Outcome createFollower(ServerPlayer player, CompanionEntity post, long fee) {
        return createFollower(player, post, fee, post.character(), null);
    }

    private static Outcome createFollower(ServerPlayer player, CompanionEntity post, long fee, ResourceLocation actor, @Nullable Contract contract) {
        CompanionEntity her = ApocCompanion.COMPANION.get().create(player.serverLevel());
        if (her == null || !Arrival.place(player, her)) return Outcome.NO_SPACE;
        her.setCharacter(actor);
        if (!her.reserve()) her.setCustomName(post.getCustomName());
        UUID owner = player.getUUID();
        Hires hires = Hires.of(player.server);
        Kit issued = contract == null ? null : Kit.LOADER.get(contract.kit()).orElse(null);
        if (issued != null) {
            prepare(her, owner, true);
            issued.issue(her);
            // Before she is in the world: what she was born to goes by it.
            hires.sign(her.getUUID(), contract);
        } else {
            her.setItemSlot(EquipmentSlot.MAINHAND, ShopGear.gun());
            Firearm gun = her.firearm();
            if (gun != null) gun.load(her);
            prepare(her, owner, false);
        }
        if (!player.serverLevel().addFreshEntity(her)) {
            hires.forget(her.getUUID());
            return Outcome.REFUSED;
        }
        // Never charge for a rejected spawn. A failed payment discards the kit without drops.
        if (hires.has(owner, who(her))) {
            hires.forget(her.getUUID());
            her.discard();
            return Outcome.HAS_ONE;
        }
        if (fee > 0 && !Wallet.get().withdraw(owner, fee, ACTION)) {
            hires.forget(her.getUUID());
            her.discard();
            return Outcome.POOR;
        }
        Roster.markNew(her);
        hires.note(her.getUUID(), owner, who(her));
        if (her.reserve()) her.act("act_salute", 26);
        else if (Persona.AKARI.equals(her.character()) || Persona.HARU.equals(her.character()) || Persona.YUI.equals(her.character())) her.act("act_thanks", 44);
        else her.act(post.keepsShop() ? "act_greedy" : "act_greet", post.keepsShop() ? 35 : 30);
        her.say(Lines.RECRUITED);
        LOG.info("{} recruited {} ({}) for {}", player.getGameProfile().getName(), who(her), her.getUUID(), fee);
        return Outcome.HIRED;
    }

    /**
     * {@code her} is {@code owner}'s from now on (paid for, asked along, or by an operator's command): out of her shop and
     * its mark, or no longer waiting aboard; into her field clothes, her apron's lining off, her kit on her, and noted as
     * taken on, as who she is.
     */
    public static void join(CompanionEntity her, UUID owner) {
        join(her, owner, false);
    }

    private static void join(CompanionEntity her, UUID owner, boolean bare) {
        prepare(her, owner, bare);
        MinecraftServer server = her.getServer();
        if (server != null) {
            Roster.markNew(her);
            Hires.of(server).note(her.getUUID(), owner, who(her));
        }
    }

    private static void prepare(CompanionEntity her, UUID owner, boolean bare) {
        if (her.reserve()) her.setCustomName(Reserves.name(who(her), her.getUUID()));
        her.setOwnerUUID(owner);
        her.leaveShop();
        her.setCandidate(false);
        her.setOutfit(Outfit.FIELD);
        if (her.getItemBySlot(EquipmentSlot.CHEST).is(ApocCompanion.SHOP_LINING.get())) her.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        her.getNavigation().stop();
        if (!bare) kit(her);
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
        if (Persona.AKARI.equals(her.character())) {
            kit.add(new ItemStack(Ordnance.C2_CHARGE.get()));
            kit.add(new ItemStack(Ordnance.M57_DETONATOR.get()));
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
        return told(outcome, player, price());
    }

    static Component told(Outcome outcome, ServerPlayer player, long quoted) {
        return switch (outcome) {
            case POOR -> Component.translatable(outcome.key(), Math.max(0, quoted - balance(player)));
            default -> Component.translatable(outcome.key());
        };
    }
}
