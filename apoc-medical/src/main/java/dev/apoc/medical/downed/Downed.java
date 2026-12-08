package dev.apoc.medical.downed;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The downed state (M0). A player is downed when their chest gives out, or by a death apoc-medical did not decide. They
 * stay down for {@code downedSeconds} (90 by default, design doc: downed and lethal wounds) and then bleed out, unless
 * they die first or are got up. While down they lie prone and crawl: vanilla's one-block crawling pose, forced on land
 * as well, on the server and on every client ({@link #crawl}). Rescue, which pauses the clock, and the lethal wound
 * after it come in M1.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Downed {
    /** What a revived player's chest comes back to at least: a tenth. */
    static final float REVIVED_CHEST = 0.1f;
    /**
     * Bleeding out when the downed clock runs out. In {@code #apoc_medical:passthrough}, so it empties the body and kills
     * as {@code /kill} does, and in the same vanilla bypass tags as {@code /kill}.
     */
    public static final ResourceKey<DamageType> BLEED_OUT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("bleed_out"));
    /** No jumping: the crawling pose alone does not stop a jump in the open (in vanilla only a low ceiling does). */
    static final AttributeModifier NO_JUMP = new AttributeModifier(ApocMedical.id("downed_no_jump"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Players whose crawl apoc-medical forced, so that only that forced pose is ever let go. Server and client alike. */
    private static final Set<Player> CRAWLING = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private Downed() {}

    /**
     * Downs the player: the chest at zero, the mark set and sent to clients, the clock started, whatever they were using
     * dropped (eating, drawing a bow, raising a shield) and any open container shut, {@link DownedEvent.Down} posted.
     * Nothing if already down. Does not write vanilla health; the caller does.
     */
    public static void enter(ServerPlayer player, Body body, DamageSource cause) {
        if (body.downed()) return;
        body.set(Part.CHEST, 0);
        body.setDowned(true);
        body.setDownedTicks(MedicalConfig.downedTicks());
        crawl(player, true);
        Bodies.sync(player);
        player.stopUsingItem();
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        NeoForge.EVENT_BUS.post(new DownedEvent.Down(player, cause));
    }

    /**
     * Gets the player up, with at least a tenth of the chest back; posts {@link DownedEvent.Revive}. M0 has no rescue
     * yet: this is for the command and tests.
     *
     * @param rescuer who helped them up; null for on their own
     */
    public static void revive(ServerPlayer player, @Nullable Entity rescuer) {
        Body body = Bodies.of(player);
        if (!body.downed()) return;
        body.setDowned(false);
        body.setDownedTicks(0);
        body.set(Part.CHEST, Math.max(body.hp(Part.CHEST), body.max(Part.CHEST) * REVIVED_CHEST));
        Bodies.apply(player, body);
        crawl(player, false);
        Bodies.sync(player);
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(player, rescuer));
    }

    /** Whether the player is downed. Either side. */
    public static boolean is(Player player) {
        Body body = Bodies.peek(player);
        return body != null && body.downed();
    }

    /**
     * Every tick, for every player: the crawl held (or let go once up again, whatever the way up), and for downed players
     * one tick off the clock; whoever runs out bleeds out.
     */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body == null || player.isDeadOrDying()) continue;
            crawl(player, body.downed());
            if (body.tickDowned()) bleedOut(player);
        }
    }

    /**
     * Puts the crawl on or takes it off, on either side. On: the forced crawling pose ({@link Pose#SWIMMING}, which on
     * land is vanilla's one-block crawl: the client slows the player to sneaking speed, too slow to start a sprint by key
     * or double tap), and as a fallback any sprint stopped; on the server, no jumping. Off (got up or dead): the forced
     * pose let go, and the player's own tick picks their pose again. The server's pose reaches every client; each client
     * forces it too, as a player's own tick would otherwise stand them back up.
     */
    public static void crawl(Player player, boolean downed) {
        if (downed) {
            if (player.getForcedPose() != Pose.SWIMMING) {
                player.setForcedPose(Pose.SWIMMING);
                CRAWLING.add(player);
            }
            if (!player.hasPose(Pose.SWIMMING)) player.setPose(Pose.SWIMMING);
            if (player.isSprinting()) player.setSprinting(false);
        } else if (CRAWLING.remove(player)) {
            player.setForcedPose(null);
            if (player.hasPose(Pose.SWIMMING)) player.setPose(Pose.STANDING);
        }
        if (!player.level().isClientSide) hold(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, downed);
    }

    private static void hold(@Nullable AttributeInstance attribute, AttributeModifier modifier, boolean on) {
        if (attribute == null || attribute.hasModifier(modifier.id()) == on) return;
        if (on) attribute.addTransientModifier(modifier);
        else attribute.removeModifier(modifier.id());
    }

    /** Kills the player with {@link #BLEED_OUT}: the final death of a downed player who was not got up in time. */
    public static void bleedOut(ServerPlayer player) {
        player.hurt(new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLEED_OUT)), Float.MAX_VALUE);
    }
}
