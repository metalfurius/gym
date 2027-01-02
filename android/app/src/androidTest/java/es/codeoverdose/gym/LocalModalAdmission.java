package es.codeoverdose.gym;

/** Pure, local-only admission predicates used by actual installed snapshots.
 * No input, window or timer is synthesized by this helper. */
final class LocalModalAdmission {
    enum Mode {
        DEFAULT_SAVE("Descanso predeterminado", "10", "Guardar predeterminado", 12L, 1, 12L),
        OVERRIDE("Reiniciar este descanso", "45", "Reiniciar", 10L, 2, 10L);

        final String title, input, confirm;
        final long defaultBefore, duration;
        final int set;
        Mode(String title, String input, String confirm, long defaultBefore, int set, long duration) {
            this.title=title; this.input=input; this.confirm=confirm;
            this.defaultBefore=defaultBefore; this.set=set; this.duration=duration;
        }
        boolean matchesTimer(int actualSet,long actualDuration) {
            return actualSet==set && actualDuration==duration;
        }
    }
    static boolean sameNative(Object oldRoot,Object oldToken,Object actualRoot,Object actualToken) {
        return oldRoot!=null && oldToken!=null && oldRoot==actualRoot && oldToken==actualToken;
    }
    static boolean exactContent(Mode mode,int titleCount,String title,int fieldCount,String input,
                                int confirmCount,String confirm,int cancelCount) {
        return mode!=null && titleCount==1 && mode.title.equals(title) && fieldCount==1 && mode.input.equals(input)
                && confirmCount==1 && mode.confirm.equals(confirm) && cancelCount==1;
    }
    static boolean scope(boolean sameOwnerAndGeneration,boolean sameDraft,boolean sameDefault,boolean sameTimeline) {
        return sameOwnerAndGeneration && sameDraft && sameDefault && sameTimeline;
    }
    static boolean geometry(boolean sameNative,int providerCount,boolean application,boolean active,
                            boolean focused,int activeFocusedCount,boolean rootContained,boolean pathsContained,
                            boolean distinctControls,boolean higherClear,boolean siblingClear,boolean widthOk,boolean heightOk) {
        return sameNative && providerCount==1 && application && active && focused && activeFocusedCount==1 &&
                rootContained && pathsContained && distinctControls && higherClear && siblingClear && widthOk && heightOk;
    }
}
