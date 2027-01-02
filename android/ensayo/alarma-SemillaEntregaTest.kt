package es.codeoverdose.gym

import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Disposable rig. Puts an invented owner, one routine and one workout in the
 * delivered release build, on a phone that never has a network. It creates
 * nothing in any service: the credential is a word, not a token. */
@RunWith(AndroidJUnit4::class)
class SemillaEntregaTest {
    @Test fun seed() {
        val app=ApplicationProvider.getApplicationContext<GymApplication>()
        check(app.packageName=="es.codeoverdose.gym" && app.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        check(app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE==0)
        check(app.auth.account==null && !File(app.filesDir,"semilla.json").exists())
        val uid="sinred"+UUID.randomUUID().toString().replace("-","")
        val routine=UUID.randomUUID().toString();val session=UUID.randomUUID().toString()
        val root="projects/offline/databases/(default)/documents/users/$uid"
        app.database.replace(uid,"routines",listOf(WireDocument("$root/routines/$routine",obj("name" to text("Ensayo sin red"),
            "exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(3))))))  ,"2027-01-01T00:00:00Z")),true)
        val workout=obj("userId" to text(uid),"sessionId" to text(session),"nombreEntrenamiento" to text("Ensayo"),
            "fecha" to timestamp(java.time.Instant.parse("2027-01-01T10:00:00Z")),"ejercicios" to arrayValue(emptyList()))
        app.database.replace(uid,"sessions",listOf(WireDocument("$root/sesiones_entrenamiento/$session",workout,"2027-01-01T00:00:00Z")),true)
        app.database.local("language","es")
        val seconds=checkNotNull(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("segundos")).toLong()
        check(seconds in 180L..86400L)
        app.database.setting(uid,"rest.default.duration",seconds.toString(),true)
        val vault=AuthStore::class.java.getDeclaredField("vault").apply{isAccessible=true}.get(app.auth) as CredentialVault
        vault.write(Account(uid,"gym-android-pilot-"+UUID.randomUUID().toString().replace("-","")+"@example.invalid","sin-red","sin-red",Long.MAX_VALUE))
        check(vault.read()?.uid==uid)
        File(app.filesDir,"semilla.json").writeText(obj("uid" to str(uid),"routine" to str(routine),"capture" to str(session),
            "hash" to str(java.security.MessageDigest.getInstance("SHA-256").digest(workout.toString().toByteArray()).joinToString(""){"%02x".format(it)})).toString())
    }

    /** One hundred and fifty alarm clocks, one after another, like the app's own.
     * Only their due time and the elapsed time Android gave them are kept. */
    @Test fun muestras() {
        val app=ApplicationProvider.getApplicationContext<GymApplication>()
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val alarms=app.getSystemService(android.app.AlarmManager::class.java)
        val line=Regex("Next wake from idle: Alarm\\{\\S+ type 0 origWhen (\\d+) whenElapsed (\\d+) es\\.codeoverdose\\.gym\\}\\s+tag=\\*walarm\\*:MUESTRA\\.(\\d+)\\s")
        val rows=StringBuilder()
        for(i in 1..150) {
            val fired=java.util.concurrent.CountDownLatch(1);val action="MUESTRA.$i"
            val receiver=object:android.content.BroadcastReceiver(){override fun onReceive(c:android.content.Context,x:android.content.Intent){fired.countDown()}}
            androidx.core.content.ContextCompat.registerReceiver(app,receiver,android.content.IntentFilter(action),androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            val pending=android.app.PendingIntent.getBroadcast(app,900+i,android.content.Intent(action).setPackage(app.packageName),
                android.app.PendingIntent.FLAG_IMMUTABLE)
            val due=System.currentTimeMillis()+1500
            alarms.setAlarmClock(android.app.AlarmManager.AlarmClockInfo(due,pending),pending)
            val dump=android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("dumpsys alarm")).bufferedReader().use{it.readText()}
            val m=checkNotNull(line.find(dump)){"sample $i not registered"}
            check(m.groupValues[1]==due.toString() && m.groupValues[3]==i.toString())
            check(fired.await(10,java.util.concurrent.TimeUnit.SECONDS)){"sample $i never fired"}
            app.unregisterReceiver(receiver)
            rows.append("$i $due ${m.groupValues[2]}\n")
        }
        File(app.filesDir,"muestras.txt").writeText(rows.toString())
    }
}
