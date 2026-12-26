package es.codeoverdose.gym.data

import es.codeoverdose.gym.BuildConfig
import kotlinx.serialization.json.*
import java.time.Instant

fun plainValue(value: JsonElement): JsonElement {
    val raw=value.jsonObject;return when(val type=raw.keys.single()) {
        "mapValue" -> JsonObject(value.fields().mapValues { plainValue(it.value) })
        "arrayValue" -> JsonArray(value.values().map(::plainValue))
        "integerValue" -> JsonPrimitive(raw.getValue(type).jsonPrimitive.content.toLong())
        "doubleValue" -> raw.getValue(type).jsonPrimitive.content.toDoubleOrNull()?.takeIf{it.isFinite()}?.let(::JsonPrimitive) ?: raw.getValue(type)
        else -> raw.getValue(type)
    }
}
fun wireValue(value:JsonElement):JsonElement=when(value){
    is JsonObject->mapValue(JsonObject(value.mapValues{wireValue(it.value)}))
    is JsonArray->arrayValue(value.map(::wireValue))
    is JsonPrimitive->when { value==JsonNull->nil();value.isString->text(value.content);value.booleanOrNull!=null->bool(value.boolean);value.longOrNull!=null->int(value.long);else->number(value.double) }
}

class PortableBackup(private val auth:AuthStore,private val local:GymDatabase,private val cloud:CloudClient) {
    private fun record(document:WireDocument)=JsonObject(buildMap {
        put("id",str(document.id));put("fields",encodeFields(document.fields));document.createTime?.let{put("createTime",str(it))};document.updateTime?.let{put("updateTime",str(it))}
    })
    private fun manifest(collections:JsonObject)=JsonObject(collections.mapValues { (_,value)->
        val c=value.jsonObject;obj("records" to c.getValue("records")).let{if(c["exists"]!=null)it.with("exists" to c.getValue("exists"))else it}
    })
    private suspend fun enumerate(scope:OwnerScope):JsonObject {
        val collections=mutableMapOf<String,JsonElement>()
        for(name in listOf("sesiones_entrenamiento","routines")) {
            val values=cloud.list(scope,name).sortedBy{it.id};scope.check()
            collections[name]=obj("count" to JsonPrimitive(values.size),"pages" to JsonPrimitive(values.size/100+1),"reachedEnd" to JsonPrimitive(true),"records" to JsonArray(values.map(::record)))
        }
        val prefs=cloud.get(scope,"app_data/user_preferences");scope.check()
        collections["user_preferences"]=obj("count" to JsonPrimitive(if(prefs==null)0 else 1),"pages" to JsonPrimitive(1),"reachedEnd" to JsonPrimitive(true),
            "exists" to JsonPrimitive(prefs!=null),"records" to JsonArray(listOfNotNull(prefs?.let(::record))))
        return JsonObject(collections)
    }
    suspend fun export(scope:OwnerScope,online:Boolean):String {
        scope.check();val started=Instant.now().toString();var stable=false;var passes=0;val observations=mutableListOf<JsonElement>()
        var collections:JsonObject;var fingerprint:String?=null;var dataAsOf:String?=null
        if(online) {
            var previous:String?=null;var current=obj()
            repeat(3) { pass -> if(!stable) {
                val passStart=Instant.now().toString();current=enumerate(scope);fingerprint=hash(manifest(current));passes=pass+1
                observations+=obj("pass" to JsonPrimitive(passes),"startedAt" to str(passStart),"completedAt" to str(Instant.now().toString()),"fingerprintSha256" to str(fingerprint!!),
                    "collections" to JsonObject(current.mapValues{(_,v)->v.jsonObject.without("records")}))
                stable=previous==fingerprint;previous=fingerprint
            } }
            collections=current;dataAsOf=Instant.now().toString()
            val cache=obj("owner" to str(scope.uid),"dataAsOf" to str(dataAsOf),"collections" to collections,"fingerprint" to str(fingerprint!!))
            try { auth.withScope(scope){local.local("backup.${scope.uid}",cache.with("cacheFingerprint" to str(hash(cache))).toString())} }
            catch(changed:OwnerChanged){throw changed}
            catch(_:android.database.sqlite.SQLiteException){ /* Offline caching is optional; the verified export remains usable. */ }
        } else {
            val cached=local.local("backup.${scope.uid}")?.let{json.parseToJsonElement(it).jsonObject}
            if(cached!=null) {
                require(cached["owner"].contentOrNull()==scope.uid && cached["cacheFingerprint"].contentOrNull()==hash(cached.without("cacheFingerprint"))) { "La observación local no es válida" }
                collections=cached.getValue("collections").jsonObject;dataAsOf=cached["dataAsOf"].contentOrNull();fingerprint=cached["fingerprint"].contentOrNull()
                require(fingerprint==hash(manifest(collections)));require(Instant.parse(dataAsOf)<=Instant.now())
                collections.values.forEach { c->c.jsonObject.getValue("records").jsonArray.forEach { r->decodeFields(r.jsonObject.getValue("fields").jsonObject) } }
            } else collections=JsonObject(listOf("sesiones_entrenamiento","routines","user_preferences").associateWith{name->
                obj("count" to JsonPrimitive(0),"pages" to JsonPrimitive(0),"reachedEnd" to JsonPrimitive(false),"records" to JsonArray(emptyList()))
                    .let{if(name=="user_preferences")it.with("exists" to JsonNull)else it}
            })
        }
        scope.check();val completed=Instant.now().toString();val source=if(online)"cloud" else "local-only"
        val envelope=obj("format" to str("gym-workout-history-backup"),"schemaVersion" to JsonPrimitive(1),"valueEncoding" to str("firestore-rest-v1-decimal-doubles"),
            "appRevision" to str("android-${BuildConfig.VERSION_NAME}"),"exportedAt" to str(completed),"owner" to obj("uid" to str(scope.uid)),"source" to str(source),
            "complete" to JsonPrimitive(online&&stable),"consistency" to obj("method" to str(if(online)"observed-stable-enumerations" else "previous-local-observation"),
                "stable" to JsonPrimitive(stable),"atomicSnapshot" to JsonPrimitive(false),"startedAt" to str(started),"completedAt" to str(completed),"passes" to JsonPrimitive(passes),
                "observations" to JsonArray(observations),"fingerprintSha256" to (fingerprint?.let(::str) ?: JsonNull)),
            "excludedPendingMutations" to obj("count" to JsonPrimitive(local.pending(scope.uid).size),"dataIncluded" to JsonPrimitive(false),"scope" to str("current-client-queue-observation"),"complete" to JsonPrimitive(false),"observedAt" to str(completed)),
            "collections" to JsonObject(collections.mapValues{(_,value)->value.jsonObject.with("source" to str(source),"complete" to JsonPrimitive(online&&stable),"dataAsOf" to (dataAsOf?.let(::str) ?: JsonNull))}),
            "warnings" to JsonArray(listOf(str(if(!online)"local-only-incomplete" else if(stable)"observed-stable-not-atomic" else "changed-during-export"))))
        scope.check();return Json{prettyPrint=true}.encodeToString(JsonObject.serializer(),envelope)
    }
}
