package dev.apoc.companion.client.fit;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * A part of vanilla's humanoid model, as armour and gear models hang their cubes on it, with the box of the player's body
 * there. The boxes are where vanilla's renderer puts them (it turns the model round and stands it up): x to the
 * player's left negative, y up from the feet, in sixteenths of a block.
 */
public enum PlayerPart {
    /** The head, for what sits on the face: masks, goggles, glasses. */
    HEAD(-4, 4, 32.016F, 24.016F, -4, 4),
    /** The head again, for what goes on it (the head slot): on her it goes over her hair, not just her skull. */
    HAT(-4, 4, 32.016F, 24.016F, -4, 4),
    BODY(-4, 4, 24.016F, 12.016F, -2, 2),
    RIGHT_ARM(4, 8, 24.016F, 12.016F, -2, 2),
    LEFT_ARM(-8, -4, 24.016F, 12.016F, -2, 2),
    RIGHT_LEG(-0.1F, 3.9F, 12.016F, 0.016F, -2, 2),
    LEFT_LEG(-3.9F, 0.1F, 12.016F, 0.016F, -2, 2);

    /** Where vanilla's renderer stands a model up: it turns it upside down about this height (1.501 blocks). */
    public static final float STAND = 24.016F;
    /** The height of a player's eyes as his skin draws them on his head: the middle of the face's fourth and fifth rows. */
    public static final float EYES = 28.016F;

    public final float minX, maxX, top, bottom, minZ, maxZ;

    PlayerPart(float minX, float maxX, float top, float bottom, float minZ, float maxZ) {
        this.minX = minX;
        this.maxX = maxX;
        this.top = top;
        this.bottom = bottom;
        this.minZ = minZ;
        this.maxZ = maxZ;
    }

    /** The part of her a piece on this part covers: a hat covers her head. */
    public PlayerPart region() {
        return this == HAT ? HEAD : this;
    }

    public ModelPart of(HumanoidModel<?> model) {
        return switch (this) {
            case HEAD, HAT -> model.head;
            case BODY -> model.body;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
        };
    }
}
