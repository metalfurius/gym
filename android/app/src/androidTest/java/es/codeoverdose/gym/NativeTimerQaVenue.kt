package es.codeoverdose.gym

import androidx.test.platform.app.InstrumentationRegistry

/** Disjoint installed-test venues, not a production runtime flag. The local
 * variant is never permitted to claim the historical/live service baseline. */
internal fun checkNativeTimerQaVenue(app:GymApplication):Boolean {
    val args=InstrumentationRegistry.getArguments()
    val local=args.getString("gymLocalTimerQa")=="demo-gym-sync-local-only"
    if(local){
        check(args.getString("gymLiveQa")==null && BuildConfig.DEBUG && BuildConfig.LOCAL_TIMER_QA && BuildConfig.BUILD_TYPE=="timerLocalQa" &&
            BuildConfig.FIREBASE_PROJECT=="demo-gym-sync" && BuildConfig.FIREBASE_API_KEY=="gym-local-timer-qa" &&
            app.packageName=="es.codeoverdose.gym.timerqa" && app.javaClass.name=="es.codeoverdose.gym.LocalTimerApplication")
    }else{
        check(args.getString("gymLocalTimerQa")==null && args.getString("gymLiveQa")=="isolated-gymm-178fb" &&
            !BuildConfig.DEBUG && !BuildConfig.LOCAL_TIMER_QA && BuildConfig.BUILD_TYPE=="release" && BuildConfig.FIREBASE_PROJECT=="gymm-178fb" &&
            app.packageName=="es.codeoverdose.gym" && app.javaClass==GymApplication::class.java)
    }
    return local
}
