package cz.homequest.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

object CloudApi {
    private const val BASE = "https://xjkjpsbmkgbcdeluaftu.supabase.co"
    private const val KEY = "sb_publishable_NKhBWHjr0dJWZpex-LjOlQ_pCG3AIpS"
    private const val PREFS = "home_quest_cloud"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun token(context: Context) = prefs(context).getString("access", null)
    private fun saveSession(context: Context, json: JSONObject) {
        prefs(context).edit()
            .putString("access", json.optString("access_token"))
            .putString("refresh", json.optString("refresh_token"))
            .putString("user", json.optJSONObject("user")?.optString("id"))
            .apply()
    }

    private val refreshMutex = kotlinx.coroutines.sync.Mutex()

    private suspend fun refreshSession(context: Context, failedAccess: String?): Boolean =
        refreshMutex.withLock {
            val currentAccess = token(context)
            if (!failedAccess.isNullOrBlank() && !currentAccess.isNullOrBlank() && currentAccess != failedAccess) return@withLock true
            val refresh = prefs(context).getString("refresh", null) ?: return@withLock false
            withContext(Dispatchers.IO) {
                val connection = URL(BASE + "/auth/v1/token?grant_type=refresh_token").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "POST"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 15000
                    connection.setRequestProperty("apikey", KEY)
                    connection.setRequestProperty("Authorization", "Bearer " + KEY)
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.doOutput = true
                    connection.outputStream.use { it.write(JSONObject().put("refresh_token", refresh).toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    if (code !in 200..299) return@withContext false
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    saveSession(context, JSONObject(response))
                    true
                } catch (_: Exception) { false } finally { connection.disconnect() }
            }
        }

    private suspend fun raw(context: Context, method: String, path: String, body: String? = null, bearer: String? = null, prefer: String? = null, allowRefresh: Boolean = true): String = withContext(Dispatchers.IO) {
        val usedToken = bearer ?: token(context) ?: KEY
        val connection = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("apikey", KEY)
            connection.setRequestProperty("Authorization", "Bearer " + usedToken)
            connection.setRequestProperty("Accept", "application/json")
            if (!prefer.isNullOrBlank()) connection.setRequestProperty("Prefer", prefer)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 401 && allowRefresh && bearer == null && path != "/auth/v1/token?grant_type=refresh_token" && refreshSession(context, usedToken)) {
                return@withContext raw(context, method, path, body, token(context), prefer, false)
            }
            if (code !in 200..299) throw IllegalStateException("Server (" + code + "): " + response.take(240))
            response
        } finally { connection.disconnect() }
    }
    suspend fun ensureSession(context: Context): String {
        val refresh = prefs(context).getString("refresh", null)
        if (!refresh.isNullOrBlank()) {
            try {
                val refreshed = JSONObject(raw(context, "POST", "/auth/v1/token?grant_type=refresh_token",
                    JSONObject().put("refresh_token", refresh).toString(), KEY))
                saveSession(context, refreshed)
                return refreshed.getJSONObject("user").getString("id")
            } catch (_: Exception) { }
        }
        if (!token(context).isNullOrBlank() || !refresh.isNullOrBlank()) {
            val me = JSONObject(raw(context, "GET", "/auth/v1/user"))
            val id = me.optString("id")
            prefs(context).edit().putString("user", id).apply()
            return id
        }
        val created = JSONObject(raw(context, "POST", "/auth/v1/signup", JSONObject().put("data", JSONObject()).toString(), KEY))
        saveSession(context, created)
        return created.getJSONObject("user").getString("id")
    }

    private suspend fun rpc(context: Context, name: String, args: JSONObject = JSONObject()): String =
        raw(context, "POST", "/rest/v1/rpc/" + name, args.toString())

    suspend fun household(context: Context): Pair<String, String>? {
        val userId = ensureSession(context)
        val memberPath = "/rest/v1/household_members?select=household_id&user_id=eq." +
            URLEncoder.encode(userId, "UTF-8") + "&limit=1"
        val members = JSONArray(raw(context, "GET", memberPath))
        if (members.length() == 0) return null
        val id = members.getJSONObject(0).getString("household_id")
        val homes = JSONArray(raw(context, "GET", "/rest/v1/households?select=id,invite_code&id=eq." + id + "&limit=1"))
        if (homes.length() == 0) return null
        return Pair(id, homes.getJSONObject(0).optString("invite_code"))
    }

    suspend fun createHousehold(context: Context): Pair<String, String> {
        ensureSession(context)
        val code = rpc(context, "create_household").trim().trim('"')
        val found = household(context) ?: throw IllegalStateException("Domácnost se nepodařilo načíst.")
        return Pair(found.first, if (code.isNotBlank()) code else found.second)
    }

    suspend fun joinHousehold(context: Context, code: String): Pair<String, String> {
        ensureSession(context)
        rpc(context, "join_household", JSONObject().put("p_code", code.trim().uppercase()))
        return household(context) ?: throw IllegalStateException("Připojení proběhlo, ale domácnost se nepodařilo načíst.")
    }

    suspend fun loadQuests(context: Context, householdId: String): JSONArray {
        return JSONArray(raw(context, "GET", "/rest/v1/quests?select=id,title,description,location,completed&household_id=eq." +
            householdId + "&order=created_at.desc"))
    }

    suspend fun addQuest(context: Context, householdId: String, title: String, note: String, place: String) {
        val userId = prefs(context).getString("user", null)
        val item = JSONObject().put("household_id", householdId).put("title", title)
            .put("description", note).put("location", place).put("completed", false)
        if (!userId.isNullOrBlank()) item.put("created_by", userId)
        raw(context, "POST", "/rest/v1/quests", item.toString())
    }

    suspend fun updateQuest(context: Context, id: String, title: String, note: String, place: String, done: Boolean) {
        val item = JSONObject().put("title", title).put("description", note)
            .put("location", place).put("completed", done)
        raw(context, "PATCH", "/rest/v1/quests?id=eq." + id, item.toString())
    }

    suspend fun deleteQuest(context: Context, id: String) {
        raw(context, "DELETE", "/rest/v1/quests?id=eq." + id)
    }

    suspend fun importLocal(context: Context, householdId: String, local: JSONArray) {
        if (local.length() == 0) return
        val batch = JSONArray()
        for (i in 0 until local.length()) {
            val q = local.getJSONObject(i)
            batch.put(JSONObject().put("household_id", householdId)
                .put("title", q.optString("title"))
                .put("description", q.optString("note"))
                .put("location", q.optString("place"))
                .put("completed", q.optBoolean("done")))
        }
        raw(context, "POST", "/rest/v1/quests", batch.toString())
    }

    fun localQuests(context: Context): JSONArray {
        val prefs = context.getSharedPreferences("home_quest_local", Context.MODE_PRIVATE)
        return try { JSONArray(prefs.getString("quests", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
    }

    suspend fun registerPushToken(context: Context, householdId: String, pushToken: String) {
        val userId = ensureSession(context)
        val item = JSONObject()
            .put("token", pushToken)
            .put("user_id", userId)
            .put("household_id", householdId)
            .put("platform", "android")
        raw(context, "POST", "/rest/v1/device_tokens?on_conflict=token", item.toString(),
            prefer = "resolution=merge-duplicates,return=minimal")
        prefs(context).edit().putString("household_id", householdId).apply()
    }

    suspend fun notifyHousehold(context: Context, householdId: String, title: String, body: String) {
        val payload = JSONObject()
            .put("household_id", householdId)
            .put("title", title)
            .put("body", body)
        raw(context, "POST", "/functions/v1/send-quest-notification", payload.toString())
    }


    suspend fun loadShoppingItems(context: Context, householdId: String): JSONArray {
        return JSONArray(raw(context, "GET", "/rest/v1/shopping_items?select=id,item,checked&household_id=eq." +
            householdId + "&order=created_at.asc"))
    }

    suspend fun addShoppingItem(context: Context, householdId: String, item: String) {
        val userId = ensureSession(context)
        val body = JSONObject()
            .put("household_id", householdId)
            .put("item", item.trim())
            .put("checked", false)
            .put("created_by", userId)
        raw(context, "POST", "/rest/v1/shopping_items", body.toString())
    }

    suspend fun updateShoppingItem(context: Context, id: String, checked: Boolean) {
        val body = JSONObject().put("checked", checked)
        raw(context, "PATCH", "/rest/v1/shopping_items?id=eq." + id, body.toString())
    }

    suspend fun deleteShoppingItem(context: Context, id: String) {
        raw(context, "DELETE", "/rest/v1/shopping_items?id=eq." + id)
    }

    suspend fun clearShoppingList(context: Context, householdId: String) {
        raw(context, "DELETE", "/rest/v1/shopping_items?household_id=eq." + householdId)
    }

    fun clearLocal(context: Context) {
        context.getSharedPreferences("home_quest_local", Context.MODE_PRIVATE).edit().putString("quests", "[]").apply()
    }
}
