package io.github.brooswitminecraft.sickosoptimizeclient;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.brooswitminecraft.sickosoptimizeclient.MotionTracker.State.*;

class MotionTrackerTest {
    private static final int SUSTAINED=4;
    private static final long TICK=50_000_000L;
    private static final class Route {
        final MotionTracker tracker = new MotionTracker();
        long now; double x;
        MotionTracker.State first(){return tracker.observe(now,x,0,0,SUSTAINED);}
        MotionTracker.State step(double blocks){now+=TICK;x+=blocks;return tracker.observe(now,x,0,0,SUSTAINED);}
        MotionTracker.State travel(double speed,int ticks){
            MotionTracker.State s=WARMING;for(int i=0;i<ticks;i++)s=step(speed/20);return s;
        }
    }

    @Test void noSamplingBeforeSustainedStillness(){
        Route r=new Route();assertEquals(WARMING,r.first());
        assertEquals(WARMING,r.travel(0,79));assertEquals(STILL,r.travel(0,8));
    }
    @Test void movementInterruptsStillnessImmediatelyAndMustStabilizeAgain(){
        Route r=new Route();r.first();assertEquals(STILL,r.travel(0,90));
        assertEquals(WARMING,r.step(.3));
        assertEquals(WARMING,r.travel(6,60));assertEquals(GROUND_SPEED,r.travel(6,35));
        assertEquals(WARMING,r.travel(0,10));assertEquals(WARMING,r.travel(0,60));
        assertEquals(STILL,r.travel(0,20));
    }
    @Test void sustainedMeasuredSpeedBandsAreIndependentOfMode(){
        for(double[] speeds:new double[][]{{.1,0},{5.6,1},{14,2},{40,3}}){
            Route r=new Route();r.first();
            MotionTracker.State expect = new MotionTracker.State[]{STILL,GROUND_SPEED,FLIGHT_SPEED,HIGH_SPEED}[(int)speeds[1]];
            assertEquals(expect,r.travel(speeds[0],90));
        }
    }
    @Test void teleportCannotPolluteAnActiveExperimentOrImmediatelyLearn(){
        Route r=new Route();r.first();assertEquals(STILL,r.travel(0,90));
        assertEquals(TRANSIT,r.step(1000));
        assertEquals(TRANSIT,r.travel(0,159));
        assertEquals(STILL,r.travel(0,2));
    }
    @Test void extremeContinuousTravelIsColdAndStopsLearning(){
        Route r=new Route();r.first();assertEquals(STILL,r.travel(0,90));
        assertEquals(TRANSIT,r.travel(80,10));
        assertEquals(TRANSIT,r.travel(80,100));
        assertEquals(TRANSIT,r.travel(0,150));
        assertEquals(STILL,r.travel(0,12));
    }
    @Test void shortBurstsCannotCreateStableMovingCategories(){
        Route r=new Route();r.first();r.travel(0,90);
        for(int i=0;i<3;i++){
            assertEquals(WARMING,r.travel(10,20));
            assertEquals(WARMING,r.travel(0,20));
        }
        assertEquals(STILL,r.travel(0,90));
    }
    @Test void pauseInvalidCoordinateAndWorldResetStartColdOrWarming(){
        Route r=new Route();r.first();r.travel(0,90);
        r.now+=2_000_000_000L;assertEquals(TRANSIT,r.tracker.observe(r.now,r.x,0,0,SUSTAINED));
        r.tracker.reset();assertEquals(WARMING,r.first());
        assertEquals(WARMING,r.tracker.observe(r.now+TICK,Double.NaN,0,0,SUSTAINED));
        assertEquals(WARMING,r.first());
    }
    @Test void arbitraryNegativeMonotonicOriginDoesNotLookLikeTravel(){
        MotionTracker tracker=new MotionTracker();long now=-8_000_000_000_000L;
        assertEquals(WARMING,tracker.observe(now,0,0,0,SUSTAINED));
        for(int i=0;i<89;i++) {
            now+=TICK;
            assertNotEquals(TRANSIT,tracker.observe(now,0,0,0,SUSTAINED));
        }
        assertEquals(STILL,tracker.observe(now+TICK,0,0,0,SUSTAINED));
    }
    @Test void catchupTicksAreAggregatedOverRealElapsedTime(){
        MotionTracker t=new MotionTracker();
        long now=0;double x=0;assertEquals(WARMING,t.observe(now,x,0,0,SUSTAINED));
        MotionTracker.State result=WARMING;
        for(int i=0;i<20;i++){
            for(int j=0;j<4;j++){now+=1_000_000; x+=.28; result=t.observe(now,x,0,0,SUSTAINED);}
            now+=196_000_000;result=t.observe(now,x,0,0,SUSTAINED);
        }
        // 5.6 blocks/sec across catch-up bursts, not 280 blocks/sec.
        for(int i=0;i<10;i++){
            for(int j=0;j<4;j++){now+=1_000_000;x+=.28;result=t.observe(now,x,0,0,SUSTAINED);}
            now+=196_000_000;result=t.observe(now,x,0,0,SUSTAINED);
        }
        assertEquals(GROUND_SPEED,result);
    }
}
