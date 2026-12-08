package dev.apoc.trade.wallet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every player's account, by UUID, kept with the world ({@code data/apoc_trade_accounts.dat} beside the overworld). Only
 * apoc-trade writes it (design: data ownership); nothing here is tied to the player entity, so death takes nothing.
 *
 * <p>An account has a settled balance and a mailbox. What is paid into or out of the account of a player who is offline
 * waits in the mailbox, oldest first, and is settled into the balance when they next log in, so they are told what
 * happened while they were away. Amounts are in the currency's smallest unit and never go below 0.
 */
public final class Accounts extends SavedData {
    private static final String NAME = "apoc_trade_accounts";
    private static final Factory<Accounts> FACTORY = new Factory<>(Accounts::new, Accounts::load, null);

    /** One change that waited for its owner to log in: {@code amount} is negative for money taken out. */
    public record Mail(long amount, ResourceLocation reason, long epochMillis) {}

    /** One account as it stood, to put back if a trade fails part way. */
    public record Snapshot(UUID player, long balance, List<Mail> mail) {}

    private static final class Account {
        long balance;
        final List<Mail> mail = new ArrayList<>();

        boolean isEmpty() {
            return balance == 0 && mail.isEmpty();
        }
    }

    private final Map<UUID, Account> accounts = new HashMap<>();

    public static Accounts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** The settled balance, without what waits in the mailbox. */
    public long balance(UUID player) {
        Account a = accounts.get(player);
        return a == null ? 0 : a.balance;
    }

    /** The sum of what waits in the mailbox (negative if more is to be taken than paid in). */
    public long pending(UUID player) {
        Account a = accounts.get(player);
        if (a == null) return 0;
        long sum = 0;
        for (Mail m : a.mail) sum = saturatedAdd(sum, m.amount());
        return sum;
    }

    /** What the player owns: the balance once the mailbox is settled. */
    public long total(UUID player) {
        return saturatedAdd(balance(player), pending(player));
    }

    public List<Mail> mail(UUID player) {
        Account a = accounts.get(player);
        return a == null ? List.of() : List.copyOf(a.mail);
    }

    /**
     * Changes the settled balance by {@code delta}.
     *
     * @return false, and nothing changed, if the balance would go below 0 or past {@link Long#MAX_VALUE}
     */
    public boolean adjust(UUID player, long delta) {
        long after;
        try {
            after = Math.addExact(balance(player), delta);
        } catch (ArithmeticException overflow) {
            return false;
        }
        if (after < 0) return false;
        if (delta == 0) return true;
        account(player).balance = after;
        clean(player);
        setDirty();
        return true;
    }

    /**
     * Leaves {@code delta} in the mailbox, to be settled at the next login.
     *
     * @return false, and nothing changed, if the total (balance and mailbox) would go below 0 or past
     * {@link Long#MAX_VALUE}
     */
    public boolean post(UUID player, long delta, ResourceLocation reason, long epochMillis) {
        long after;
        try {
            after = Math.addExact(balance(player), delta);
            for (Mail m : mail(player)) after = Math.addExact(after, m.amount());
        } catch (ArithmeticException overflow) {
            return false;
        }
        if (after < 0) return false;
        if (delta == 0) return true;
        account(player).mail.add(new Mail(delta, reason, epochMillis));
        setDirty();
        return true;
    }

    /** Moves the mailbox into the balance; returns what it held, oldest first. */
    public List<Mail> settle(UUID player) {
        Account a = accounts.get(player);
        if (a == null || a.mail.isEmpty()) return List.of();
        List<Mail> settled = List.copyOf(a.mail);
        // post() kept every running total within 0..MAX_VALUE, so the sum fits; clamp anyway rather than go negative.
        a.balance = Math.max(0, total(player));
        a.mail.clear();
        clean(player);
        setDirty();
        return settled;
    }

    public Snapshot snapshot(UUID player) {
        return new Snapshot(player, balance(player), mail(player));
    }

    /** Puts an account back as {@link #snapshot} found it. */
    public void restore(Snapshot snapshot) {
        Account a = account(snapshot.player());
        a.balance = snapshot.balance();
        a.mail.clear();
        a.mail.addAll(snapshot.mail());
        clean(snapshot.player());
        setDirty();
    }

    private Account account(UUID player) {
        return accounts.computeIfAbsent(player, id -> new Account());
    }

    private void clean(UUID player) {
        Account a = accounts.get(player);
        if (a != null && a.isEmpty()) accounts.remove(player);
    }

    private static long saturatedAdd(long a, long b) {
        long r = a + b;
        // Overflow only when both have the same sign and the result's sign differs.
        if (((a ^ r) & (b ^ r)) < 0) return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        accounts.forEach((id, a) -> {
            if (a.isEmpty()) return;
            CompoundTag t = new CompoundTag();
            t.putLong("balance", a.balance);
            if (!a.mail.isEmpty()) {
                ListTag mail = new ListTag();
                for (Mail m : a.mail) {
                    CompoundTag e = new CompoundTag();
                    e.putLong("amount", m.amount());
                    e.putString("reason", m.reason().toString());
                    e.putLong("time", m.epochMillis());
                    mail.add(e);
                }
                t.put("mail", mail);
            }
            all.put(id.toString(), t);
        });
        tag.put("accounts", all);
        return tag;
    }

    public static Accounts load(CompoundTag tag, HolderLookup.Provider registries) {
        Accounts data = new Accounts();
        CompoundTag all = tag.getCompound("accounts");
        for (String key : all.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException notAUuid) {
                // Someone edited the file by hand. Skip the entry rather than lose the rest.
                continue;
            }
            CompoundTag t = all.getCompound(key);
            Account a = new Account();
            a.balance = Math.max(0, t.getLong("balance"));
            for (Tag e : t.getList("mail", Tag.TAG_COMPOUND)) {
                CompoundTag m = (CompoundTag) e;
                ResourceLocation reason = ResourceLocation.tryParse(m.getString("reason"));
                a.mail.add(new Mail(m.getLong("amount"), reason == null ? TradeWallet.UNKNOWN_REASON : reason, m.getLong("time")));
            }
            if (!a.isEmpty()) data.accounts.put(id, a);
        }
        return data;
    }
}
