package es.codeoverdose.gym.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import es.codeoverdose.gym.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Account(val uid: String, val email: String, val idToken: String, val refreshToken: String, val expiresAt: Long)
class OwnerChanged : IllegalStateException("La cuenta ha cambiado")
data class OwnerScope(val uid: String, val generation: Long, private val owner: AuthStore) {
    fun check() { if (!owner.isCurrent(uid, generation)) throw OwnerChanged() }
}
class ApiFailure(val status: Int, val rpc: String, message: String) : Exception(message) {
    val retryable get() = status == 0 || status in listOf(408, 429, 500, 502, 503, 504) || rpc in listOf("ABORTED", "UNAVAILABLE", "DEADLINE_EXCEEDED")
}

/** Credentials never enter the workout database, exports, logs or source control. */
interface CredentialVault {
    fun read(): Account?
    fun write(value: Account)
    fun clear()
}
interface AuthTransport {
    fun json(url: String, body: JsonObject): JsonObject
    fun refresh(url: String, token: String): JsonObject
}
object DefaultAuthTransport : AuthTransport {
    override fun json(url: String, body: JsonObject) = Http.send("POST",url,body).jsonObject
    override fun refresh(url: String, token: String) = Http.sendForm(url,"grant_type=refresh_token&refresh_token="+URLEncoder.encode(token,"UTF-8")).jsonObject
}
private class AndroidCredentialVault(context: Context) : CredentialVault {
    private val prefs = context.getSharedPreferences("gym_auth", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("gym.auth.v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("gym.auth.v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    override fun write(value: Account) {
        val raw = obj("uid" to str(value.uid), "email" to str(value.email), "token" to str(value.idToken),
            "refresh" to str(value.refreshToken), "expires" to JsonPrimitive(value.expiresAt)).toString().toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(raw)
        check(prefs.edit().putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("session", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) { "No se pudo conservar la sesión" }
    }
    override fun read(): Account? = runCatching {
        val value = prefs.getString("session", null) ?: return null
        val iv = Base64.decode(prefs.getString("iv", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        val raw = json.parseToJsonElement(String(cipher.doFinal(Base64.decode(value, Base64.NO_WRAP)))).jsonObject
        Account(raw.getValue("uid").jsonPrimitive.content, raw.getValue("email").jsonPrimitive.content,
            raw.getValue("token").jsonPrimitive.content, raw.getValue("refresh").jsonPrimitive.content, raw.getValue("expires").jsonPrimitive.long)
    }.getOrNull()

    override fun clear() { check(prefs.edit().clear().commit()) }
}

class AuthStore(private val vault: CredentialVault, private val transport: AuthTransport = DefaultAuthTransport,
    private val clock: () -> Long = System::currentTimeMillis) {
    constructor(context: Context) : this(AndroidCredentialVault(context))
    // Isolated debuggable integration venues can exercise the real encrypted
    // vault and AuthStore with their own fail-closed transport. The normal
    // constructor and production/default-debug transport are unchanged.
    internal constructor(context: Context, transport: AuthTransport) : this(AndroidCredentialVault(context),transport) {
        require(BuildConfig.DEBUG)
    }
    private val counter = AtomicLong(0)
    private val refreshLock = Mutex()
    @Volatile var account: Account? = vault.read(); private set
    val generation get() = counter.get()
    @Synchronized fun scope(): OwnerScope = OwnerScope(account?.uid ?: throw OwnerChanged(), generation, this)
    @Synchronized fun isCurrent(uid: String, expected: Long) = account?.uid == uid && generation == expected
    @Synchronized fun <T> withScope(scope: OwnerScope, action: () -> T): T { scope.check(); return action() }

    suspend fun signIn(email: String, password: String, signup: Boolean = false) = withContext(Dispatchers.IO) {
        val expected = generation
        require(email.isNotBlank() && password.length >= 6) { "Introduce un correo y una contraseña de al menos 6 caracteres" }
        val method = if (signup) "signUp" else "signInWithPassword"
        val raw = transport.json("https://identitytoolkit.googleapis.com/v1/accounts:$method?key=${BuildConfig.FIREBASE_API_KEY}",
            obj("email" to str(email.trim()), "password" to str(password), "returnSecureToken" to JsonPrimitive(true))).jsonObject
        val next = Account(raw.getValue("localId").jsonPrimitive.content, raw["email"].contentOrNull() ?: email.trim(),
            raw.getValue("idToken").jsonPrimitive.content, raw.getValue("refreshToken").jsonPrimitive.content,
            clock() + raw.getValue("expiresIn").jsonPrimitive.long * 1000)
        synchronized(this@AuthStore) {
            if (generation != expected) throw OwnerChanged()
            vault.write(next); account = next; counter.incrementAndGet()
        }
    }
    suspend fun resetPassword(email: String) = withContext(Dispatchers.IO) {
        require(email.isNotBlank()) { "Introduce tu correo" }
        transport.json("https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${BuildConfig.FIREBASE_API_KEY}",
            obj("requestType" to str("PASSWORD_RESET"), "email" to str(email.trim())))
    }
    suspend fun token(scope: OwnerScope, force: Boolean = false): String = refreshLock.withLock {
        scope.check()
        val current = account ?: throw OwnerChanged()
        if (!force && current.expiresAt > clock() + 60_000) return@withLock current.idToken
        val raw = withContext(Dispatchers.IO) {
            transport.refresh("https://securetoken.googleapis.com/v1/token?key=${BuildConfig.FIREBASE_API_KEY}", current.refreshToken).jsonObject
        }
        val next = current.copy(idToken = raw.getValue("id_token").jsonPrimitive.content,
            refreshToken = raw.getValue("refresh_token").jsonPrimitive.content,
            expiresAt = clock() + raw.getValue("expires_in").jsonPrimitive.long * 1000)
        require(raw["user_id"].contentOrNull() == current.uid)
        synchronized(this@AuthStore) {
            scope.check()
            vault.write(next); account = next
        }
        next.idToken
    }
    @Synchronized fun logout() {
        vault.clear()
        counter.incrementAndGet(); account = null
    }
}

object Http {
    private fun requireDefaultTransport(){
        // Constant false for every ordinary app build. In the isolated local
        // variant accidentally constructing the normal client cannot open
        // any network connection, regardless of URL, even without its guard.
        check(!BuildConfig.LOCAL_TIMER_QA){"Default HTTP transport denied in isolated timer QA"}
    }
    fun send(method: String, url: String, body: JsonElement? = null, token: String? = null): JsonElement {
        requireDefaultTransport()
        return request(method,url,body?.toString(),"application/json; charset=utf-8",token)
    }
    fun sendForm(url: String, form: String): JsonElement {
        requireDefaultTransport()
        return request("POST",url,form,"application/x-www-form-urlencoded",null)
    }
    internal fun sendUsingConnection(method:String,url:String,body:JsonElement?,token:String?,open:(String)->HttpURLConnection):JsonElement {
        require(BuildConfig.DEBUG)
        return request(method,url,body?.toString(),"application/json; charset=utf-8",token,open)
    }
    internal fun sendFormUsingConnection(url:String,form:String,open:(String)->HttpURLConnection):JsonElement {
        require(BuildConfig.DEBUG)
        return request("POST",url,form,"application/x-www-form-urlencoded",null,open)
    }
    private fun request(method: String, url: String, body: String?, type: String, token: String?,
        open:(String)->HttpURLConnection={ URL(it).openConnection() as HttpURLConnection }): JsonElement {
        val connection = try { open(url) } catch (failure:ApiFailure) { throw failure } catch (_: Exception) { throw ApiFailure(0, "UNAVAILABLE", "Sin conexión. Tus cambios se conservan en este dispositivo.") }
        try {
            connection.requestMethod = method; connection.connectTimeout = 15_000; connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            body?.let { connection.doOutput = true; connection.setRequestProperty("Content-Type", type); connection.outputStream.use { output -> output.write(it.toByteArray(Charsets.UTF_8)) } }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer); if (count < 0) break
                    require(output.size() + count <= 20 * 1024 * 1024) { "Respuesta demasiado grande" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: byteArrayOf()
            require(bytes.size <= 20 * 1024 * 1024) { "Respuesta demasiado grande; prueba una exportación paginada" }
            val parsed = runCatching { json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) }
            if (status !in 200..299) {
                val error = parsed.getOrNull().objectOrEmpty()["error"].objectOrEmpty()
                val code = error["status"].contentOrNull() ?: error["message"].contentOrNull()?.substringBefore(' ') ?: "HTTP_$status"
                val message = when {
                    code.contains("INVALID_LOGIN") || code.contains("INVALID_PASSWORD") || code.contains("EMAIL_NOT_FOUND") -> "Correo o contraseña incorrectos"
                    code.contains("EMAIL_EXISTS") -> "Este correo ya tiene una cuenta"
                    code.contains("TOO_MANY") -> "Demasiados intentos. Vuelve a probar más tarde."
                    status == 403 -> "El servidor ha rechazado la operación. Se conserva para revisión."
                    status == 401 -> "Vuelve a iniciar sesión para sincronizar"
                    else -> "No se pudo completar la operación ($code). Tus cambios locales se conservan."
                }
                throw ApiFailure(status, code, message)
            }
            return parsed.getOrElse { throw ApiFailure(0, "INVALID_ACK", "Respuesta incompleta; se conserva la operación para verificarla.") }
        } catch (failure: ApiFailure) { throw failure }
        catch (_: java.io.IOException) { throw ApiFailure(0, "UNAVAILABLE", "Sin conexión. Tus cambios se conservan en este dispositivo.") }
        finally { connection.disconnect() }
    }
}
