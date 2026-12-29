package es.codeoverdose.gym;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Positive two-source removal proof for the initial local INVALID FOCUS read only. */
final class LocalFocusDismissalAdmission {
    private LocalFocusDismissalAdmission() {}

    static boolean dismissOnly(boolean view,boolean enabledVisible,boolean dismissable,boolean noInputOrOtherAction,
                               int children,int[] actions,int dismiss,int accessFocus) {
        return view && enabledVisible && dismissable && noInputOrOtherAction && children==1 &&
            actions!=null && actions.length==2 && dismiss!=accessFocus &&
            ((actions[0]==dismiss && actions[1]==accessFocus)||(actions[1]==dismiss && actions[0]==accessFocus));
    }

    static boolean parentDelta(boolean sameParent,boolean exactExceptCount,int before,int after,int removedIndex) {
        return sameParent && exactExceptCount && before>0 && before<=256 && after==before-1 &&
            removedIndex>=0 && removedIndex<before;
    }

    // Equality is actual source identity (AccessibilityNodeInfo.equals in the
    // instrumentation), not path, text, role, or replacement at the old index.
    static boolean orderedSurvivors(List<?> old,int removedIndex,List<?> now) {
        if(old==null || now==null || old.isEmpty() || old.size()>256 ||
            removedIndex<0 || removedIndex>=old.size() || now.size()!=old.size()-1 ||
            old.stream().anyMatch(Objects::isNull) || now.stream().anyMatch(Objects::isNull) ||
            new HashSet<>(old).size()!=old.size() || new HashSet<>(now).size()!=now.size())return false;
        int j=0;
        for(int i=0;i<old.size();i++){
            if(i==removedIndex)continue;
            if(!Objects.equals(old.get(i),now.get(j++)))return false;
        }
        return true;
    }

    // A previous reciprocal path can only shift at the removed sibling's
    // index. This is path comparison DATA, never source selection.
    static int[] survivorPath(int[] old,int[] parent,int removedIndex) {
        if(old==null || parent==null || old.length>40 || parent.length>=40 || removedIndex<0)return null;
        for(int p:old)if(p<0)return null;
        for(int p:parent)if(p<0)return null;
        int[] result=Arrays.copyOf(old,old.length);
        if(old.length<=parent.length)return result;
        for(int i=0;i<parent.length;i++)if(old[i]!=parent[i])return result;
        int child=old[parent.length];
        if(child==removedIndex)return null;
        if(child>removedIndex)result[parent.length]--;
        return result;
    }

    static boolean inventoryCount(int oldCount,int currentCount) {
        return oldCount>=3 && oldCount<=256 && currentCount==oldCount-2;
    }

    static boolean candidate(boolean initialScope,boolean knownOwnSameRefreshFalse,boolean exactDismissRole,
                             boolean singlePassiveChild,boolean outsideAllChains,boolean parentDelta,
                             boolean reciprocalOrderedSurvivors,boolean finalParentExact,
                             int sharedRecoveries,boolean beforeDeadline) {
        return initialScope && knownOwnSameRefreshFalse && exactDismissRole && singlePassiveChild &&
            outsideAllChains && parentDelta && reciprocalOrderedSurvivors && finalParentExact &&
            sharedRecoveries>=0 && sharedRecoveries<3 && beforeDeadline;
    }

    static boolean complete(boolean entireFreshInventory,boolean removedBothAbsent,boolean exactSurvivors,
                            boolean exactParentAgain,boolean allSixEndpointSourcesChains,boolean oldReadyKey,
                            boolean originalReady,boolean currentHigherAndIme,boolean exactWholeScope,
                            boolean beforeDeadline) {
        return entireFreshInventory && removedBothAbsent && exactSurvivors && exactParentAgain &&
            allSixEndpointSourcesChains && oldReadyKey && originalReady &&
            currentHigherAndIme && exactWholeScope && beforeDeadline;
    }
}
