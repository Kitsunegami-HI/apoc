package dev.apoc.meme;

import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

public final class GunnerItem extends Item {
    public GunnerItem(Properties properties) { super(properties); }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        if (player == null || player.isSpectator() || context.getClickedFace() != Direction.UP)
            return InteractionResult.FAIL;
        Vec3 at = context.getClickLocation();
        if (!level.getWorldBorder().isWithinBounds(context.getClickedPos())
                || !level.noCollision(ApocMeme.GUNNER.get().getDimensions().makeBoundingBox(at)))
            return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ApocMeme.id("deploy_dage"))) return InteractionResult.FAIL;
        Gunner gunner = new Gunner(ApocMeme.GUNNER.get(), level);
        gunner.moveTo(at, player.getYRot() + 180, 0);
        if (!level.addFreshEntity(gunner)) return InteractionResult.FAIL;
        context.getItemInHand().consume(1, player);
        return InteractionResult.CONSUME;
    }
}
