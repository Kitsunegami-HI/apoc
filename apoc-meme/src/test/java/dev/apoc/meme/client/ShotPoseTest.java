package dev.apoc.meme.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ShotPoseTest {
    @Test void noLiftBeforeFireAndNoTransitionFrames() {
        var pose = new ShotPose();
        assertFalse(pose.raised(0, 0));
        assertFalse(pose.raised(0, 49.9f));
        assertTrue(pose.raised(1, 50));
        assertTrue(pose.raised(1, 50.3f));
        assertFalse(pose.raised(1, 50.7f));
        assertTrue(pose.raised(2, 51));
        assertFalse(pose.raised(2, 51.8f));
    }

    @Test void lowFrameRateStillShowsTheDownPose() {
        var pose = new ShotPose();
        assertTrue(pose.raised(1, 50));
        assertFalse(pose.raised(2, 51));
        assertTrue(pose.raised(3, 52));
        assertFalse(pose.raised(4, 53));
        assertTrue(pose.raised(4, 54));
        assertFalse(pose.raised(4, 55));
    }
}
