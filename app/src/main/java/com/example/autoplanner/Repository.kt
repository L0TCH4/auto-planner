package com.example.autoplanner

import android.content.Context
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** SharedPreferences + JSON による簡易保存 */
class Repository(context: Context) {
    private val prefs = context.getSharedPreferences("planner", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val taskSer = ListSerializer(Task.serializer())
    private val slotSer = ListSerializer(FreeSlot.serializer())
    private val recurringSer = ListSerializer(RecurringSlot.serializer())
    private val consumedSer = ListSerializer(Consumed.serializer())

    fun loadTasks(): List<Task> = load("tasks", taskSer)
    fun loadSlots(): List<FreeSlot> = load("slots", slotSer)
    fun loadRecurring(): List<RecurringSlot> = load("recurring", recurringSer)
    fun loadConsumed(): List<Consumed> = load("consumed", consumedSer)

    fun saveTasks(list: List<Task>) = save("tasks", taskSer, list)
    fun saveSlots(list: List<FreeSlot>) = save("slots", slotSer, list)
    fun saveRecurring(list: List<RecurringSlot>) = save("recurring", recurringSer, list)
    fun saveConsumed(list: List<Consumed>) = save("consumed", consumedSer, list)

    fun loadSettings(): Settings = runCatching {
        json.decodeFromString(Settings.serializer(), prefs.getString("settings", null) ?: "{}")
    }.getOrDefault(Settings())

    fun saveSettings(s: Settings) =
        prefs.edit().putString("settings", json.encodeToString(Settings.serializer(), s)).apply()

    private val logSer = ListSerializer(FocusLog.serializer())
    fun loadLogs(): List<FocusLog> = load("focus_logs", logSer)
    fun saveLogs(list: List<FocusLog>) = save("focus_logs", logSer, list)

    private fun <T> save(key: String, ser: KSerializer<List<T>>, list: List<T>) =
        prefs.edit().putString(key, json.encodeToString(ser, list)).apply()

    private fun <T> load(key: String, ser: KSerializer<List<T>>): List<T> =
        runCatching { json.decodeFromString(ser, prefs.getString(key, null) ?: "[]") }
            .getOrDefault(emptyList())
}
