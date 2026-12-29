package es.codeoverdose.gym;
import java.util.Arrays;
final class LocalKeyboardAdmissionSelfTest {
    static int tests=0;
    static void ok(boolean value){tests++;if(!value)throw new AssertionError("Keyboard admission case "+tests);}
    static void rejected(Runnable action){tests++;try{action.run();}catch(IllegalStateException expected){return;}throw new AssertionError("Keyboard negative accepted "+tests);}
    public static void main(String[] args){
        Boolean[] values={null,Boolean.FALSE,Boolean.TRUE};
        for(Boolean w:values)for(Boolean i:values){
            int expected=w==null||i==null||!w.equals(i)?-1:w?1:0;
            ok(LocalKeyboardAdmission.imeDecision(w,i)==expected);
        }
        ok(LocalKeyboardAdmission.defaultContent(1,1,1,1,"12"));
        for(int n:new int[]{0,2}){
            ok(!LocalKeyboardAdmission.defaultContent(n,1,1,1,"12"));ok(!LocalKeyboardAdmission.defaultContent(1,n,1,1,"12"));
            ok(!LocalKeyboardAdmission.defaultContent(1,1,n,1,"12"));ok(!LocalKeyboardAdmission.defaultContent(1,1,1,n,"12"));
        }
        for(String value:new String[]{null,"10","012","12 "})ok(!LocalKeyboardAdmission.defaultContent(1,1,1,1,value));
        ok(LocalKeyboardAdmission.shownDialogValue("12","12"));
        ok(LocalKeyboardAdmission.shownDialogValue("10","10"));
        for(String value:new String[]{null,"12","010","10 "})ok(!LocalKeyboardAdmission.shownDialogValue(value,"10"));
        for(String value:new String[]{null,"10","012","12 "})ok(!LocalKeyboardAdmission.shownDialogValue(value,"12"));
        for(String expected:new String[]{null,"501"," 10"})ok(!LocalKeyboardAdmission.shownDialogValue(expected,expected));
        // Strict pre-tap remains unchanged. Only non-action markers in
        // the proven IME-shown native phase can be absent.
        ok(LocalKeyboardAdmission.semanticMarker(0,false,true));
        ok(LocalKeyboardAdmission.semanticMarker(1,true,true));
        ok(!LocalKeyboardAdmission.semanticMarker(0,false,false));
        ok(!LocalKeyboardAdmission.semanticMarker(1,false,true));
        ok(!LocalKeyboardAdmission.semanticMarker(1,true,false));
        ok(!LocalKeyboardAdmission.semanticMarker(2,true,true));
        ok(!LocalKeyboardAdmission.semanticMarker(-1,false,true));
        // Construct the actual semantic payload and role predicates that
        // feed the admitted marker, instead of only toggling a synthetic flag.
        String literal="Guardar predeterminado";
        ok(payload(literal,true,literal,null,null,literal,null,null));
        ok(payload(literal,true,literal,null,null,null,literal,null));
        ok(payload(literal,true,null,literal,null,literal,null,null));
        ok(payload(literal,true,literal,null,null,null,null,null));
        ok(payload(literal,true,literal,"stable",null,literal,"stable",null));
        ok(!payload(literal,true,literal,null,null,literal,"unexpected",null));
        ok(!payload(literal,true,literal,null,null,literal,null,"unexpected"));
        ok(!payload(literal,true,literal,null,null,"unexpected",literal,null));
        ok(!payload(literal,true,literal,null,null,literal,literal,null));
        ok(!payload(literal,true,literal,null,null,null,null,literal));
        ok(!payload(literal,true,literal,"stable",null,null,"stable",null));
        ok(!payload(literal,true,literal,"stable",null,"stable",literal,null));
        ok(!payload(literal,true,literal,null,"old hint",literal,null,"changed hint"));
        ok(payload(literal,true,literal,null,"old hint",literal,null,"old hint"));
        ok(payload(literal,false,null,"container",null,null,"container",null));
        ok(payload(literal,false,null,"container",null,null,null,null));
        ok(!payload(literal,false,null,"container",null,null,literal,null));
        ok(!payload(literal,false,null,"container",null,null,"container","new hint"));
        ok(!payload(literal,false,null,"container",null,"container",null,null));
        boolean[] passiveRole={false,false,false,false,false};
        boolean[] actionRole={false,false,false,true,true};
        ok(role(passiveRole,passiveRole));ok(role(actionRole,actionRole));ok(role(actionRole,passiveRole));
        for(int i=0;i<passiveRole.length;i++){
            boolean[] changedRole=passiveRole.clone();changedRole[i]=true;
            ok(!role(passiveRole,changedRole));
        }
        for(int i=0;i<3;i++){
            boolean[] changedRole=actionRole.clone();changedRole[i]=true;
            ok(!role(actionRole,changedRole));
        }
        ok(!LocalKeyboardAdmission.semanticMarker(1,true,
            payload(literal,true,literal,null,null,literal,"contradiction",null) && role(actionRole,actionRole)));
        ok(!LocalKeyboardAdmission.semanticMarker(1,true,
            payload(literal,true,literal,null,null,literal,null,null) && role(passiveRole,actionRole)));
        ok(!LocalKeyboardAdmission.semanticMarker(1,true,
            payload(literal,true,literal,null,null,literal,null,null) && role(actionRole,new boolean[]{false,true,false,true,true})));
        boolean[] shownFlags=new boolean[12];Arrays.fill(shownFlags,true);
        ok(shownDialog(1,1,shownFlags));
        for(int i=0;i<shownFlags.length;i++){shownFlags[i]=false;ok(!shownDialog(1,1,shownFlags));shownFlags[i]=true;}
        for(int n:new int[]{-1,0,2}){ok(!shownDialog(n,1,shownFlags));ok(!shownDialog(1,n,shownFlags));}
        boolean[] postFlags=new boolean[5];Arrays.fill(postFlags,true);
        ok(postReturn(1,1,1,true,"14","10",true,postFlags));
        ok(postReturn(1,1,0,false,"14","10",false,postFlags));
        ok(postReturn(1,1,1,true,"14","10",false,postFlags));
        for(int i=0;i<postFlags.length;i++){
            postFlags[i]=false;
            ok(!postReturn(1,1,1,true,"14","10",true,postFlags));
            ok(!postReturn(1,1,0,false,"14","10",false,postFlags));
            postFlags[i]=true;
        }
        for(int n:new int[]{0,2}){
            ok(!postReturn(n,1,1,true,"14","10",true,postFlags));
            ok(!postReturn(1,n,1,true,"14","10",true,postFlags));
        }
        ok(!postReturn(1,1,0,false,"14","10",true,postFlags));
        ok(!postReturn(1,1,2,true,"14","10",true,postFlags));
        ok(!postReturn(1,1,1,false,"14","10",true,postFlags));
        ok(!postReturn(1,1,1,true,"501","10",true,postFlags));
        ok(!postReturn(1,1,1,true,"14","9",true,postFlags));
        ok(!postReturn(1,1,1,true,null,"10",true,postFlags));
        ok(!postReturn(1,1,1,true,"14",null,true,postFlags));
        // Actual higher Window bounding-box exception: only coherent,
        // available, nonempty, same-bounds, positively disjoint Region.
        ok(LocalKeyboardAdmission.higherRegionSafe(true,true,true,true,true));
        ok(!LocalKeyboardAdmission.higherRegionSafe(false,true,true,true,true));
        ok(!LocalKeyboardAdmission.higherRegionSafe(true,false,true,true,true));
        ok(!LocalKeyboardAdmission.higherRegionSafe(true,true,false,true,true));
        ok(!LocalKeyboardAdmission.higherRegionSafe(true,true,true,false,true));
        ok(!LocalKeyboardAdmission.higherRegionSafe(true,true,true,true,false));
        ok(!LocalKeyboardAdmission.higherRegionSafe(true,true,true,true,null));
        // Concrete observed 20px top clip plus 4px margin, actual slop and
        // opposing measured slack: no full page, no under/over travel.
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,24,8,221)==48);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,43,8,221)==52);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,56,8,221)==-1);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,24,8,47)==-1);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,24,8,48)==48);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,0,8,221)==-1);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,24,0,221)==-1);
        ok(LocalKeyboardAdmission.topCorrectionTravel(64,48,24,8,221)==-1);
        ok(LocalKeyboardAdmission.topCorrectionTravel(48,64,Integer.MAX_VALUE,8,221)==-1);
        ok(LocalKeyboardAdmission.topProgress(188,258,231,301,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,258,188,258,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,258,182,252,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,258,211,281,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,258,410,480,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,258,231,302,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(210,280,231,301,208,483,4));
        ok(!LocalKeyboardAdmission.topProgress(188,200,231,243,208,483,4));
        boolean[] tapFlags=new boolean[6];Arrays.fill(tapFlags,true);ok(preTap(tapFlags));
        for(int i=0;i<tapFlags.length;i++){tapFlags[i]=false;ok(!preTap(tapFlags));tapFlags[i]=true;}
        boolean[] flags=new boolean[10];Arrays.fill(flags,true);
        ok(field(flags));
        for(int i=0;i<flags.length;i++){flags[i]=false;ok(!field(flags));flags[i]=true;}
        Object a=new Object(),b=new Object();
        LocalKeyboardAdmission.Stability s=new LocalKeyboardAdmission.Stability(0);
        ok(!s.observe(0,a,true));ok(!s.observe(199,a,true));ok(s.observe(200,a,true));ok(s.stableMs(201)==201);
        s.arm(202,a);rejected(()->s.arm(203,a));rejected(()->s.observe(204,a,true));
        LocalKeyboardAdmission.Stability changed=new LocalKeyboardAdmission.Stability(0);
        ok(!changed.observe(0,a,true));ok(!changed.observe(199,b,true));ok(!changed.observe(398,b,true));ok(changed.observe(399,b,true));
        rejected(()->changed.arm(400,a));changed.arm(401,b);
        LocalKeyboardAdmission.Stability reset=new LocalKeyboardAdmission.Stability(0);
        ok(!reset.observe(0,a,true));ok(!reset.observe(199,a,false));ok(!reset.observe(200,a,true));ok(!reset.observe(399,a,true));ok(reset.observe(400,a,true));
        LocalKeyboardAdmission.Stability nil=new LocalKeyboardAdmission.Stability(0);
        ok(!nil.observe(0,a,true));ok(!nil.observe(199,null,true));ok(!nil.observe(200,a,true));rejected(()->nil.arm(399,a));
        LocalKeyboardAdmission.Stability deadline=new LocalKeyboardAdmission.Stability(0);
        ok(!deadline.observe(4800,a,true));rejected(()->deadline.observe(5000,a,true));
        LocalKeyboardAdmission.Stability deadline2=new LocalKeyboardAdmission.Stability(0);
        ok(!deadline2.observe(0,a,true));ok(deadline2.observe(200,a,true));rejected(()->deadline2.arm(5000,a));
        LocalKeyboardAdmission.Stability backwards=new LocalKeyboardAdmission.Stability(10);
        rejected(()->backwards.observe(9,a,true));rejected(()->new LocalKeyboardAdmission.Stability(-1));
        rejected(()->new LocalKeyboardAdmission.Stability(Long.MAX_VALUE));
        System.out.println("Local keyboard admission self-test: "+tests+" cases passed");
    }
    static boolean payload(String literal,boolean knownLabel,String ot,String od,String oh,String t,String d,String h){
        return LocalKeyboardAdmission.markerPayload(literal,knownLabel,ot,od,oh,t,d,h);
    }
    static boolean role(boolean[] old,boolean[] now){
        return LocalKeyboardAdmission.markerRole(old[0],old[1],old[2],old[3],old[4],now[0],now[1],now[2],now[3],now[4]);
    }
    static boolean shownDialog(int count,int visible,boolean[] f){return LocalKeyboardAdmission.shownDialogField(count,visible,f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11]);}
    static boolean postReturn(int reps,int load,int focus,boolean focusedRep,String loadValue,String repsValue,boolean shown,boolean[] f){
        return LocalKeyboardAdmission.postReturnFields(reps,load,focus,focusedRep,loadValue,repsValue,shown,f[0],f[1],f[2],f[3],f[4]);
    }
    static boolean preTap(boolean[] f){return LocalKeyboardAdmission.preTap(f[0],f[1],f[2],f[3],f[4],f[5]);}
    static boolean field(boolean[] f){return LocalKeyboardAdmission.field(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9]);}
}
