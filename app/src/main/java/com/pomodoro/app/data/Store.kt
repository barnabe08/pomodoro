package com.pomodoro.app.data

import android.content.Context
import android.content.SharedPreferences
import com.pomodoro.app.model.ActiveRun
import com.pomodoro.app.model.PlannedSession
import com.pomodoro.app.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stockage local (SharedPreferences + JSON). Tout tourne dans le même processus :
 * l'interface, les alarmes et le service d'accessibilité lisent les mêmes StateFlow.
 */
object Store {
    private lateinit var prefs: SharedPreferences

    private val _sessions = MutableStateFlow<List<PlannedSession>>(emptyList())
    val sessions: StateFlow<List<PlannedSession>> = _sessions

    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings

    private val _run = MutableStateFlow<ActiveRun?>(null)
    val run: StateFlow<ActiveRun?> = _run

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("pomodoro", Context.MODE_PRIVATE)
        _sessions.value = runCatching { sessionsFromJson(prefs.getString(K_SESSIONS, "[]")!!) }.getOrDefault(emptyList())
        _blocked.value = prefs.getStringSet(K_BLOCKED, emptySet())!!.toSet()
        _settings.value = Settings(
            workMinutes = prefs.getInt(K_WORK, 25),
            breakMinutes = prefs.getInt(K_BREAK, 5),
            strictMode = prefs.getBoolean(K_STRICT, false),
        )
        _run.value = prefs.getString(K_RUN, null)?.let { runCatching { runFromJson(it) }.getOrNull() }
    }

    fun upsertSession(s: PlannedSession) {
        val list = _sessions.value.toMutableList()
        val i = list.indexOfFirst { it.id == s.id }
        if (i >= 0) list[i] = s else list.add(s)
        saveSessions(list)
    }

    fun deleteSession(id: String) = saveSessions(_sessions.value.filterNot { it.id == id })

    private fun saveSessions(list: List<PlannedSession>) {
        _sessions.value = list.sortedBy { it.startMinutes }
        prefs.edit().putString(K_SESSIONS, sessionsToJson(_sessions.value)).apply()
    }

    fun setBlocked(pkgs: Set<String>) {
        _blocked.value = pkgs
        prefs.edit().putStringSet(K_BLOCKED, pkgs).apply()
    }

    fun setSettings(s: Settings) {
        _settings.value = s
        prefs.edit().putInt(K_WORK, s.workMinutes).putInt(K_BREAK, s.breakMinutes)
            .putBoolean(K_STRICT, s.strictMode).apply()
    }

    fun setRun(r: ActiveRun?) {
        _run.value = r
        // commit() : on veut que l'état survive même si le processus est tué juste après.
        prefs.edit().apply { if (r == null) remove(K_RUN) else putString(K_RUN, runToJson(r)) }.commit()
    }

    // --- JSON ---------------------------------------------------------------------------------

    fun sessionsToJson(list: List<PlannedSession>): String = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id); put("title", s.title)
                put("days", JSONArray(s.days.sorted())); put("start", s.startMinutes)
                put("cycles", s.cycles); put("tasks", JSONArray(s.tasks)); put("enabled", s.enabled)
            })
        }
    }.toString()

    fun sessionsFromJson(json: String): List<PlannedSession> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val days = o.getJSONArray("days"); val tasks = o.getJSONArray("tasks")
            PlannedSession(
                id = o.getString("id"), title = o.optString("title"),
                days = (0 until days.length()).map { days.getInt(it) }.toSet(),
                startMinutes = o.getInt("start"), cycles = o.getInt("cycles"),
                tasks = (0 until tasks.length()).map { tasks.getString(it) },
                enabled = o.optBoolean("enabled", true),
            )
        }
    }

    private fun runToJson(r: ActiveRun) = JSONObject().apply {
        put("startAt", r.startAt); put("cycles", r.cycles); put("workMs", r.workMs)
        put("breakMs", r.breakMs); put("title", r.title); put("tasks", JSONArray(r.tasks))
        put("plannedId", r.plannedId ?: "")
    }.toString()

    private fun runFromJson(json: String): ActiveRun {
        val o = JSONObject(json); val t = o.getJSONArray("tasks")
        return ActiveRun(
            startAt = o.getLong("startAt"), cycles = o.getInt("cycles"),
            workMs = o.getLong("workMs"), breakMs = o.getLong("breakMs"),
            title = o.optString("title"), tasks = (0 until t.length()).map { t.getString(it) },
            plannedId = o.optString("plannedId").ifEmpty { null },
        )
    }

    private const val K_SESSIONS = "sessions"
    private const val K_BLOCKED = "blocked"
    private const val K_WORK = "work"
    private const val K_BREAK = "break"
    private const val K_STRICT = "strict"
    private const val K_RUN = "run"
}
