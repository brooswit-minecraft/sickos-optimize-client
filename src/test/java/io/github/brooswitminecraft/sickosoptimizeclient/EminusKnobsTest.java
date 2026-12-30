package io.github.brooswitminecraft.sickosoptimizeclient;

import java.util.EnumMap;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class EminusKnobsTest {
    static final class Fake implements EminusKnobs.Port {
        final EnumMap<EminusKnobs.Setting,String> state=new EnumMap<>(EminusKnobs.Setting.class);
        final EnumMap<EminusKnobs.Setting,String> saved=new EnumMap<>(EminusKnobs.Setting.class);
        boolean current=true,ready=true,limited=false,failOnce=false;
        int changes;
        Fake(){state.put(EminusKnobs.Setting.RANGE,"1");state.put(EminusKnobs.Setting.DETAIL,"MINIMAL");saved.putAll(state);}
        public boolean current(){return current;}
        public boolean rendererReady(){return ready;}
        public boolean detailLimited(){return limited;}
        public String get(EminusKnobs.Setting setting){return state.get(setting);}
        public boolean apply(EminusKnobs.Setting setting,String value){
            if(!current)return false;state.put(setting,value);changes++;
            if(failOnce){failOnce=false;return false;}
            saved.put(setting,value);return true;
        }
        public boolean savedEquals(EminusKnobs.Setting setting,String value){return value.equals(saved.get(setting));}
    }

    @Test void exactVersionBoundsRanksAndOptionalDetail(@TempDir Path dir){
        assertTrue(EminusKnobs.compatibleVersion("0.12.1"));assertFalse(EminusKnobs.compatibleVersion("0.12.2"));
        var p=new Fake();var j=EminusKnobs.journal(dir);
        var knobs=EminusKnobs.acquire(p,j,8,2,true);assertEquals(2,knobs.size());
        var range=knobs.getFirst();var detail=knobs.getLast();
        assertEquals("2",range.next("1",TrialPolicy.Direction.UP));assertNull(range.next("1",TrialPolicy.Direction.DOWN));
        assertNull(range.next("8",TrialPolicy.Direction.UP));assertEquals("15",range.next("16",TrialPolicy.Direction.DOWN));
        assertEquals("LOW",detail.next("MINIMAL",TrialPolicy.Direction.UP));assertEquals("HIGH",detail.next("ULTRA",TrialPolicy.Direction.DOWN));
        assertNull(detail.next("MEDIUM",TrialPolicy.Direction.UP));assertNull(detail.next("MINIMAL",TrialPolicy.Direction.DOWN));
        assertFalse(range.set("0"));assertFalse(range.set("65"));assertFalse(detail.set("HIGHER"));
        assertEquals(0,p.changes);assertEquals(1,EminusKnobs.acquire(p,j,8,2,false).size());
    }
    @Test void providerPersistedTrialJournalAndMatchedCommit(@TempDir Path dir)throws Exception{
        var p=new Fake();var j=EminusKnobs.journal(dir);var range=EminusKnobs.acquire(p,j,8,2,true).getFirst();
        assertTrue(range.set("2"));assertEquals(new TrialJournal.Pending(range.id(),"1","2"),j.read());assertTrue(p.savedEquals(EminusKnobs.Setting.RANGE,"2"));
        assertTrue(range.restore("1"));assertNull(j.read());assertTrue(p.savedEquals(EminusKnobs.Setting.RANGE,"1"));
        assertTrue(range.set("2"));assertTrue(range.commitAccepted());assertNull(j.read());
        range.release();assertTrue(p.savedEquals(EminusKnobs.Setting.RANGE,"2"));
        assertTrue(EminusKnobs.recover(p,j));assertEquals("2",range.get());
    }
    @Test void interruptedCandidateRollsBackAndPreservesIndependentEdit(@TempDir Path dir)throws Exception{
        var p=new Fake();var j=EminusKnobs.journal(dir);var range=EminusKnobs.acquire(p,j,8,2,true).getFirst();
        assertTrue(range.set("2"));p.ready=false;
        assertTrue(EminusKnobs.recover(p,j));assertEquals("1",range.get());assertNull(j.read());
        p.ready=true;assertTrue(range.set("2"));
        p.apply(EminusKnobs.Setting.RANGE,"3");
        assertTrue(EminusKnobs.recover(p,j));assertEquals("3",range.get());assertNull(j.read());
        assertTrue(range.set("4"));p.current=false;
        assertFalse(EminusKnobs.recover(p,j));assertNotNull(j.read());assertTrue(range.manuallyChanged());
    }
    @Test void failedProviderSaveRollsBackAndHigherQualityMustNotBeHidden(@TempDir Path dir)throws Exception{
        var p=new Fake();var j=EminusKnobs.journal(dir);var detail=EminusKnobs.acquire(p,j,8,2,true).getLast();
        p.failOnce=true;assertFalse(detail.set("LOW"));assertNull(j.read());assertEquals("MINIMAL",detail.get());
        assertTrue(detail.set("LOW"));p.limited=true;assertFalse(detail.sampleReady());
        p.limited=false;assertTrue(detail.sampleReady());assertTrue(detail.restore("MINIMAL"));
        assertTrue(detail.set("LOW"));assertTrue(detail.commitAccepted());p.limited=true;assertTrue(detail.set("MINIMAL"));assertTrue(detail.sampleReady());assertTrue(detail.restore("LOW"));
    }
    @Test void invalidOrAbsentRecoveryNeverWrites(@TempDir Path dir)throws Exception{
        var p=new Fake();var j=EminusKnobs.journal(dir);j.write(new TrialJournal.Pending("unknown","1","2"));
        assertFalse(EminusKnobs.recover(p,j));assertEquals(0,p.changes);assertNotNull(j.read());
    }

    // Exercise reflection and actual provider-shaped update + save, independent from the fake port.
    public enum Detail {ULTRA,HIGH,MEDIUM,LOW,MINIMAL}
    public record Settings(int farRenderCells,Detail detailDistance,int workers){
        public Settings withFarRenderCells(int n){return new Settings(n,detailDistance,workers);}
        public Settings withDetailDistance(Detail d){return new Settings(farRenderCells,d,workers);}
    }
    public static final class Service {
        static Service current;Path file;Settings settings=new Settings(1,Detail.MINIMAL,2);
        public static Service get(){return current;}
        public Settings getSettings(){return settings;}
        public void update(Settings s){
            settings=s;
            try{Files.writeString(file,"{ // provider comment\n \"far_render_cells\":"+s.farRenderCells()+",\"detail_distance\":\""+s.detailDistance().name().toLowerCase(java.util.Locale.ROOT)+"\",\"worker_threads\":"+s.workers()+"}");}
            catch(java.io.IOException unavailable){throw new RuntimeException(unavailable);}
        }
    }
    public static final class Session {
        static Renderer renderer;public static Renderer getRenderer(){return renderer;}
        public static String getRefusal(){return null;}
    }
    public static final class Renderer { public boolean isDetailLimited(){return false;} }
    @Test void actualReflectionProviderPathAndCommentedConfig(@TempDir Path dir)throws Exception{
        Service.current=new Service();Service.current.file=dir.resolve("eminus.json");
        Service.current.update(Service.current.settings);Session.renderer=new Renderer();
        var p=new EminusKnobs.MenuPort(dir,Service.class,Settings.class,Detail.class,Session.class,Renderer.class);
        var j=EminusKnobs.journal(dir);var knobs=EminusKnobs.acquire(p,j,8,2,true);
        var range=knobs.getFirst();var detail=knobs.getLast();assertTrue(range.set("2"));assertTrue(range.commitAccepted());
        assertTrue(detail.set("LOW"));assertTrue(detail.restore("MINIMAL"));assertEquals(2,Service.current.settings.workers());
        assertTrue(p.savedEquals(EminusKnobs.Setting.RANGE,"2"));assertTrue(p.savedEquals(EminusKnobs.Setting.DETAIL,"MINIMAL"));
        assertTrue(range.set("3"));Session.renderer=null;assertTrue(range.restore("2"));assertNull(j.read());
    }
}
