package es.codeoverdose.gym.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import es.codeoverdose.gym.domain.PreviousHistoryVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*

data class PendingOperation(val sequence: Long, val owner: String, val id: String, val kind: String,
    val entity: String, val payload: JsonObject, val status: String, val error: String?, val parent: String? = null)
data class SnapshotState(val complete: Boolean, val observedAt: Long, val revision: Long)

class GymDatabase(context: Context) : SQLiteOpenHelper(context, "gym-native-v1.db", null, 1) {
    val changes = MutableStateFlow(0L)
    private val referenceVersions=mutableMapOf<String,PreviousHistoryVersion>()
    init { setWriteAheadLoggingEnabled(true) }
    @Synchronized override fun onOpen(db:SQLiteDatabase) {
        super.onOpen(db)
        // No offer may survive a helper connection reopening, even if this
        // same SQLiteOpenHelper/owner object is reused.
        referenceVersions.clear()
    }
    @Synchronized override fun close() {
        super.close()
        referenceVersions.clear()
    }
    override fun onConfigure(db: SQLiteDatabase) { db.execSQL("PRAGMA synchronous=FULL") }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE documents(owner TEXT NOT NULL,kind TEXT NOT NULL,id TEXT NOT NULL,raw TEXT NOT NULL,PRIMARY KEY(owner,kind,id))")
        db.execSQL("CREATE TABLE snapshots(owner TEXT NOT NULL,kind TEXT NOT NULL,complete INTEGER NOT NULL,observed INTEGER NOT NULL,revision INTEGER NOT NULL,PRIMARY KEY(owner,kind))")
        db.execSQL("CREATE TABLE outbox(seq INTEGER PRIMARY KEY AUTOINCREMENT,owner TEXT NOT NULL,op_id TEXT NOT NULL UNIQUE,kind TEXT NOT NULL,entity TEXT NOT NULL,payload TEXT NOT NULL,status TEXT NOT NULL,error TEXT,parent TEXT)")
        db.execSQL("CREATE TABLE acknowledgements(owner TEXT NOT NULL,op_id TEXT NOT NULL,status TEXT NOT NULL,PRIMARY KEY(owner,op_id))")
        db.execSQL("CREATE INDEX outbox_owner ON outbox(owner,seq)")
        db.execSQL("CREATE TABLE drafts(owner TEXT PRIMARY KEY,raw TEXT NOT NULL)")
        db.execSQL("CREATE TABLE settings(owner TEXT NOT NULL,key TEXT NOT NULL,value TEXT NOT NULL,PRIMARY KEY(owner,key))")
        db.execSQL("CREATE TABLE local_state(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { error("Unsupported database migration") }
    // Only confirmed sessions or their outbox eligibility affect references.
    // Opaque identities are unique per owner and DB instance; no schema or
    // persistent counters. Called under this same monitor, before changed().
    // Nested rollback may conservatively invalidate but never restore a token.
    @Synchronized fun previousReferenceVersion(owner:String)=referenceVersions.getOrPut(owner){PreviousHistoryVersion()}
    private fun referenceChanged(owner:String){referenceVersions[owner]=PreviousHistoryVersion()}
    private fun sessionOperation(kind:String)=kind.startsWith("session.")
    private fun changed() { changes.value += 1 }
    @Synchronized fun <T> atomic(action:()->T):T {
        val db=writableDatabase;db.beginTransaction()
        try { val result=action();db.setTransactionSuccessful();return result } finally { db.endTransaction() }
    }
    private fun content(vararg pairs: Pair<String, String?>) = ContentValues().apply { pairs.forEach { (key, value) -> if (value == null) putNull(key) else put(key, value) } }
    private fun invalidateBackup(db:SQLiteDatabase,owner:String){
        db.delete("local_state","key=?",arrayOf("backup.$owner"))
        val key="generation.$owner"
        val previous=db.rawQuery("SELECT value FROM local_state WHERE key=?",arrayOf(key)).use{if(it.moveToFirst())it.getString(0).toLong()else 0L}
        require(previous in 0 until Long.MAX_VALUE)
        db.putVerified("local_state",null,content("key" to key,"value" to (previous+1).toString()),SQLiteDatabase.CONFLICT_REPLACE)
    }
    @Synchronized fun domainGeneration(owner:String)=local("generation.$owner")?.toLong() ?: 0L
    @Synchronized fun invalidateBackup(owner:String){atomic{invalidateBackup(writableDatabase,owner)};changed()}
    @Synchronized fun documents(owner: String, kind: String): List<WireDocument> = readableDatabase.rawQuery(
        "SELECT raw FROM documents WHERE owner=? AND kind=? ORDER BY id", arrayOf(owner, kind)).use { cursor ->
        buildList { while (cursor.moveToNext()) add(WireDocument.parse(json.parseToJsonElement(cursor.getString(0)).jsonObject)) }
    }
    @Synchronized fun snapshot(owner: String, kind: String): SnapshotState = readableDatabase.rawQuery(
        "SELECT complete,observed,revision FROM snapshots WHERE owner=? AND kind=?", arrayOf(owner, kind)).use {
        if (it.moveToFirst()) SnapshotState(it.getInt(0) == 1, it.getLong(1), it.getLong(2)) else SnapshotState(false, 0, 0)
    }
    @Synchronized fun replace(owner: String, kind: String, documents: List<WireDocument>, complete: Boolean, revision: Long = 0) {
        val db = writableDatabase; db.beginTransaction()
        try {
            db.delete("documents", "owner=? AND kind=?", arrayOf(owner, kind))
            documents.forEach { document ->
                require(document.name.contains("/documents/users/$owner/"))
                db.insertOrThrow("documents", null, content("owner" to owner, "kind" to kind, "id" to document.id, "raw" to document.raw().toString()))
            }
            db.putVerified("snapshots", null, content("owner" to owner, "kind" to kind,
                "complete" to if (complete) "1" else "0", "observed" to System.currentTimeMillis().toString(), "revision" to revision.toString()), SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if(kind=="sessions")referenceChanged(owner)
        changed()
    }
    @Synchronized fun putDocument(owner: String, kind: String, document: WireDocument?, id: String) {
        if (document == null) writableDatabase.delete("documents", "owner=? AND kind=? AND id=?", arrayOf(owner, kind, id))
        else {
            require(document.name.contains("/documents/users/$owner/"))
            writableDatabase.putVerified("documents", null, content("owner" to owner, "kind" to kind, "id" to id,
                "raw" to document.raw().toString()), SQLiteDatabase.CONFLICT_REPLACE)
        }
        if(kind=="sessions")referenceChanged(owner)
        changed()
    }
    @Synchronized fun pending(owner: String): List<PendingOperation> = readableDatabase.rawQuery(
        "SELECT seq,owner,op_id,kind,entity,payload,status,error,parent FROM outbox WHERE owner=? AND status!='dismissed' ORDER BY seq", arrayOf(owner)).use { cursor ->
        buildList { while (cursor.moveToNext()) add(PendingOperation(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
            cursor.getString(3), cursor.getString(4), json.parseToJsonElement(cursor.getString(5)).jsonObject, cursor.getString(6), cursor.getString(7),cursor.getString(8))) }
    }
    private fun insertOperation(db: SQLiteDatabase, owner: String, id: String, kind: String, entity: String, payload: JsonObject, parent: String? = null) {
        require(payload["userId"].contentOrNull() == owner)
        invalidateBackup(db,owner)
        db.insertOrThrow("outbox", null, content("owner" to owner, "op_id" to id, "kind" to kind, "entity" to entity,
            "payload" to payload.toString(), "status" to "pending","parent" to parent))
    }
    @Synchronized fun enqueue(owner: String, id: String, kind: String, entity: String, payload: JsonObject, parent: String? = null) {
        insertOperation(writableDatabase, owner, id, kind, entity, payload,parent)
        if(sessionOperation(kind))referenceChanged(owner)
        changed()
    }
    @Synchronized fun enqueueBatch(owner:String,operations:List<PendingOperation>) {
        val db=writableDatabase;db.beginTransaction()
        try { operations.forEach { require(it.owner==owner);insertOperation(db,owner,it.id,it.kind,it.entity,it.payload,it.parent) };db.setTransactionSuccessful() }
        finally { db.endTransaction() }
        if(operations.any{sessionOperation(it.kind)})referenceChanged(owner)
        changed()
    }
    @Synchronized fun submit(owner: String, id: String, payload: JsonObject, draft: JsonObject?) {
        val db = writableDatabase; db.beginTransaction()
        try {
            if(draft!=null) {
                val current=this.draft(owner)
                require(current==draft && current["submitted"]?.jsonPrimitive?.booleanOrNull!=true) { "El entrenamiento cambió antes de guardar. Revisa el borrador y vuelve a intentarlo." }
            }
            insertOperation(db, owner, id, "session.create", id, payload)
            if (draft != null) db.putVerified("drafts", null, content("owner" to owner,
                "raw" to draft.with("submitted" to JsonPrimitive(true)).toString()), SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        referenceChanged(owner)
        changed()
    }
    @Synchronized fun stateOperation(id: String, owner: String, state: String, message: String?) {
        require(state in listOf("pending", "blocked", "conflict", "dismissed","dependency"))
        val db=writableDatabase;db.beginTransaction()
        lateinit var kind:String
        try {
            val previous=db.rawQuery("SELECT status,kind FROM outbox WHERE owner=? AND op_id=?",arrayOf(owner,id)).use{check(it.moveToFirst());kind=it.getString(1);it.getString(0)}
            if(state=="dismissed")require(previous in listOf("conflict","dependency")) { "No se puede descartar una operación de resultado incierto" }
            check(db.update("outbox", content("status" to state, "error" to message), "op_id=? AND owner=?", arrayOf(id, owner)) == 1)
            if(state=="conflict") db.putVerified("acknowledgements",null,content("owner" to owner,"op_id" to id,"status" to "conflict"),SQLiteDatabase.CONFLICT_REPLACE)
            if(state=="dismissed" && previous=="dependency")db.putVerified("acknowledgements",null,content("owner" to owner,"op_id" to id,"status" to "cancelled"),SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if(sessionOperation(kind))referenceChanged(owner)
        changed()
    }
    @Synchronized fun outcome(owner: String,id: String): String? = readableDatabase.rawQuery("SELECT status FROM acknowledgements WHERE owner=? AND op_id=?",arrayOf(owner,id)).use { if(it.moveToFirst()) it.getString(0) else null }
    @Synchronized fun acknowledge(operation: PendingOperation, document: WireDocument?, kind: String? = null) {
        val db = writableDatabase; db.beginTransaction()
        try {
            if (kind != null) {
                val recordId = if (kind == "preferences") "user_preferences" else operation.entity
                if (document == null) db.delete("documents", "owner=? AND kind=? AND id=?", arrayOf(operation.owner, kind, recordId))
                else db.putVerified("documents", null, content("owner" to operation.owner, "kind" to kind,
                    "id" to recordId, "raw" to document.raw().toString()), SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.putVerified("acknowledgements",null,content("owner" to operation.owner,"op_id" to operation.id,"status" to "applied"),SQLiteDatabase.CONFLICT_REPLACE)
            check(db.delete("outbox", "op_id=? AND owner=?", arrayOf(operation.id, operation.owner)) == 1)
            val draft = draft(operation.owner)
            if (operation.kind == "session.create" && draft?.get("captureId").contentOrNull() == operation.entity)
                db.delete("drafts", "owner=?", arrayOf(operation.owner))
            // Partial local projection after a mutation is never declared a complete server snapshot.
            val affected=when { operation.kind.startsWith("session.")->"sessions";operation.kind.startsWith("routine.")->"routines";else->"preferences" }
            db.update("snapshots", ContentValues().apply { put("complete", 0) }, "owner=? AND kind=?", arrayOf(operation.owner,affected))
            invalidateBackup(db,operation.owner)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if(kind=="sessions" || sessionOperation(operation.kind))referenceChanged(operation.owner)
        changed()
    }
    @Synchronized fun draft(owner: String): JsonObject? = readableDatabase.rawQuery("SELECT raw FROM drafts WHERE owner=?", arrayOf(owner)).use {
        if (it.moveToFirst()) json.parseToJsonElement(it.getString(0)).jsonObject else null
    }
    @Synchronized fun saveDraft(owner: String, value: JsonObject?) {
        if (value == null) writableDatabase.delete("drafts", "owner=?", arrayOf(owner))
        else {
            require(value["userId"].contentOrNull() == owner)
            writableDatabase.putVerified("drafts", null, content("owner" to owner, "raw" to value.toString()), SQLiteDatabase.CONFLICT_REPLACE)
        }
        changed()
    }
    @Synchronized fun setting(owner: String, key: String, fallback: String = ""): String = readableDatabase.rawQuery(
        "SELECT value FROM settings WHERE owner=? AND key=?", arrayOf(owner, key)).use { if (it.moveToFirst()) it.getString(0) else fallback }
    @Synchronized fun setting(owner: String, key: String, value: String, write: Boolean) {
        require(write)
        writableDatabase.putVerified("settings", null, content("owner" to owner, "key" to key, "value" to value), SQLiteDatabase.CONFLICT_REPLACE); changed()
    }
    @Synchronized fun local(key: String): String? = readableDatabase.rawQuery("SELECT value FROM local_state WHERE key=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }
    @Synchronized fun local(key: String, value: String?) {
        if (value == null) writableDatabase.delete("local_state", "key=?", arrayOf(key))
        else writableDatabase.putVerified("local_state", null, content("key" to key, "value" to value), SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }
}

private fun SQLiteDatabase.putVerified(table: String, nullColumn: String?, values: ContentValues, algorithm: Int): Long {
    val row = insertWithOnConflict(table, nullColumn, values, algorithm)
    check(row >= 0) { "No se pudo conservar el cambio en almacenamiento local" }
    return row
}
