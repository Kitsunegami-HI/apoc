package dev.apoc.raid.corpse;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.CorpseLoot;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

/**
 * What a monster of {@link ApocTags.Entities#LEAVES_CORPSE} leaves (decided item 58: elites and bosses; others drop things as
 * ever): its body, with all it dropped in it and more ({@link CorpseLoot}), for anyone to search. It is gone after {@code mobLifetimeMinutes} of active
 * time, and as a surge ends (the region's epoch ticks over: what else was searched there is new again too).
 *
 * <p>For as long as the dead monster itself is still to be seen, falling over or crumbling to ash, the corpse is not.
 */
public class MobCorpse extends Corpse {
    private static final EntityDataAccessor<String> MOB = SynchedEntityData.defineId(MobCorpse.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DYING = SynchedEntityData.defineId(MobCorpse.class, EntityDataSerializers.BOOLEAN);
    /** Vanilla's dying time: the dead monster is taken away after it. */
    public static final int DYING_TICKS = 20;

    /** The region's epoch as it died; {@link #UNKNOWN} until the first tick for one that says none, put there by a command. */
    private long epoch;
    private static final long UNKNOWN = Long.MIN_VALUE;
    /** What the dead one was called, where that is not just what its kind is: a boss's own name, its type every boss's. */
    private @Nullable Component called;
    /** Some monsters take longer than vanilla to fall and dissolve. */
    private @Nullable LivingEntity falling;
    private @Nullable CorpsePose.Shape prone, upright;

    public MobCorpse(EntityType<? extends MobCorpse> type, Level level) {
        super(type, level);
    }

    /** Leaves one where {@code dead} died, with {@code drops} in it as far as they fit; those are taken out of there. And with what its kind has on it. */
    static void leave(ServerLevel level, LivingEntity dead, Collection<ItemEntity> drops) {
        MobCorpse corpse = new MobCorpse(Corpses.MOB.get(), level);
        corpse.moveTo(dead.getX(), dead.getY(), dead.getZ(), dead.yBodyRot, 0);
        corpse.entityData.set(MOB, BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()).toString());
        corpse.entityData.set(DYING, true);
        if (broadInfected(dead.getType())) corpse.falling = dead;
        corpse.setCustomName(dead.getCustomName());
        corpse.called = calledOf(dead);
        corpse.diedAt = Regions.now(level.getServer());
        List<ItemEntity> taken = drops.stream().limit(SearchState.MAX_SLOTS).toList();
        List<ItemStack> loot = new ArrayList<>(taken.stream().map(ItemEntity::getItem).toList());
        if (level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            int tier = Regions.ofItsBuilding(level, corpse.blockPosition()).tier();
            CorpseLoot.roll(level, corpse.blockPosition(), dead.getType(), tier, level.getRandom()).stream().limit(SearchState.MAX_SLOTS - loot.size()).forEach(loot::add);
        }
        while (loot.isEmpty() || loot.size() % 9 != 0) loot.add(ItemStack.EMPTY);
        corpse.search().fill(loot, 1);
        corpse.lay();
        corpse.epoch = corpse.epochNow(level);
        if (level.addFreshEntity(corpse)) drops.removeAll(taken);
    }

    /** What {@code dead} was called, if it had no name of its own and was called other than its kind is; else null. */
    public static @Nullable Component calledOf(LivingEntity dead) {
        Component name = dead.getName();
        return dead.hasCustomName() || name.equals(dead.getType().getDescription()) ? null : name;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MOB, "");
        builder.define(DYING, false);
    }

    /** What it was; empty if its mod is gone. */
    public Optional<EntityType<?>> mob() {
        return Optional.ofNullable(ResourceLocation.tryParse(entityData.get(MOB))).flatMap(BuiltInRegistries.ENTITY_TYPE::getOptional);
    }

    public static boolean broadInfected(EntityType<?> type) {
        return type.is(ApocTags.Entities.INFECTED) && type.is(ApocTags.Entities.BOSS) && type.getWidth() > 1;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOB.equals(key)) mob().filter(MobCorpse::broadInfected).ifPresent(type -> sizeFor(type.getDimensions()));
    }

    /** Where it cannot lie flat the renderer leaves the upper half standing out of the ground. */
    protected void sizeFor(EntityDimensions body) {
        double width = body.width(), height = body.height();
        prone = CorpsePose.Shape.lying(height, width, width * 0.75);
        upright = CorpsePose.Shape.lying(width, width, height / 2);
    }

    @Override
    CorpsePose.Shape shape(CorpsePose pose) {
        if (prone == null) return super.shape(pose);
        return pose == CorpsePose.FRONT || pose == CorpsePose.BACK ? prone : upright;
    }

    /** Whether the monster itself is still to be seen dying. */
    public boolean dying() {
        return entityData.get(DYING);
    }

    @Override
    List<CorpsePose> wanted() {
        // Broad infected land face down, with the spines clear of the ground.
        if (prone != null) return List.of(CorpsePose.FRONT);
        return wanted(getUUID());
    }

    /** On its back or its front, at random but the same for the same corpse; with room for neither {@link CorpseLie} finds another. */
    public static List<CorpsePose> wanted(UUID corpse) {
        return Util.toShuffledList(List.of(CorpsePose.BACK, CorpsePose.FRONT).stream(), RandomSource.create(corpse.getLeastSignificantBits()));
    }

    @Override
    public boolean isPickable() {
        return !dying();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (dying() || player.isSpectator()) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        SearchMenu.open(serverPlayer, this, searchTitle(serverPlayer));
        return InteractionResult.CONSUME;
    }

    /** Anyone may, once it has stopped dying. */
    @Override
    public @Nullable Component searchTitle(ServerPlayer player) {
        if (dying()) return null;
        Component name = hasCustomName() ? getCustomName() : called != null ? called : mob().map(EntityType::getDescription).orElse(getName());
        return Component.translatable("apoc_raid.corpse.title", name);
    }

    @Override
    public void tick() {
        if (epoch == UNKNOWN && level() instanceof ServerLevel level) epoch = epochNow(level);
        super.tick();
        if (level() instanceof ServerLevel level && dying() && tickCount >= DYING_TICKS) {
            if (falling != null && !falling.isRemoved() && falling.isDeadOrDying()) return;
            falling = null;
            entityData.set(DYING, false);
            level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 0.3, getZ(), 40, 0.4, 0.2, 0.4, 0);
        }
    }

    private long epochNow(ServerLevel level) {
        return RegionQuery.get().epochAt(level, blockPosition());
    }

    @Override
    boolean timeUp(ServerLevel level) {
        return age(level.getServer()) >= RaidConfig.mobCorpseLifetimeMinutes() * 60L * 20L || epochNow(level) != epoch;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(MOB, tag.getString("mob"));
        epoch = tag.contains("epoch") ? tag.getLong("epoch") : UNKNOWN;
        called = tag.contains("called") ? Component.Serializer.fromJson(tag.getString("called"), registryAccess()) : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("mob", entityData.get(MOB));
        if (epoch != UNKNOWN) tag.putLong("epoch", epoch);
        if (called != null) tag.putString("called", Component.Serializer.toJson(called, registryAccess()));
    }
}
