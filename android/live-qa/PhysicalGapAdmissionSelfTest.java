package es.codeoverdose.gym;

import java.util.Arrays;

final class PhysicalGapAdmissionSelfTest {
    private static int cases=0;
    private static void check(boolean value) {
        cases++;
        if(!value)throw new AssertionError("Physical gap admission case "+cases);
    }
    public static void main(String[] args) {
        for(int bits=0;bits<16;bits++){
            boolean n=(bits&1)!=0,a=(bits&2)!=0,r=(bits&4)!=0,k=(bits&8)!=0;
            check(PhysicalGapAdmission.scoped(n,a,r,k)==(bits==8));
        }
        int[] decor={0,0,320,640}, original={54,232,266,584};
        int[][] insets={{0,0,0,16},{0,0,0,8},{0,0,0,24},{0,0,0,32}};
        int[] strong=PhysicalGapAdmission.systemSafe(decor,insets,48);
        check(Arrays.equals(strong,new int[]{48,48,272,560}));
        int[] region=PhysicalGapAdmission.intersect(original,strong);
        check(Arrays.equals(region,new int[]{54,232,266,560}));
        // Actual former failing receipt: y582 -> 398. Actual safe example 553.
        check(PhysicalGapAdmission.clearance(strong,160,398,582)<0);
        check(PhysicalGapAdmission.clearance(strong,160,398,553)>=0);
        check(PhysicalGapAdmission.clearance(region,160,398,553)>=0);
        check(PhysicalGapAdmission.clearance(strong,160,398,559)==0);
        check(PhysicalGapAdmission.clearance(strong,160,398,560)<0);
        check(PhysicalGapAdmission.clearance(strong,48,398,553)<0);
        check(PhysicalGapAdmission.clearance(strong,49,398,553)==0);
        check(PhysicalGapAdmission.clearance(strong,270,398,553)==0);
        check(PhysicalGapAdmission.clearance(strong,271,398,553)<0);
        check(PhysicalGapAdmission.clearance(strong,160,48,553)==0);
        check(PhysicalGapAdmission.clearance(strong,160,47,553)<0);
        check(PhysicalGapAdmission.clearance(strong,160,553,398)<0);
        // All four independently contribute, not merely systemGestures.
        int[][] mixed={{4,1,1,1},{1,5,1,1},{1,1,6,1},{1,1,1,32}};
        check(Arrays.equals(PhysicalGapAdmission.systemSafe(decor,mixed,48),new int[]{52,53,266,560}));
        for(int i=0;i<4;i++){
            int[][] altered={{0,0,0,0},{0,0,0,0},{0,0,0,0},{0,0,0,0}};
            altered[i]=null;check(PhysicalGapAdmission.systemSafe(decor,altered,48)==null);
            altered[i]=new int[]{0,0,-1,0};check(PhysicalGapAdmission.systemSafe(decor,altered,48)==null);
            altered[i]=new int[]{0,0,0,600};check(PhysicalGapAdmission.systemSafe(decor,altered,48)==null);
        }
        check(PhysicalGapAdmission.systemSafe(decor,null,48)==null);
        check(PhysicalGapAdmission.systemSafe(decor,new int[3][4],48)==null);
        check(PhysicalGapAdmission.systemSafe(decor,insets,0)==null);
        check(PhysicalGapAdmission.systemSafe(null,insets,48)==null);
        check(PhysicalGapAdmission.systemSafe(new int[]{0,0,0,640},insets,48)==null);
        check(PhysicalGapAdmission.intersect(original,null)==null);
        check(PhysicalGapAdmission.intersect(original,new int[]{1,1,2,2})==null);
        check(PhysicalGapAdmission.clearance(null,160,398,553)<0);
        check(PhysicalGapAdmission.prefer(20,96,300,19,180,200,180));
        check(!PhysicalGapAdmission.prefer(19,180,200,20,96,300,180));
        check(PhysicalGapAdmission.prefer(20,180,300,20,96,200,180));
        check(PhysicalGapAdmission.prefer(20,160,300,20,200,200,180));
        check(PhysicalGapAdmission.prefer(20,180,299,20,180,300,180));
        check(!PhysicalGapAdmission.prefer(20,180,300,20,180,300,180));
        check(!PhysicalGapAdmission.prefer(-1,180,300,20,180,300,180));
        Object w=new Object(),d=new Object(),t=new Object();
        check(PhysicalGapAdmission.sameNative(w,d,t,w,d,t));
        check(!PhysicalGapAdmission.sameNative(w,d,t,new Object(),d,t));
        check(!PhysicalGapAdmission.sameNative(w,d,t,w,new Object(),t));
        check(!PhysicalGapAdmission.sameNative(w,d,t,w,d,new Object()));
        check(!PhysicalGapAdmission.sameNative(null,d,t,null,d,t));
        check(!PhysicalGapAdmission.sameNative(w,null,t,w,null,t));
        check(!PhysicalGapAdmission.sameNative(w,d,null,w,d,null));
        System.out.println("Compact physical derived-gap guard: "+cases+" cases passed");
    }
}
