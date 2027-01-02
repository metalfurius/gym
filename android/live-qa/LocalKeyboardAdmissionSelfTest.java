package es.codeoverdose.gym;
import java.util.Arrays;
final class LocalKeyboardAdmissionSelfTest {
    static int tests=0;
    static void ok(boolean value){tests++;if(!value)throw new AssertionError("Keyboard admission case "+tests);}
    static void rejected(Runnable action){tests++;try{action.run();}catch(IllegalStateException expected){return;}throw new AssertionError("Keyboard negative accepted "+tests);}
    static boolean expiryAdmission(boolean[] f,int candidates,int matches){
        return LocalKeyboardAdmission.modalExpiryAdmission(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],candidates,matches);
    }
    public static void main(String[] args){
        Boolean[] values={null,Boolean.FALSE,Boolean.TRUE};
        for(Boolean w:values)for(Boolean i:values){
            int expected=w==null||i==null||!w.equals(i)?-1:w?1:0;
            ok(LocalKeyboardAdmission.imeDecision(w,i)==expected);
        }
        // Before the original SET_TEXT, not merely after the edit, both
        // raw and VM must identify the exact same untouched origin and
        // actual native/focused source. Every clause is necessary.
        boolean[] preScope=new boolean[10];Arrays.fill(preScope,true);ok(typedPreScope(preScope));
        for(int i=0;i<preScope.length;i++){preScope[i]=false;ok(!typedPreScope(preScope));preScope[i]=true;}
        boolean[] preSource=new boolean[6];Arrays.fill(preSource,true);ok(typedPreSource(preSource));
        for(int i=0;i<preSource.length;i++){preSource[i]=false;ok(!typedPreSource(preSource));preSource[i]=true;}
        // The actual just-tapped editable may request IME asynchronously.
        // Focused false/false cannot be already-clear; actual same focus +
        // exactly one bound real IME may arm exactly the existing Back.
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,true,false,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(true,true,1,true,true,true,false,false)==1);
        ok(LocalKeyboardAdmission.typedImeDecision(true,true,1,true,true,true,false,true)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,false,true,false)==0);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,true,false,true)==0);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,false,true,true)==0);
        for(Boolean w:values)for(Boolean i:values)if(w==null || i==null || !w.equals(i)){
            ok(LocalKeyboardAdmission.typedImeDecision(w,i,0,false,true,false,true,false)==-1);
            ok(LocalKeyboardAdmission.typedImeDecision(w,i,1,true,true,true,false,false)==-1);
        }
        for(int count:new int[]{-1,0,2})ok(LocalKeyboardAdmission.typedImeDecision(true,true,count,true,true,true,false,false)==-1);
        for(int count:new int[]{-1,1,2})ok(LocalKeyboardAdmission.typedImeDecision(false,false,count,false,true,false,true,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(true,true,1,false,true,true,false,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,true,true,false,true,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(true,true,1,true,false,true,false,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,false,false,true,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(true,true,1,true,true,false,true,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,true,true,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,false,false,false)==-1);
        ok(LocalKeyboardAdmission.typedImeDecision(false,false,0,false,true,false,false,true)==-1);
        Object clearKey=new Object(),changedKey=new Object();
        LocalKeyboardAdmission.TypedClearStability quiet=new LocalKeyboardAdmission.TypedClearStability(0);
        ok(!quiet.observe(24,clearKey,true));ok(!quiet.observe(523,clearKey,true));
        ok(quiet.observe(524,clearKey,true));ok(quiet.stableMs()==500 && quiet.observations()==3);
        ok(!quiet.observe(525,null,false));ok(quiet.stableMs()==0 && quiet.observations()==0);
        ok(!quiet.observe(550,clearKey,true));ok(!quiet.observe(1049,clearKey,true));
        ok(!quiet.observe(1050,changedKey,true));ok(!quiet.observe(1549,changedKey,true));
        ok(quiet.observe(1550,changedKey,true));
        // Late IME show and reappearance after the sole key reset all
        // clear stability; neither can mint a second key or a no-key proof.
        ok(!quiet.observe(1551,null,false));ok(!quiet.observe(1600,clearKey,true));
        ok(!quiet.observe(2099,clearKey,true));ok(!quiet.observe(2100,null,false));
        ok(!quiet.observe(2150,clearKey,true));ok(quiet.observe(2650,clearKey,true));
        rejected(()->quiet.observe(5000,clearKey,true));rejected(()->quiet.observe(2649,clearKey,true));
        LocalKeyboardAdmission.TypedClearStability late=new LocalKeyboardAdmission.TypedClearStability(0);
        ok(!late.observe(4499,clearKey,true));ok(late.observe(4999,clearKey,true));
        LocalKeyboardAdmission.TypedClearStability tooLate=new LocalKeyboardAdmission.TypedClearStability(0);
        ok(!tooLate.observe(4500,clearKey,true));rejected(()->tooLate.observe(5000,clearKey,true));
        rejected(()->new LocalKeyboardAdmission.TypedClearStability(-1));
        rejected(()->new LocalKeyboardAdmission.TypedClearStability(Long.MAX_VALUE));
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
        ok(LocalKeyboardAdmission.overrideContent(1,1,1,1,"10"));
        for(int n:new int[]{0,2,3}){
            ok(!LocalKeyboardAdmission.overrideContent(n,1,1,1,"10"));ok(!LocalKeyboardAdmission.overrideContent(1,n,1,1,"10"));
            ok(!LocalKeyboardAdmission.overrideContent(1,1,n,1,"10"));ok(!LocalKeyboardAdmission.overrideContent(1,1,1,n,"10"));
        }
        for(String value:new String[]{null,"12","45","010","10 ",""})ok(!LocalKeyboardAdmission.overrideContent(1,1,1,1,value));
        String[] overrideValues={null,"10","12","45","010","045"," 45","45 "};
        for(boolean readback:new boolean[]{false,true}){
            for(String actual:overrideValues)for(String expected:overrideValues){
                String required=readback?"45":"10";
                ok(LocalKeyboardAdmission.overrideShownDialogValue(actual,expected,readback)==
                    (required.equals(actual) && required.equals(expected)));
            }
        }
        ok(!LocalKeyboardAdmission.shownDialogValue("45","45"));
        ok(!LocalKeyboardAdmission.defaultContent(1,1,1,1,"10"));
        ok(LocalKeyboardAdmission.overrideHandlePhase(false,false)); // initial 10 not readback
        ok(LocalKeyboardAdmission.overrideHandlePhase(false,true));
        ok(!LocalKeyboardAdmission.overrideHandlePhase(true,false)); // target45 must bind same/absent handle
        ok(LocalKeyboardAdmission.overrideHandlePhase(true,true));
        // The narrow due transition is never a generic draft mismatch
        // escape: every independent source, scope, clock and edit proof is
        // necessary, exact one candidate and at most seven.
        for(long duration:new long[]{10,12}){
            for(long lateMs:new long[]{0,99,999,1000,4999,5000}){
                long[] c=LocalKeyboardAdmission.modalExpiryCandidates(duration,0,lateMs,lateMs,5000);
                ok(c.length==2+lateMs/1000 && c[0]==duration-1 && c[c.length-1]==duration+lateMs/1000);
                for(int i=1;i<c.length;i++)ok(c[i]==c[i-1]+1);
                ok(Arrays.equals(c,LocalKeyboardAdmission.modalExpiryCandidates(duration,duration*1000-100,lateMs,lateMs,0)));
            }
            for(long lateMs:new long[]{-1,-100,5001,Long.MAX_VALUE}){
                ok(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,lateMs,lateMs,0).length==0);
                ok(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,0,0,lateMs).length==0);
            }
            // The raw sample happened before the next integer second.
            // A slower VM/notification bracket never opens that second.
            ok(Arrays.equals(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,900,1100,100),
                new long[]{duration-1,duration}));
            ok(Arrays.equals(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,1000,1100,100),
                new long[]{duration-1,duration,duration+1}));
            for(long badBracket:new long[]{-1,899,5001,Long.MAX_VALUE})
                ok(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,900,badBracket,100).length==0);
            for(long accum:new long[]{-1,duration*1000-99,Long.MAX_VALUE})
                ok(LocalKeyboardAdmission.modalExpiryCandidates(duration,accum,0,0,0).length==0);
        }
        for(long duration:new long[]{0,9,11,45,Long.MAX_VALUE})
            ok(LocalKeyboardAdmission.modalExpiryCandidates(duration,0,0,0,0).length==0);
        boolean[] expiry=new boolean[11];Arrays.fill(expiry,true);
        for(int candidates=2;candidates<=7;candidates++)ok(expiryAdmission(expiry,candidates,1));
        for(int i=0;i<expiry.length;i++){
            expiry[i]=false;ok(!expiryAdmission(expiry,2,1));expiry[i]=true;
        }
        for(int count:new int[]{-1,0,1,8,100})ok(!expiryAdmission(expiry,count,1));
        for(int count:new int[]{-1,0,2,3,7})ok(!expiryAdmission(expiry,7,count));

        // Preserve the post-raw exact timeline even when draft data is
        // untouched; and accept only the actual untagged production id42.
        ok(LocalKeyboardAdmission.modalExpiryTimeline(true,true));
        ok(!LocalKeyboardAdmission.modalExpiryTimeline(true,false));
        ok(!LocalKeyboardAdmission.modalExpiryTimeline(false,true));
        ok(!LocalKeyboardAdmission.modalExpiryTimeline(false,false));
        ok(LocalKeyboardAdmission.modalExpiryAlert(1,"rest-done",null));
        for(String tag:new String[]{"","foreign","rest-done"})ok(!LocalKeyboardAdmission.modalExpiryAlert(1,"rest-done",tag));
        for(String channel:new String[]{null,"rest-active","foreign"})ok(!LocalKeyboardAdmission.modalExpiryAlert(1,channel,null));
        for(int count:new int[]{0,2,3})ok(!LocalKeyboardAdmission.modalExpiryAlert(count,"rest-done",null));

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
        // Positive actual pinned key/type, never a package/parent guess.
        String markerType="androidx.compose.foundation.text.selection.SelectionHandleInfo";
        ok(LocalKeyboardAdmission.exactSelectionMarker("SelectionHandleInfo",markerType));
        ok(!LocalKeyboardAdmission.exactSelectionMarker("SelectionHandleInfo","arbitrary.Popup"));
        ok(!LocalKeyboardAdmission.exactSelectionMarker("OtherKey",markerType));
        ok(!LocalKeyboardAdmission.exactSelectionMarker("SelectionHandleInfo",null));
        ok(!LocalKeyboardAdmission.exactSelectionMarker(null,markerType));
        ok(LocalKeyboardAdmission.oneSelectionMarker(1,1));
        ok(!LocalKeyboardAdmission.oneSelectionMarker(0,0));
        ok(!LocalKeyboardAdmission.oneSelectionMarker(2,1));
        ok(!LocalKeyboardAdmission.oneSelectionMarker(2,2));
        ok(!LocalKeyboardAdmission.oneSelectionMarker(1,0));
        boolean[] handleFlags=new boolean[14];Arrays.fill(handleFlags,true);ok(handle(handleFlags));
        for(int i=0;i<handleFlags.length;i++){handleFlags[i]=false;ok(!handle(handleFlags));handleFlags[i]=true;}
        Object handleView=new Object(),handleToken=new Object(),otherHandle=new Object();
        ok(LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,handleView,handleToken,5));
        ok(LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,null,null,null));
        ok(LocalKeyboardAdmission.selectionHandleReadback(null,null,null,null,null,null));
        ok(!LocalKeyboardAdmission.selectionHandleReadback(null,null,null,handleView,handleToken,5));
        ok(!LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,otherHandle,handleToken,5));
        ok(!LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,handleView,otherHandle,5));
        ok(!LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,handleView,handleToken,6));
        ok(!LocalKeyboardAdmission.selectionHandleReadback(handleView,handleToken,5,null,handleToken,5));
        boolean[] repsFlags=new boolean[7];Arrays.fill(repsFlags,true);
        ok(repsFocus(1,repsFlags));ok(repsFocus(0,new boolean[7]));ok(!repsFocus(2,repsFlags));ok(!repsFocus(-1,repsFlags));
        for(int i=0;i<repsFlags.length;i++){repsFlags[i]=false;ok(!repsFocus(1,repsFlags));repsFlags[i]=true;}
        // Actual callback event sequence, not a simulated success flag.
        int[] actions={0,2,2,1};int[] pointers={1,1,1,1};
        float[] xs={100,100,100,100},ys={396,410,440,444};
        long[] times={1,20,100,120};boolean[] handled={true,true,true,true};
        ok(drag(actions,pointers,xs,ys,times,handled));
        ok(!drag(new int[]{0,0,2,1},pointers,xs,ys,times,handled));
        ok(!drag(new int[]{0,2,3,1},pointers,xs,ys,times,handled));
        ok(!drag(new int[]{0,2,2,3},pointers,xs,ys,times,handled));
        ok(!drag(actions,new int[]{1,2,1,1},xs,ys,times,handled));
        ok(!drag(actions,pointers,new float[]{100,105,100,100},ys,times,handled));
        ok(!drag(actions,pointers,xs,new float[]{396,410,409,444},times,handled));
        ok(!drag(actions,pointers,xs,new float[]{396,399,404,444},times,handled));
        ok(!drag(actions,pointers,xs,new float[]{396,410,440,442},times,handled));
        ok(!drag(actions,pointers,xs,ys,new long[]{1,20,19,120},handled));
        ok(!drag(actions,pointers,xs,ys,new long[]{-1,20,100,120},handled));
        ok(!drag(actions,pointers,xs,ys,times,new boolean[]{true,false,true,true}));
        ok(!drag(actions,pointers,xs,new float[]{396,Float.NaN,440,444},times,handled));
        ok(!drag(new int[]{0,1},new int[]{1,1},new float[]{100,100},new float[]{396,444},new long[]{1,120},new boolean[]{true,true}));
        // Flattened actual MOVE history precedes each current MOVE;
        // pointer ID/downTime never change and tolerance is exactly zero.
        ok(dragSamples(new int[]{0,2,2,2,1},new int[]{1,1,1,1,1},new int[]{7,7,7,7,7},
            new float[]{100,100,100,100,100},new float[]{396,400,412,439,444},
            new long[]{1,10,30,100,120},new long[]{1,1,1,1,1},new boolean[]{false,true,false,false,false},
            new boolean[]{true,true,true,true,true}));
        ok(!dragSamples(actions,pointers,new int[]{7,8,7,7},xs,ys,times,new long[]{1,1,1,1},new boolean[4],handled));
        ok(!dragSamples(actions,pointers,new int[]{7,7,7,7},xs,ys,times,new long[]{1,2,1,1},new boolean[4],handled));
        ok(!dragSamples(actions,pointers,new int[]{7,7,7,7},xs,ys,times,new long[]{0,0,0,0},new boolean[4],handled));
        ok(!dragSamples(actions,pointers,new int[]{7,7,7,7},xs,ys,times,new long[]{1,1,1,1},new boolean[]{true,false,false,false},handled));
        ok(!dragSamples(actions,pointers,new int[]{7,7,7,7},xs,ys,times,new long[]{1,1,1,1},new boolean[]{false,false,true,false},handled));
        ok(!drag(actions,pointers,new float[]{100,101,100,100},ys,times,handled));
        ok(!drag(actions,pointers,xs,new float[]{395,410,440,444},times,handled));
        ok(!drag(actions,pointers,xs,new float[]{396,410,440,445},times,handled));
        ok(!dragSamples(new int[]{0,2,2,2,1},new int[]{1,1,1,1,1},new int[]{7,7,7,7,7},
            new float[]{100,101,100,100,100},new float[]{396,400,412,439,444},
            new long[]{1,10,30,100,120},new long[]{1,1,1,1,1},new boolean[]{false,true,false,false,false},
            new boolean[]{true,true,true,true,true}));
        ok(!dragSamples(new int[]{0,2,2,2,1},new int[]{1,1,1,1,1},new int[]{7,7,7,7,7},
            new float[]{100,100,100,100,100},new float[]{396,413,412,439,444},
            new long[]{1,10,30,100,120},new long[]{1,1,1,1,1},new boolean[]{false,true,false,false,false},
            new boolean[]{true,true,true,true,true}));
        // All-handled remains the ordinary positive path. Exact actual
        // stationary false MOVE is allowed once only, after slop, between
        // handled current MOVEs. Prior/next packet may have handled history.
        ok(dragCount(actions,pointers,new int[]{7,7,7,7},xs,ys,times,new long[]{1,1,1,1},new boolean[4],handled)==0);
        int[] da={0,2,2,2,2,2,1},dp={1,1,1,1,1,1,1},di={7,7,7,7,7,7,7};
        long[] dt={1,10,20,30,70,100,120},dd={1,1,1,1,1,1,1};
        float[] dx={100,100,100,100,100,100,100},dy={396,400,410,410,415,440,444};
        boolean[] dh={false,true,false,false,true,false,false},okFalse={true,true,true,false,true,true,true};
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,okFalse)==1);
        // The actual previous current was 412.0254 before a handled
        // predecessor packet containing history414/current415. The false
        // duplicate follows 415, next handled current advances to417.
        int[] pa={0,2,2,2,2,2,2,1},pp={1,1,1,1,1,1,1,1},pi={7,7,7,7,7,7,7,7};
        float[] px={100,100,100,100,100,100,100,100},py={396,412.0254f,414,415,415,417,440,444};
        long[] pt={1,10,15,20,30,75,100,120},pd={1,1,1,1,1,1,1,1};
        boolean[] ph={false,false,true,false,false,false,false,false},pf={true,true,true,true,false,true,true,true};
        ok(dragCount(pa,pp,pi,px,py,pt,pd,ph,pf)==1);
        ok(dragCount(pa,pp,pi,px,new float[]{396,415,415,415,415,417,440,444},pt,pd,ph,pf)==-1);
        ok(dragCount(pa,pp,pi,px,new float[]{396,415,415,415,415,417,440,444},pt,pd,new boolean[8],pf)==-1);

        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{true,true,true,true,true,true,true})==0);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{false,true,true,false,true,true,true})==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{true,true,true,false,true,true,false})==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{true,false,true,false,true,true,true})==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{true,true,false,false,true,true,true})==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,dh,new boolean[]{true,true,true,false,false,true,true})==-1);
        ok(dragCount(da,dp,di,dx,new float[]{396,400,404,404,415,440,444},dt,dd,dh,okFalse)==-1); // exactly slop
        ok(dragCount(da,dp,di,dx,new float[]{396,400,403,403,415,440,444},dt,dd,dh,okFalse)==-1); // before slop
        ok(dragCount(da,dp,di,dx,new float[]{396,400,410,410.001f,415,440,444},dt,dd,dh,okFalse)==-1);
        ok(dragCount(da,dp,di,new float[]{100,100,100,100.001f,100,100,100},dy,dt,dd,dh,okFalse)==-1);
        ok(dragCount(da,dp,di,dx,dy,new long[]{1,10,20,20,70,100,120},dd,dh,okFalse)==-1);
        ok(dragCount(da,dp,di,dx,dy,new long[]{1,10,20,30,30,30,120},dd,dh,okFalse)==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,dd,new boolean[]{false,true,true,false,true,false,false},okFalse)==-1); // unhandled packet has history
        ok(dragCount(da,dp,di,dx,dy,dt,dd,new boolean[]{false,true,false,true,true,false,false},okFalse)==-1);
        ok(dragCount(da,dp,di,dx,new float[]{396,400,410,410,410,410,444},dt,dd,dh,okFalse)==-1); // next MOVE must progress
        ok(dragCount(da,dp,new int[]{7,7,7,8,7,7,7},dx,dy,dt,dd,dh,okFalse)==-1);
        ok(dragCount(da,new int[]{1,1,1,2,1,1,1},di,dx,dy,dt,dd,dh,okFalse)==-1);
        ok(dragCount(da,dp,di,dx,dy,dt,new long[]{1,1,1,2,1,1,1},dh,okFalse)==-1);
        ok(dragCount(new int[]{0,2,2,2,2,3,1},dp,di,dx,dy,dt,dd,dh,okFalse)==-1);
        ok(dragCount(actions,pointers,new int[]{7,7,7,7},xs,new float[]{396,410,410,444},times,new long[]{1,1,1,1},new boolean[4],
            new boolean[]{true,true,false,true})==-1); // no following MOVE
        ok(dragCount(new int[]{0,2,2,2,2,2,2,1},new int[]{1,1,1,1,1,1,1,1},new int[]{7,7,7,7,7,7,7,7},
            new float[]{100,100,100,100,100,100,100,100},new float[]{396,410,410,420,420,430,440,444},
            new long[]{1,10,20,30,40,50,100,120},new long[]{1,1,1,1,1,1,1,1},new boolean[8],
            new boolean[]{true,true,false,true,false,true,true,true})==-1); // two distinct stationary misses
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
        boolean[] readback=new boolean[11];Arrays.fill(readback,true);
        ok(postReadback(readback,1440,3)==LocalKeyboardAdmission.COHERENT);
        readback[10]=false;ok(postReadback(readback,1440,3)==LocalKeyboardAdmission.GEOMETRY_ONLY);
        for(int i=0;i<10;i++){
            readback[i]=false;ok(postReadback(readback,1440,3)==LocalKeyboardAdmission.REJECTED);
            readback[10]=true;ok(postReadback(readback,1440,3)==LocalKeyboardAdmission.REJECTED);
            readback[i]=true;readback[10]=false;
        }
        ok(postReadback(readback,4999,7)==LocalKeyboardAdmission.GEOMETRY_ONLY);
        ok(postReadback(readback,5000,7)==LocalKeyboardAdmission.REJECTED);
        ok(postReadback(readback,-1,3)==LocalKeyboardAdmission.REJECTED);
        ok(postReadback(readback,1440,2)==LocalKeyboardAdmission.REJECTED);
        ok(postReadback(readback,1440,8)==LocalKeyboardAdmission.REJECTED);
        ok(postRect(188,258,188,258,188,258));
        ok(postRect(188,258,188,258,227,297));
        ok(postRect(188,258,227,297,227,297));
        ok(!postRect(188,258,227,297,226,296));
        ok(!postRect(188,258,188,258,187,257));
        ok(!postRect(188,258,188,258,227,298));
        ok(!postRect(188,258,188,258,414,484));
        ok(!postRect(138,208,138,208,138,208));
        ok(!postRect(188,258,187,257,227,297));
        ok(!LocalKeyboardAdmission.postDragRect(34,188,155,258,34,188,155,258,35,227,156,297,208,483));
        // Exact platform equality, not object identity or equal hashes.
        final class Source {
            final int id; Source(int i){id=i;}
            @Override public int hashCode(){return 7;}
            @Override public boolean equals(Object o){return o instanceof Source && ((Source)o).id==id;}
        }
        Object bound=new Source(1),sameSource=new Source(1),wrongSource=new Source(2);
        ok(bound!=sameSource && LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,true,true,1,true));
        ok(bound.hashCode()==wrongSource.hashCode() && !LocalKeyboardAdmission.retainedDragIdentity(bound,wrongSource,true,true,true,1,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,null,true,true,true,1,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,false,true,true,1,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,false,true,1,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,true,false,1,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,true,true,0,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,true,true,2,true));
        ok(!LocalKeyboardAdmission.retainedDragIdentity(bound,sameSource,true,true,true,1,false));
        ok(LocalKeyboardAdmission.expectedSetText(true,true));ok(LocalKeyboardAdmission.expectedSetText(false,false));
        ok(!LocalKeyboardAdmission.expectedSetText(true,false));ok(!LocalKeyboardAdmission.expectedSetText(false,true));
        // Noneditable fake description nodes still advertise the
        // standard virtual accessibility cursor selection + both traversal
        // actions; no capability from a genuinely actionable label passes.
        boolean[] passiveFlags={true,true,true,true,true,true,true,true,false,false,false,false,false,true,false,false,false,false};
        ok(passiveActions(4,passiveFlags));
        for(int i=0;i<8;i++){
            if(i==5)continue; // no selection uses the original strict case
            passiveFlags[i]=false;ok(!passiveActions(4,passiveFlags));passiveFlags[i]=true;
        }
        for(int i=8;i<13;i++){
            passiveFlags[i]=true;ok(!passiveActions(4,passiveFlags));passiveFlags[i]=false;
        }
        ok(!passiveActions(2,passiveFlags));ok(!passiveActions(3,passiveFlags));ok(!passiveActions(5,passiveFlags));ok(!passiveActions(65,passiveFlags));ok(!passiveActions(-1,passiveFlags));
        ok(!passiveActions(4,passiveFlags,1));ok(!passiveActions(4,passiveFlags,-1));
        passiveFlags[13]=false;ok(!passiveActions(4,passiveFlags));passiveFlags[13]=true;
        passiveFlags[14]=true;ok(!passiveActions(4,passiveFlags));passiveFlags[14]=false;
        passiveFlags[15]=true;ok(!passiveActions(4,passiveFlags));
        passiveFlags[13]=false;passiveFlags[14]=true;ok(passiveActions(4,passiveFlags));
        passiveFlags[15]=false;ok(!passiveActions(4,passiveFlags));
        passiveFlags[13]=true;passiveFlags[14]=false;
        passiveFlags[16]=true;ok(!passiveActions(4,passiveFlags));passiveFlags[16]=false;
        passiveFlags[17]=true;ok(!passiveActions(4,passiveFlags));passiveFlags[17]=false;
        passiveFlags[5]=false;passiveFlags[2]=false;passiveFlags[3]=false;passiveFlags[4]=false;
        passiveFlags[6]=false;passiveFlags[7]=false;ok(passiveActions(0,passiveFlags));
        passiveFlags[8]=true;ok(!passiveActions(1,passiveFlags));
        // Same coordinates/path/label payload do not excuse a different
        // current source; only positive direct/passive mode change resets.
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,sameSource,true,true,true,true)==LocalKeyboardAdmission.COHERENT);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,sameSource,false,false,true,true)==LocalKeyboardAdmission.COHERENT);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,true,true,true,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,false,false,true,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,false,true,true,true)==LocalKeyboardAdmission.LABEL_CHANGED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,true,false,true,true)==LocalKeyboardAdmission.LABEL_CHANGED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,sameSource,true,false,true,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,true,false,false,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,wrongSource,true,false,true,false)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(bound,null,true,false,true,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,208,286,258,165,228,286,298,165,228,286,298,208,483));
        ok(LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,208,286,258,165,208,286,258,165,188,286,258,208,483));
        ok(!LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,228,286,298,165,227,286,297,165,227,286,297,208,483));
        ok(!LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,208,286,258,165,228,286,299,165,228,286,298,208,483));
        ok(!LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,208,286,258,164,228,286,298,165,228,286,298,208,483));
        ok(!LocalKeyboardAdmission.postDragLabel(165,208,286,258,165,208,286,258,165,207,286,258,165,188,286,258,208,483));
        // A geometry-only observation resets stability rather than counting
        // the visible screenshot or actual unequal bounds as movement.
        LocalKeyboardAdmission.Stability post=new LocalKeyboardAdmission.Stability(0);
        ok(!post.observe(1000,"same",true));
        ok(!post.observe(1199,"same",false));
        ok(!post.observe(1200,"same",true));
        ok(!post.observe(1399,"same",true));
        ok(post.observe(1400,"same",true));
        boolean[] back=new boolean[15];Arrays.fill(back,true);
        back[11]=false;back[13]=false;ok(backReady(back)); // shown + exact same handle
        for(int i=0;i<10;i++){back[i]=false;ok(!backReady(back));back[i]=true;}
        back[14]=false;ok(!backReady(back));back[14]=true;
        back[12]=false;ok(!backReady(back));back[12]=true;
        back[11]=true;ok(!backReady(back));back[11]=false;
        back[10]=false;ok(!backReady(back));back[11]=true;back[12]=false;back[13]=true;ok(backReady(back)); // clear = no key
        back[13]=false;ok(!backReady(back));back[13]=true;
        back[12]=true;ok(!backReady(back));back[12]=false; // no handle waiver in clear phase
        back[10]=true;ok(!backReady(back));
        ok(LocalKeyboardAdmission.physicalTapReturnedInTime(10,10));
        ok(LocalKeyboardAdmission.physicalTapReturnedInTime(10,5009));
        ok(LocalKeyboardAdmission.physicalTapReturnedInTime(10,5010));
        ok(!LocalKeyboardAdmission.physicalTapReturnedInTime(10,5011));
        ok(!LocalKeyboardAdmission.physicalTapReturnedInTime(10,9));
        ok(!LocalKeyboardAdmission.physicalTapReturnedInTime(-1,0));
        ok(!LocalKeyboardAdmission.physicalTapReturnedInTime(Long.MAX_VALUE,Long.MAX_VALUE));
        boolean[] finalBack=new boolean[5];Arrays.fill(finalBack,true);
        ok(finalBackArm(finalBack));
        for(int i=0;i<finalBack.length;i++){finalBack[i]=false;ok(!finalBackArm(finalBack));finalBack[i]=true;}
        // The narrow read-only re-arm is never an input retry.
        boolean[] passiveMiss=new boolean[12];Arrays.fill(passiveMiss,true);ok(peripheralMiss(passiveMiss));
        for(int i=0;i<passiveMiss.length;i++){passiveMiss[i]=false;ok(!peripheralMiss(passiveMiss));passiveMiss[i]=true;}
        boolean[] cancelHard=new boolean[15];Arrays.fill(cancelHard,true);ok(focusedCancel(cancelHard));
        for(int i=0;i<cancelHard.length;i++){cancelHard[i]=false;ok(!focusedCancel(cancelHard));cancelHard[i]=true;}
        // Complete raw null is atomic save+clear. Original 00:00 only
        // passes when it is itself the canonical measured result.
        ok(!LocalKeyboardAdmission.focusedCancelRaw(true,true,false,true,false,false,true,true));
        ok(LocalKeyboardAdmission.focusedCancelRaw(true,true,true,true,false,false,true,true));
        ok(LocalKeyboardAdmission.focusedCancelRaw(true,true,false,false,true,false,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelRaw(true,false,true,false,true,false,true,true));
        ok(LocalKeyboardAdmission.focusedCancelRaw(true,false,false,false,true,true,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelRaw(true,false,false,true,false,true,true,true));
        ok(LocalKeyboardAdmission.focusedCancelRaw(true,false,true,false,false,false,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelRaw(true,false,true,true,false,false,false,true));
        ok(!LocalKeyboardAdmission.focusedCancelRaw(true,false,true,true,false,false,true,false));
        ok(!LocalKeyboardAdmission.focusedCancelRaw(false,false,true,true,false,false,true,true));
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,true,false,false,true,false,true)==0);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,false,true,false,true,false,true)==1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(1,true,false,true,false,true,false,true)==1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(1,true,false,false,true,false,false,true)==2);
        ok(LocalKeyboardAdmission.focusedCancelPublication(2,true,false,false,true,false,false,true)==2);
        ok(LocalKeyboardAdmission.focusedCancelPublication(2,true,false,false,true,true,true,true)==3);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,true,false,true,true,true,true)==3);
        ok(LocalKeyboardAdmission.focusedCancelPublication(1,true,false,true,true,true,true,true)==3);
        ok(LocalKeyboardAdmission.focusedCancelPublication(3,true,false,false,true,true,true,true)==3);
        ok(LocalKeyboardAdmission.focusedCancelPublication(1,true,true,false,false,true,false,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(2,true,false,true,false,true,false,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(3,true,true,false,false,true,false,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,false,false,true,true,false,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(2,true,false,false,true,true,true,false)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,false,false,true,false,true,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,true,false,false,false,true,true,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(0,false,true,false,true,true,true,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(-1,true,false,false,true,true,true,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelPublication(4,true,false,false,true,true,true,true)==-1);
        ok(LocalKeyboardAdmission.focusedCancelExpiryRaw(null,false,true,null,false,false));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(null,true,false,10L,true,true));
        ok(LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,false,false,10L,false,true));
        ok(LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,12L,true,true));
        ok(LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,10L,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,true,12L,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,9L,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,null,true,true));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,12L,false,true));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,false,false,12L,true,false));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryRaw(10L,true,false,12L,true,false));
        ok(LocalKeyboardAdmission.focusedCancelExpiryVm(10L,false,null));
        ok(LocalKeyboardAdmission.focusedCancelExpiryVm(10L,true,10L));
        ok(LocalKeyboardAdmission.focusedCancelExpiryVm(10L,true,12L));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryVm(10L,true,9L));
        ok(!LocalKeyboardAdmission.focusedCancelExpiryVm(10L,true,null));
        boolean[] rearm=new boolean[14];Arrays.fill(rearm,true);
        ok(invalidRearm(0,rearm));ok(invalidRearm(2,rearm));ok(!invalidRearm(-1,rearm));ok(!invalidRearm(3,rearm));
        for(int i=0;i<12;i++){rearm[i]=false;ok(!invalidRearm(0,rearm));rearm[i]=true;}
        rearm[12]=false;ok(invalidRearm(0,rearm));rearm[13]=false;ok(!invalidRearm(0,rearm));
        rearm[12]=true;ok(invalidRearm(0,rearm));
        int[] oldViewport={0,208,320,483},expanded={0,208,320,616},shrunk={0,208,320,440};
        ok(LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,expanded,5,5,5,6,6));
        ok(LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,expanded,5,5,5,5,5));
        ok(LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,shrunk,6,6,6,5,5));
        for(int[] changed:new int[][]{{1,208,320,616},{0,209,320,616},{0,208,321,616},
                {0,208,320,208},{0,208,320,207},oldViewport,{0,208,320}}){
            ok(!LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,changed,5,5,5,6,6));
        }
        ok(!LocalKeyboardAdmission.finalViewportBottom(oldViewport,expanded,expanded,5,5,5,6,6));
        ok(!LocalKeyboardAdmission.finalViewportBottom(null,oldViewport,expanded,5,5,5,6,6));
        ok(!LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,null,5,5,5,6,6));
        for(int[] counts:new int[][]{{5,4,5,6,6},{5,5,4,6,6},{5,5,5,6,5},{0,0,0,6,6},
                {5,5,5,0,0},{257,257,257,6,6},{5,5,5,257,257}}){
            ok(!LocalKeyboardAdmission.finalViewportBottom(oldViewport,oldViewport,expanded,counts[0],counts[1],counts[2],counts[3],counts[4]));
        }
        // A coherent predecessor is required at exactly one of the
        // paired initial pre-action checkpoints; no generic stage list.
        boolean[] correctionPassive=new boolean[9];Arrays.fill(correctionPassive,true);
        ok(correctionPassiveParent(1,correctionPassive));
        for(int count:new int[]{-1,0,2,3})ok(!correctionPassiveParent(count,correctionPassive));
        for(int i=0;i<correctionPassive.length;i++){
            correctionPassive[i]=false;ok(!correctionPassiveParent(1,correctionPassive));correctionPassive[i]=true;
        }
        // The pre-tap passive identity participates in the existing actual
        // parent continuity gate: exact same passive, or legitimate direct
        // representation, never a new same-mode child or wrong parent.
        Object correctionLabel=new Object(),correctionOtherLabel=new Object(),correctionParent=new Object();
        ok(LocalKeyboardAdmission.currentLabelTransition(correctionLabel,correctionLabel,true,true,true,true)==LocalKeyboardAdmission.COHERENT);
        ok(LocalKeyboardAdmission.currentLabelTransition(correctionLabel,correctionOtherLabel,true,true,true,true)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(correctionLabel,correctionParent,true,false,true,true)==LocalKeyboardAdmission.LABEL_CHANGED);
        ok(LocalKeyboardAdmission.currentLabelTransition(correctionLabel,correctionParent,true,false,true,false)==LocalKeyboardAdmission.REJECTED);
        ok(LocalKeyboardAdmission.currentLabelTransition(correctionLabel,correctionParent,true,false,false,true)==LocalKeyboardAdmission.REJECTED);
        String[] viewportStages={null,"FOCUS","FINAL","ARMED","FINAL_COMPOUND","FINAL_CONTEXT","READBACK","FRESH_READBACK","REARM_POSITIVE_CURRENT","unknown","armed"};
        for(String discardStage:viewportStages)for(String priorStage:viewportStages){
            boolean pair="FINAL".equals(discardStage) && "FOCUS".equals(priorStage) ||
                "ARMED".equals(discardStage) && "FINAL".equals(priorStage);
            ok(LocalKeyboardAdmission.finalViewportStagePair(discardStage,priorStage)==pair);
        }
        boolean[] finalViewport=new boolean[10];Arrays.fill(finalViewport,true);ok(finalViewportAdmission(finalViewport));
        for(int i=0;i<finalViewport.length;i++){finalViewport[i]=false;ok(!finalViewportAdmission(finalViewport));finalViewport[i]=true;}
        // The exact copied list key is locked for the whole new stability
        // window. No stale time credit, second tap or changed key.
        Object copiedKey=new Object(),oldKey=new Object();
        LocalKeyboardAdmission.Stability viewportStable=new LocalKeyboardAdmission.Stability(0);
        ok(!viewportStable.observe(137,oldKey,true));ok(viewportStable.observe(337,oldKey,true));
        ok(!viewportStable.observe(712,null,false));
        ok(!viewportStable.observe(800,copiedKey,true));ok(!viewportStable.observe(999,copiedKey,true));
        ok(viewportStable.observe(1000,copiedKey,true));ok(viewportStable.stableMs(1000)==200);
        rejected(()->viewportStable.arm(1001,oldKey));viewportStable.arm(1002,copiedKey);
        rejected(()->viewportStable.arm(1003,copiedKey));

        Object oldArm=new Object(),newArm=new Object();
        LocalKeyboardAdmission.Stability preActionReset=new LocalKeyboardAdmission.Stability(0);
        ok(!preActionReset.observe(0,oldArm,true));ok(preActionReset.observe(200,oldArm,true));
        ok(!preActionReset.observe(240,null,false));ok(!preActionReset.observe(241,newArm,true));
        ok(!preActionReset.observe(440,newArm,true));ok(preActionReset.observe(441,newArm,true));
        rejected(()->preActionReset.arm(441,oldArm));preActionReset.arm(441,newArm);
        rejected(()->preActionReset.arm(442,newArm));rejected(()->preActionReset.observe(500,newArm,true));
        boolean[] invalid=new boolean[15];Arrays.fill(invalid,true);ok(invalidReady(invalid));
        for(int i=0;i<invalid.length;i++){invalid[i]=false;ok(!invalidReady(invalid));invalid[i]=true;}
        // An IME-pending observation cannot be armed or inherit a prior
        // address, even with the correct focused source/other facts.
        LocalKeyboardAdmission.Stability actual501=new LocalKeyboardAdmission.Stability(0);
        ok(!actual501.observe(0,"source14",true));ok(!actual501.observe(199,"source14",false));
        ok(!actual501.observe(200,"source14",true));ok(!actual501.observe(399,"source14",true));
        ok(actual501.observe(400,"source14",true));actual501.arm(401,"source14");
        rejected(()->actual501.arm(402,"source14"));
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
    static boolean typedPreScope(boolean[] f){
        return LocalKeyboardAdmission.ordinaryTypedPreScope(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9]);
    }
    static boolean typedPreSource(boolean[] f){
        return LocalKeyboardAdmission.ordinaryTypedPreSource(f[0],f[1],f[2],f[3],f[4],f[5]);
    }
    static boolean finalBackArm(boolean[] f){
        return LocalKeyboardAdmission.invalidLoadFinalBackArm(f[0],f[1],f[2],f[3],f[4]);
    }
    static boolean backReady(boolean[] f){
        return LocalKeyboardAdmission.invalidLoadBackReady(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13],f[14]);
    }
    static boolean peripheralMiss(boolean[] f){
        return LocalKeyboardAdmission.peripheralRefreshDiscard(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11]);
    }
    static boolean focusedCancel(boolean[] f){
        return LocalKeyboardAdmission.focusedCancelHard(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13],f[14]);
    }
    static boolean correctionPassiveParent(int count,boolean[] f){
        return LocalKeyboardAdmission.correctionPassiveParent(count,f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8]);
    }
    static boolean finalViewportAdmission(boolean[] f){
        return LocalKeyboardAdmission.finalViewportDiscard(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9]);
    }
    static boolean invalidRearm(int count,boolean[] f){
        return LocalKeyboardAdmission.invalidLoadRearm(count,f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13]);
    }
    static boolean invalidReady(boolean[] f){
        return LocalKeyboardAdmission.invalidLoadInputReady(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13],f[14]);
    }
    static boolean passiveActions(int count,boolean[] f){
        return passiveActions(count,f,0);
    }
    static boolean passiveActions(int count,boolean[] f,int extras){
        return LocalKeyboardAdmission.passiveDescriptionActions(count,f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13],f[14],f[15],f[16],f[17],extras);
    }
    static int postReadback(boolean[] f,long elapsed,int slots){
        return LocalKeyboardAdmission.postDragReadback(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],elapsed,slots);
    }
    static boolean postRect(int bt,int bb,int lt,int lb,int at,int ab){
        return LocalKeyboardAdmission.postDragRect(34,bt,155,bb,34,lt,155,lb,34,at,155,ab,208,483);
    }
    static boolean handle(boolean[] f){
        return LocalKeyboardAdmission.ownedSelectionHandle(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9],f[10],f[11],f[12],f[13]);
    }
    static boolean repsFocus(int count,boolean[] f){
        return LocalKeyboardAdmission.focusedReps(count,f[0],f[1],f[2],f[3],f[4],f[5],f[6]);
    }
    static boolean drag(int[] a,int[] p,float[] x,float[] y,long[] t,boolean[] h){
        int[] ids=new int[a.length];Arrays.fill(ids,7);
        long[] down=new long[a.length];Arrays.fill(down,1);
        return dragSamples(a,p,ids,x,y,t,down,new boolean[a.length],h);
    }
    static int dragCount(int[] a,int[] p,int[] ids,float[] x,float[] y,long[] t,long[] d,boolean[] hist,boolean[] h){
        return LocalKeyboardAdmission.dragDeliveryStationaryUnhandledMoveCount(100,396,444,8,a,p,ids,x,y,t,d,hist,h);
    }
    static boolean dragSamples(int[] a,int[] p,int[] ids,float[] x,float[] y,long[] t,long[] d,boolean[] hist,boolean[] h){
        return LocalKeyboardAdmission.dragDelivery(100,396,444,8,a,p,ids,x,y,t,d,hist,h);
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
