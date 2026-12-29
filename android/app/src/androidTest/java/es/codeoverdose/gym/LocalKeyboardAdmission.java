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
    static boolean shownDialogValue(String actual,String expected) {
        return ("12".equals(expected) || "10".equals(expected)) && expected.equals(actual);
    }
    // A previously exact, bound modal marker may be absent while IME
    // occludes it. If exported, it must remain unique and on its exact path.
    static boolean semanticMarker(int count,boolean exactPath,boolean noContradiction) {
        return noContradiction && (count==0 || count==1 && exactPath);
    }
    // Preserve the exact pre-tap semantic payload on every exported
    // channel. The known text/description literal can move channels, but
    // new duplicates, arbitrary cross-channel strings and a changed hint
    // contradict the bound marker. An entirely omitted payload is allowed.
    static boolean markerPayload(String literal,boolean knownLabel,
                                 String oldText,String oldDesc,String oldHint,
                                 String text,String desc,String hint) {
        if(empty(literal))return false;
        boolean channels=(empty(text) || text.equals(oldText) || literal.equals(text) && literal.equals(oldDesc)) &&
                (empty(desc) || desc.equals(oldDesc) || literal.equals(desc) && literal.equals(oldText)) &&
                (empty(hint) || hint.equals(oldHint));
        int oldCount=literalCount(literal,oldText,oldDesc,oldHint), count=literalCount(literal,text,desc,hint);
        return channels && count<=oldCount && (!knownLabel || count>0 || empty(text) && empty(desc) && empty(hint));
    }
    private static boolean empty(String value){return value==null || value.isEmpty();}
    private static int literalCount(String literal,String... values){
        int count=0;for(String v:values)if(literal.equals(v))count++;return count;
    }
    // Hidden buttons can lose click flags while clipped. A passive label
    // cannot gain an action, and neither kind may gain/reclassify a role.
    static boolean markerRole(boolean oldEditable,boolean oldScrollable,boolean oldDismissible,
                              boolean oldClickable,boolean oldActionClick,boolean editable,boolean scrollable,
                              boolean dismissible,boolean clickable,boolean actionClick) {
        return oldEditable==editable && oldScrollable==scrollable && oldDismissible==dismissible &&
                !editable && !scrollable && !dismissible && (!clickable || oldClickable) && (!actionClick || oldActionClick);
    }
    static boolean shownDialogField(int focusedCount,int visibleEditableCount,boolean samePath,boolean exactValue,
                                    boolean actualNode,boolean positiveIntersection,boolean unobstructed,
                                    boolean nativeBound,boolean rootContained,boolean uniqueWindow,boolean imeBound,
                                    boolean title,boolean confirm,boolean cancel) {
        return focusedCount==1 && visibleEditableCount==1 && samePath && exactValue && actualNode && positiveIntersection && unobstructed &&
                nativeBound && rootContained && uniqueWindow && imeBound && title && confirm && cancel;
    }
    static boolean postReturnFields(int repsCount,int loadCount,int focusedCount,boolean focusedIsReps,
                                    String load,String reps,boolean shown,boolean exactReps,boolean exactLoad,
                                    boolean visibleReps,boolean unobstructed,boolean priorActualInputs) {
        return repsCount==1 && loadCount==1 && "14".equals(load) && "10".equals(reps) &&
                focusedCount>=0 && focusedCount<=1 && (focusedCount==0 || focusedIsReps) && (!shown || focusedCount==1) &&
                exactReps && exactLoad && visibleReps && unobstructed && priorActualInputs;
    }
    // A rectangular overlap is cleared only by a fresh, coherent,
    // positively nonempty platform Region which is actually disjoint.
    static boolean higherRegionSafe(boolean coherent,boolean available,boolean nonempty,
                                    boolean boundsAgree,Boolean disjoint) {
        return coherent && available && nonempty && boundsAgree && Boolean.TRUE.equals(disjoint);
    }
    // One bounded finger-down correction, never a page/fallback. The
    // measured travel must exceed deficit + real touch slop, and cannot
    // consume the opposing slack. No nominal screen dimension is used.
    static int topCorrectionTravel(int minimum,int maximum,int deficit,int slop,int slack) {
        if(minimum<=0 || maximum<minimum || deficit<=0 || slop<=0 || slack<=0)return -1;
        long required=Math.max((long)minimum,(long)deficit+slop+1);
        return required<=Math.min(maximum,slack) ? (int)required : -1;
    }
    static boolean topProgress(int beforeTop,int beforeBottom,int afterTop,int afterBottom,
                               int viewportTop,int viewportBottom,int margin) {
        return margin>0 && beforeTop<viewportTop && beforeBottom>viewportTop &&
                afterTop>beforeTop && afterBottom>beforeBottom &&
                (long)afterTop-beforeTop==(long)afterBottom-beforeBottom &&
                (long)afterTop>= (long)viewportTop+margin &&
                (long)afterBottom<= (long)viewportBottom-margin;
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
