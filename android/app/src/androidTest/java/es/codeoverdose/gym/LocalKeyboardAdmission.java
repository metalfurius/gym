package es.codeoverdose.gym;

/** Actual local-fixture keyboard admission only; no input or clocks synthesized. */
final class LocalKeyboardAdmission {
    static final int UNKNOWN=-1, CLEAR=0, BACK=1;
    static int imeDecision(Boolean window,Boolean insets) {
        if(window==null || insets==null || !window.equals(insets))return UNKNOWN;
        return window ? BACK : CLEAR;
    }
    static boolean defaultContent(int titles,int fields,int confirms,int cancels,String value) {
        return titles==1 && fields==1 && confirms==1 && cancels==1 && "12".equals(value);
    }
    static boolean readbackContent(int titles,int fields,int confirms,int cancels,String value) {
        return titles==1 && fields==1 && confirms==1 && cancels==1 && "10".equals(value);
    }
    static boolean postReturnFields(int repsCount,int loadCount,int focusedCount,boolean focusedIsReps,
                                    String load,String reps,boolean shown) {
        return repsCount==1 && loadCount==1 && "14".equals(load) && "10".equals(reps) &&
                focusedCount>=0 && focusedCount<=1 && (focusedCount==0 || focusedIsReps) && (!shown || focusedCount==1);
    }
    static boolean preTap(boolean sameNative,boolean exactContent,boolean exactAction,
                          boolean sameGeometry,boolean uniqueWindow,boolean imeClear) {
        return sameNative && exactContent && exactAction && sameGeometry && uniqueWindow && imeClear;
    }
    static boolean field(boolean editable,boolean focused,boolean visible,boolean enabled,
                         boolean sameRect,boolean samePath,boolean ownPackage,boolean sameWindow,
                         boolean setTextAction,boolean exactValue) {
        return editable && focused && visible && enabled && sameRect && samePath && ownPackage && sameWindow && setTextAction && exactValue;
    }
    static final class Stability {
        final long deadline;
        private long previous, since=-1;
        private Object candidate;
        private boolean acted;
        Stability(long now) {
            if(now<0 || now>Long.MAX_VALUE-5000)throw new IllegalStateException("Invalid keyboard clock");
            previous=now;deadline=now+5000;
        }
        void check(long now) {
            if(now<previous || now>=deadline || acted)throw new IllegalStateException("Keyboard deadline or action changed");
            previous=now;
        }
        boolean observe(long now,Object key,boolean ready) {
            check(now);
            if(!ready || key==null){candidate=null;since=-1;return false;}
            if(!key.equals(candidate)){candidate=key;since=now;}
            return now-since>=200;
        }
        long stableMs(long now) {check(now);return since<0?0:now-since;}
        void arm(long now,Object key) {
            check(now);
            if(candidate==null || !candidate.equals(key) || since<0 || now-since<200)throw new IllegalStateException("Unstable keyboard target");
            acted=true;
        }
    }
}
