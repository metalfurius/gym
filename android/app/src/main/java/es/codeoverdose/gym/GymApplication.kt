package es.codeoverdose.gym

import android.app.Application
import android.content.Context
import androidx.work.*
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.timer.RestTimer
import java.util.concurrent.TimeUnit

open class GymApplication : Application() {
    lateinit var auth: AuthStore; private set
    lateinit var database: GymDatabase; private set
    lateinit var repository: GymRepository; private set
    lateinit var timer: RestTimer; private set
    protected open fun createAuth()=AuthStore(this)
    protected open fun createDatabase()=GymDatabase(this)
    protected open fun createCloud(auth:AuthStore)=CloudClient(auth)
    override fun onCreate() {
        super.onCreate()
        auth=createAuth(); database=createDatabase(); repository=GymRepository(auth,database,createCloud(auth))
        timer=RestTimer(this,auth,database); timer.channels()
        repository.onQueued = { scheduleSync() }
        // A cold alarm delivery creates Application before its receiver. Expired
        // alarms are consumed only by the receiver, or by an explicit UI/boot recovery.
    }
    fun scheduleSync() {
        val request=OneTimeWorkRequestBuilder<GymSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
        WorkManager.getInstance(this).enqueueUniqueWork("gym-sync",ExistingWorkPolicy.APPEND_OR_REPLACE,request)
    }
}
class GymSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context,parameters) {
    override suspend fun doWork(): Result {
        val app=applicationContext as GymApplication
        if (app.auth.account==null) return Result.success()
        return try { app.repository.sync(app.auth.scope()); Result.success() }
        catch (_: OwnerChanged) { Result.success() }
        catch (failure: ApiFailure) { if(failure.retryable) Result.retry() else Result.failure() }
        catch (_: Exception) { Result.failure() }
    }
}
