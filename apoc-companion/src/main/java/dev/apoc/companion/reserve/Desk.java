package dev.apoc.companion.reserve;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.companion.squad.SquadConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import dev.apoc.mobs.bandit.gun.Firearm;

/**
 * What the reserve's desk has for one player, as it was when they came to it: every kit for every trade, every rank, what
 * each asks, and how far the reserve trusts them. What is shown is what is paid: the server keeps the same one while the
 * screen is open.
 *
 * @param trust how far it trusts them, from 1 on
 * @param line  that in words, with what is wanting for the next level; empty without apoc-trade
 * @param off   the share taken off for it
 */
public record Desk(int trust, Optional<Component> line, double off, List<Kits> kits, List<Ranks> ranks) {
    /** A kit, for each of {@link Reserves#ROLES}. */
    public record Kits(ResourceLocation id, int trust, List<Offer> offers) {}

    /**
     * @param worth what its things cost in the shops, all together: nobody pays less
     * @param price what it is asked for, with somebody in it
     */
    public record Offer(long worth, long price, List<ItemStack> things) {}

    /** @param start the level she comes with in her trade; {@code most} the highest she comes to */
    public record Ranks(ResourceLocation id, int trust, long fee, int start, int most) {}

    public static final Desk CLOSED = new Desk(1, Optional.empty(), 0, List.of(), List.of());
    private static final int MOST = 64;

    public static Desk of(ServerPlayer player) {
        int trust = Shopfront.get().trust(player);
        List<Kits> kits = new ArrayList<>();
        // Somebody to hold the guns: what rounds one takes, it says of whoever has it in hand.
        CompanionEntity hand = ApocCompanion.COMPANION.get().create(player.serverLevel());
        for (ResourceLocation id : Kit.all()) {
            Kit kit = Kit.LOADER.get(id).orElseThrow();
            List<Offer> offers = new ArrayList<>();
            for (Specialty role : Reserves.ROLES) offers.add(offer(player, kit, role, hand));
            kits.add(new Kits(id, kit.trust(), offers));
        }
        List<Ranks> ranks = Rank.all().stream().map(id -> {
            Rank r = Rank.LOADER.get(id).orElseThrow();
            return new Ranks(id, r.trust(), r.fee(), r.skill().start(), r.skill().cap());
        }).toList();
        return new Desk(trust, Shopfront.get().trustLine(player), SquadConfig.reserveOff(trust), kits, ranks);
    }

    private static Offer offer(ServerPlayer player, Kit kit, Specialty role, CompanionEntity hand) {
        List<ItemStack> things = new ArrayList<>();
        ItemStack gun = kit.gun(player.registryAccess(), role);
        if (!gun.isEmpty()) things.add(gun);
        if (hand != null && !gun.isEmpty()) {
            hand.setItemSlot(EquipmentSlot.MAINHAND, gun.copy());
            Firearm worked = hand.firearm();
            if (worked != null) for (ItemStack rounds : kit.rounds(hand)) add(things, rounds);
        }
        for (ItemStack piece : kit.pieces(role)) add(things, piece);
        double worth = 0;
        for (ItemStack t : things) worth += Shopfront.get().retail(t);
        for (ItemStack t : kit.parts(role)) worth += Shopfront.get().retail(t);
        return worth > 0 ? new Offer((long) Math.ceil(worth), tens(worth * SquadConfig.reserveMarkup() + SquadConfig.reserveHand()), things)
                : new Offer(0, SquadConfig.reservePrice(), things);
    }

    /** More of the same goes with it, for the eye: the count may be past a stack's. */
    private static void add(List<ItemStack> things, ItemStack more) {
        for (ItemStack t : things) {
            if (ItemStack.isSameItemSameComponents(t, more)) {
                t.grow(more.getCount());
                return;
            }
        }
        things.add(more.copy());
    }

    private static long tens(double money) {
        return (long) Math.ceil(money / 10 - 1e-6) * 10;
    }

    /** What one of {@code role} in {@code kit} and of {@code rank} (by their places here) comes to: less for trust, never less than her things. */
    public long total(int role, int kit, int rank) {
        Offer o = kits.get(kit).offers.get(role);
        return Math.max(o.worth, tens((o.price + ranks.get(rank).fee) * (1 - off)));
    }

    /** Before what is taken off. */
    public long full(int role, int kit, int rank) {
        return kits.get(kit).offers.get(role).price + ranks.get(rank).fee;
    }

    /** How many choices there are; a choice is one number ({@link #choice}), as the menu's buttons are. */
    public int choices() {
        return Reserves.ROLES.size() * kits.size() * ranks.size();
    }

    public int choice(int role, int kit, int rank) {
        return role + Reserves.ROLES.size() * (kit + kits.size() * rank);
    }

    public int role(int choice) {
        return choice % Reserves.ROLES.size();
    }

    public int kit(int choice) {
        return choice / Reserves.ROLES.size() % kits.size();
    }

    public int rank(int choice) {
        return choice / Reserves.ROLES.size() / kits.size();
    }

    /** What they are not trusted enough for, of a choice. */
    public int wanting(int choice) {
        int needs = Math.max(kits.get(kit(choice)).trust, ranks.get(rank(choice)).trust);
        return needs > trust ? needs : 0;
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(trust);
        ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.encode(buf, line);
        buf.writeDouble(off);
        buf.writeVarInt(kits.size());
        for (Kits k : kits) {
            buf.writeResourceLocation(k.id);
            buf.writeVarInt(k.trust);
            for (Offer o : k.offers) {
                buf.writeVarLong(o.worth);
                buf.writeVarLong(o.price);
                buf.writeVarInt(o.things.size());
                for (ItemStack t : o.things) {
                    ItemStack.STREAM_CODEC.encode(buf, t.copyWithCount(1));
                    ByteBufCodecs.VAR_INT.encode(buf, t.getCount());
                }
            }
        }
        buf.writeVarInt(ranks.size());
        for (Ranks r : ranks) {
            buf.writeResourceLocation(r.id);
            buf.writeVarInt(r.trust);
            buf.writeVarLong(r.fee);
            buf.writeVarInt(r.start);
            buf.writeVarInt(r.most);
        }
    }

    public static Desk read(RegistryFriendlyByteBuf buf) {
        int trust = buf.readVarInt();
        Optional<Component> line = ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC.decode(buf);
        double off = buf.readDouble();
        List<Kits> kits = new ArrayList<>();
        for (int n = Math.min(MOST, buf.readVarInt()); n > 0; n--) {
            ResourceLocation id = buf.readResourceLocation();
            int needs = buf.readVarInt();
            List<Offer> offers = new ArrayList<>();
            for (int i = 0; i < Reserves.ROLES.size(); i++) {
                long worth = buf.readVarLong(), price = buf.readVarLong();
                List<ItemStack> things = new ArrayList<>();
                for (int t = Math.min(MOST, buf.readVarInt()); t > 0; t--) {
                    ItemStack one = ItemStack.STREAM_CODEC.decode(buf);
                    things.add(one.copyWithCount(ByteBufCodecs.VAR_INT.decode(buf)));
                }
                offers.add(new Offer(worth, price, things));
            }
            kits.add(new Kits(id, needs, offers));
        }
        List<Ranks> ranks = new ArrayList<>();
        for (int n = Math.min(MOST, buf.readVarInt()); n > 0; n--) ranks.add(new Ranks(buf.readResourceLocation(), buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt()));
        return new Desk(trust, line, off, kits, ranks);
    }
}
