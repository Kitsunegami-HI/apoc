package dev.apoc.medical.body;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.damage.HealthWrites;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Where each player's {@link Body} is kept (a data attachment), and how it is written back into vanilla health. */
public final class Bodies {
    /** How far vanilla health may sit from the body's before it counts as a change of its own: float rounding only. */
    public static final float EPSILON = 1e-3f;

    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMedical.MODID);
    /** NeoForge's payload for synced attachments. */
    private static final ResourceLocation ATTACHMENT_SYNC = ResourceLocation.fromNamespaceAndPath("neoforge", "sync_attachments");

    /**
     * On players. Not kept through death: the parts and the downed mark start over on respawn (design doc, data
     * ownership). Clients get the downed mark and whether the player can stand only, for the player themselves and
     * everyone who can see them: a client uses them to refuse what a downed player may not do before asking the server,
     * and to hold the crawl. Call {@link #sync} when either changes.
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
                }

                @Override
                public Body read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf, @Nullable Body previous) {
                    Body body = previous != null ? previous : new Body();
                    body.setDowned(buf.readBoolean());
                    body.setUnconscious(buf.readBoolean());
                    body.setFaintTicks(buf.readBoolean() ? 1 : 0);
                    body.setCannotStand(buf.readBoolean());
                    return body;
                }
            })
            .build());

    private Bodies() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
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
     * The player's body, sized for their max health. A player seen for the first time (new, respawned, or from before
     * apoc-medical was installed) gets one fitted to the health they have.
     */
    public static Body of(ServerPlayer player) {
        boolean fresh = !player.hasData(BODY);
        Body body = player.getData(BODY);
        body.sizeFor(maxHealth(player));
        if (fresh) {
            body.fitTo(Math.min(player.getHealth(), body.maxHealth()));
            apply(player, body);
        }
        return body;
    }

    /** The player's body if they have one yet; on either side. */
    public static @Nullable Body peek(Player player) {
        return player.getExistingDataOrNull(BODY);
    }

    /** Sets the player's vanilla health to what the body shows as. This is apoc-medical writing, not a bypass. */
    public static void apply(ServerPlayer player, Body body) {
        float health = body.health();
        body.expected = health;
        if (player.getHealth() != health) HealthWrites.asMedical(() -> player.setHealth(health));
    }

    /** Sends the player's downed mark and whether they can stand to their client and to everyone tracking them. */
    public static void sync(ServerPlayer player) {
        player.syncData(BODY);
    }

    /** Notes the health vanilla is about to write on apoc-medical's word (the damage, heal and totem events). */
    public static void expect(Body body, float health) {
        body.expected = health;
    }

    /** The health apoc-medical last wrote or let vanilla write; NaN before the first. */
    public static float expected(Body body) {
        return body.expected;
    }
}
