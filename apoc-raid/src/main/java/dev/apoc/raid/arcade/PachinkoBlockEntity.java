package dev.apoc.raid.arcade;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.Wallet;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Tickless BlockEntity for {@link PachinkoBlock}: records who placed the machine, tracks its parlor high score and
 * revenue, and settles visitor coin-ins straight into the owner's {@link Wallet} (including offline mailbox credit).
 */
public final class PachinkoBlockEntity extends BlockEntity {
    public static final long PLAY_COST = 20L;
    public static final int BALLS_PER_BUY = 50;

    /** Optional GameTest stand-in when apoc-trade is absent in standalone apoc-raid tests. */
    private static volatile @Nullable Wallet testWallet;

    public static void setTestWallet(@Nullable Wallet wallet) {
        testWallet = wallet;
    }

    private static boolean walletPresent() {
        return testWallet != null || Wallet.present();
    }

    private static Wallet wallet() {
        return testWallet != null ? testWallet : Wallet.get();
    }

    private @Nullable UUID ownerUuid;
    private String ownerName = "";
    private int highScore;
    private String highScorer = "";
    private long totalRevenue;
    private long nextCelebration;

    public PachinkoBlockEntity(BlockPos pos, BlockState state) {
        super(ArcadeLoot.PACHINKO_BE.get(), pos, state);
    }

    public void setOwner(Player player) {
        this.ownerUuid = player.getUUID();
        this.ownerName = player.getScoreboardName();
        setChanged();
    }

    public @Nullable UUID ownerUuid() {
        return ownerUuid;
    }

    public String ownerName() {
        return ownerName;
    }

    public boolean isOwner(Player player) {
        return ownerUuid == null || ownerUuid.equals(player.getUUID());
    }

    public int highScore() {
        return highScore;
    }

    public String highScorer() {
        return highScorer;
    }

    public long totalRevenue() {
        return totalRevenue;
    }

    public record BuyOutcome(int balls, long newBalance, String messageKey) {}

    /**
     * Grants a tray of steel balls: free for the owner, or charges {@link #PLAY_COST} from {@code visitor} via
     * {@link Wallet} and deposits it directly into the machine owner's wallet (even if the owner is offline).
     */
    public BuyOutcome buyBalls(ServerPlayer visitor) {
        if (!PlayerActionEvent.allowed(visitor, ArcadeLoot.PACHINKO_ACTION)) {
            return new BuyOutcome(0, wallet().balance(visitor.getUUID()), "apoc_raid.arcade.pachinko.refused");
        }
        if (isOwner(visitor)) {
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.playSound(null, worldPosition, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 1.5f);
            }
            return new BuyOutcome(BALLS_PER_BUY, wallet().balance(visitor.getUUID()), "apoc_raid.arcade.pachinko.owner_free");
        }
        if (!walletPresent()) {
            // Standalone apoc-raid without apoc-trade: allow free play gracefully.
            return new BuyOutcome(BALLS_PER_BUY, 0, "apoc_raid.arcade.pachinko.no_wallet");
        }
        Wallet w = wallet();
        if (!w.withdraw(visitor.getUUID(), PLAY_COST, ArcadeLoot.PACHINKO_WALLET_REASON)) {
            return new BuyOutcome(0, w.balance(visitor.getUUID()), "apoc_raid.arcade.pachinko.no_funds");
        }
        if (ownerUuid != null) {
            w.deposit(ownerUuid, PLAY_COST, ArcadeLoot.PACHINKO_WALLET_REASON);
        }
        totalRevenue += PLAY_COST;
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 0.7f, 1.8f);
        }
        return new BuyOutcome(BALLS_PER_BUY, w.balance(visitor.getUUID()), "apoc_raid.arcade.pachinko.paid");
    }

    /** Records a new parlor high score and triggers in-world neon fever lights/sounds when hitting 777 jackpot! */
    void reportResult(ServerPlayer player, int score, boolean jackpot) {
        if (score > highScore) {
            highScore = score;
            highScorer = player.getScoreboardName();
            setChanged();
        }
        if (jackpot && level instanceof ServerLevel serverLevel && serverLevel.getGameTime() >= nextCelebration) {
            nextCelebration = serverLevel.getGameTime() + 40;
            BlockState state = getBlockState();
            if (state.hasProperty(PachinkoBlock.ACTIVE)) {
                serverLevel.setBlock(worldPosition, state.setValue(PachinkoBlock.ACTIVE, true), Block.UPDATE_ALL);
                serverLevel.scheduleTick(worldPosition, state.getBlock(), 120);
            }
            Vec3 center = Vec3.atCenterOf(worldPosition);
            serverLevel.playSound(null, center.x, center.y, center.z, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 0.85f, 1.2f);
            serverLevel.playSound(null, center.x, center.y, center.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 0.9f, 1.5f);
            serverLevel.sendParticles(ParticleTypes.NOTE, center.x, center.y + 0.7, center.z, 10, 0.35, 0.25, 0.35, 0.5);
            serverLevel.sendParticles(ParticleTypes.FIREWORK, center.x, center.y + 0.8, center.z, 12, 0.3, 0.3, 0.3, 0.05);
            NoiseEvent.post(serverLevel, center, 18.0f, ArcadeLoot.PACHINKO_ACTION, player);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (ownerUuid != null) tag.putUUID("owner", ownerUuid);
        if (!ownerName.isEmpty()) tag.putString("ownerName", ownerName);
        if (highScore > 0) tag.putInt("highScore", highScore);
        if (!highScorer.isEmpty()) tag.putString("highScorer", highScorer);
        if (totalRevenue > 0) tag.putLong("revenue", totalRevenue);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ownerUuid = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        ownerName = tag.getString("ownerName");
        highScore = tag.getInt("highScore");
        highScorer = tag.getString("highScorer");
        totalRevenue = tag.getLong("revenue");
    }
}
