package io.github.brooswitminecraft.sickosoptimizeclient;

import com.google.gson.JsonParser;
import net.neoforged.fml.ModList;
import java.lang.reflect.Method;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

 /** Exact-version optional native Eminus integration using its public SettingsService and live resize listener. */
final class EminusKnobs {
    static final String PREFIX="eminus_", RANGE_ID=PREFIX+"far_render_cells", DETAIL_ID=PREFIX+"detail_distance";
    static final List<String> DETAIL_RANKS=List.of("MINIMAL","LOW","MEDIUM","HIGH","ULTRA");
    static final String VERSION="0.12.1";
    enum Setting {
        RANGE(RANGE_ID,"far_render_cells"),DETAIL(DETAIL_ID,"detail_distance");
        final String id,jsonKey;
        Setting(String id,String jsonKey){this.id=id;this.jsonKey=jsonKey;}
        boolean valid(String value) {
            if(this==DETAIL)return DETAIL_RANKS.contains(value);
            try {int n=Integer.parseInt(value);return n>=1&&n<=64&&Integer.toString(n).equals(value);}
            catch(NumberFormatException invalid){return false;}
        }
        int rank(String value){return this==DETAIL?DETAIL_RANKS.indexOf(value):Integer.parseInt(value);}
        static Setting fromId(String id){for(var s:values())if(s.id.equals(id))return s;return null;}
    }

    interface Port {
        boolean current();
        boolean rendererReady();
        boolean detailLimited();
        String get(Setting setting);
        /** Provider update also writes the config and notifies live renderer listeners. */
        boolean apply(Setting setting,String value);
        boolean savedEquals(Setting setting,String value);
    }
    static boolean compatibleVersion(String version){return VERSION.equals(version);}
    private static Port discoverPort(Path directory){
        try {
            String installed=ModList.get().getModContainerById("eminus").map(c->c.getModInfo().getVersion().toString()).orElse("");
            if(!compatibleVersion(installed))return null;
            return new MenuPort(directory);
        }catch(ReflectiveOperationException|LinkageError|RuntimeException unavailable){return null;}
    }
    static TrialJournal journal(Path directory){return new TrialJournal(directory.resolve("sickosoptimizeclient-eminus-pending.properties"));}

    /** A failed recovery blocks only Eminus; the ordinary optimizer and its independent journal continue. */
    static boolean recover(Path directory){
        var journal=journal(directory);
        try{if(journal.read()==null)return true;}catch(IOException invalid){return false;}
        Port port=discoverPort(directory);
        return port!=null&&recover(port,journal);
    }
    static boolean recover(Port port,TrialJournal journal){
        try{
            var pending=journal.read();if(pending==null)return true;
            Setting setting=Setting.fromId(pending.key());
            if(setting==null||!setting.valid(pending.before())||!setting.valid(pending.after())||!port.current())return false;
            String current=port.get(setting);
            if(!setting.valid(current))return false;
            if(current.equals(pending.after())){
                if(!port.apply(setting,pending.before())||!port.savedEquals(setting,pending.before()))return false;
            }else if(!port.savedEquals(setting,current))return false;
            // A different independently saved value is not owned by this interrupted trial.
            journal.clear();return true;
        }catch(IOException|RuntimeException|LinkageError unavailable){return false;}
    }
    static List<Knob> discover(Path directory,int maxCells,int maxDetail,boolean detail){
        var journal=journal(directory);Port port=discoverPort(directory);
        if(port==null||!recover(port,journal))return List.of();
        return acquire(port,journal,maxCells,maxDetail,detail);
    }
    static List<Knob> acquire(Port port,TrialJournal journal,int maxCells,int maxDetail,boolean detail){
        if(!port.current()||!port.rendererReady())return List.of();
        var knobs=new ArrayList<Knob>();
        if(maxCells>=1&&maxCells<=64&&Setting.RANGE.valid(port.get(Setting.RANGE)))knobs.add(new Adapter(port,journal,Setting.RANGE,maxCells));
        if(detail&&maxDetail>=0&&maxDetail<DETAIL_RANKS.size()&&Setting.DETAIL.valid(port.get(Setting.DETAIL)))knobs.add(new Adapter(port,journal,Setting.DETAIL,maxDetail));
        return List.copyOf(knobs);
    }

    static final class MenuPort implements Port {
        private final Path config;
        private final Method serviceGet,settingsGet,update,range,detail,withRange,withDetail,renderer,refusal,limited;
        private final Object service;
        private final Class<?> detailType;
        MenuPort(Path directory)throws ReflectiveOperationException{
            this(directory,Class.forName("com.eminus.settings.SettingsService"),Class.forName("com.eminus.settings.Settings"),
                Class.forName("com.eminus.settings.DetailDistance"),Class.forName("com.eminus.client.session.ClientSession"),Class.forName("com.eminus.client.render.far.FarRenderer"));
        }
        MenuPort(Path directory,Class<?> serviceType,Class<?> settingsType,Class<?> detailType,Class<?> sessionType,Class<?> renderType)throws ReflectiveOperationException {
            config=directory.resolve("eminus.json");this.detailType=detailType;
            if(!detailType.isEnum()||!List.of("ULTRA","HIGH","MEDIUM","LOW","MINIMAL").equals(java.util.Arrays.stream(detailType.getEnumConstants()).map(v->((Enum<?>)v).name()).toList()))throw new IllegalArgumentException("Unsupported detail enum");
            serviceGet=serviceType.getMethod("get");service=serviceGet.invoke(null);
            settingsGet=serviceType.getMethod("getSettings");update=serviceType.getMethod("update",settingsType);
            range=settingsType.getMethod("farRenderCells");detail=settingsType.getMethod("detailDistance");
            withRange=settingsType.getMethod("withFarRenderCells",int.class);withDetail=settingsType.getMethod("withDetailDistance",detailType);
            renderer=sessionType.getMethod("getRenderer");refusal=sessionType.getMethod("getRefusal");
            limited=renderType.getMethod("isDetailLimited");
        }
        public boolean current(){try{return service!=null&&serviceGet.invoke(null)==service;}catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return false;}}
        public boolean rendererReady(){try{return current()&&refusal.invoke(null)==null&&renderer.invoke(null)!=null;}catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return false;}}
        public boolean detailLimited(){try{Object r=renderer.invoke(null);return r==null||Boolean.TRUE.equals(limited.invoke(r));}catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return true;}}
        public String get(Setting setting){
            if(!current())return "";
            try{Object value=(setting==Setting.RANGE?range:detail).invoke(settingsGet.invoke(service));
                return value instanceof Enum<?> e?e.name():String.valueOf(value);
            }catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return "";}
        }
        public boolean apply(Setting setting,String value){
            if(!current()||!setting.valid(value))return false;
            try{
                Object old=settingsGet.invoke(service),next;
                if(setting==Setting.RANGE)next=withRange.invoke(old,Integer.parseInt(value));
                else {
                    Object option=java.util.Arrays.stream(detailType.getEnumConstants()).filter(v->((Enum<?>)v).name().equals(value)).findFirst().orElseThrow();
                    next=withDetail.invoke(old,option);
                }
                update.invoke(service,next);
                return value.equals(get(setting))&&savedEquals(setting,value);
            }catch(ReflectiveOperationException|RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean savedEquals(Setting setting,String value){
            try(var reader=Files.newBufferedReader(config)){
                var json=JsonParser.parseReader(reader).getAsJsonObject();
                return value.equals(setting==Setting.RANGE?Integer.toString(json.get(setting.jsonKey).getAsInt()):json.get(setting.jsonKey).getAsString().toUpperCase(Locale.ROOT));
            }catch(IOException|RuntimeException|LinkageError unavailable){return false;}
        }
    }

    private static final class Adapter implements Knob {
        final Port port;final TrialJournal journal;final Setting setting;final int max;
        private String candidateBefore,candidateAfter;
        Adapter(Port port,TrialJournal journal,Setting setting,int max){this.port=port;this.journal=journal;this.setting=setting;this.max=max;}
        public String id(){return setting.id;}
        // Eminus persists every change, using this separate provider journal for
        // absent-mod recovery rather than the vanilla journal/options save path.
        public boolean persisted(){return false;}
        public boolean manuallyChanged(){return !port.current();}
        public boolean available(){return port.current()&&port.rendererReady()&&setting.valid(port.get(setting));}
        public boolean sampleReady(){
            if(!available())return false;
            // Do not accept a quality increase that the provider's own memory limiter hides.
            return candidateBefore==null||candidateAfter==null||!candidateAfter.equals(get())||setting.rank(candidateAfter)<=setting.rank(candidateBefore)||!port.detailLimited();
        }
        public int settleSeconds(){return 30;}
        public String get(){return port.get(setting);}
        public String next(String before,TrialPolicy.Direction direction){
            if(!available()||!setting.valid(before)||direction==TrialPolicy.Direction.HOLD)return null;
            int current=setting.rank(before),n=current+(direction==TrialPolicy.Direction.UP?1:-1);
            if(direction==TrialPolicy.Direction.UP&&n>max)return null;
            if(setting==Setting.RANGE)return n>=1&&n<=64?Integer.toString(n):null;
            return n>=0&&n<DETAIL_RANKS.size()?DETAIL_RANKS.get(n):null;
        }
        public boolean set(String after){
            if(!available()||!setting.valid(after))return false;
            String before=get();if(before.equals(after))return false;
            try{
                if(journal.read()!=null)return false;
                // Write ahead: Eminus's native SettingsService saves each trial immediately.
                journal.write(new TrialJournal.Pending(id(),before,after));
                candidateBefore=before;candidateAfter=after;
                if(port.apply(setting,after)&&after.equals(get())&&port.savedEquals(setting,after))return true;
                recover(port,journal);candidateBefore=null;candidateAfter=null;return false;
            }catch(IOException|RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean restore(String before){
            if(!port.current()||!setting.valid(before))return false;
            try{
                var pending=journal.read();
                if(pending==null||!id().equals(pending.key())||!before.equals(pending.before()))return false;
                if(!recover(port,journal))return false;
                candidateBefore=null;candidateAfter=null;return before.equals(get());
            }catch(IOException|RuntimeException|LinkageError unavailable){return false;}
        }
        public boolean commitAccepted(){
            if(!available())return false;
            try{
                var pending=journal.read();if(pending==null||!id().equals(pending.key())||!pending.after().equals(get())||!port.savedEquals(setting,get()))return false;
                journal.clear();candidateBefore=null;candidateAfter=null;return true;
            }catch(IOException|RuntimeException|LinkageError unavailable){return false;}
        }
    }
}
