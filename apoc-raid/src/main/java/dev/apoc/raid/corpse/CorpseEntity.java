package dev.apoc.raid.corpse;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.squad.Squadmates;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A player's corpse (design doc: apoc-raid, corpses). It holds what they carried, each item in the slot it was in
 * (inventory 0-35, armour 36-39, off hand 40; what else dropped after 41), all of it placed by the owner, so the owner and
 * their squad see it at once and anyone else searches it (decided item 21). For {@code privateMinutes} of active time only
 * the owner and their squad (as it stands when someone looks, decided item 27) may open it; it is gone after
 * {@code lifetimeMinutes}, with whatever is left ({@link CorpseEvent.Expired}, also when anything else destroys it
 * before it is emptied: the void, {@code /kill}). The owner, sneaking, puts everything back on in one go. A corpse with
 * no owner (summoned, copied without one) is dropped at once. It looks like the dead player lying down.
 *
 * <p>Someone who is not a player may leave one too (lib 1.27.0 {@code CorpseQuery#leave}: a hired companion who counted as
 * dead): it is her owner's, private to him and his squad and gone in time as his own would be, but looks like her, is
 * called by her name, and is not put back on him in one go.
 */
public class CorpseEntity extends Corpse {
    /** The slots that mirror the owner's inventory; then those of apoc-gear's four (eyes, face, rig, backpack); past them, what else dropped. */
    public static final int INVENTORY_SLOTS = 41, GEAR_SLOTS = INVENTORY_SLOTS, EXTRA_SLOTS = GEAR_SLOTS + GearQuery.SLOTS;
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    /**
     * What it looks like, for one left by someone who is not a player (lib 1.27.0 {@code CorpseQuery#leave}: a hired
     * companion): her entity type's id; "" for a player's own, which looks like him.
     */
    private static final EntityDataAccessor<String> BODY = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);

    /** Whether {@link Corpses} has put it in the level (it waits for the death's drops until it has something). */
    boolean spawned;
    /** Who took something while it was open, so each looter is told of once per opening. */
    private final Set<UUID> lootedThisOpening = new HashSet<>();

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
        search().fill(Collections.nCopies(SearchState.MAX_SLOTS, ItemStack.EMPTY), 1);
    }

    /** A corpse for {@code player}, where they died, with nothing on it yet. */
    static CorpseEntity of(ServerPlayer player, long diedAt) {
        CorpseEntity corpse = new CorpseEntity(Corpses.TYPE.get(), player.level());
        corpse.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
        corpse.entityData.set(OWNER, Optional.of(player.getUUID()));
        corpse.entityData.set(OWNER_NAME, player.getGameProfile().getName());
        corpse.diedAt = diedAt;
        return corpse;
    }

    /**
     * A corpse for {@code body}, who is not a player, where it lies, with nothing on it yet: {@code owner}'s to run back
     * for ({@code ownerName}: his name, for who may open it), looking like {@code body} and called by its name.
     */
    static CorpseEntity of(LivingEntity body, UUID owner, String ownerName, long diedAt) {
        CorpseEntity corpse = new CorpseEntity(Corpses.TYPE.get(), body.level());
        corpse.moveTo(body.getX(), body.getY(), body.getZ(), body.getYRot(), 0);
        corpse.entityData.set(OWNER, Optional.of(owner));
        corpse.entityData.set(OWNER_NAME, ownerName);
        corpse.entityData.set(BODY, BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).toString());
        corpse.setCustomName(body.getName());
        corpse.diedAt = diedAt;
        return corpse;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
        builder.define(OWNER_NAME, "");
        builder.define(BODY, "");
    }

    /** What it looks like, if it was left by someone who is not a player (a companion); empty for a player's own. */
    public Optional<EntityType<?>> body() {
        String body = entityData.get(BODY);
        return body.isEmpty() ? Optional.empty() : Optional.ofNullable(ResourceLocation.tryParse(body)).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional);
    }

    /** Whether someone who is not a player left it (a companion's): it was never its owner's to put back on. */
    public boolean leftByAnother() {
        return !entityData.get(BODY).isEmpty();
    }

    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    public String ownerName() {
        return entityData.get(OWNER_NAME);
    }

    @Override
    List<CorpsePose> wanted() {
        return CorpsePose.wanted(getUUID());
    }

    /** Puts {@code stack} in slot {@code slot} as the owner's. */
    void put(int slot, ItemStack stack) {
        search().place(slot, stack, owner().orElseThrow());
    }

    /** Puts {@code stack} in the first free slot past the inventory's and the gear's; false if there is none. */
    boolean putExtra(ItemStack stack) {
        for (int i = EXTRA_SLOTS; i < search().size(); i++) {
            if (search().item(i).isEmpty()) {
                put(i, stack);
                return true;
            }
        }
        return false;
    }

    @Override
    public void taken(ServerPlayer by, ItemStack stack) {
        UUID owner = owner().orElse(null);
        if (owner != null && lootedThisOpening.add(by.getUUID())) {
            NeoForge.EVENT_BUS.post(new CorpseEvent.Looted((ServerLevel) level(), blockPosition(), getUUID(), owner, by));
        }
    }

    @Override
    public void closedBy(ServerPlayer by) {
        lootedThisOpening.remove(by.getUUID());
        super.closedBy(by);
    }

    /** Whether {@code player} may open it now: the owner and squad always, anyone once it is no longer private. */
    public boolean mayOpen(ServerPlayer player) {
        UUID owner = owner().orElse(null);
        if (owner == null || Squadmates.knows(player, owner)) return true;
        return age(player.server) >= RaidConfig.corpsePrivateMinutes() * 60L * 20L;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        if (player.isSpectator()) return InteractionResult.PASS;
        boolean owner = owner().map(player.getUUID()::equals).orElse(false);
        if (owner && player.isShiftKeyDown() && !leftByAnother()) {
            putBackOn(serverPlayer);
            return InteractionResult.CONSUME;
        }
        if (!mayOpen(serverPlayer)) {
            long left = RaidConfig.corpsePrivateMinutes() * 60L * 20L - age(serverPlayer.server);
            serverPlayer.displayClientMessage(Component.translatable("apoc_raid.corpse.private", ownerName(), (left + 1199) / 1200), true);
            return InteractionResult.CONSUME;
        }
        SearchMenu.open(serverPlayer, this, searchTitle(serverPlayer));
        return InteractionResult.CONSUME;
    }

    @Override
    public @Nullable Component searchTitle(ServerPlayer player) {
        return mayOpen(player) ? Component.translatable("apoc_raid.corpse.title", hasCustomName() ? getCustomName() : Component.literal(ownerName())) : null;
    }

    /**
     * The owner takes everything back: each item to its own slot if that is free (apoc-gear's too: the rig and backpack
     * go back on), the rest wherever it fits.
     */
    public void putBackOn(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        boolean took = false;
        for (int i = 0; i < search().size(); i++) {
            ItemStack stack = search().item(i);
            if (stack.isEmpty()) continue;
            if (i < INVENTORY_SLOTS && inventory.getItem(i).isEmpty()) {
                inventory.setItem(i, stack);
                search().setItem(i, ItemStack.EMPTY);
                took = true;
            } else if (i >= GEAR_SLOTS && i < EXTRA_SLOTS && Worn.query().putOn(player, i - GEAR_SLOTS, stack).isEmpty()) {
                search().setItem(i, ItemStack.EMPTY);
                took = true;
            } else if (i >= GEAR_SLOTS && i < EXTRA_SLOTS && SecureBox.holdsThings(stack)) {
                // A rig or backpack with things in it that cannot go back on (one is worn) goes in no other slot: it stays here.
                continue;
            } else {
                int before = stack.getCount();
                inventory.add(stack);
                took |= stack.getCount() != before;
                if (stack.isEmpty()) search().setItem(i, ItemStack.EMPTY);
            }
        }
        if (took) taken(player, ItemStack.EMPTY);
        lootedThisOpening.remove(player.getUUID());
        // As closing a container would: intel of the sortie they died in takes their stamp again.
        Intel.stampInventory(player);
        if (search().isEmpty()) end();
        else CorpseRegistry.get(player.server).moved(this);
    }

    @Override
    public void tick() {
        if (!level().isClientSide && owner().isEmpty()) end();
        else super.tick();
    }

    /**
     * Its contents changed (someone took or put something): emptied, it is off the list of corpses at once, though it goes
     * only when the one looking in closes it; filled again before that, it is back on.
     */
    @Override
    public void searchChanged() {
        super.searchChanged();
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        if (search().isEmpty()) CorpseRegistry.get(server.getServer()).remove(getUUID());
        else CorpseRegistry.get(server.getServer()).put(this);
    }

    /** Wherever it comes to rest, the list of corpses has it there. */
    @Override
    void laidOut() {
        if (level() instanceof ServerLevel server) CorpseRegistry.get(server.getServer()).moved(this);
    }

    @Override
    public void backdate(long ticks) {
        super.backdate(ticks);
        if (level() instanceof ServerLevel server) CorpseRegistry.get(server.getServer()).moved(this);
    }

    /** Gone for good (emptied, its time up, destroyed), it leaves the list of corpses; unloaded with its chunk, it stays. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && level() instanceof ServerLevel server) CorpseRegistry.get(server.getServer()).remove(getUUID());
    }

    @Override
    boolean timeUp(ServerLevel level) {
        return age(level.getServer()) >= RaidConfig.corpseLifetimeMinutes() * 60L * 20L;
    }

    /** Insurance and quests hear of it, once: not again of one that was off the list already, its time up while it was not loaded. */
    @Override
    void lost(ServerLevel level) {
        if (CorpseRegistry.get(level.getServer()).remove(getUUID())) {
            owner().ifPresent(o -> NeoForge.EVENT_BUS.post(new CorpseEvent.Expired(level, blockPosition(), getUUID(), o, Corpses.items(this))));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) entityData.set(OWNER, Optional.of(tag.getUUID("owner")));
        entityData.set(OWNER_NAME, tag.getString("owner_name"));
        entityData.set(BODY, tag.getString("body"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        owner().ifPresent(o -> tag.putUUID("owner", o));
        tag.putString("owner_name", ownerName());
        if (leftByAnother()) tag.putString("body", entityData.get(BODY));
    }
}
