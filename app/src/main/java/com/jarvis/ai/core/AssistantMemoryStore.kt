package com.jarvis.ai.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Durable, on-device activity memory for completed and pending assistant tasks.
 * Store only task metadata and user-approved facts; never store passwords, PINs or OTPs.
 */
class AssistantMemoryStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "jarvis_memory.db", null, 3) {

    data class PlanStep(
        val id: Long,
        val parentTaskId: Long,
        val order: Int,
        val title: String,
        val status: String
    )

    data class ActivityRecord(
        val id: Long,
        val occurredAt: Long,
        val kind: String,
        val title: String,
        val details: String,
        val status: String
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE activity_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                occurred_at INTEGER NOT NULL,
                kind TEXT NOT NULL,
                title TEXT NOT NULL,
                details TEXT NOT NULL,
                status TEXT NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX activity_time_idx ON activity_log(occurred_at)")
        db.execSQL(
            """CREATE TABLE task_plan_steps (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                parent_task_id INTEGER NOT NULL,
                step_order INTEGER NOT NULL,
                title TEXT NOT NULL,
                status TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                UNIQUE(parent_task_id, step_order)
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX plan_parent_idx ON task_plan_steps(parent_task_id, step_order)")
        db.execSQL(
            """CREATE TABLE approved_facts (
                fact_key TEXT PRIMARY KEY,
                fact_value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )""".trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS task_plan_steps (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    parent_task_id INTEGER NOT NULL,
                    step_order INTEGER NOT NULL,
                    title TEXT NOT NULL,
                    status TEXT NOT NULL,
                    updated_at INTEGER NOT NULL,
                    UNIQUE(parent_task_id, step_order)
                )""".trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS plan_parent_idx ON task_plan_steps(parent_task_id, step_order)")
        }
        // Version 2 installations did not create this table during upgrade.
        // Create it at v3 so both v1 and v2 databases migrate without data loss.
        if (oldVersion < 3) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS approved_facts (
                    fact_key TEXT PRIMARY KEY,
                    fact_value TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                )""".trimIndent()
            )
        }
    }

    fun recordTask(
        kind: String,
        title: String,
        details: String = "",
        status: String = "started",
        occurredAt: Long = System.currentTimeMillis()
    ): Long {
        if (containsCredentialLikeText("$title $details")) return -1L
        val values = ContentValues().apply {
            put("occurred_at", occurredAt)
            put("kind", kind.take(40))
            put("title", title.take(300))
            put("details", details.take(2000))
            put("status", status.take(40))
        }
        return writableDatabase.insert("activity_log", null, values)
    }

    fun updateTaskResult(id: Long, details: String, status: String) {
        if (containsCredentialLikeText(details)) return
        val values = ContentValues().apply {
            put("details", details.take(2000))
            put("status", status.take(40))
        }
        writableDatabase.update("activity_log", values, "id=?", arrayOf(id.toString()))
    }

    /** Save a generated plan once; existing step progress is never overwritten. */
    fun savePlanSteps(parentTaskId: Long, steps: List<String>): Int {
        if (parentTaskId <= 0L) return 0
        val cleanSteps = steps.map { it.trim().take(300) }
            .filter { it.isNotBlank() && !containsCredentialLikeText(it) }
            .distinctBy { it.lowercase() }
            .take(10)
        if (cleanSteps.isEmpty()) return 0
        val db = writableDatabase
        val parentExists = db.query(
            "activity_log", arrayOf("id"), "id=?",
            arrayOf(parentTaskId.toString()), null, null, null, "1"
        ).use { it.moveToFirst() }
        if (!parentExists) return 0
        val existingCount = db.query(
            "task_plan_steps", arrayOf("id"), "parent_task_id=?",
            arrayOf(parentTaskId.toString()), null, null, null
        ).use { it.count }
        if (existingCount > 0) return existingCount
        var saved = 0
        db.beginTransaction()
        try {
            cleanSteps.forEachIndexed { index, title ->
                val values = ContentValues().apply {
                    put("parent_task_id", parentTaskId)
                    put("step_order", index + 1)
                    put("title", title)
                    put("status", "planned")
                    put("updated_at", System.currentTimeMillis())
                }
                if (db.insert("task_plan_steps", null, values) != -1L) saved++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return saved
    }

    fun planStepsForTask(parentTaskId: Long): List<PlanStep> {
        val rows = mutableListOf<PlanStep>()
        readableDatabase.query(
            "task_plan_steps",
            arrayOf("id", "parent_task_id", "step_order", "title", "status"),
            "parent_task_id=?", arrayOf(parentTaskId.toString()),
            null, null, "step_order ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) rows += PlanStep(
                cursor.getLong(0), cursor.getLong(1), cursor.getInt(2),
                cursor.getString(3), cursor.getString(4)
            )
        }
        return rows
    }

    fun updatePlanStep(stepId: Long, status: String): Boolean {
        val safeStatus = status.lowercase()
        if (stepId <= 0L || safeStatus !in setOf(
                "planned", "in_progress", "awaiting_confirmation",
                "blocked", "completed", "failed"
            )) return false
        val values = ContentValues().apply {
            put("status", safeStatus)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.update(
            "task_plan_steps", values, "id=?", arrayOf(stepId.toString())
        ) > 0
    }

    /** Accept a progress update only when the user explicitly names a step and its state. */
    fun updateLatestPlanStepFromUser(message: String): Boolean {
        val progress = AssistantPlanner.parsePlanProgress(message) ?: return false
        val order = progress.order
        val newStatus = progress.status
        // Bind progress only to the newest open plan. Never let a step number
        // accidentally modify an older, unrelated task that happens to use it.
        val parent = unfinishedTasks(100).firstOrNull {
            it.kind == "assistant_task" && planStepsForTask(it.id).any { step ->
                step.status !in setOf("completed", "failed")
            }
        } ?: return false
        val step = planStepsForTask(parent.id).firstOrNull { it.order == order } ?: return false
        if (step.status == "completed" && newStatus == "in_progress") return false
        if (step.status == newStatus) return false
        if (!updatePlanStep(step.id, newStatus)) return false
        val allSteps = planStepsForTask(parent.id)
        when {
            allSteps.isNotEmpty() && allSteps.all { it.status == "completed" } ->
                updateTaskResult(parent.id, "All planned steps were explicitly confirmed complete by the user.", "completed")
            newStatus == "blocked" ->
                updateTaskResult(parent.id, "A planned step was reported blocked by the user.", "blocked")
            else ->
                updateTaskResult(parent.id, "Plan progress updated from the user's explicit confirmation.", "in_progress")
        }
        return true
    }

    fun rememberApprovedFact(key: String, value: String, now: Long = System.currentTimeMillis()) {
        val safeKey = key.trim().take(80)
        if (safeKey.isBlank() || containsCredentialLikeText("$safeKey $value")) return
        val values = ContentValues().apply {
            put("fact_key", safeKey)
            put("fact_value", value.take(1000))
            put("updated_at", now)
        }
        writableDatabase.insertWithOnConflict(
            "approved_facts", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getApprovedFact(key: String): String? =
        readableDatabase.query(
            "approved_facts", arrayOf("fact_value"), "fact_key=?",
            arrayOf(key.take(80)), null, null, null
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    /** Daily checklist items are stored locally and scoped to the device's current day. */
    fun addDailyPlanItem(title: String, dueTime: String? = null, priority: String = "normal"): Long {
        val clean = title.trim().take(300)
        if (clean.isBlank() || containsCredentialLikeText(clean)) return -1L
        val safeTime = dueTime?.takeIf { Regex("""^([01]\d|2[0-3]):[0-5]\d$""").matches(it) }
        val safePriority = priority.takeIf { it in setOf("high", "normal", "low") } ?: "normal"
        val metadata = listOfNotNull(safeTime?.let { "due_time=$it" }, "priority=$safePriority")
            .joinToString(";")
        return recordTask(
            kind = "daily_plan",
            title = clean,
            details = "Added to today's checklist; $metadata",
            status = "planned"
        )
    }

    fun dailyPlanToday(): List<ActivityRecord> =
        today().filter { it.kind == "daily_plan" }

    fun completeDailyPlanItem(query: String): ActivityRecord? {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return null
        val match = dailyPlanToday().firstOrNull {
            it.status !in setOf("completed", "cancelled") &&
                (it.title.lowercase() == needle ||
                    it.title.lowercase().contains(needle) ||
                    needle.contains(it.title.lowercase()))
        } ?: return null
        updateTaskResult(match.id, "Completed after the user's explicit confirmation.", "completed")
        return match.copy(status = "completed")
    }

    /** Update only explicitly supplied schedule fields on a pending daily task. */
    fun updateDailyPlanItem(query: String, dueTime: String?, priority: String?): ActivityRecord? {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return null
        val match = dailyPlanToday().firstOrNull {
            it.status !in setOf("completed", "cancelled") &&
                (it.title.lowercase() == needle ||
                    it.title.lowercase().contains(needle) ||
                    needle.contains(it.title.lowercase()))
        } ?: return null
        val safeTime = dueTime?.takeIf { Regex("""^([01]\d|2[0-3]):[0-5]\d$""").matches(it) }
        val safePriority = priority?.takeIf { it in setOf("high", "normal", "low") }
        if (safeTime == null && safePriority == null) return null
        var details = match.details
        if (safeTime != null) {
            details = if (Regex("""due_time=\d{2}:\d{2}""").containsMatchIn(details)) {
                details.replace(Regex("""due_time=\d{2}:\d{2}"""), "due_time=$safeTime")
            } else "$details; due_time=$safeTime"
        }
        if (safePriority != null) {
            details = if (Regex("""priority=(high|normal|low)""").containsMatchIn(details)) {
                details.replace(Regex("""priority=(high|normal|low)"""), "priority=$safePriority")
            } else "$details; priority=$safePriority"
        }
        updateTaskResult(match.id, details, "planned")
        return match.copy(details = details, status = "planned")
    }

    /** Cancel a matching pending checklist item without erasing its history. */
    fun cancelDailyPlanItem(query: String): ActivityRecord? {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return null
        val match = dailyPlanToday().firstOrNull {
            it.status !in setOf("completed", "cancelled") &&
                (it.title.lowercase() == needle ||
                    it.title.lowercase().contains(needle) ||
                    needle.contains(it.title.lowercase()))
        } ?: return null
        updateTaskResult(match.id, match.details + "; Cancelled at the user's explicit request.", "cancelled")
        return match.copy(status = "cancelled")
    }

    fun today(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<ActivityRecord> {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return readEvents("occurred_at>=? AND occurred_at<?", arrayOf(start.toString(), end.toString()))
    }

    fun yesterday(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<ActivityRecord> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.atStartOfDay(zone).toInstant().toEpochMilli()
        return readEvents("occurred_at>=? AND occurred_at<?", arrayOf(start.toString(), end.toString()))
    }

    fun rememberNote(note: String, now: Long = System.currentTimeMillis()): Long {
        val clean = note.trim().take(500)
        if (clean.isBlank()) return -1L
        return recordTask(
            kind = "personal_note",
            title = clean,
            details = "User explicitly asked JARVIS to remember this.",
            status = "saved",
            occurredAt = now
        )
    }

    fun savedNotes(limit: Int = 50): List<ActivityRecord> =
        readEvents("kind=?", arrayOf("personal_note"), limit.coerceIn(1, 100))

    fun exportPersonalNotesJson(): String {
        val notes = JSONArray()
        savedNotes(100).forEach { note ->
            if (!containsCredentialLikeText(note.title)) {
                notes.put(JSONObject()
                    .put("title", note.title)
                    .put("occurred_at", note.occurredAt))
            }
        }
        return JSONObject()
            .put("format", "JARVIS_PERSONAL_MEMORIES")
            .put("version", 1)
            .put("notes", notes)
            .toString()
    }

    /** Export task history and approved personal notes for the encrypted backup flow. */
    fun exportFullMemoryJson(): String {
        val root = JSONObject()
            .put("format", "JARVIS_PERSONAL_MEMORIES")
            .put("version", 3)
        val notes = JSONArray()
        savedNotes(100).forEach { note ->
            if (!containsCredentialLikeText(note.title)) {
                notes.put(JSONObject().put("title", note.title).put("occurred_at", note.occurredAt))
            }
        }
        val tasks = JSONArray()
        recentTasks(500).filter { it.kind != "personal_note" }.asReversed().forEach { item ->
            if (!containsCredentialLikeText(item.title + " " + item.details)) {
                tasks.put(JSONObject()
                    .put("occurred_at", item.occurredAt)
                    .put("kind", item.kind.take(40))
                    .put("title", item.title.take(300))
                    .put("details", item.details.take(2000))
                    .put("status", item.status.take(40)))
            }
        }
        val plans = JSONArray()
        recentTasks(500).filter { it.kind == "assistant_task" }.forEach { parent ->
            planStepsForTask(parent.id).forEach { step ->
                plans.put(JSONObject()
                    .put("parent_kind", parent.kind)
                    .put("parent_title", parent.title.take(300))
                    .put("parent_occurred_at", parent.occurredAt)
                    .put("step_order", step.order)
                    .put("title", step.title.take(300))
                    .put("status", step.status))
            }
        }
        return root.put("notes", notes).put("tasks", tasks).put("plans", plans).toString()
    }

    /** Restore v1 note-only backups and v2 full-history backups without duplicating rows. */
    fun importFullMemoryJson(json: String): Int {
        if (json.length > 1_500_000) throw IllegalArgumentException("Backup file is too large.")
        val root = JSONObject(json)
        val version = root.optInt("version", -1)
        if (root.optString("format") != "JARVIS_PERSONAL_MEMORIES" || version !in 1..3) {
            throw IllegalArgumentException("This is not a supported JARVIS memory backup.")
        }
        val notes = root.optJSONArray("notes") ?: JSONArray()
        val tasks = if (version >= 2) root.optJSONArray("tasks") ?: JSONArray() else JSONArray()
        val plans = if (version >= 3) root.optJSONArray("plans") ?: JSONArray() else JSONArray()
        if (notes.length() > 500) throw IllegalArgumentException("Backup contains too many notes.")
        if (tasks.length() > 500) throw IllegalArgumentException("Backup contains too many task records.")
        if (plans.length() > 1000) throw IllegalArgumentException("Backup contains too many plan steps.")

        // Validate the complete payload before writing anything, so a malformed
        // task section cannot leave a partially restored notes-only backup.
        val db = writableDatabase
        var imported = 0
        db.beginTransaction()
        try {
            val existingNotes = mutableSetOf<String>()
            db.query(
                "activity_log", arrayOf("title"), "kind=?", arrayOf("personal_note"),
                null, null, null
            ).use { cursor ->
                while (cursor.moveToNext()) existingNotes.add(cursor.getString(0).lowercase())
            }
            for (index in 0 until notes.length()) {
                val item = notes.optJSONObject(index) ?: continue
                val title = item.optString("title").trim().take(500)
                if (title.isBlank() || containsCredentialLikeText(title) ||
                    !existingNotes.add(title.lowercase())) continue
                val occurredAt = item.optLong("occurred_at", System.currentTimeMillis())
                    .takeIf { it > 0L } ?: System.currentTimeMillis()
                val values = ContentValues().apply {
                    put("occurred_at", occurredAt)
                    put("kind", "personal_note")
                    put("title", title)
                    put("details", "User explicitly asked JARVIS to remember this.")
                    put("status", "saved")
                }
                if (db.insert("activity_log", null, values) != -1L) imported++
            }
            for (index in 0 until tasks.length()) {
                val item = tasks.optJSONObject(index) ?: continue
                val kind = item.optString("kind").trim().take(40)
                val title = item.optString("title").trim().take(300)
                val details = item.optString("details").trim().take(2000)
                val occurredAt = item.optLong("occurred_at", 0L)
                val status = item.optString("status", "restored").take(40)
                if (kind.isBlank() || kind == "personal_note" || title.isBlank() ||
                    containsCredentialLikeText("$title $details") || occurredAt <= 0L) continue
                val duplicate = db.query(
                    "activity_log", arrayOf("id"),
                    "kind=? AND title=? AND occurred_at=?",
                    arrayOf(kind, title, occurredAt.toString()), null, null, null, "1"
                ).use { it.moveToFirst() }
                if (!duplicate) {
                    val values = ContentValues().apply {
                        put("occurred_at", occurredAt)
                        put("kind", kind)
                        put("title", title)
                        put("details", details)
                        put("status", status)
                    }
                    if (db.insert("activity_log", null, values) != -1L) imported++
                }
            }
            for (index in 0 until plans.length()) {
                val item = plans.optJSONObject(index) ?: continue
                val parentKind = item.optString("parent_kind").take(40)
                val parentTitle = item.optString("parent_title").trim().take(300)
                val parentTime = item.optLong("parent_occurred_at", 0L)
                val order = item.optInt("step_order", 0)
                val title = item.optString("title").trim().take(300)
                val status = item.optString("status", "planned").lowercase()
                if (parentKind != "assistant_task" || parentTitle.isBlank() || parentTime <= 0L ||
                    order !in 1..10 || title.isBlank() || containsCredentialLikeText(title) ||
                    status !in setOf("planned", "in_progress", "awaiting_confirmation", "blocked", "completed", "failed")) continue
                val parentId = db.query(
                    "activity_log", arrayOf("id"),
                    "kind=? AND title=? AND occurred_at=?",
                    arrayOf(parentKind, parentTitle, parentTime.toString()),
                    null, null, null, "1"
                ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else -1L }
                if (parentId <= 0L) continue
                val values = ContentValues().apply {
                    put("parent_task_id", parentId)
                    put("step_order", order)
                    put("title", title)
                    put("status", status)
                    put("updated_at", System.currentTimeMillis())
                }
                if (db.insertWithOnConflict(
                    "task_plan_steps", null, values, SQLiteDatabase.CONFLICT_IGNORE
                ) != -1L) imported++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return imported
    }

    fun importPersonalNotesJson(json: String): Int {
        if (json.length > 1_000_000) throw IllegalArgumentException("Backup file is too large.")
        val root = JSONObject(json)
        if (root.optString("format") != "JARVIS_PERSONAL_MEMORIES" ||
            root.optInt("version", -1) != 1) {
            throw IllegalArgumentException("This is not a supported JARVIS memory backup.")
        }
        val items = root.optJSONArray("notes") ?: JSONArray()
        if (items.length() > 500) throw IllegalArgumentException("Backup contains too many notes.")
        val existing = savedNotes(100).map { it.title.lowercase() }.toMutableSet()
        var imported = 0
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val title = item.optString("title").trim().take(500)
            if (title.isBlank() || containsCredentialLikeText(title) ||
                !existing.add(title.lowercase())) continue
            rememberNote(title, item.optLong("occurred_at", System.currentTimeMillis()))
            imported++
        }
        return imported
    }

    private fun containsCredentialLikeText(value: String): Boolean {
        val lower = value.lowercase()
        val sensitiveWords = listOf(
            "password", "passcode", "पासवर्ड", "upi pin", "atm pin",
            "cvv", "cvc", "otp", "one time password", "one-time password",
            "ओटीपी", "सुरक्षा कोड", "card number", "credit card number",
            "debit card number", "bank account number"
        )
        if (sensitiveWords.any(lower::contains)) return true
        return Regex("""\bpin\b|\bpin code\b|\bपासकोड\b""")
            .containsMatchIn(lower)
    }

    fun clearPersonalNotes(): Int =
        writableDatabase.delete("activity_log", "kind=?", arrayOf("personal_note"))

    /** Escape SQL LIKE metacharacters so a user's %, _ or \\ is searched literally. */
    private fun escapeLikeQuery(value: String): String =
        value.replace("\\\\", "\\\\\\\\")
            .replace("%", "\\\\%")
            .replace("_", "\\\\_")

    fun deleteNotesMatching(query: String): Int {
        val needle = query.trim().take(100)
        if (needle.isBlank()) return 0
        val pattern = "%${escapeLikeQuery(needle)}%"
        return writableDatabase.delete(
            "activity_log",
            "kind=? AND LOWER(title) LIKE LOWER(?) ESCAPE '\\'",
            arrayOf("personal_note", pattern)
        )
    }

    fun searchTasks(query: String, limit: Int = 30): List<ActivityRecord> {
        val needle = query.trim().take(100)
        if (needle.isBlank()) return emptyList()
        val pattern = "%${escapeLikeQuery(needle)}%"
        return readEvents(
            "(title LIKE ? ESCAPE '\\' OR details LIKE ? ESCAPE '\\' OR kind LIKE ? ESCAPE '\\')",
            arrayOf(pattern, pattern, pattern),
            limit.coerceIn(1, 100)
        )
    }

    fun recentTasks(limit: Int = 30): List<ActivityRecord> =
        readEvents(null, null, limit.coerceIn(1, 500))

    /** Tasks explicitly left open are surfaced before ordinary activity during continuity recall. */
    /** True when at least one saved multi-step task still has unfinished work. */
    fun hasOpenPlan(): Boolean = unfinishedTasks(100).any { task ->
        task.kind == "assistant_task" && planStepsForTask(task.id).any { step ->
            step.status !in setOf("completed", "failed")
        }
    }

    fun unfinishedTasks(limit: Int = 20): List<ActivityRecord> =
        readEvents(
            "LOWER(status) IN ('started','pending','in_progress','planned','awaiting_execution','awaiting_verification','awaiting_confirmation','blocked','needs_approval')",
            emptyArray(),
            limit.coerceIn(1, 100)
        )

    private fun readEvents(
        selection: String?,
        args: Array<String>?,
        limit: Int = 500
    ): List<ActivityRecord> {
        val rows = mutableListOf<ActivityRecord>()
        readableDatabase.query(
            "activity_log",
            arrayOf("id", "occurred_at", "kind", "title", "details", "status"),
            selection, args, null, null, "occurred_at DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) rows += ActivityRecord(
                c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                c.getString(4), c.getString(5)
            )
        }
        return rows
    }

    fun formatSummary(records: List<ActivityRecord>, localeTag: String = "mr-IN"): String {
        if (records.isEmpty()) return "कालच्या कामांची नोंद उपलब्ध नाही."
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        return records.sortedBy { it.occurredAt }.joinToString("\n") { item ->
            val time = Instant.ofEpochMilli(item.occurredAt)
                .atZone(ZoneId.systemDefault()).format(formatter)
            "$time • ${item.title} — ${item.status}"
        }
    }

    fun deleteAllMemory() {
        writableDatabase.delete("task_plan_steps", null, null)
        writableDatabase.delete("activity_log", null, null)
        writableDatabase.delete("approved_facts", null, null)
    }
}
