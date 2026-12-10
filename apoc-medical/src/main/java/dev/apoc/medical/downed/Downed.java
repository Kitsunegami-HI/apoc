package dev.apoc.medical.downed;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.tag.ApocTags;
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
 * Downed and the lethal wound (design doc, medical: downed and lethal wounds; decision 22). A player is downed when their
 * chest gives out, or by a death apoc-medical did not decide, and with it takes a lethal wound. Down, they crawl (vanilla's
 * one-block crawling pose, forced on land as well, on the server and on every client: {@link #crawl}; a player on two
 * disabled legs crawls the same way without being downed) and bleed out
 * after {@code downedSeconds} (90 by default) unless got up first: someone holds the use key on them for
 * {@code rescueSeconds} ({@link Rescue}), which stops the clock while it lasts. Getting up only stands them up: the
 * lethal wound stays, the chest a hidden tenth that drains away over {@code lethalWoundSeconds} (about ten minutes), and
 * any new damage that reaches it kills. A surgery kit stops the drain ({@link #stabilize}); a surgery bed ends the
 * wound ({@link #operate}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Downed {
    /** What a revived player's chest comes back to at least, the lethal wound's hidden bar: a tenth. */
    public static final float REVIVED_CHEST = 0.1f;
    /**
     * Bleeding out when the downed clock runs out. In {@code #apoc_medical:passthrough}, so it empties the body and kills
     * as {@code /kill} does, and in the same vanilla bypass tags as {@code /kill}.
     */
    public static final ResourceKey<DamageType> BLEED_OUT = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("bleed_out"));
    /** No jumping: the crawling pose alone does not stop a jump in the open (in vanilla only a low ceiling does). */
    static final AttributeModifier NO_JUMP = new AttributeModifier(ApocMedical.id("downed_no_jump"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /**
     * Players whose crawl apoc-medical forced, so that only that forced pose is ever let go: one set for each side. In
     * single player both sides run in one process, and players are equal by entity id, so the server's player and the
     * client's would otherwise be one entry, and whichever side let go first would leave the other one crawling.
     */
    private static final Set<Player> CRAWLING_SERVER = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Player> CRAWLING_CLIENT = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private Downed() {}

    /**
     * Downs the player: the chest at zero, the lethal wound taken (afresh, if they had one: a new clock, any surgery kit's
     * work undone), the mark set and sent to clients, the clock started, whatever they were using dropped (eating,
     * drawing a bow, raising a shield), any open container shut and any mount left, {@link DownedEvent.Down} posted. Nothing if already
     * down. Does not write vanilla health; the caller does.
     */
    public static void enter(ServerPlayer player, Body body, DamageSource cause) {
        if (body.downed()) return;
        body.set(Part.CHEST, 0);
        body.setDowned(true);
        body.setLethal(true);
        body.setStabilized(false);
        body.setDownedTicks(MedicalConfig.downedTicks());
        crawl(player, true);
        Bodies.sync(player);
        player.stopUsingItem();
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        if (player.isPassenger() && !carried(player)) player.stopRiding();
        NeoForge.EVENT_BUS.post(new DownedEvent.Down(player, cause));
    }

    /**
     * Gets the player up (a rescue, the command), with at least a tenth of the chest back; posts
     * {@link DownedEvent.Revive}. The lethal wound stays, its clock started afresh.
     *
     * @param rescuer who helped them up; null for on their own
     */
    public static void revive(ServerPlayer player, @Nullable Entity rescuer) {
        Body body = Bodies.of(player);
        if (!body.downed()) return;
        body.setDowned(false);
        body.setDownedTicks(0);
        body.setLethalTicks(MedicalConfig.lethalWoundTicks());
        Rescue.forget(player);
        body.set(Part.CHEST, Math.max(body.hp(Part.CHEST), body.max(Part.CHEST) * REVIVED_CHEST));
        Bodies.apply(player, body);
        crawl(player, crawls(player));
        Bodies.sync(player);
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(player, rescuer));
    }

    /** Whether the player is downed. Either side. */
    public static boolean is(Player player) {
        Body body = Bodies.peek(player);
        return body != null && body.downed();
    }

    /** Whether the player rides something that carries the downed ({@code #apoc:carries_downed}). Either side. */
    public static boolean carried(Player player) {
        return player.getVehicle() != null && player.getVehicle().getType().is(ApocTags.Entities.CARRIES_DOWNED);
    }

    /**
     * Whether the player crawls: downed, unless something carries them so ({@link #carried}), or unable to stand on two
     * disabled legs (#112) while not riding anything (a mount or a seat carries them as it is). Either side; dead or alive.
     */
    public static boolean crawls(Player player) {
        Body body = Bodies.peek(player);
        return body != null && (body.downed() ? !carried(player) : body.cannotStand() && !player.isPassenger());
    }

    /**
     * The surgery kit's work: the lethal wound no longer drains (design doc: a surgery kit stops the loss). Nothing for a
     * player without one.
     */
    public static void stabilize(ServerPlayer player) {
        Body body = Bodies.of(player);
        if (body.lethal()) body.setStabilized(true);
    }

    /**
     * The surgery bed's work: the lethal wound is over (a downed player is got up first); the chest is an ordinary
     * heavily hurt part again.
     */
    public static void operate(ServerPlayer player) {
        revive(player, null);
        Body body = Bodies.of(player);
        body.setLethal(false);
        Bodies.apply(player, body);
    }

    /**
     * Every tick, for every player: the crawl held (or let go once up again, whatever the way up); for downed players the
     * rescue moved on ({@link Rescue}) and, when nobody is at it, one tick off the clock; for lethally wounded players who
     * are up and not stabilized, the chest drained toward zero, a step each second. Whoever runs out bleeds out.
     */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body == null || player.isDeadOrDying()) continue;
            crawl(player, crawls(player));
            if (body.downed()) {
                if (Rescue.tick(player)) continue;
                if (body.tickDowned()) bleedOut(player);
            } else if (body.lethal() && !body.stabilized()) {
                drain(player, body);
            }
        }
    }

    /** One tick of the lethal wound's clock; each second the chest comes down to what is left of it. */
    private static void drain(ServerPlayer player, Body body) {
        if (body.lethalTicks() > 0) body.setLethalTicks(body.lethalTicks() - 1);
        if (body.lethalTicks() <= 0) {
            bleedOut(player);
            return;
        }
        if (body.lethalTicks() % 20 != 0) return;
        float left = body.max(Part.CHEST) * REVIVED_CHEST * body.lethalTicks() / Math.max(1, MedicalConfig.lethalWoundTicks());
        if (left < body.hp(Part.CHEST)) {
            body.set(Part.CHEST, left);
            Bodies.apply(player, body);
        }
    }

    /**
     * Puts the crawl on or takes it off, on either side: for the downed, and for players who cannot stand on two disabled
     * legs ({@link #crawls}). On: the forced crawling pose ({@link Pose#SWIMMING}, which on land is vanilla's one-block
     * crawl: the client slows the player to sneaking speed, too slow to start a sprint by key or double tap), and as a
     * fallback any sprint stopped; on the server, no jumping. Off (got up, a painkiller at work, or dead): the forced
     * pose let go, and the player's own tick picks their pose again. The server's pose reaches every client; each client
     * forces it too, as a player's own tick would otherwise stand them back up.
     */
    public static void crawl(Player player, boolean on) {
        Set<Player> crawling = player.level().isClientSide ? CRAWLING_CLIENT : CRAWLING_SERVER;
        if (on) {
            if (player.getForcedPose() != Pose.SWIMMING) {
                player.setForcedPose(Pose.SWIMMING);
                crawling.add(player);
            }
            if (!player.hasPose(Pose.SWIMMING)) player.setPose(Pose.SWIMMING);
            if (player.isSprinting()) player.setSprinting(false);
        } else if (crawling.remove(player)) {
            player.setForcedPose(null);
            if (player.hasPose(Pose.SWIMMING)) player.setPose(Pose.STANDING);
        }
        if (!player.level().isClientSide) hold(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, on);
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
