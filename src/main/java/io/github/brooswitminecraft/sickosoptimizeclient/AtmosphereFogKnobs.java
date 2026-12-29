package io.github.brooswitminecraft.sickosoptimizeclient;

import java.lang.reflect.Method;
import java.util.List;
import java.util.TreeSet;
import net.neoforged.fml.ModList;

/** Opt-in client fog renderer/quality trials via the provider's public V1 presentation API. */
final class AtmosphereFogKnobs {
    static final String MODE_ID="atmosphere_fog_render_mode",GRID_ID="atmosphere_fog_ray_grid",STEPS_ID="atmosphere_fog_ray_steps";
    private static final String API="io.github.brooswitminecraft.dynamicatmosphere.DynamicAtmosphereClientConfig";

    record Quality(String id,String key,int minimum,int maximum,List<Integer> rungs,int settle) {
        Quality {rungs=List.copyOf(rungs);}
        boolean valid(int value){return value>=minimum&&value<=maximum;}
        boolean rayOnly(){return !id.equals(MODE_ID);}
    }
    static final Quality MODE=new Quality(MODE_ID,"render_mode",0,1,List.of(0,1),12);
    static final Quality GRID=new Quality(GRID_ID,"ray_grid",32,96,List.of(32,48,64,96),12);
    static final Quality STEPS=new Quality(STEPS_ID,"ray_steps",32,256,List.of(32,64,96,128,192,256),12);

    interface Port {
        long acquire(String id);
        int value(String id,long token);
        int effective(String id);
        boolean set(String id,long token,int value);
        boolean commit(String id,long token);
        void release(String id,long token);
        boolean rayReady();
    }
    static List<Knob> discover(Quality quality,int max){
        if(!ModList.get().isLoaded("dynamicatmosphere"))return List.of();
        try {
            Class<?> type=Class.forName(API);
            Method acquire=type.getMethod("acquireOptimizerFogQualityV1",String.class);
            Method value=type.getMethod("optimizerFogQualityValueV1",String.class,long.class);
            Method effective=type.getMethod("optimizerFogQualityEffectiveV1",String.class);
            Method set=type.getMethod("setOptimizerFogQualityV1",String.class,long.class,int.class);
            Method commit=type.getMethod("commitOptimizerFogQualityV1",String.class,long.class);
            Method release=type.getMethod("releaseOptimizerFogQualityV1",String.class,long.class);
            Method ready=type.getMethod("optimizerFogRayMarchReadyV1");
            return acquire(new Port(){
                public long acquire(String k){return (long)invoke(acquire,k);}
                public int value(String k,long t){return (int)invoke(value,k,t);}
                public int effective(String k){return (int)invoke(effective,k);}
                public boolean set(String k,long t,int v){return (boolean)invoke(set,k,t,v);}
                public boolean commit(String k,long t){return (boolean)invoke(commit,k,t);}
                public void release(String k,long t){invoke(release,k,t);}
                public boolean rayReady(){return (boolean)invoke(ready);}
            },quality,max);
        }catch(ReflectiveOperationException|LinkageError|RuntimeException unavailable){return List.of();}
    }
    private static Object invoke(Method m,Object...args){try{return m.invoke(null,args);}catch(ReflectiveOperationException|RuntimeException e){throw new IllegalStateException("Atmosphere fog lease unavailable",e);}}
    static List<Knob> acquire(Port port,Quality q,int max){
        if(!q.valid(max))return List.of();
        long token=0;
        try {
            token=port.acquire(q.key());if(token<=0)return List.of();
            if(!q.valid(port.value(q.key(),token))){port.release(q.key(),token);return List.of();}
            return List.of(new Lease(port,q,token,max));
        }catch(RuntimeException|LinkageError unavailable){if(token>0)try{port.release(q.key(),token);}catch(RuntimeException|LinkageError ignored){}return List.of();}
    }
    private static final class Lease implements Knob {
        private final Port port;private final Quality q;private final long token;private final TreeSet<Integer> rungs;
        private int max;private boolean lost;
        Lease(Port port,Quality q,long token,int max){this.port=port;this.q=q;this.token=token;this.max=max;rungs=new TreeSet<>(q.rungs());rungs.add(max);}
        private int current(){
            if(lost)return -1;
            try {int value=port.value(q.key(),token);if(q.valid(value))return value;}catch(RuntimeException|LinkageError ignored){}
            release();return -1;
        }
        public String id(){return q.id();}
        public boolean persisted(){return false;}
        public boolean manuallyChanged(){return !q.valid(current());}
        public int settleSeconds(){return q.settle();}
        public boolean sampleReady(){
            if(manuallyChanged())return false;
            try{int mode=port.effective(MODE.key());return mode==0&&!q.rayOnly()||mode==1&&port.rayReady();}
            catch(RuntimeException|LinkageError ignored){return false;}
        }
        public boolean available(){return !manuallyChanged()&&(!q.rayOnly()||sampleReady());}
        public String get(){return Integer.toString(current());}
        public String next(String before,TrialPolicy.Direction direction){
            if(!available()||direction==TrialPolicy.Direction.HOLD)return null;
            try{int value=Integer.parseInt(before);if(!q.valid(value))return null;Integer next=direction==TrialPolicy.Direction.UP?rungs.higher(value):rungs.lower(value);
                return next==null||(direction==TrialPolicy.Direction.UP&&next>max)?null:Integer.toString(next);
            }catch(NumberFormatException invalid){return null;}
        }
        public boolean set(String value){return available()&&write(value);}
        public boolean restore(String value){return !manuallyChanged()&&write(value);}
        private boolean write(String value){
            try{int next=Integer.parseInt(value);if(!q.valid(next))return false;return port.set(q.key(),token,next)&&current()==next;}
            catch(NumberFormatException invalid){return false;}
            catch(RuntimeException|LinkageError unavailable){release();return false;}
        }
        public boolean commitAccepted(){
            // The candidate's measured window has already passed sampleReady. A mode
            // reapplication can need another render before reporting backend readiness.
            if(manuallyChanged())return false;
            int value=current();try{return port.commit(q.key(),token)&&current()==value;}catch(RuntimeException|LinkageError unavailable){return false;}
        }
        public void release(){if(lost)return;lost=true;try{port.release(q.key(),token);}catch(RuntimeException|LinkageError ignored){}}
    }
}
