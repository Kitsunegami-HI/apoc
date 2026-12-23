package dev.apoc.companion.squad;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.lib.tag.ApocTags;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Reads the facts a ping goes by ({@link Seen}) from the world. Either side; the server's reading is the one that
 * counts. A client knows less: whom a mob is after, and whom a neutral mob is angry with, stay on the server.
 */
public final class Sightings {
    private Sightings() {}

    /** Client preview and authoritative server resolution use the same pod recognition. */
    public static PingKind kind(Player viewer, Entity entity) {
        return SupplyPod.get().landed(entity) ? PingKind.SUPPLY : PingKind.of(of(viewer, entity));
    }

    /** What {@code viewer} sees in {@code e}. */
    public static Seen of(Player viewer, Entity e) {
        if (e instanceof ItemEntity) return Seen.entity(false, false, false, false, true);
        boolean mine = mine(viewer, e);
        return Seen.entity(!mine && hostile(viewer, e), e instanceof LivingEntity living && MedicalApi.get().isDowned(living),
                mine, !mine && friend(e), false);
    }

    /** Whether {@code e} is one of {@code player}'s companions: in {@code #apoc:companion} and his. */
    public static boolean mine(Player player, Entity e) {
        return e.getType().is(ApocTags.Entities.COMPANION) && e instanceof OwnableEntity owned && player.getUUID().equals(owned.getOwnerUUID());
    }

    /**
     * Whether {@code e} is hostile to {@code viewer}: one of the infected, an elite, a boss, any monster (bandits are
     * monsters), or a mob after him or angry with him. Players never are: there is no PvP in the pack.
     */
    static boolean hostile(Player viewer, Entity e) {
        if (e instanceof Player) return false;
        if (e instanceof Mob mob && mob.getTarget() == viewer) return true;
        if (e instanceof NeutralMob neutral && e instanceof LivingEntity && neutral.isAngryAt(viewer)) return true;
        if (e instanceof OwnableEntity owned && owned.getOwnerUUID() != null) return false;
        return e instanceof Enemy || e.getType().is(ApocTags.Entities.INFECTED) || e.getType().is(ApocTags.Entities.ELITE)
                || e.getType().is(ApocTags.Entities.BOSS);
    }

    /**
     * Whether {@code e} (not one's own) is on the players' side: a player, a companion ({@code #apoc:companion}), or
     * anything someone owns. An untamed animal of a companion kind (a wild wolf) is not.
     */
    static boolean friend(Entity e) {
        if (e instanceof Player player) return !player.isSpectator();
        if (e instanceof TamableAnimal animal && !animal.isTame()) return false;
        @Nullable UUID owner = e instanceof OwnableEntity owned ? owned.getOwnerUUID() : null;
        return owner != null || e.getType().is(ApocTags.Entities.COMPANION);
    }

    /** Whether a ping on {@code state} is on a door: a door, a trapdoor or a fence gate, vanilla's or any tagged as one. */
    public static boolean door(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock
                || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCE_GATES);
    }

    /** Whether a ping on {@code pos} is on a bed: an ordinary one or a surgery bed ({@link Beds#is}). */
    public static boolean bed(net.minecraft.world.level.Level level, BlockPos pos) {
        return Beds.is(level, pos);
    }

    /** Where a door stands: its lower half, for a door of two. */
    public static BlockPos doorBase(BlockPos pos, BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                ? pos.below() : pos;
    }
}
