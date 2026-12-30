package es.codeoverdose.gym;

/** Actual local-fixture keyboard admission only; no input or clocks synthesized. */
final class LocalKeyboardAdmission {
    static final int UNKNOWN=-1, CLEAR=0, BACK=1;
    static int imeDecision(Boolean window,Boolean insets) {
        if(window==null || insets==null || !window.equals(insets))return UNKNOWN;
        return window ? BACK : CLEAR;
    }
    static boolean ordinaryTypedPreScope(boolean rawOwner,boolean rawDraft,boolean queue,boolean rawDefault,boolean rawTimeline,
        boolean vmOwnedNativeSession,boolean vmOwner,boolean vmDraft,boolean vmDefault,boolean vmTimeline) {
        return rawOwner && rawDraft && queue && rawDefault && rawTimeline && vmOwnedNativeSession && vmOwner &&
            vmDraft && vmDefault && vmTimeline;
    }
    static boolean ordinaryTypedPreSource(boolean sameRoot,boolean sameField,boolean exactCurrentRoleLabel,
        boolean exactActualFocus,boolean sameNative,boolean strictGeometry) {
        return sameRoot && sameField && exactCurrentRoleLabel && exactActualFocus && sameNative && strictGeometry;
    }
    // Ordinary local typed workout input: a false/false IME snapshot
    // while the just-acted editable is still input-focused may precede
    // a queued keyboard show. It is never permission for a no-key exit.
    static int typedImeDecision(Boolean window,Boolean insets,int count,boolean idPresent,
        boolean exactCurrent,boolean actualSameFocus,boolean actualNoFocus,boolean backAlreadyAttempted) {
        if(!exactCurrent || actualSameFocus==actualNoFocus)return UNKNOWN;
        int decision=imeDecision(window,insets);
        if(decision==BACK && count==1 && idPresent && actualSameFocus && !backAlreadyAttempted)return BACK;
        if(decision==CLEAR && count==0 && !idPresent && (actualNoFocus || backAlreadyAttempted && actualSameFocus))return CLEAR;
        return UNKNOWN;
    }
    // Read-only stability, charged against the SAME existing five-second
    // dismissal clock. Geometry/identity/IME/focus mismatch resets it.
    static final class TypedClearStability {
        final long deadline;
        private long previous,since=-1;
        private Object candidate;
        private int observations;
        TypedClearStability(long started) {
            if(started<0 || started>Long.MAX_VALUE-5000)throw new IllegalStateException("Invalid typed IME clock");
            previous=started;deadline=started+5000;
        }
        boolean observe(long now,Object key,boolean exactClear) {
            if(now<previous || now>=deadline)throw new IllegalStateException("Typed IME deadline exceeded");
            previous=now;
            if(!exactClear || key==null){candidate=null;since=-1;observations=0;return false;}
            if(!key.equals(candidate)){candidate=key;since=now;observations=1;return false;}
            observations++;
            return observations>=2 && now-since>=500;
        }
        long stableMs(){return since<0 ? 0 : previous-since;}
        int observations(){return observations;}
    }
    static boolean defaultContent(int titles,int fields,int confirms,int cancels,String value) {
        return titles==1 && fields==1 && confirms==1 && cancels==1 && "12".equals(value);
    }
    static boolean shownDialogValue(String actual,String expected) {
        return ("12".equals(expected) || "10".equals(expected)) && expected.equals(actual);
    }
    // Distinct exact OVERRIDE (active third 10 -> 45), not a new
    // permissible value for the original DEFAULT_SAVE validators.
    static boolean overrideContent(int titles,int fields,int confirms,int cancels,String value) {
        return titles==1 && fields==1 && confirms==1 && cancels==1 && "10".equals(value);
    }
    static boolean overrideShownDialogValue(String actual,String expected,boolean readback) {
        String required=readback?"45":"10";
        return required.equals(expected) && required.equals(actual);
    }
    static boolean overrideHandlePhase(boolean readback,boolean sameOrAbsent) {
        return !readback || sameOrAbsent;
    }
    // A due callback accepts the last 100 ms. RestReading floors measured
    // seconds, so in these two fixed integrated modes the finite canonical
    // interval is [duration-1, duration+floor(observerLateMs/1000)].
    // Unknown clocks, reboot/stale-alert cases and wider intervals never
    // create candidates. The actual Kotlin caller independently evaluates
    // the production RestState.elapsed formula and whole Capture.editSet.
    static long[] modalExpiryCandidates(long duration,long accumulated,long observerLateMs,long bracketLateMs,long alertLateMs) {
        if((duration!=12 && duration!=10) || accumulated<0 || accumulated>duration*1000-100 ||
            observerLateMs<0 || observerLateMs>5000 || bracketLateMs<observerLateMs || bracketLateMs>5000 ||
            alertLateMs<0 || alertLateMs>5000)return new long[0];
        long low=duration-1,high=duration+observerLateMs/1000;
        long[] result=new long[(int)(high-low+1)];
        for(int i=0;i<result.length;i++)result[i]=low+i;
        return result;
    }
    static boolean modalExpiryAlert(int ownCount,String channel,String tag) {
        return ownCount==1 && "rest-done".equals(channel) && tag==null;
    }
    static boolean modalExpiryTimeline(boolean rawTimelineBefore,boolean rawTimelineAfter) {
        return rawTimelineBefore && rawTimelineAfter;
    }
    static boolean modalExpiryAdmission(boolean priorCompleteScheduledNoAlert,boolean exactMode,boolean exactRawTimerBracket,
        boolean exactVmTimer,boolean sameBoot,boolean wholeOriginalScope,boolean rawDatabaseVmMatch,
        boolean oldActiveRestZero,boolean exactlyOneChangedActiveRest,boolean exactOwnRestDoneAlert,
        boolean exactSourceBounds,int candidateCount,int matchingCandidateCount) {
        return priorCompleteScheduledNoAlert && exactMode && exactRawTimerBracket && exactVmTimer && sameBoot &&
            wholeOriginalScope && rawDatabaseVmMatch && oldActiveRestZero && exactlyOneChangedActiveRest &&
            exactOwnRestDoneAlert && exactSourceBounds && candidateCount>=2 && candidateCount<=7 && matchingCandidateCount==1;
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
    static boolean exactSelectionMarker(String key,String type) {
        return "SelectionHandleInfo".equals(key) &&
            "androidx.compose.foundation.text.selection.SelectionHandleInfo".equals(type);
    }
    static boolean oneSelectionMarker(int markers,int exactMarkers) {
        return markers==1 && exactMarkers==1;
    }
    // The pre-action actual handle may disappear naturally after text
    // changes. A new/different handle cannot inherit the previous proof.
    static boolean selectionHandleReadback(Object beforeView,Object beforeToken,Integer beforeWindow,
                                           Object afterView,Object afterToken,Integer afterWindow) {
        if(afterView==null || afterToken==null || afterWindow==null)
            return afterView==null && afterToken==null && afterWindow==null;
        return beforeView!=null && beforeToken!=null && beforeWindow!=null &&
            beforeView==afterView && beforeToken==afterToken && beforeWindow.equals(afterWindow);
    }
    static boolean focusedReps(int count,boolean boundPath,boolean exactValue,boolean enabledEditable,boolean exactLabel,
                               boolean visibleIntersection,boolean noNestedActions,boolean freshOwnedNodes) {
        return count==0 || count==1 && boundPath && exactValue && enabledEditable && exactLabel &&
            visibleIntersection && noNestedActions && freshOwnedNodes;
    }
    // Actual owned handle may coexist with addressed non-coordinate input.
    // It may consume touch; this is never a coordinate interception exemption.
    static boolean ownedSelectionHandle(boolean coherent,boolean actualRegion,boolean oneOverlap,
        boolean applicationChild,boolean inactiveUnfocused,boolean rootOwn,boolean reciprocalParent,
        boolean nativePopup,boolean nativeToken,boolean exactFlags,boolean nativeAnchor,
        boolean exactlyOneMarker,boolean noCompetingNativeNodes,boolean noCompetingSemantics) {
        return coherent && actualRegion && oneOverlap && applicationChild && inactiveUnfocused && rootOwn &&
            reciprocalParent && nativePopup && nativeToken && exactFlags && nativeAnchor && exactlyOneMarker &&
            noCompetingNativeNodes && noCompetingSemantics;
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
    // After a fully observed single drag, a geometry-only incoherence
    // never constitutes movement or stability. Only an original read-only
    // slot can be consumed and all non-geometric/live predicates must hold.
    static final int REJECTED=-1, GEOMETRY_ONLY=0, COHERENT=1;
    static int postDragReadback(boolean soleGesture,boolean validRestoredDelivery,boolean sameContext,
        boolean nonGeometry,boolean root,boolean imeClear,boolean windowClear,boolean exactRepsFocus,
        boolean sameListBounds,boolean directional,boolean allBoundsEqual,long elapsed,int slots) {
        if(!soleGesture || !validRestoredDelivery || !sameContext || !nonGeometry || !root || !imeClear ||
           !windowClear || !exactRepsFocus || !sameListBounds || !directional ||
           elapsed<0 || elapsed>=5000 || slots<3 || slots>7)return REJECTED;
        return allBoundsEqual ? COHERENT : GEOMETRY_ONLY;
    }
    // Both stale tree and live node geometries independently have to be
    // positive, same-size vertical translations of the bound pre-drag
    // field, never regressing below the last coherent sample.
    static boolean postDragRect(int bl,int bt,int br,int bb,int ll,int lt,int lr,int lb,
        int al,int at,int ar,int ab,int viewportTop,int viewportBottom) {
        return bl<br && bt<bb && ll<lr && lt<lb && al<ar && at<ab && viewportTop<viewportBottom &&
            bl==ll && ll==al && br==lr && lr==ar &&
            (long)bb-bt==(long)lb-lt && (long)lb-lt==(long)ab-at &&
            lt>=bt && lb>=bb && at>=lt && ab>=lb &&
            bt<viewportBottom && bb>viewportTop && lt<viewportBottom && lb>viewportTop &&
            at<viewportBottom && ab>viewportTop && ab<=viewportBottom;
    }
    // The real passive label may expand from its previously clipped
    // intersection as the *same* retained editable parent becomes visible.
    // It cannot nominate movement or an action; all four edges stay within
    // the exact current parent/list and move no farther back than the last
    // coherent label. Same-width/horizontal identity remains required.
    static boolean postDragLabel(int bl,int bt,int br,int bb,int ll,int lt,int lr,int lb,
        int al,int at,int ar,int ab,int pl,int pt,int pr,int pb,int vt,int vb) {
        return bl<br && bt<bb && ll<lr && lt<lb && al<ar && at<ab && pl<pr && pt<pb && vt<vb &&
            bl==ll && ll==al && br==lr && lr==ar && lt>=bt && lb>=bb && at>=lt && ab>=lb &&
            (long)lb-lt>=(long)bb-bt && (long)ab-at>=(long)lb-lt &&
            al>=pl && ar<=pr && at>=Math.max(pt,vt) && ab<=Math.min(pb,vb) &&
            bt<vb && bb>vt && lt<vb && lb>vt;
    }
    // Exact real AccessibilityNodeInfo.equals is source+window on API 36;
    // tests use equal-but-not-identical objects and colliding hashes. A
    // reused child path or string is not an identity substitute.
    static boolean retainedDragIdentity(Object bound,Object current,boolean refreshed,boolean ownedWindow,
        boolean reciprocalAncestors,int currentMatches,boolean exactRole) {
        return bound!=null && current!=null && bound.equals(current) && refreshed && ownedWindow &&
            reciprocalAncestors && currentMatches==1 && exactRole;
    }
    static boolean expectedSetText(boolean editable,boolean actualSetTextAction) {
        return editable==actualSetTextAction;
    }
    // A Compose fake ContentDescription child exposes the standard
    // accessibility cursor selection action + both traversal actions even
    // with no editable semantics. The exception is for that exact
    // positively bound passive model only. No other forbidden capability
    // is excused and selection is never invoked by this local readback.
    static boolean passiveDescriptionActions(int actionCount,boolean uniqueIds,boolean basePassive,
        boolean exactDescriptionOnly,boolean fakeClass,boolean leaf,boolean selection,boolean next,boolean previous,
        boolean forbiddenSetText,boolean forbiddenClick,boolean forbiddenClipboard,boolean forbiddenDismiss,boolean forbiddenScroll,
        boolean a11yFocusAction,boolean clearA11yFocusAction,boolean actualA11yFocused,boolean inputFocusable,
        boolean inputFocusAction,int unexpectedActionCount) {
        if(actionCount<0 || actionCount>64 || !uniqueIds || !basePassive || forbiddenSetText || forbiddenClick ||
            forbiddenClipboard || forbiddenDismiss || forbiddenScroll)return false;
        if(!selection)return true; // unchanged strict no-selection case
        return actionCount==4 && unexpectedActionCount==0 && exactDescriptionOnly && fakeClass && leaf && next && previous &&
            a11yFocusAction!=clearA11yFocusAction && clearA11yFocusAction==actualA11yFocused &&
            a11yFocusAction!=actualA11yFocused && !inputFocusable && !inputFocusAction;
    }
    // Same representation must retain exactly the real current label
    // source over the whole stability interval. Direct/passive change
    // under the exact positive retained parent is a new candidate only.
    static final int LABEL_CHANGED=2;
    static int currentLabelTransition(Object prior,Object current,boolean priorPassive,boolean currentPassive,
        boolean twoActualSourcesAgree,boolean uniqueExactRetainedParent) {
        if(prior==null || current==null || !twoActualSourcesAgree || !uniqueExactRetainedParent)return REJECTED;
        boolean same=prior.equals(current);
        if(priorPassive==currentPassive)return same?COHERENT:REJECTED;
        return same?REJECTED:LABEL_CHANGED;
    }
    // Actual Activity callback sequence for the ONE passive-down drag.
    // Android MotionEvent actions: DOWN=0, UP=1, MOVE=2, CANCEL=3.
    static boolean dragDelivery(int x,int upper,int lower,int touchSlop,int[] actions,int[] pointers,int[] pointerIds,
                                 float[] xs,float[] ys,long[] times,long[] downTimes,boolean[] historical,boolean[] handled) {
        return dragDeliveryStationaryUnhandledMoveCount(x,upper,lower,touchSlop,actions,pointers,pointerIds,
            xs,ys,times,downTimes,historical,handled)>=0;
    }
    // Compose UI 1.8.0 AndroidComposeView.dispatchTouchEvent may return
    // false for a zero-position-change MOVE (2165-2170, 2638-2646).
    // Only one exact history-free duplicate between actual handled
    // MOVE packets after touch slop is admitted. It credits no travel.
    // Any other unhandled packet/sample, including a CANCEL or DOWN/UP,
    // invalidates the entire original callback receipt. -1 means reject.
    static int dragDeliveryStationaryUnhandledMoveCount(int x,int upper,int lower,int touchSlop,int[] actions,
        int[] pointers,int[] pointerIds,float[] xs,float[] ys,long[] times,long[] downTimes,boolean[] historical,boolean[] handled) {
        int n=actions==null ? 0 : actions.length;
        if(n<3 || n>256 || pointers==null || pointerIds==null || xs==null || ys==null || times==null ||
            downTimes==null || historical==null || handled==null || pointers.length!=n || pointerIds.length!=n ||
            xs.length!=n || ys.length!=n || times.length!=n || downTimes.length!=n || historical.length!=n ||
            handled.length!=n || touchSlop<=0 || lower-upper<=touchSlop || actions[0]!=0 || actions[n-1]!=1 ||
            historical[0] || historical[n-1] || pointerIds[0]<0 || downTimes[0]<0 || times[0]!=downTimes[0])return -1;
        boolean movedBeyondSlop=false;
        int events=0,stationaryUnhandled=0;
        for(int i=0;i<n;i++){
            // No +/-1 tolerance: actual endpoints exactly equal the proven
            // passive point and owned destination, and every historical and
            // current sample is on the measured, covered vertical line.
            if(pointers[i]!=1 || pointerIds[i]!=pointerIds[0] || downTimes[i]!=downTimes[0] ||
                !Float.isFinite(xs[i]) || !Float.isFinite(ys[i]) || xs[i]!=x || ys[i]<upper || ys[i]>lower ||
                times[i]<downTimes[i] || i>0 && (times[i]<times[i-1] || ys[i]<ys[i-1]))return -1;
            if(!historical[i])events++;
            if(i==0 && ys[i]!=upper || i==n-1 && ys[i]!=lower)return -1;
            if(i>0 && i<n-1 && (actions[i]!=2 || historical[i] && i==n-2))return -1;
            if(!handled[i]){
                // The previous *current* sample proves this packet has no
                // history of its own. Its predecessor may have delivered
                // real handled history. Require another later handled MOVE
                // current sample with strictly positive travel, not merely UP.
                if(stationaryUnhandled!=0 || i<2 || i>=n-2 || actions[i]!=2 || historical[i] ||
                    historical[i-1] || actions[i-1]!=2 || !handled[i-1] || !movedBeyondSlop ||
                    ys[i-1]-ys[0]<=touchSlop || xs[i]!=xs[i-1] || ys[i]!=ys[i-1] ||
                    times[i]<=times[i-1])return -1;
                // Prove that the predecessor packet itself advanced from
                // its preceding actual packet current, not just that some
                // earlier movement had exceeded slop. Its fully handled
                // history may be skipped only to find that prior current.
                int prior=i-2;
                while(prior>=0 && historical[prior]){
                    if(actions[prior]!=2 || !handled[prior])return -1;
                    prior--;
                }
                if(prior<0 || !handled[prior] || (actions[prior]!=0 && actions[prior]!=2) ||
                    ys[prior]>=ys[i-1])return -1;
                int next=i+1;
                while(next<n-1 && historical[next]){
                    if(actions[next]!=2 || !handled[next])return -1;
                    next++;
                }
                if(next>=n-1 || actions[next]!=2 || !handled[next] || xs[next]!=xs[i] ||
                    ys[next]<=ys[i] || times[next]<=times[i])return -1;
                stationaryUnhandled++;
                continue;
            }
            if(i>0 && i<n-1 && ys[i]-ys[0]>touchSlop)movedBeyondSlop=true;
        }
        return events>=3 && events<=128 && movedBeyondSlop ? stationaryUnhandled : -1;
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
    // Scoped after the single local invalid-load physical tap. This is
    // only a conjunction for an addressed, non-coordinate SET_TEXT: a
    // missing source/focus/label/IME/window/overlay/scope fact cannot arm.
    static boolean invalidLoadInputReady(boolean retainedNative,boolean sameCurrentSource,boolean editableRole,
        boolean exactValue,boolean exactActualFocus,boolean exactLabel,boolean noNested,boolean positiveOwned,
        boolean siblingClear,boolean uniqueWindow,boolean imeBound,boolean higherClear,boolean sameHandleAfter,
        boolean finalNativeAndIme,boolean exactScope) {
        return retainedNative && sameCurrentSource && editableRole && exactValue && exactActualFocus && exactLabel &&
            noNested && positiveOwned && siblingClear && uniqueWindow && imeBound && higherClear && sameHandleAfter &&
            finalNativeAndIme && exactScope;
    }
    // The narrow 501 Back decision uses the retained current field;
    // when shown, only the same admitted handle/region proof may coexist.
    // When clear, no higher-window exception is possible. Exactly one
    // branch, all current facts, no new action on ambiguous IME/geometry.
    static boolean invalidLoadBackReady(boolean exactNative,boolean sameSources,boolean coherentCurrent,
        boolean valueAndRole,boolean actualFocusOrClear,boolean exactLabel,boolean noNested,boolean positiveFull,
        boolean siblingClear,boolean uniqueWindow,boolean shown,boolean clear,boolean sameHandleOrAbsent,
        boolean strictClearHigher,boolean freshNativeImeWindows) {
        return exactNative && sameSources && coherentCurrent && valueAndRole && actualFocusOrClear && exactLabel &&
            noNested && positiveFull && siblingClear && uniqueWindow && freshNativeImeWindows && shown!=clear &&
            (shown ? sameHandleOrAbsent && !strictClearHigher : strictClearHigher && !sameHandleOrAbsent);
    }
    // Successful sole physical click must return before semantic input begins.
    static boolean physicalTapReturnedInTime(long started,long returned) {
        return started>=0 && started<=Long.MAX_VALUE-5000 && returned>=started && returned<=started+5000;
    }
    // Final non-coordinate Back or no-key gate after the higher-window proof.
    // Scope is hard-checked by the caller before final native/window evidence.
    static boolean invalidLoadFinalBackArm(boolean wholeRetainedKey,boolean exactLabel,boolean actualFocus,
        boolean finalNativeImeWindows,boolean withinOriginalDeadline) {
        return wholeRetainedKey && exactLabel && actualFocus && finalNativeImeWindows && withinOriginalDeadline;
    }
    // Narrow pre-action local501 read-only re-arm: the actual original
    // action has NOT occurred, and every current proof is positive.
    // Mere changed metadata, stale node, or unknown overlay is not a reason.
    static boolean focusedCancelHard(boolean owner,boolean original,boolean routines,boolean emptyQueue,boolean rawDefault,
        boolean sameBoot,boolean rawDraft,boolean rawTimer,boolean vmOwner,boolean vmRows,boolean vmDraft,boolean vmTimer,
        boolean vmDefault,boolean knownNativeTransition,boolean imeClear) {
        return owner && original && routines && emptyQueue && rawDefault && sameBoot && rawDraft && rawTimer &&
            vmOwner && vmRows && vmDraft && vmTimer && vmDefault && knownNativeTransition && imeClear;
    }
    // A complete null bracket follows the atomic cancellation save; an
    // actual still-present third timer can change its draft only through
    // an independently proven due measurement. Never poll a contradiction.
    static boolean focusedCancelRaw(boolean rows,boolean original,boolean measured,boolean nullBracket,
        boolean timerAfterPresent,boolean knownExpiry,boolean expiryConsistent,boolean sameFrozen) {
        return rows && expiryConsistent && sameFrozen && (!nullBracket || measured) &&
            (original || measured || knownExpiry) && (!timerAfterPresent || original || knownExpiry);
    }
    // A DISTINCT proven due draft cannot regress to the original,
    // decrease the measured time, or restore the pre-due timer flags.
    static boolean focusedCancelExpiryRaw(Long expiry,boolean previouslyKnown,boolean original,Long measurement,
        boolean beforeDueOrNull,boolean afterDueOrNull) {
        if(expiry==null)return !previouslyKnown;
        return expiry>=0 && !original && measurement!=null && measurement>=expiry &&
            afterDueOrNull && (!previouslyKnown || beforeDueOrNull);
    }
    static boolean focusedCancelExpiryVm(Long expiry,boolean finalCandidateOrFrozen,Long measurement) {
        return expiry==null || !finalCandidateOrFrozen || measurement!=null && measurement>=expiry;
    }
    // Ordered publication states: original(0), exact prior expiry(1),
    // single final candidate(2), exact frozen cancellation draft(3).
    // A value equal to frozen is final even if it also equals original.
    static int focusedCancelPublication(int prior,boolean rows,boolean original,boolean knownExpiry,boolean measured,
        boolean frozenKnown,boolean frozenMatch,boolean finalCandidateConsistent) {
        if(prior<0 || prior>3 || !rows || !finalCandidateConsistent || frozenMatch && (!frozenKnown || !measured))return -1;
        int next=frozenMatch?3:original?0:knownExpiry?1:!frozenKnown && measured?2:-1;
        return next>=prior?next:-1;
    }
    static boolean peripheralRefreshDiscard(boolean scopedPreAction,boolean explicitlyRefreshFalse,boolean priorOwnedWindow,
        boolean sameActualSource,boolean currentOwnedWindow,boolean knownPriorSource,boolean samePassiveLeafRole,
        boolean outsideActualCriticalChains,boolean freshParentReciprocalChild,boolean currentParentNonAction,
        boolean independentChildRefreshTrue,boolean uniqueActualChildIndex) {
        return scopedPreAction && explicitlyRefreshFalse && priorOwnedWindow && sameActualSource && currentOwnedWindow &&
            knownPriorSource && samePassiveLeafRole && outsideActualCriticalChains && freshParentReciprocalChild &&
            currentParentNonAction && independentChildRefreshTrue && uniqueActualChildIndex;
    }
    static boolean invalidLoadRearm(int priorRearms,boolean notActed,boolean withinOriginalDeadline,
        boolean exactCurrent,boolean sameSourcesRoles,boolean sameActualFocus,boolean sameNativeIme,
        boolean exactWholeScope,boolean observedDirectCurrentKey,boolean exactObservedWindowSet,
        boolean knownHandleTransition,boolean onlyAllowedWindowMetadata,boolean failureExplained,
        boolean geometryChanged,boolean handleChanged) {
        return priorRearms>=0 && priorRearms<3 && notActed && withinOriginalDeadline && exactCurrent &&
            sameSourcesRoles && sameActualFocus && sameNativeIme && exactWholeScope && observedDirectCurrentKey &&
            exactObservedWindowSet && knownHandleTransition && onlyAllowedWindowMetadata && failureExplained &&
            (geometryChanged || handleChanged);
    }
    // FINAL-only list viewport change after a stable initial INVALID
    // key. Direct must be exactly the old rect/count; current can alter
    // only its positive bottom and independently traversed child count.
    static boolean finalViewportBottom(int[] prior,int[] direct,int[] current,
        int priorCount,int directCount,int priorTraversed,int currentCount,int currentTraversed) {
        if(prior==null || direct==null || current==null || prior.length!=4 || direct.length!=4 || current.length!=4 ||
            !java.util.Arrays.equals(prior,direct))return false;
        return prior[0]<prior[2] && prior[1]<prior[3] && current[0]<current[2] && current[1]<current[3] &&
            prior[0]==current[0] && prior[1]==current[1] && prior[2]==current[2] && prior[3]!=current[3] &&
            priorCount>=1 && priorCount<=256 && priorCount==directCount && priorCount==priorTraversed &&
            currentCount>=1 && currentCount<=256 && currentCount==currentTraversed;
    }
    // Only the correction selector can use a passive immediate child
    // to prove its actual editable parent. No action on the label.
    static boolean correctionPassiveParent(int exactVisibleLabels,boolean visibleEnabledLabel,boolean exactPassiveRole,
        boolean immediateSameRect,boolean exactEditable501Parent,boolean noNestedOrForbiddenRole,boolean noOtherFocus,
        boolean exactOwnedListWindow,boolean fullOrOriginalPartialGeometry,boolean noHigherOrDismissible) {
        return exactVisibleLabels==1 && visibleEnabledLabel && exactPassiveRole && immediateSameRect &&
            exactEditable501Parent && noNestedOrForbiddenRole && noOtherFocus && exactOwnedListWindow &&
            fullOrOriginalPartialGeometry && noHigherOrDismissible;
    }
    static boolean finalViewportStagePair(String discardAt,String priorReadyStage) {
        return "FINAL".equals(discardAt) && "FOCUS".equals(priorReadyStage) ||
            "ARMED".equals(discardAt) && "FINAL".equals(priorReadyStage);
    }
    static boolean finalViewportDiscard(boolean scopedInitialFinal,boolean sharedFocusProof,boolean directOldListExact,
        boolean directCurrentListMismatch,boolean bottomOnly,boolean exactRootNativeFieldLabel,boolean exactAllSixChains,
        boolean exactMetadataAndHandle,boolean actualImeDisjointField,boolean withinOriginalDeadline) {
        return scopedInitialFinal && sharedFocusProof && directOldListExact && directCurrentListMismatch && bottomOnly &&
            exactRootNativeFieldLabel && exactAllSixChains && exactMetadataAndHandle && actualImeDisjointField && withinOriginalDeadline;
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
