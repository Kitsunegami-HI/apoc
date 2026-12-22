package dev.apoc.raid.corpse;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import dev.apoc.raid.region.Regions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Corpses (design doc: apoc-raid, corpses). Made on a player's final death: the {@link LivingDeathEvent} that is still
 * standing at the lowest priority (apoc-medical cancels a death that is only a fall to the ground, so a downed player
 * leaves none, and nothing here depends on apoc-medical being installed). The corpse takes the whole inventory, slot by
 * slot, before vanilla would drop it (items with the curse of vanishing vanish, as vanilla has them), then whatever
 * else drops in the same death ({@link LivingDropsEvent}: other mods' slots). Intel keeps its sortie stamp. With
 * {@code keepInventory} on nothing drops, so there is no corpse; with nothing to hold there is none either. The player
 * keeps a note of the corpse and what it held ({@link #LEFT}) for the summary of a sortie that ended in death (#129),
 * which looks for the corpse as it is by then ({@link #look}).
 *
 * <p>Some monsters leave one too ({@link ApocTags.Entities#LEAVES_CORPSE}, {@link MobCorpse}), with what they dropped in it.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Corpses {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocRaid.MODID);
    /** Its own size is what it rests on the ground with; the body is as big as a player ({@link CorpsePose}). */
    public static final Supplier<EntityType<CorpseEntity>> TYPE = ENTITIES.register("corpse",
            () -> EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.4f).clientTrackingRange(8).fireImmune().build("corpse"));
    public static final Supplier<EntityType<MobCorpse>> MOB = ENTITIES.register("mob_corpse",
            () -> EntityType.Builder.<MobCorpse>of(MobCorpse::new, MobCategory.MISC)
                    .sized(0.5f, 0.4f).clientTrackingRange(8).fireImmune().build("mob_corpse"));

    /**
     * The corpse a player left in their last death, as it was when the death was over.
     *
     * @param corpse the corpse's entity id
     * @param pos    where it lies
     * @param diedAt the active time of the death ({@link CorpseEntity#diedAt})
     * @param items  what it held, slot by slot (empty slots left out)
     */
    public record Left(UUID corpse, GlobalPos pos, long diedAt, List<ItemStack> items) {
        public static final Codec<Left> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("corpse").forGetter(Left::corpse),
                GlobalPos.CODEC.fieldOf("pos").forGetter(Left::pos),
                Codec.LONG.fieldOf("died_at").forGetter(Left::diedAt),
                ItemStack.CODEC.listOf().fieldOf("items").forGetter(Left::items)
        ).apply(i, Left::new));
    }

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);
    /**
     * On players: the corpse they left in their last death, from the death until the summary that uses it has been shown
     * (kept through the death, saved with them). Each final death takes the last one off first; {@code Debriefs} takes
     * it off once it is done with it.
     */
    public static final Supplier<AttachmentType<Left>> LEFT = ATTACHMENTS.register("left_corpse",
            () -> AttachmentType.builder(() -> new Left(new UUID(0, 0), GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), 0, List.of()))
                    .serialize(Left.CODEC).copyOnDeath().build());

    /** Corpses made in this tick's deaths, waiting for the same deaths' other drops. */
    private static final Map<UUID, CorpseEntity> PENDING = new HashMap<>();

    private Corpses() {}

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        player.removeData(LEFT);
        if (player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        if (!RaidConfig.corpsesEnabled() || level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        CorpseEntity corpse = CorpseEntity.of(player, Regions.now(level.getServer()));
        // Fallen into the void: the corpse lies where they last stood on the ground instead (else it would be lost at once).
        if (player.getY() < level.getMinBuildHeight()) {
            GlobalPos ground = LAST_GROUND.get(player.getUUID());
            if (ground != null && ground.dimension().equals(level.dimension())) {
                corpse.moveTo(ground.pos().getX() + 0.5, ground.pos().getY(), ground.pos().getZ() + 0.5, player.getYRot(), 0);
            }
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < Math.min(inventory.getContainerSize(), CorpseEntity.INVENTORY_SLOTS); i++) {
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            corpse.put(i, stack);
        }
        // What is worn in apoc-gear's slots goes in the corpse's own four, the rig and backpack with what is in them.
        List<ItemStack> worn = Worn.query().takeOff(player);
        for (int i = 0; i < worn.size(); i++) {
            ItemStack stack = worn.get(i);
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            corpse.put(CorpseEntity.GEAR_SLOTS + i, stack);
        }
        PENDING.put(player.getUUID(), corpse);
        if (!corpse.search().isEmpty()) spawn(level, corpse);
        note(player, corpse);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            LivingEntity dead = event.getEntity();
            if (dead.level() instanceof ServerLevel level && dead.getType().is(ApocTags.Entities.LEAVES_CORPSE) && RaidConfig.corpsesEnabled()) MobCorpse.leave(level, dead, event.getDrops());
            return;
        }
        CorpseEntity corpse = PENDING.get(player.getUUID());
        if (corpse == null) return;
        for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
            ItemEntity drop = it.next();
            if (corpse.putExtra(drop.getItem().copy())) it.remove();
        }
        if (!corpse.spawned && !corpse.search().isEmpty()) spawn(player.serverLevel(), corpse);
        else if (corpse.spawned) CorpseRegistry.get(player.server).moved(corpse);
        note(player, corpse);
    }

    /** Notes on the dead player the corpse they left and what it holds now; nothing if it was never put in the level. */
    private static void note(ServerPlayer player, CorpseEntity corpse) {
        if (!corpse.spawned) return;
        player.setData(LEFT, new Left(corpse.getUUID(), GlobalPos.of(corpse.level().dimension(), corpse.blockPosition()), corpse.diedAt(), items(corpse)));
    }

    /** How a corpse looked for turned out. */
    public enum Sighting {
        /** Loaded: where it lies and what it holds now. */
        FOUND,
        /**
         * Not where it was last seen, though that is loaded: carried off (water, a piston) into a chunk that is not loaded,
         * or emptied or destroyed. Nothing tells which.
         */
        MISSING,
        /** Where it was last seen is not loaded: it is taken to be there still. */
        UNKNOWN
    }

    /**
     * The corpse {@code left} names, as it is now if it is loaded ({@code left} then holds where it lies and what it
     * holds), else as noted.
     */
    public record Look(Left left, Sighting sighting) {}

    /** Looks for the corpse {@code left} names. */
    public static Look look(MinecraftServer server, Left left) {
        ServerLevel level = server.getLevel(left.pos().dimension());
        if (level == null) return new Look(left, Sighting.UNKNOWN);
        if (level.getEntity(left.corpse()) instanceof CorpseEntity corpse && !corpse.isRemoved()) {
            return new Look(new Left(left.corpse(), GlobalPos.of(corpse.level().dimension(), corpse.blockPosition()), corpse.diedAt(), items(corpse)),
                    Sighting.FOUND);
        }
        return new Look(left, level.areEntitiesLoaded(ChunkPos.asLong(left.pos().pos())) ? Sighting.MISSING : Sighting.UNKNOWN);
    }

    /** What {@code corpse} holds now, slot by slot (copies, empty slots left out). */
    public static List<ItemStack> items(CorpseEntity corpse) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < corpse.search().size(); i++) {
            ItemStack stack = corpse.search().item(i);
            if (!stack.isEmpty()) items.add(stack.copy());
        }
        return items;
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        PENDING.clear();
    }

    /**
     * A corpse from before the list of corpses ({@link CorpseRegistry}) joins it as its chunk loads; an empty one (saved
     * emptied, its screen still open) does not, and goes off it; nor does one whose time is up.
     */
    @SubscribeEvent
    static void onLoaded(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof CorpseEntity corpse && event.getLevel() instanceof ServerLevel level) {
            if (corpse.search().isEmpty()) CorpseRegistry.get(level.getServer()).remove(corpse.getUUID());
            else if (!corpse.timeUp(level)) CorpseRegistry.get(level.getServer()).put(corpse);
        }
    }

    /** Every player's corpse still lying somewhere: the lib's {@code CorpseQuery}. */
    public static List<CorpseQuery.Corpse> lying(MinecraftServer server) {
        return CorpseRegistry.get(server).lying(server);
    }

    /**
     * Leaves a corpse for {@code body}, who is not a player (lib 1.27.0 {@code CorpseQuery#leave}: a hired companion who
     * counts as dead), where it is: {@code items} in it, in order, as many as it holds; {@code owner}'s, by his name as the
     * server knows it. Its entity id; empty with corpses turned off or nothing to hold. Nothing is posted: it is no
     * player's death.
     */
    public static Optional<UUID> leave(LivingEntity body, UUID owner, List<ItemStack> items) {
        if (!(body.level() instanceof ServerLevel level) || !RaidConfig.corpsesEnabled()) return Optional.empty();
        List<ItemStack> held = items.stream().filter(s -> !s.isEmpty()).toList();
        if (held.isEmpty()) return Optional.empty();
        MinecraftServer server = level.getServer();
        ServerPlayer online = server.getPlayerList().getPlayer(owner);
        String name = online != null ? online.getGameProfile().getName()
                : server.getProfileCache() == null ? owner.toString() : server.getProfileCache().get(owner).map(p -> p.getName()).orElse(owner.toString());
        CorpseEntity corpse = CorpseEntity.of(body, owner, name, Regions.now(server));
        int slot = 0;
        for (ItemStack stack : held) {
            if (slot >= corpse.search().size()) break;
            corpse.put(slot++, stack.copy());
        }
        corpse.spawned = true;
        corpse.lay();
        level.addFreshEntity(corpse);
        CorpseRegistry.get(server).put(corpse);
        return Optional.of(corpse.getUUID());
    }

    /** The lib's {@code CorpseQuery}: the corpses lying, and leaving one for someone who is not a player. */
    public static final CorpseQuery QUERY = new CorpseQuery() {
        @Override
        public List<CorpseQuery.Corpse> lying(MinecraftServer server) {
            return Corpses.lying(server);
        }

        @Override
        public Optional<UUID> leave(LivingEntity body, UUID owner, List<ItemStack> items) {
            return Corpses.leave(body, owner, items);
        }
    };

    /** Where each player last stood on the ground, looked at once a second: for a corpse of someone who fell into the void. */
    private static final Map<UUID, GlobalPos> LAST_GROUND = new HashMap<>();

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) rememberGround(player);
    }

    /** Notes where {@code player} stands, if on the ground. */
    public static void rememberGround(ServerPlayer player) {
        if (player.onGround()) LAST_GROUND.put(player.getUUID(), GlobalPos.of(player.level().dimension(), player.blockPosition()));
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_GROUND.remove(event.getEntity().getUUID());
    }

    private static void spawn(ServerLevel level, CorpseEntity corpse) {
        corpse.spawned = true;
        corpse.lay();
        level.addFreshEntity(corpse);
        CorpseRegistry.get(level.getServer()).put(corpse);
        NeoForge.EVENT_BUS.post(new CorpseEvent.Created(level, corpse.blockPosition(), corpse.getUUID(), corpse.owner().orElseThrow()));
    }
}
