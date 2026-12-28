package dev.apoc.ark.cabin;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.CabinLiftBlock;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The cabin lift's screen: going up to one's own cabin or one that may be visited, going back down, growing one's cabin,
 * the guest list, and who is in the cabin now. A lift works aboard only (the ark's dimensions): one put on the surface
 * would take loot home without an extraction. What the screen asks for is checked again here, with the player standing
 * at the lift, as at the ferry desk.
 */
public final class CabinLifts {
    private CabinLifts() {}

    /** The house key goes straight home (or back down). The three dots open the full controls. */
    public static void panel(ServerPlayer player, BlockPos lift, boolean menu) {
        if (!CabinLiftBlock.inside(player, lift)) {
            player.displayClientMessage(Component.translatable("apoc_ark.cabin.step_inside"), true);
        } else if (menu || !ArkConfig.rules().isArk(player.level().dimension())) {
            open(player, lift);
        } else {
            act(player, CabinPayloads.CabinAction.of(lift, !Cabins.inCabins(player.level()) ? CabinPayloads.Act.HOME
                    : BathDeck.lower(lift) ? CabinPayloads.Act.BATH : CabinPayloads.Act.BACK));
        }
    }

    /** {@code player} used the lift at {@code lift}: opens its screen on their client, if it has apoc-ark to show it. */
    public static void open(ServerPlayer player, BlockPos lift) {
        if (!ArkConfig.rules().isArk(player.level().dimension())) {
            player.displayClientMessage(Component.translatable("apoc_ark.cabin.aboard_only"), true);
            return;
        }
        send(player, lift, false);
    }

    private static void send(ServerPlayer player, BlockPos lift, boolean reply) {
        if (player.connection == null || !player.connection.hasChannel(CabinPayloads.CabinView.TYPE)) return;
        PacketDistributor.sendToPlayer(player, view(player, lift, reply));
    }

    /** How things stand for {@code player} at the lift {@code lift}; {@code reply}: in answer to their screen. */
    public static CabinPayloads.CabinView view(ServerPlayer player, BlockPos lift, boolean reply) {
        return view(player, lift, reply, false);
    }

    private static CabinPayloads.CabinView view(ServerPlayer player, BlockPos lift, boolean reply, boolean preview) {
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElse(null);
        ServerLevel level = Cabins.level(player.server);
        int tier = cabin == null ? 0 : cabin.tier().number();
        int entities = -1;
        long price = -1;
        List<CabinPayloads.Person> guests = List.of(), visitors = List.of();
        if (cabin != null) {
            if (level != null && cabin.plot().chunks().stream().allMatch(c -> level.areEntitiesLoaded(c.toLong()))) {
                entities = CabinRoom.counted(level, cabin.plot(), cabin.tier()).size();
            }
            price = cabin.tier().next().map(Cabins::price).orElse(-1L);
            guests = cabin.guests().entrySet().stream().limit(CabinPayloads.CabinView.MOST).map(e -> new CabinPayloads.Person(e.getKey(), e.getValue(), 0)).toList();
            visitors = Cabins.visitors(player.server, cabin).stream().limit(CabinPayloads.CabinView.MOST)
                    .map(p -> new CabinPayloads.Person(p.getUUID(), p.getGameProfile().getName(), 0)).toList();
        }
        List<CabinPayloads.Person> cabins = Cabins.visitable(player).stream().limit(CabinPayloads.CabinView.MOST)
                .map(c -> new CabinPayloads.Person(c.owner(), c.name(), c.tier().number())).toList();
        Optional<Wallet> wallet = Cabins.wallet();
        boolean atHome = cabin != null && Cabins.in(player, cabin);
        int chosen = 0, unlocked = 0;
        if (atHome) {
            for (CabinDesign design : CabinDesign.values()) {
                if (cabin.selected(design)) chosen |= design.bit();
                if (cabin.unlocked(design)) unlocked |= design.bit();
            }
        }
        return new CabinPayloads.CabinView(lift, Cabins.inCabins(player.level()), atHome, tier, entities, price, wallet.isPresent(),
                wallet.map(w -> w.balance(player.getUUID())).orElse(0L),
                cabin == null ? List.of() : cabin.tier().next().map(t -> CabinBill.quote(player, t).held()).orElse(List.of()),
                chosen, unlocked, atHome ? CabinDesign.carried(player) : 0,
                preview && atHome ? java.util.Arrays.stream(CabinLayout.values()).map(type -> type.preview(player, cabin)).toList() : List.of(),
                cabins, guests, visitors, reply);
    }

    /** Whether {@code player} stands at a cabin lift at {@code lift}, looked at only once it is known to be near them. */
    static boolean at(ServerPlayer player, BlockPos lift) {
        Level level = player.level();
        return ArkConfig.rules().isArk(level.dimension()) && player.blockPosition().closerThan(lift, 3.25) && level.isLoaded(lift)
                && CabinLiftBlock.inside(player, lift);
    }

    /**
     * What {@code player} pressed on the lift's screen. Refused, they are told why on their action bar; a trip done, their
     * screen closes by itself (they are somewhere else); otherwise it is brought up to date.
     *
     * @return why not, or empty when it was done
     */
    public static Optional<Component> act(ServerPlayer player, CabinPayloads.CabinAction action) {
        if (!at(player, action.lift())) {
            Component far = Component.translatable("apoc_ark.cabin.too_far");
            player.displayClientMessage(far, true);
            return Optional.of(far);
        }
        GlobalPos from = GlobalPos.of(player.level().dimension(), action.lift());
        CabinState.Cabin mine = CabinState.get(player.server).of(player.getUUID()).orElse(null);
        // A press of the grow button for a tier that is no longer the next one (the first press already grew it): only
        // how things stand now goes back.
        if (action.act() == CabinPayloads.Act.UPGRADE && (mine == null || mine.tier().next().map(t -> t.number() != action.tier()).orElse(true))) {
            send(player, action.lift(), true);
            return Optional.empty();
        }
        Optional<Component> refused = switch (action.act()) {
            case HOME -> Cabins.home(player, from);
            case VISIT -> Cabins.visit(player, action.who(), from);
            case BATH -> BathDeck.ride(player, action.lift());
            case BACK -> Cabins.back(player);
            case UPGRADE -> Cabins.upgrade(player, CabinTier.of(action.tier()).orElseThrow(), action.name());
            case ADD_GUEST -> Cabins.addGuest(player, action.name());
            case REMOVE_GUEST -> Cabins.removeGuest(player, action.who());
            case KICK -> Cabins.kick(player, action.who());
            case DECORATE -> CabinDesign.apply(player, action.name());
            case FURNISH, LEARN, PERMIT -> CabinLayout.order(player, action);
            case PREVIEW, REFRESH -> Optional.empty();
        };
        refused.ifPresent(why -> player.displayClientMessage(why, true));
        boolean went = refused.isEmpty() && (action.act() == CabinPayloads.Act.HOME || action.act() == CabinPayloads.Act.VISIT || action.act() == CabinPayloads.Act.BACK || action.act() == CabinPayloads.Act.BATH);
        BlockPos lift = action.lift();
        if (refused.isEmpty() && action.act() == CabinPayloads.Act.UPGRADE) {
            player.displayClientMessage(Component.translatable("apoc_ark.cabin.upgraded", mine.tier().number(), mine.tier().width(), mine.tier().width(),
                    mine.tier().height()), true);
            // A legacy address can disappear as the entrance moves out of the old wall.
            if (!player.level().getBlockState(lift).is(ArkBlocks.CABIN_LIFT.get()) && Cabins.inCabins(player.level())
                    && CabinPlot.at(lift).map(p -> p.equals(mine.plot())).orElse(false)) {
                lift = mine.plot().lift(mine.tier());
                player.teleportTo(lift.getX() + 0.5, lift.getY() + 1.0 / 16, lift.getZ() + 0.5);
            }
        }
        switch (action.act()) {
            case PREVIEW, FURNISH, LEARN, PERMIT -> {
                if (player.connection != null && player.connection.hasChannel(CabinPayloads.CabinView.TYPE)) {
                    PacketDistributor.sendToPlayer(player, view(player, lift, true, true));
                }
            }
            default -> { if (!went) send(player, lift, true); }
        }
        return refused;
    }
}
