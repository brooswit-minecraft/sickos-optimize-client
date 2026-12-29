package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.brooswitminecraft.sickosoptimizeclient.MotionTracker.State.*;

class MotionSampleWindowTest {
    private static final long FRAME=50_000_000L;
    @Test void fullWindowReportsActualMeanAndP95() {
        var w=new MotionSampleWindow(); w.state(GROUND_SPEED);
        assertNull(w.frame(0,12));
        for(int i=1;i<240;i++)assertNull(w.frame(i*FRAME,12));
        var s=w.frame(240*FRAME,12); assertNotNull(s);
        assertEquals(20.0,s.fps(),1e-9);assertEquals(50.0,s.p95Millis(),1e-9);assertEquals(240,s.frames());
    }
    @Test void stateSwitchDiscardsIncompleteWindowEvenAtSameFrameRate() {
        var w=new MotionSampleWindow();w.state(GROUND_SPEED);
        for(int i=0;i<200;i++)assertNull(w.frame(i*FRAME,12));
        w.state(FLIGHT_SPEED);
        long base=200*FRAME;
        for(int i=0;i<240;i++)assertNull(w.frame(base+i*FRAME,12));
        assertEquals(240,w.frame(base+240*FRAME,12).frames());
    }
    @Test void transitUsesShortSeparateWindowAndWarmingAndStillAreNotSampled() {
        var w=new MotionSampleWindow();w.state(TRANSIT);
        for(int i=0;i<100;i++)assertNull(w.frame(i*FRAME,12));
        assertEquals(100,w.frame(100*FRAME,12).frames());
        w.state(WARMING);for(int i=101;i<400;i++)assertNull(w.frame(i*FRAME,12));
        w.state(STILL);for(int i=400;i<700;i++)assertNull(w.frame(i*FRAME,12));
    }
    @Test void interruptionAndNonMonotonicTimeCannotContaminateSample() {
        var w=new MotionSampleWindow();w.state(HIGH_SPEED);
        for(int i=0;i<100;i++)assertNull(w.frame(i*FRAME,12));
        w.clear();assertNull(w.frame(-10_000_000_000L,12));
        assertNull(w.frame(0,12)); // long gap resets
        for(int i=1;i<240;i++)assertNull(w.frame(i*FRAME,12));
        assertEquals(240,w.frame(240*FRAME,12).frames());
    }
}
