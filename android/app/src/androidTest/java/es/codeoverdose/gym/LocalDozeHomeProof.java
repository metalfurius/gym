package es.codeoverdose.gym;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** API36 source-pinned, private text only. Never return raw shell strings/IDs. */
public final class LocalDozeHomeProof {
    private LocalDozeHomeProof() {}
    private static final String PKG="[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*";
    private static final String CLS="[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*";
    private static final Pattern COMPONENT=Pattern.compile("("+PKG+")/(\\.?"+CLS+")");
    private static final Pattern RECORD=Pattern.compile("ActivityRecord\\{(-?[0-9]{1,10}) u0 ([^\\s{}]+) t([0-9]{1,10})\\}");
    private static final Pattern WINDOW=Pattern.compile("Window\\{([0-9a-f]{1,8}) u0 ([^\\r\\n{}]{1,512})\\}");
    private static final Pattern DISPLAY=Pattern.compile("  Display: mDisplayId=([0-9]+)(?: \\(organized\\))?");
    private static final Pattern WINDOW_BLOCK=Pattern.compile("  Window #([0-9]+) (Window\\{[^\\r\\n]+\\}):");
    private static final Pattern WINDOW_DISPLAY=Pattern.compile("0 taskId=([0-9]{1,10}) mSession=.+ mClient=.+");
    private static final Pattern WINDOW_OWNER=Pattern.compile("([0-9]{1,6}) showForAllUsers=(true|false) package=("+PKG+") appop=.+");
    private static final String ACTIVITY_HEADER="ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)";
    private static final String DISPLAY_HEADER="WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)";
    private static final String WINDOW_HEADER="WINDOW MANAGER WINDOWS (dumpsys window windows)";

    public static final class Home {
        private final String pkg, cls;
        private Home(String pkg,String cls){this.pkg=pkg;this.cls=cls;}
        private String shortName(){return pkg+"/"+(cls.startsWith(pkg+".")?cls.substring(pkg.length()):cls);}
        private String fullName(){return pkg+"/"+cls;}
        private boolean same(Home other){return other!=null&&pkg.equals(other.pkg)&&cls.equals(other.cls);}
    }
    public enum Result { NATIVE_NOT_READY, READ_FAILED, ATM_UNSUPPORTED, ATM_NOT_HOME, WMS_UNSUPPORTED,
        WMS_NOT_HOME, FOCUS_BLOCK_UNSUPPORTED, OWNER_MISMATCH, ACTIVITY_MISMATCH, PROVED }
    private static Home component(String raw,boolean shortOnly){
        if(raw==null)return null;
        Matcher m=COMPONENT.matcher(raw);
        if(!m.matches())return null;
        Home h=new Home(m.group(1),m.group(2).startsWith(".")?m.group(1)+m.group(2):m.group(2));
        if(!raw.equals(h.shortName())&&(shortOnly||!raw.equals(h.fullName())))return null;
        return h;
    }
    private static List<String> lines(String raw){
        if(raw==null||raw.indexOf('\r')>=0||raw.indexOf('\0')>=0)return List.of();
        String normalized=raw.endsWith("\n")?raw.substring(0,raw.length()-1):raw;
        return List.of(normalized.split("\n",-1));
    }
    private static String single(List<String> rows,String prefix){
        String value=null;
        for(String row:rows)if(row.startsWith(prefix)){
            if(value!=null)return null;
            value=row.substring(prefix.length());
        }
        return value;
    }
    private static int uniqueIndex(List<String> rows,String exact){
        int index=-1;
        for(int i=0;i<rows.size();i++)if(exact.equals(rows.get(i))){
            if(index>=0)return -1;
            index=i;
        }
        return index;
    }
    private static boolean forbidden(Home home,String ownPackage){
        String name=home.cls.substring(home.cls.lastIndexOf('.')+1);
        return home.pkg.equals(ownPackage)||home.pkg.equals("android")||
            name.equals("ResolverActivity")||name.equals("ChooserActivity")||name.equals("FallbackHome");
    }
    /** Shell --components is canonical short, one resolved row and actual HOME handler list. */
    public static Home resolve(String user,String resolved,String candidates,String ownPackage){
        List<String> users=lines(user),chosen=lines(resolved),eligible=lines(candidates);
        if(users.size()!=1||!users.get(0).equals("0")||chosen.size()!=1||eligible.isEmpty()||eligible.size()>32)return null;
        Home home=component(chosen.get(0),true);
        if(home==null||forbidden(home,ownPackage))return null;
        Set<String> unique=new HashSet<>();
        for(String row:eligible)if(component(row,true)==null||!unique.add(row))return null;
        return unique.contains(home.shortName())?home:null;
    }

    private static final class Activity {
        final String identity,task;
        final Home component;
        Activity(String id,String t,Home c){identity=id;task=t;component=c;}
        boolean same(Activity other){return other!=null&&identity.equals(other.identity)&&task.equals(other.task)&&component.same(other.component);}
    }
    private static Activity record(String raw){
        if(raw==null)return null;
        Matcher m=RECORD.matcher(raw);
        if(!m.matches())return null;
        Home component=component(m.group(2),true);
        if(component==null)return null;
        try{
            Integer.parseInt(m.group(1));
            if(Integer.parseInt(m.group(3))<0)return null;
        }catch(NumberFormatException e){return null;}
        return new Activity(m.group(1),m.group(3),component);
    }

    /**
     * AOSP16 ATM global ResumedActivity + WMS visible-apps display focus and
     * exact visible WindowState block. Title alone is NEVER ownership proof.
     * Dumps are only held here; outcome is a closed ordinal enum.
     */
    public static Result foreground(String atm,String wms,Home home,int ownUid){
        if(home==null)return Result.ATM_UNSUPPORTED;
        List<String> activities=lines(atm),windows=lines(wms);
        if(uniqueIndex(activities,ACTIVITY_HEADER)!=0)return Result.ATM_UNSUPPORTED;
        Activity resumed=record(single(activities,"  ResumedActivity: "));
        if(resumed==null)return Result.ATM_UNSUPPORTED;
        if(!resumed.component.same(home))return Result.ATM_NOT_HOME;
        if(uniqueIndex(windows,DISPLAY_HEADER)!=0)return Result.WMS_UNSUPPORTED;
        int windowHeader=uniqueIndex(windows,WINDOW_HEADER);
        if(windowHeader<2)return Result.WMS_UNSUPPORTED;
        List<String> displayRows=windows.subList(1,windowHeader);
        int displayCount=0,displayIndex=-1;
        for(int i=0;i<displayRows.size();i++){
            String row=displayRows.get(i);
            if(!row.startsWith("  Display:"))continue;
            Matcher dm=DISPLAY.matcher(row);
            if(!dm.matches()||!dm.group(1).equals("0"))return Result.WMS_UNSUPPORTED;
            displayCount++;displayIndex=i;
        }
        if(displayCount!=1)return Result.WMS_UNSUPPORTED;
        List<String> display=displayRows.subList(displayIndex+1,displayRows.size());
        Activity focused=record(single(display,"  mFocusedApp="));
        String focusRaw=single(display,"  mCurrentFocus=");
        if(focused==null||focusRaw==null)return Result.WMS_UNSUPPORTED;
        if(!resumed.same(focused))return Result.WMS_NOT_HOME;
        Matcher wm=WINDOW.matcher(focusRaw);
        if(!wm.matches())return Result.WMS_UNSUPPORTED;
        Home title=component(wm.group(2),false);
        if(title==null||!home.same(title))return Result.WMS_NOT_HOME;
        // Exact full WindowState serialization identifies the actual selected
        // visible-app window, not merely its (potentially chosen) title.
        int wanted=-1,end=windows.size(),expectedIndex=0;
        for(int i=windowHeader+1;i<windows.size();i++){
            String row=windows.get(i);
            if(!row.startsWith("  Window #"))continue;
            Matcher bm=WINDOW_BLOCK.matcher(row);
            if(!bm.matches()||!bm.group(1).equals(Integer.toString(expectedIndex++)))return Result.FOCUS_BLOCK_UNSUPPORTED;
            if(wanted>=0&&end==windows.size())end=i;
            if(focusRaw.equals(bm.group(2))){
                if(wanted>=0)return Result.FOCUS_BLOCK_UNSUPPORTED;
                wanted=i;
            }
        }
        if(wanted<0)return Result.FOCUS_BLOCK_UNSUPPORTED;
        for(int i=wanted+1;i<end;i++){
            String row=windows.get(i);
            // Any following top-level dump heading cannot belong to this WindowState.
            if(row.startsWith("  ")&&!row.startsWith("    ")){end=i;break;}
        }
        List<String> block=windows.subList(wanted+1,end);
        String displayRaw=single(block,"    mDisplayId=");
        String ownerRaw=single(block,"    mOwnerUid=");
        if(displayRaw==null||ownerRaw==null)return Result.FOCUS_BLOCK_UNSUPPORTED;
        Matcher wd=WINDOW_DISPLAY.matcher(displayRaw),wo=WINDOW_OWNER.matcher(ownerRaw);
        if(!wd.matches()||!wo.matches())return Result.FOCUS_BLOCK_UNSUPPORTED;
        if(!wd.group(1).equals(resumed.task))return Result.ACTIVITY_MISMATCH;
        int owner=Integer.parseInt(wo.group(1));
        if(owner>=100000||owner==ownUid||!home.pkg.equals(wo.group(3)))return Result.OWNER_MISMATCH;
        if(!resumed.same(record(single(block,"    mActivityRecord="))))return Result.ACTIVITY_MISMATCH;
        return Result.PROVED;
    }

    private static void must(boolean v){if(!v)throw new IllegalStateException("Local Doze HOME parser self-test failed");}
    /** Source-shaped controls only. Never report these as actual device proof. */
    public static void selfTest(){
        String shortName="com.example.launcher/.Home";
        String fullName="com.example.launcher/com.example.launcher.Home";
        String own="es.codeoverdose.gym.timerqa";
        Home home=resolve("0\n",shortName+"\n",shortName+"\ncom.other/.Home\n",own);
        must(home!=null);
        for(String bad:List.of("","No activity found\n","android/.ResolverActivity\n","com.example.launcher/.FallbackHome\n",own+"/.Main\n",shortName+"\n"+shortName+"\n"))
            must(resolve("0\n",bad,bad,own)==null);
        must(resolve("1\n",shortName,shortName,own)==null);
        must(resolve("0\n",shortName,"com.other/.Home\n",own)==null);
        must(resolve("0\n",shortName,shortName+"\n"+shortName,own)==null);
        String rec="ActivityRecord{123456 u0 "+shortName+" t17}";
        String win="Window{ab12 u0 "+fullName+"}";
        String atm=ACTIVITY_HEADER+"\n  ResumedActivity: "+rec+"\n";
        String wms=DISPLAY_HEADER+"\n  Display: mDisplayId=0\n  mCurrentFocus="+win+"\n  mFocusedApp="+rec+"\n"+
            WINDOW_HEADER+"\n  Window #0 "+win+":\n    mDisplayId=0 taskId=17 mSession=Session{private} mClient=Binder@private\n"+
            "    mOwnerUid=10123 showForAllUsers=false package=com.example.launcher appop=NONE\n    mActivityRecord="+rec+"\n";
        must(foreground(atm,wms,home,10124)==Result.PROVED);
        must(foreground(atm,wms.replace(fullName,shortName),home,10124)==Result.PROVED);
        must(foreground(atm,wms,home,10123)==Result.OWNER_MISMATCH);
        must(foreground(atm.replace(rec,rec.replace("123456","999")),wms,home,10124)==Result.WMS_NOT_HOME);
        must(foreground(atm.replace(" t17}",""),wms,home,10124)==Result.ATM_UNSUPPORTED);
        must(foreground(atm.replace(shortName,"com.other/.Home"),wms,home,10124)==Result.ATM_NOT_HOME);
        for(String bad:List.of(
            wms.replace("mDisplayId=0","mDisplayId=1"),
            wms.replace("  mFocusedApp="+rec,"  mFocusedApp="+rec+"\n  mFocusedApp="+rec),
            wms.replace("  Window #0 "+win+":","  Window #0 Window{cc99 u0 "+fullName+"}:"),
            wms.replace("package=com.example.launcher","package=com.other"),
            wms.replace("taskId=17","taskId=18"),
            wms.replace("    mActivityRecord="+rec,"    mActivityRecord="+rec.replace("123456","999")),
            wms.replace(" u0 "," u1 "),
            wms.replace(fullName,fullName+" EXITING"),
            wms.replace(fullName,"com.example.launcher"),
            wms.replace("    mActivityRecord="+rec,"    mActivityRecord="+rec+"\n    mActivityRecord="+rec),
            wms.replace("    mDisplayId=0 taskId=17 mSession=Session{private} mClient=Binder@private\n",""),
            wms+ "  Window #1 "+win+":\n",
            wms.replace(WINDOW_HEADER,"UNKNOWN")))
            must(foreground(atm,bad,home,10124)!=Result.PROVED);
    }
    public static void main(String[] args){selfTest();System.out.println("Local Doze HOME source parser controls passed");}
}
