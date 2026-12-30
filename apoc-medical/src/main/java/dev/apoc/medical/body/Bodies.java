package dev.apoc.medical.body;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.damage.HealthWrites;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Where each body is kept (a data attachment), and how it is written back into vanilla health. Players have bodies, and
 * so do non-players whose type is in {@link MedicalTags#HAS_BODY} (a companion): the same parts, wounds, drugs and
 * downed state, by the same rules. The server keeps a list of those loaded ({@link #all}), so the per-tick work goes
 * over them without looking at every entity.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Bodies {
    /** How far vanilla health may sit from the body's before it counts as a change of its own: float rounding only. */
    public static final float EPSILON = 1e-3f;

    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMedical.MODID);
    /** NeoForge's payload for synced attachments. */
    private static final ResourceLocation ATTACHMENT_SYNC = ResourceLocation.fromNamespaceAndPath("neoforge", "sync_attachments");

    /**
     * On players, and on the non-players that have a body. Not kept through a player's death: the parts and the downed
     * mark start over on respawn, but for prosthetics (design doc, data ownership); saved with a non-player as the rest of it is. Clients get
     * the downed mark, being out cold or fainted, whether the entity can stand and which limbs it has lost or had replaced only, for a player
     * themselves and everyone who can see the entity: a client uses them to refuse what a downed player, or one without
     * that hand, may not do before asking the server, to hold the crawl, to draw a downed companion lying down and a player
     * short of a limb so. Call {@link #sync} when any changes.
     */
    public static final Supplier<AttachmentType<Body>> BODY = TYPES.register("body", () -> AttachmentType.serializable(Body::new)
            .sync(new AttachmentSyncHandler<>() {
                /** Only to connections that took NeoForge's attachment sync: every real client; not test players. */
                @Override
                public boolean sendToPlayer(IAttachmentHolder holder, ServerPlayer to) {
                    return to.connection != null && to.connection.hasChannel(ATTACHMENT_SYNC);
                }

                @Override
                public void write(RegistryFriendlyByteBuf buf, Body body, boolean initialSync) {
                    buf.writeBoolean(body.downed());
                    buf.writeBoolean(body.unconscious());
                    buf.writeBoolean(body.fainted());
                    buf.writeBoolean(body.cannotStand());
                    buf.writeVarInt(body.stumps());
                }

                @Override
                public Body read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf, @Nullable Body previous) {
                    Body body = previous != null ? previous : new Body();
                    body.setDowned(buf.readBoolean());
                    body.setUnconscious(buf.readBoolean());
                    body.setFaintTicks(buf.readBoolean() ? 1 : 0);
                    body.setCannotStand(buf.readBoolean());
                    body.setStumps(buf.readVarInt());
                    return body;
                }
            })
            .build());

    /** The non-players with a body loaded on the server, in the order they came; players are on the player list. */
    private static final Set<LivingEntity> LOADED = new LinkedHashSet<>();

    private Bodies() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /**
     * Whether {@code entity} has a body: every player, and a non-player whose type is in {@link MedicalTags#HAS_BODY}.
     * Either side (entity type tags reach the clients).
     */
    public static boolean has(@Nullable Entity entity) {
        return entity instanceof Player || entity instanceof LivingEntity && entity.getType().is(MedicalTags.HAS_BODY);
    }

    /**
     * Everyone with a body the server works on this tick: the players, then the loaded non-players with one whose place
     * is ticking (one in a chunk that is only kept loaded stands still, its clocks too). A copy, so the work may change
     * the list.
     */
    public static List<LivingEntity> all(MinecraftServer server) {
        List<LivingEntity> all = new ArrayList<>(server.getPlayerList().getPlayers());
        synchronized (LOADED) {
            for (LivingEntity entity : LOADED) {
                if (!entity.isRemoved() && has(entity) && entity.level() instanceof ServerLevel level
                        && level.isPositionEntityTicking(entity.blockPosition())) all.add(entity);
            }
        }
        return all;
    }

    /**
     * The max health the parts are sized for: the entity's, except that with the pack rule {@code ignoreMaxHealthBonuses}
     * what modifiers add is left out (what they take away still counts).
     */
    public static float maxHealth(LivingEntity entity) {
        float max = entity.getMaxHealth();
        if (MedicalConfig.ignoreMaxHealthBonuses()) {
            AttributeInstance attribute = entity.getAttribute(Attributes.MAX_HEALTH);
            if (attribute != null) max = (float) Math.min(max, attribute.getBaseValue());
        }
        return max;
    }

    /**
     * The entity's body, sized for its max health. One seen for the first time (a new or respawned player, a mob just
     * spawned, or either from before apoc-medical was installed) gets one fitted to the health it has. Server side, for
     * an entity that {@link #has} one.
     */
    public static Body of(LivingEntity entity) {
        boolean fresh = !entity.hasData(BODY);
        Body body = entity.getData(BODY);
        body.sizeFor(maxHealth(entity));
        if (fresh) {
            body.fitTo(Math.min(entity.getHealth(), body.maxHealth()));
            apply(entity, body);
        }
        return body;
    }

    /** The entity's body if it has one yet; on either side. */
    public static @Nullable Body peek(Entity entity) {
        return entity.getExistingDataOrNull(BODY);
    }

    /** Sets the entity's vanilla health to what the body shows as. This is apoc-medical writing, not a bypass. */
    public static void apply(LivingEntity entity, Body body) {
        float health = body.health();
        body.expected = health;
        if (entity.getHealth() != health) HealthWrites.asMedical(() -> entity.setHealth(health));
    }

    /**
     * A player's prosthetics are his for good (design doc, medical: kept through death): what takes the place of a limb that
     * came off is in the place of that limb of the new body too, as whole as the rest of it.
     */
    @SubscribeEvent
    static void respawned(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) return;
        Body was = peek(event.getOriginal());
        if (was == null) return;
        if (MedicalConfig.value(MedicalConfig.ADDICTION) && MedicalConfig.value(MedicalConfig.KEPT_AT_DEATH)) {
            of(event.getEntity()).dependence().copyFrom(was.dependence());
        }
        for (Part p : Part.ALL) if (was.prosthetic(p)) of(event.getEntity()).fit(p);
    }

    /** Sends the entity's synced marks (downed, out cold, fainted, cannot stand, the limbs lost or replaced) to a player's own client and to everyone tracking it. */
    public static void sync(LivingEntity entity) {
        entity.syncData(BODY);
    }

    /** Notes the health vanilla is about to write on apoc-medical's word (the damage, heal and totem events). */
    public static void expect(Body body, float health) {
        body.expected = health;
    }

    /** The health apoc-medical last wrote or let vanilla write; NaN before the first. */
    public static float expected(Body body) {
        return body.expected;
    }

    /**
     * A non-player with a body gets it as it enters a level (spawned, or loaded with the one it was saved with), and is
     * listed for the per-tick work. Lowest priority, so one whose joining another mod cancelled is not listed. Players get
     * theirs as they join too ({@code Reconciler}).
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.getEntity() instanceof Player || !has(event.getEntity())) return;
        LivingEntity entity = (LivingEntity) event.getEntity();
        of(entity);
        synchronized (LOADED) {
            LOADED.add(entity);
        }
    }

    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof LivingEntity entity) || entity instanceof Player) return;
        synchronized (LOADED) {
            LOADED.remove(entity);
        }
    }

    /** The list belongs to the server that kept it: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        synchronized (LOADED) {
            LOADED.clear();
        }
    }
}
