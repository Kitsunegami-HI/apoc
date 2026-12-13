package dev.apoc.medical.scan;

import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.temperature.Temperature;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The health scanner (#158): hold the use key on a player in reach ({@code treatRange}), or on nobody for oneself, and
 * the medical screen opens on them with what it found ({@link Scan}). It is not used up. The thermometer is one too,
 * which finds less ({@link #found}).
 */
public class ScannerItem extends Item {
    /** The entity id of whom each player is scanning. Server side. */
    private static final Map<ServerPlayer, Integer> SCANNING = Collections.synchronizedMap(new WeakHashMap<>());

    public ScannerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer user) SCANNING.put(user, lookedAt(user).getId());
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    /** The player {@code user} looks at, if in reach; otherwise {@code user}. */
    private static ServerPlayer lookedAt(ServerPlayer user) {
        double range = MedicalConfig.value(MedicalConfig.TREAT_RANGE);
        Vec3 from = user.getEyePosition(), ray = user.getLookAngle().scale(range);
        // As far as the block in the crosshairs, if any.
        Vec3 to = user.level().clip(new ClipContext(from, from.add(ray), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, user)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(user, from, to, user.getBoundingBox().expandTowards(ray).inflate(1),
                e -> !e.isSpectator() && e.isPickable(), range * range);
        return hit != null && hit.getEntity() instanceof ServerPlayer patient && Treatments.near(user, patient) ? patient : user;
    }

    /** Whoever walks off is not scanned. */
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (entity instanceof ServerPlayer user && !(patient(user) instanceof ServerPlayer patient && Treatments.near(user, patient))) user.stopUsingItem();
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer user && patient(user) instanceof ServerPlayer patient) {
            level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.5f, 1.6f);
            found(user, patient);
        }
        return stack;
    }

    /** Tells {@code user} what was found on {@code patient}. */
    protected void found(ServerPlayer user, ServerPlayer patient) {
        Body body = Bodies.of(patient);
        BodySync.sendTo(user, Scan.of(patient.getId(), body, Temperature.felt(patient, body).total()));
    }

    /** What the bar over the hotbar says while it is in use. */
    public String usingKey() {
        return "apoc_medical.hud.scanning";
    }

    /** How long it takes, in seconds. */
    protected int seconds() {
        return MedicalConfig.value(MedicalConfig.SCAN_SECONDS);
    }

    private static @Nullable Entity patient(ServerPlayer user) {
        Integer id = SCANNING.get(user);
        return id == null ? null : user.serverLevel().getEntity(id);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 20 * seconds();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
