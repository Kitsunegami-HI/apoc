package dev.apoc.ark.block;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Placement hints stay with the item whether crafted, picked or taken from an installed layout. */
final class HomeItem extends BlockItem {
    private final Furniture type;

    HomeItem(Furniture type) {
        super(type.block(), new Properties());
        this.type = type;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("apoc_ark.home.size", type.width, type.depth, type.height).withStyle(ChatFormatting.GRAY));
        if (type.depth > 1) tooltip.add(Component.translatable("apoc_ark.home.place").withStyle(ChatFormatting.GRAY));
        String hint = switch (type) {
            case BERTH -> "berth";
            case SIDEBOARD, PANTRY, COAT_LOCKER -> "storage";
            case WINDOW_SEAT -> "bench";
            case SETTEE -> "sofa";
            case WING_CHAIR, OTTOMAN, DESK_STOOL, FLOOR_CHAIR -> "sit";
            case WRITING_DESK -> "desk";
            case TILE_STOVE -> "stove";
            case TEA_TABLE -> "table";
            case CLOUD_WINDOW -> "window";
            case VALVE_RADIO -> "radio";
            case PENDANT, WALL_SCONCE, ORRERY, FLOOR_LIGHT, READING_LAMP -> "light";
            default -> null;
        };
        if (hint != null) tooltip.add(Component.translatable("apoc_ark.home." + hint).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("apoc_ark.home.turn").withStyle(ChatFormatting.DARK_GRAY));
    }
}
