package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.Map;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereFogKnobsTest {
    static final class Fake implements AtmosphereFogKnobs.Port {
        final Map<String,Integer> saved=new HashMap<>(Map.of("render_mode",0,"ray_grid",32,"ray_steps",64));
        final Map<String,Integer> effective=new HashMap<>(saved);
        final Map<String,Long> leases=new HashMap<>();long next;boolean ready,refuse;
        public long acquire(String id){if(leases.containsKey(id))return 0;leases.put(id,++next);return next;}
        public int value(String id,long token){return leases.getOrDefault(id,0L)==token?effective(id):-1;}
        public int effective(String id){return effective.getOrDefault(id,-1);}
        public boolean set(String id,long token,int value){if(this.value(id,token)<0)return false;effective.put(id,value);if(id.equals("render_mode"))ready=false;return true;}
        public boolean commit(String id,long token){if(value(id,token)<0||refuse)return false;saved.put(id,effective(id));return true;}
        public void release(String id,long token){if(value(id,token)>=0){leases.remove(id);effective.put(id,saved.get(id));}}
        public boolean rayReady(){return ready;}
    }
    @Test void candidateReadinessAndDurableCommitAfterMatchedControl(){
        var p=new Fake();var k=AtmosphereFogKnobs.acquire(p,AtmosphereFogKnobs.MODE,1).getFirst();
        assertTrue(k.sampleReady());assertEquals("1",k.next("0",TrialPolicy.Direction.UP));
        assertTrue(k.set("1"));assertFalse(k.sampleReady());
        p.ready=true;assertTrue(k.sampleReady());assertTrue(k.restore("0"));assertTrue(k.sampleReady());
        assertTrue(k.set("1"));assertFalse(k.sampleReady());assertTrue(k.commitAccepted());k.release();
        assertEquals(1,p.saved.get("render_mode"));assertEquals(1,p.effective("render_mode"));
    }
    @Test void rayControlsOnlyWhileReadyAndRestoreSafeWhenBackendDrops(){
        var p=new Fake();var k=AtmosphereFogKnobs.acquire(p,AtmosphereFogKnobs.GRID,64).getFirst();
        assertFalse(k.available());assertNull(k.next("32",TrialPolicy.Direction.UP));
        p.effective.put("render_mode",1);p.ready=true;
        assertTrue(k.available());assertEquals("48",k.next("32",TrialPolicy.Direction.UP));
        assertNull(k.next("64",TrialPolicy.Direction.UP));assertTrue(k.set("48"));
        p.ready=false;assertFalse(k.sampleReady());assertFalse(k.set("64"));assertTrue(k.restore("32"));
        k.release();assertEquals(32,p.effective("ray_grid"));
    }
}
