package es.codeoverdose.gym;

import java.util.Arrays;
import java.util.List;

final class LocalFocusDismissalAdmissionSelfTest {
    private static int cases=0;
    private static void check(boolean value){cases++;if(!value)throw new AssertionError("Focus dismissal case "+cases);}
    private static void path(int[] p,int[] a,int index,int... expected){
        check(Arrays.equals(LocalFocusDismissalAdmission.survivorPath(p,a,index),expected));
    }
    private static boolean candidate(boolean[] f,int budget){
        return LocalFocusDismissalAdmission.candidate(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],budget,f[8]);
    }
    private static boolean complete(boolean[] f){
        return LocalFocusDismissalAdmission.complete(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7],f[8],f[9]);
    }
    public static void main(String[] args){
        int dismiss=1048576, focus=64;
        check(LocalFocusDismissalAdmission.dismissOnly(true,true,true,true,1,new int[]{dismiss,focus},dismiss,focus));
        check(LocalFocusDismissalAdmission.dismissOnly(true,true,true,true,1,new int[]{focus,dismiss},dismiss,focus));
        for(int[] actions:new int[][]{null,{}, {dismiss}, {focus}, {dismiss,dismiss}, {focus,focus},
            {dismiss,128}, {dismiss,focus,16}, {dismiss,focus,2097152}})
            check(!LocalFocusDismissalAdmission.dismissOnly(true,true,true,true,1,actions,dismiss,focus));
        for(int i=0;i<4;i++){boolean[] f={true,true,true,true};f[i]=false;
            check(!LocalFocusDismissalAdmission.dismissOnly(f[0],f[1],f[2],f[3],1,new int[]{dismiss,focus},dismiss,focus));}
        for(int n:new int[]{0,2,257})
            check(!LocalFocusDismissalAdmission.dismissOnly(true,true,true,true,n,new int[]{dismiss,focus},dismiss,focus));
        check(LocalFocusDismissalAdmission.parentDelta(true,true,4,3,2));
        check(LocalFocusDismissalAdmission.parentDelta(true,true,1,0,0));
        check(!LocalFocusDismissalAdmission.parentDelta(false,true,4,3,2));
        check(!LocalFocusDismissalAdmission.parentDelta(true,false,4,3,2));
        for(int n:new int[]{-1,4,5,257})check(!LocalFocusDismissalAdmission.parentDelta(true,true,4,n,2));
        for(int n:new int[]{-1,4})check(!LocalFocusDismissalAdmission.parentDelta(true,true,4,3,n));
        check(!LocalFocusDismissalAdmission.parentDelta(true,true,257,256,2));
        Object a=new Object(), b=new Object(), c=new Object(), d=new Object();
        check(LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a,c)));
        check(LocalFocusDismissalAdmission.orderedSurvivors(List.of(a),0,List.of()));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(c,a)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a,d)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a,b)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a,a)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,b),1,List.of(a,b)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a,c,d)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),1,List.of(a)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(List.of(a,b,c),-1,List.of(a,c)));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(null,0,List.of()));
        check(!LocalFocusDismissalAdmission.orderedSurvivors(Arrays.asList(a,null),1,List.of(a)));
        path(new int[]{1,2,4,5},new int[]{1,2},3,1,2,3,5);
        path(new int[]{1,2,0},new int[]{1,2},3,1,2,0);
        path(new int[]{1,2},new int[]{1,2},3,1,2);
        path(new int[]{1,3,4},new int[]{1,2},3,1,3,4);
        path(new int[]{1},new int[]{1,2},3,1);
        check(LocalFocusDismissalAdmission.survivorPath(new int[]{1,2,3},new int[]{1,2},3)==null);
        check(LocalFocusDismissalAdmission.survivorPath(new int[]{1,2,3,0},new int[]{1,2},3)==null);
        check(LocalFocusDismissalAdmission.survivorPath(new int[]{1,-2},new int[]{1},0)==null);
        check(LocalFocusDismissalAdmission.survivorPath(new int[]{1,2},new int[]{-1},0)==null);
        check(LocalFocusDismissalAdmission.survivorPath(new int[]{1,2},new int[]{1},-1)==null);
        check(LocalFocusDismissalAdmission.inventoryCount(3,1));
        check(LocalFocusDismissalAdmission.inventoryCount(256,254));
        for(int n:new int[]{-1,0,1,2,257})check(!LocalFocusDismissalAdmission.inventoryCount(n,n-2));
        for(int n:new int[]{19,17,20,21})check(!LocalFocusDismissalAdmission.inventoryCount(20,n));
        boolean[] initial=new boolean[9];Arrays.fill(initial,true);
        check(candidate(initial,0));check(candidate(initial,2));
        check(!candidate(initial,3));check(!candidate(initial,-1));
        for(int i=0;i<initial.length;i++){initial[i]=false;check(!candidate(initial,0));initial[i]=true;}
        boolean[] finalProof=new boolean[10];Arrays.fill(finalProof,true);check(complete(finalProof));
        for(int i=0;i<finalProof.length;i++){finalProof[i]=false;check(!complete(finalProof));finalProof[i]=true;}
        System.out.println("Local initial FOCUS dismissible absence: "+cases+" cases passed");
    }
}
