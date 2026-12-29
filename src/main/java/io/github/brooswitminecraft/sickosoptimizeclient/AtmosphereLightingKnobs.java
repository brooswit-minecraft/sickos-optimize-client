package io.github.brooswitminecraft.sickosoptimizeclient;

import java.lang.reflect.Method;
import java.util.List;
import java.util.TreeSet;
import net.neoforged.fml.ModList;

/** Optional V1 work scheduling lease; never reduces eventual illumination quality. */
final class AtmosphereLightingKnobs {
    static final String ID = "atmosphere_lighting_work";
    private static final String API = "io.github.brooswitminecraft.dynamicatmosphere.WorldIlluminationConfig";

    interface Port {
        long acquire();
        int value(long token);
        boolean set(long token,int value);
        void release(long token);
        default boolean supportsCommit(){return false;}
        default boolean commit(long token){return false;}
        int pending();
    }

    static List<Knob> discover(int max) {
        if (!ModList.get().isLoaded("dynamicatmosphere")) return List.of();
        try {
            Class<?> type=Class.forName(API);
            Method acquire=type.getMethod("acquireOptimizerLightingWorkV1");
            Method value=type.getMethod("optimizerLightingWorkValueV1",long.class);
            Method set=type.getMethod("setOptimizerLightingWorkV1",long.class,int.class);
            Method release=type.getMethod("releaseOptimizerLightingWorkV1",long.class);
            Method commit=OptionalCommit.find(type,"commitOptimizerLightingWorkV1",long.class);
            Method pending=Class.forName("io.github.brooswitminecraft.dynamicatmosphere.client.lighting.WorldIlluminationClient").getMethod("optimizerLightingWorkPendingV1");
            return acquire(new Port() {
                public long acquire(){return (long)invoke(acquire);}
                public int value(long token){return (int)invoke(value,token);}
                public boolean set(long token,int v){return (boolean)invoke(set,token,v);}
                public void release(long token){invoke(release,token);}
                public boolean supportsCommit(){return commit!=null;}
                public boolean commit(long token){return commit!=null&&(boolean)invoke(commit,token);}
                public int pending(){return (int)invoke(pending);}
            },max);
        } catch(ReflectiveOperationException|LinkageError|RuntimeException unavailable){return List.of();}
    }

    private static Object invoke(Method m,Object...args) {
        try{return m.invoke(null,args);}
        catch(ReflectiveOperationException|RuntimeException e){throw new IllegalStateException("Atmosphere lighting work lease unavailable",e);}
    }

    static List<Knob> acquire(Port port,int max) {
        if(max<1||max>32)return List.of();
        long token=0;
        try {
            token=port.acquire();
            if(token<=0)return List.of();
            int value=port.value(token);
            if(value<1||value>32){port.release(token);return List.of();}
            return List.of(new Lease(port,token,max));
        }catch(RuntimeException|LinkageError unavailable){
            if(token>0)try{port.release(token);}catch(RuntimeException|LinkageError ignored){}
            return List.of();
        }
    }

    private static final class Lease implements Knob {
        private final Port port;
        private final long token;
        private int max;
        private final TreeSet<Integer> rungs=new TreeSet<>(List.of(1,2,3,4,6,8,12,16,24,32));
        private boolean lost;
        private String acceptedSessionValue;
        Lease(Port port,long token,int max){this.port=port;this.token=token;this.max=max;rungs.add(max);}
        private int current(){
            if(lost)return -1;
            try{
                int v=port.value(token);
                if(v<1||v>32){release();return -1;}
                return v;
            }catch(RuntimeException|LinkageError unavailable){release();return -1;}
        }
        public String id(){return ID;}
        public boolean persisted(){return false;}
        public int settleSeconds(){return 12;}
        public boolean sampleReady(){
            if(lost)return false;
            try { return port.pending()==0; }
            catch(RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean available(){return current()>0;}
        public boolean manuallyChanged(){return !available();}
        public String get(){return Integer.toString(current());}
        public String next(String value,TrialPolicy.Direction direction){
            if(!available()||direction==TrialPolicy.Direction.HOLD)return null;
            try {
                int v=Integer.parseInt(value);
                if(v<1||v>32)return null;
                Integer target=direction==TrialPolicy.Direction.UP?rungs.higher(v):rungs.lower(v);
                return target==null||(direction==TrialPolicy.Direction.UP&&target>max)?null:Integer.toString(target);
            }catch(NumberFormatException invalid){return null;}
        }
        public boolean set(String value){
            if(!available())return false;
            try{
                int v=Integer.parseInt(value);
                if(v<1||v>32)return false;
                if(!port.set(token,v)){release();return false;}
                if(current()!=v){release();return false;}
                return true;
            }catch(NumberFormatException invalid){return false;}
            catch(RuntimeException|LinkageError unavailable){release();return false;}
        }
        public void updateLimit(double max){if(Double.isFinite(max)&&max>=1&&max<=32&&max==Math.rint(max)){this.max=(int)max;rungs.add(this.max);}}
        public boolean commitAccepted(){
            if(!available())return false;
            String accepted=get();
            try {
                if(port.supportsCommit()) {
                    if(!port.commit(token)||!accepted.equals(get()))return false;
                    acceptedSessionValue=null; // provider durably saved the new baseline
                } else acceptedSessionValue=accepted; // legacy provider: retain owned override in this session
                return true;
            }catch(RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean freezeAccepted(){
            return acceptedSessionValue!=null&&!manuallyChanged()
                &&(acceptedSessionValue.equals(get())||restore(acceptedSessionValue));
        }
        public void release(){
            if(lost)return;
            try{port.release(token);}catch(RuntimeException|LinkageError ignored){}
            lost=true;
        }
    }
}
