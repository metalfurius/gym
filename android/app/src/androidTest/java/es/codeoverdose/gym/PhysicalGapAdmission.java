package es.codeoverdose.gym;

/** Pure arithmetic for the compact physical non-row derived-gap QA lane only. */
final class PhysicalGapAdmission {
    private PhysicalGapAdmission() {}

    static boolean scoped(boolean normal, boolean accessibility, boolean row, boolean exactRemoveOrAdd) {
        return !normal && !accessibility && !row && exactRemoveOrAdd;
    }

    // Four actual inset sources in fixed order: system gestures, mandatory
    // system gestures, tappable element, navigation bars. Unknown is rejection,
    // never a fabricated zero. Rect coordinates are bottom/right-exclusive.
    static int[] systemSafe(int[] decor, int[][] insets, int margin) {
        if (!rect(decor) || margin<=0 || insets==null || insets.length!=4) return null;
        int[] max=new int[4];
        for (int[] source:insets) {
            if (source==null || source.length!=4) return null;
            for (int i=0;i<4;i++) {
                if (source[i]<0) return null;
                max[i]=Math.max(max[i],source[i]);
            }
        }
        long l=(long)decor[0]+max[0]+margin, t=(long)decor[1]+max[1]+margin;
        long r=(long)decor[2]-max[2]-margin, b=(long)decor[3]-max[3]-margin;
        if(l>=r || t>=b || l>Integer.MAX_VALUE || t>Integer.MAX_VALUE ||
            r<Integer.MIN_VALUE || b<Integer.MIN_VALUE) return null;
        return new int[]{(int)l,(int)t,(int)r,(int)b};
    }

    static int[] intersect(int[] a,int[] b) {
        if (!rect(a) || !rect(b)) return null;
        int[] out={Math.max(a[0],b[0]),Math.max(a[1],b[1]),Math.min(a[2],b[2]),Math.min(a[3],b[3])};
        return rect(out)?out:null;
    }

    private static boolean rect(int[] r) {
        return r!=null && r.length==4 && r[0]<r[2] && r[1]<r[3];
    }

    // Exact 3px-wide path used by SwipeLane, including both endpoints.
    // Rank by minimum clearance from the strongest actual system exclusion.
    static int clearance(int[] safe,int x,int upper,int lower) {
        if (!rect(safe) || upper>=lower) return -1;
        long c=Math.min(Math.min((long)x-1-safe[0],(long)safe[2]-x-2),
            Math.min((long)upper-safe[1],(long)safe[3]-lower-1));
        return c<0?-1:(int)Math.min(c,Integer.MAX_VALUE);
    }

    static boolean prefer(int clearance,int travel,int upper,int bestClearance,int bestTravel,int bestUpper,int desired) {
        if(clearance<0 || travel<=0 || desired<=0)return false;
        if(bestClearance<0)return true;
        if(clearance!=bestClearance)return clearance>bestClearance;
        long diff=Math.abs((long)travel-desired), bestDiff=Math.abs((long)bestTravel-desired);
        if(diff!=bestDiff)return diff<bestDiff;
        if(travel!=bestTravel)return travel<bestTravel;
        return upper<bestUpper;
    }

    static boolean sameNative(Object oldWindow,Object oldDecor,Object oldToken,Object window,Object decor,Object token) {
        return oldWindow!=null && oldDecor!=null && oldToken!=null &&
            oldWindow==window && oldDecor==decor && oldToken==token;
    }
}
