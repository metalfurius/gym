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
        ok(LocalKeyboardAdmission.readbackContent(1,1,1,1,"10"));
        for(int n:new int[]{0,2}){
            ok(!LocalKeyboardAdmission.readbackContent(n,1,1,1,"10"));ok(!LocalKeyboardAdmission.readbackContent(1,n,1,1,"10"));
            ok(!LocalKeyboardAdmission.readbackContent(1,1,n,1,"10"));ok(!LocalKeyboardAdmission.readbackContent(1,1,1,n,"10"));
        }
        for(String value:new String[]{null,"12","010","10 "})ok(!LocalKeyboardAdmission.readbackContent(1,1,1,1,value));
        ok(LocalKeyboardAdmission.postReturnFields(1,1,1,true,"14","10",true));
        ok(LocalKeyboardAdmission.postReturnFields(1,1,0,false,"14","10",false));
        ok(LocalKeyboardAdmission.postReturnFields(1,1,1,true,"14","10",false));
        for(int n:new int[]{0,2}){
            ok(!LocalKeyboardAdmission.postReturnFields(n,1,1,true,"14","10",true));
            ok(!LocalKeyboardAdmission.postReturnFields(1,n,1,true,"14","10",true));
        }
        ok(!LocalKeyboardAdmission.postReturnFields(1,1,0,false,"14","10",true));
        ok(!LocalKeyboardAdmission.postReturnFields(1,1,2,true,"14","10",true));
        ok(!LocalKeyboardAdmission.postReturnFields(1,1,1,false,"14","10",true));
        ok(!LocalKeyboardAdmission.postReturnFields(1,1,1,true,"501","10",true));
        ok(!LocalKeyboardAdmission.postReturnFields(1,1,1,true,"14","9",true));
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
    static boolean preTap(boolean[] f){return LocalKeyboardAdmission.preTap(f[0],f[1],f[2],f[3],f[4],f[5]);}
    static boolean field(boolean[] f){return LocalKeyboardAdmission.field(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9]);}
}
