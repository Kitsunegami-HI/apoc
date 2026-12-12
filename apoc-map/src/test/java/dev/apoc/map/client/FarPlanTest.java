package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Which far-view nodes are drawn and made while the view moves: no GL, the meshes' states set by hand. */
class FarPlanTest {
    private static final int ALL = 1 << 30;
    private static final double EYE_Y = FarNodes.SEA + 360;

    private static FarTerrain.FarView view(double radius) {
        return new FarTerrain.FarView((pos, lod) -> null, Level.OVERWORLD, -ALL, -ALL, ALL, ALL, Vec3.ZERO, radius);
    }

    private static void made(FarMeshes m, int lod, int nx, int nz, boolean complete) {
        FarMeshes.Node n = m.node(lod, nx, nz);
        n.made = true;
        n.complete = complete;
    }

    /**
     * Ground the look ahead wants is put up to be made again at every look ahead until it is made: one that could not be
     * started the first time (too many being made, tiles on their way) must not be kept alive and forgotten.
     */
    @Test
    void groundAheadIsAskedForUntilItIsMade() {
        FarMeshes m = new FarMeshes(() -> 0);
        Vec3 ahead = new Vec3(5000, EYE_Y, 0);
        FarMeshes.Node there = m.node(0, 39, 0);
        m.plan(view(300), 300, 0, EYE_Y, 0, ahead, 0);
        assertTrue(m.toMake().contains(there), "wanted at the first look ahead");
        for (int frame = 1; frame < 10; frame++) m.plan(view(300), 300, 0, EYE_Y, 0, ahead, frame);
        assertTrue(there.usedFrame >= 9, "kept alive in between");
        m.plan(view(300), 300, 0, EYE_Y, 0, ahead, 10);
        assertTrue(m.toMake().contains(there), "not made yet: wanted again at the next look ahead");
        made(m, 0, 39, 0, true);
        m.plan(view(300), 300, 0, EYE_Y, 0, ahead, 20);
        assertFalse(m.toMake().contains(there), "made whole: not wanted again");
    }

    /** Flying away: a coarser node not made yet, its finer children (drawn a moment ago) keep the ground there. */
    @Test
    void finerChildrenStandInForACoarserNodeNotMadeYet() {
        FarMeshes m = new FarMeshes(() -> 0);
        for (int k = 0; k < 4; k++) made(m, 0, k & 1, k >> 1, true);
        // 344 blocks off the level 1 node at 0,0 (256 wide): it is wanted at level 1 now, and not made.
        m.plan(view(2000), 2000, 600, EYE_Y, 128, null, 0);
        FarMeshes.Node coarse = m.node(1, 0, 0);
        assertFalse(coarse.made);
        assertTrue(m.toMake().contains(coarse), "the coarser node is being made");
        List<FarMeshes.Node> drawn = m.drawn();
        for (int k = 0; k < 4; k++) assertTrue(drawn.contains(m.node(0, k & 1, k >> 1)), "child " + k + " drawn meanwhile");
    }

    /**
     * A node made before its tiles all came (some empty for now) does not replace a coarser node that is made whole:
     * the coarser one is drawn until the finer ones are whole.
     */
    @Test
    void aNodeMadeWithTilesStillComingDoesNotHideWholerGround() {
        FarMeshes m = new FarMeshes(() -> 0);
        made(m, 1, 0, 0, true);
        for (int k = 0; k < 4; k++) made(m, 0, k & 1, k >> 1, k != 2);
        // Inside the level 1 node: it is split into its four level 0 children.
        m.plan(view(2000), 2000, 128, EYE_Y, 128, null, 0);
        List<FarMeshes.Node> drawn = m.drawn();
        assertTrue(drawn.contains(m.node(1, 0, 0)), "the whole coarser node stands in");
        for (int k = 0; k < 4; k++) assertFalse(drawn.contains(m.node(0, k & 1, k >> 1)), "child " + k + " not drawn");
        assertTrue(m.toMake().contains(m.node(0, 0, 1)), "the incomplete child is made again");

        m.node(0, 0, 1).complete = true;
        m.plan(view(2000), 2000, 128, EYE_Y, 128, null, 1);
        drawn = m.drawn();
        assertFalse(drawn.contains(m.node(1, 0, 0)), "all four whole: the finer ones are drawn");
        for (int k = 0; k < 4; k++) assertTrue(drawn.contains(m.node(0, k & 1, k >> 1)));
        assertEquals(0, m.toMake().stream().filter(n -> n.lod == 0 && n.nx >= 0 && n.nx < 2 && n.nz >= 0 && n.nz < 2).count(), "nothing of them to make");
    }

    // Next to the level 2 node at 0,0 (512 wide), 300 blocks off: it is split, and its four level 1 children are wanted
    // as they are (each at least 256 off).
    private static final double NEAR_X = 812, NEAR_Z = 256;

    /** A coarser node made before its tiles all came does not win over its four children made whole. */
    @Test
    void childrenMadeWholeBeatAnIncompleteCoarserNode() {
        FarMeshes m = new FarMeshes(() -> 0);
        made(m, 1, 1, 0, false);
        for (int k = 0; k < 4; k++) made(m, 0, 2 + (k & 1), k >> 1, true);
        made(m, 1, 0, 0, true);
        made(m, 1, 0, 1, true);
        made(m, 1, 1, 1, true);
        m.plan(view(2000), 2000, NEAR_X, EYE_Y, NEAR_Z, null, 0);
        List<FarMeshes.Node> drawn = m.drawn();
        assertFalse(drawn.contains(m.node(1, 1, 0)), "the incomplete coarser node is not drawn");
        for (int k = 0; k < 4; k++) assertTrue(drawn.contains(m.node(0, 2 + (k & 1), k >> 1)), "its whole child " + k + " is");
        assertTrue(m.toMake().contains(m.node(1, 1, 0)), "and it is made again");
    }

    /**
     * Four children made whole standing in for a node not made cover its ground wholly: a coarser node above does not
     * replace them (and the siblings drawn beside them).
     */
    @Test
    void childrenStandingInWholeCountAsCovered() {
        FarMeshes m = new FarMeshes(() -> 0);
        made(m, 2, 0, 0, true);
        for (int k = 0; k < 4; k++) made(m, 0, 2 + (k & 1), k >> 1, true);
        made(m, 1, 0, 0, true);
        made(m, 1, 0, 1, true);
        made(m, 1, 1, 1, true);
        m.plan(view(2000), 2000, NEAR_X, EYE_Y, NEAR_Z, null, 0);
        List<FarMeshes.Node> drawn = m.drawn();
        assertFalse(drawn.contains(m.node(2, 0, 0)), "the coarser node above does not replace them");
        for (int k = 0; k < 4; k++) assertTrue(drawn.contains(m.node(0, 2 + (k & 1), k >> 1)), "child " + k + " stands in");
        assertTrue(drawn.contains(m.node(1, 0, 0)) && drawn.contains(m.node(1, 0, 1)) && drawn.contains(m.node(1, 1, 1)), "the siblings stay");
        assertFalse(drawn.contains(m.node(1, 1, 0)), "not made: not drawn");
    }
}
