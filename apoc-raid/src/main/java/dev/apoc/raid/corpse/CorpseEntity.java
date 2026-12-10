package dev.apoc.raid.corpse;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.Searchable;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.squad.Squadmates;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * A player's corpse (design doc: apoc-raid, corpses). It holds what they carried, each item in the slot it was in
 * (inventory 0-35, armour 36-39, off hand 40; what else dropped after 41), all of it placed by the owner, so the owner and
 * their squad see it at once and anyone else searches it (decided item 21). For {@code privateMinutes} of active time only
 * the owner and their squad (as it stands when someone looks, decided item 27) may open it; it is gone after
 * {@code lifetimeMinutes}, with whatever is left ({@link CorpseEvent.Expired}, also when anything else destroys it
 * before it is emptied: the void, {@code /kill}). The owner, sneaking, puts everything back on in one go. A corpse with
 * no owner (summoned, copied without one) is dropped at once. It looks like the dead player lying down, in one of a few
 * poses ({@link CorpsePose}): where it comes to rest it lies as it has room to ({@link CorpseLie}).
 */
public class CorpseEntity extends Entity implements Searchable {
    /** The slots that mirror the owner's inventory; past them, what else dropped. */
    public static final int INVENTORY_SLOTS = 41;
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> POSE = SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.INT);

    private final SearchState search = new SearchState();
    private long diedAt;
    /** It has gone the ordinary way (emptied, expired, ownerless): no word of it being lost as it is removed. */
    private boolean ended;
    /** Whether {@link Corpses} has put it in the level (it waits for the death's drops until it has something). */
    boolean spawned;
    /** Who took something while it was open, so each looter is told of once per opening. */
    private final Set<UUID> lootedThisOpening = new HashSet<>();
    private final CorpsePart[] parts = new CorpsePart[CorpsePose.MAX_PIECES];
    /** Where it was last laid out; null before it has been. */
    private @Nullable Vec3 laidAt;

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
        search.fill(Collections.nCopies(SearchState.MAX_SLOTS, ItemStack.EMPTY), 1);
        for (int i = 0; i < parts.length; i++) parts[i] = new CorpsePart(this);
        // As the dragon does: the parts' ids follow its own, on the client as on the server.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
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

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(OWNER_NAME, "");
        builder.define(POSE, CorpsePose.BACK.ordinal());
    }

    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    public String ownerName() {
        return entityData.get(OWNER_NAME);
    }

    public long diedAt() {
        return diedAt;
    }

    /** How the body lies, facing {@link #getYRot}. */
    public CorpsePose pose() {
        return CorpsePose.values()[entityData.get(POSE)];
    }

    /** Lays it out on the ground it is on. */
    void lay() {
        CorpseLie lie = CorpseLie.find(level(), position(), getYRot(), CorpsePose.wanted(getUUID()));
        entityData.set(POSE, lie.pose().ordinal());
        setPos(lie.at());
        setYRot(lie.yaw());
        laidAt = position();
        placeParts();
    }

    private void placeParts() {
        List<CorpsePose.Piece> pieces = pose().pieces();
        for (int i = 0; i < parts.length; i++) parts[i].place(pieces.get(Math.min(i, pieces.size() - 1)).box(position(), getYRot()));
    }

    @Override
    public SearchState search() {
        return search;
    }

    /** Puts {@code stack} in slot {@code slot} as the owner's. */
    void put(int slot, ItemStack stack) {
        search.place(slot, stack, owner().orElseThrow());
    }

    /** Puts {@code stack} in the first free slot past the inventory's; false if there is none. */
    boolean putExtra(ItemStack stack) {
        for (int i = INVENTORY_SLOTS; i < search.size(); i++) {
            if (search.item(i).isEmpty()) {
                put(i, stack);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return isAlive() && player.canInteractWithEntity(this, 4.0);
    }

    @Override
    public void searchChanged() {
        // Entities are saved with their chunk; nothing to mark.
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
        if (search.isEmpty()) end();
    }

    /** Gone the ordinary way. */
    private void end() {
        ended = true;
        discard();
    }

    /** Whether {@code player} may open it now: the owner and squad always, anyone once it is no longer private. */
    public boolean mayOpen(ServerPlayer player) {
        UUID owner = owner().orElse(null);
        if (owner == null || Squadmates.knows(player, owner)) return true;
        return age(player.server) >= RaidConfig.corpsePrivateMinutes() * 60L * 20L;
    }

    /** Active ticks since the death (the world's active time: ticks with someone online, region state's clock). */
    public long age(net.minecraft.server.MinecraftServer server) {
        return Regions.now(server) - diedAt;
    }

    /** Makes it {@code ticks} of active time older: for the GameTests, which do not wait an hour. */
    public void backdate(long ticks) {
        diedAt -= ticks;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        if (player.isSpectator()) return InteractionResult.PASS;
        boolean owner = owner().map(player.getUUID()::equals).orElse(false);
        if (owner && player.isShiftKeyDown()) {
            putBackOn(serverPlayer);
            return InteractionResult.CONSUME;
        }
        if (!mayOpen(serverPlayer)) {
            long left = RaidConfig.corpsePrivateMinutes() * 60L * 20L - age(serverPlayer.server);
            serverPlayer.displayClientMessage(Component.translatable("apoc_raid.corpse.private", ownerName(), (left + 1199) / 1200), true);
            return InteractionResult.CONSUME;
        }
        SearchMenu.open(serverPlayer, this, Component.translatable("apoc_raid.corpse.title", ownerName()));
        return InteractionResult.CONSUME;
    }

    /** The owner takes everything back: each item to its own slot if that is free, the rest wherever it fits. */
    public void putBackOn(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        boolean took = false;
        for (int i = 0; i < search.size(); i++) {
            ItemStack stack = search.item(i);
            if (stack.isEmpty()) continue;
            if (i < INVENTORY_SLOTS && inventory.getItem(i).isEmpty()) {
                inventory.setItem(i, stack);
                search.setItem(i, ItemStack.EMPTY);
                took = true;
            } else {
                int before = stack.getCount();
                inventory.add(stack);
                took |= stack.getCount() != before;
                if (stack.isEmpty()) search.setItem(i, ItemStack.EMPTY);
            }
        }
        if (took) taken(player, ItemStack.EMPTY);
        lootedThisOpening.remove(player.getUUID());
        // As closing a container would: intel of the sortie they died in takes their stamp again.
        Intel.stampInventory(player);
        if (search.isEmpty()) end();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && owner().isEmpty()) {
            end();
            return;
        }
        if (!isNoGravity()) setDeltaMovement(getDeltaMovement().add(0, -0.04, 0));
        move(MoverType.SELF, getDeltaMovement());
        setDeltaMovement(getDeltaMovement().multiply(0.5, 0.98, 0.5));
        if (onGround()) setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        // Come to rest somewhere new: fallen there, or washed up, or just read from a save of before corpses had poses.
        if (!level().isClientSide && onGround() && getDeltaMovement().lengthSqr() < 1e-4 && (laidAt == null || laidAt.distanceToSqr(position()) > 0.01)) lay();
        placeParts();
        if (!level().isClientSide && tickCount % 20 == 0) {
            ServerLevel server = (ServerLevel) level();
            if (age(server.getServer()) >= RaidConfig.corpseLifetimeMinutes() * 60L * 20L) expire();
        }
    }

    /** Its time is up: gone, with what was left on it. */
    void expire() {
        if (!(level() instanceof ServerLevel server) || isRemoved()) return;
        owner().ifPresent(o -> NeoForge.EVENT_BUS.post(new CorpseEvent.Expired(server, blockPosition(), getUUID(), o)));
        end();
    }

    /**
     * Destroyed some other way (the void, {@code /kill}) with things still on it: they are gone as if it had expired,
     * and insurance and quests hear so ({@link CorpseEvent.Expired}). Unloading with its chunk is not that.
     */
    @Override
    public void remove(RemovalReason reason) {
        if (!ended && reason.shouldDestroy() && level() instanceof ServerLevel server && !search.isEmpty()) {
            ended = true;
            owner().ifPresent(o -> NeoForge.EVENT_BUS.post(new CorpseEvent.Expired(server, blockPosition(), getUUID(), o)));
        }
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(net.minecraft.world.level.Explosion explosion) {
        return true;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /** The whole body, which is longer than its own box. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double far = 64 * getViewScale();
        return distance < far * far;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("owner")) entityData.set(OWNER, Optional.of(tag.getUUID("owner")));
        entityData.set(OWNER_NAME, tag.getString("owner_name"));
        diedAt = tag.getLong("died_at");
        CorpsePose pose = CorpsePose.CODEC.byName(tag.getString("pose"));
        if (pose != null) {
            entityData.set(POSE, pose.ordinal());
            laidAt = position();
        }
        if (tag.contains("search")) search.load(tag.getCompound("search"), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        owner().ifPresent(o -> tag.putUUID("owner", o));
        tag.putString("owner_name", ownerName());
        tag.putLong("died_at", diedAt);
        if (laidAt != null) tag.putString("pose", pose().getSerializedName());
        CompoundTag items = new CompoundTag();
        search.save(items, registryAccess());
        tag.put("search", items);
    }
}
