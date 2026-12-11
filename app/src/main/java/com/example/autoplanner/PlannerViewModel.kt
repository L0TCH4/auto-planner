package com.example.autoplanner

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class PlannerViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(app)

    private val _tasks = MutableStateFlow(repo.loadTasks())
    private val _slots = MutableStateFlow(repo.loadSlots())
    // 過ぎた除外日は不要なので、読み込み時に捨てる(ISO形式なので文字列比較で日付順になる)
    private val _recurring = MutableStateFlow(
        java.time.LocalDate.now().toString().let { today ->
            repo.loadRecurring().map { r -> r.copy(excludedDates = r.excludedDates.filter { it >= today }.toSet()) }
        }
    )
    // 過ぎた記録は不要なので、読み込み時に捨てる
    private val _consumed = MutableStateFlow(repo.loadConsumed().filter { it.end > System.currentTimeMillis() })
    private val _settings = MutableStateFlow(repo.loadSettings())
    private val _focus = MutableStateFlow<FocusSession?>(null)
    // 1年より前の記録は不要なので、読み込み時に捨てる
    private val _logs = MutableStateFlow(
        (System.currentTimeMillis() - 365L * 24 * 3600 * 1000).let { cutoff ->
            repo.loadLogs().filter { it.endedAt >= cutoff }
        }
    )

    val tasks: StateFlow<List<Task>> = _tasks
    val slots: StateFlow<List<FreeSlot>> = _slots
    val recurring: StateFlow<List<RecurringSlot>> = _recurring
    val settings: StateFlow<Settings> = _settings
    val focus: StateFlow<FocusSession?> = _focus
    val logs: StateFlow<List<FocusLog>> = _logs

    /** 課題・空き時間・くり返し・進捗・休憩設定が変わるたびに自動で再マッチング */
    val result: StateFlow<ScheduleResult> =
        combine(_tasks, _slots, _recurring, _consumed, _settings) { t, s, r, c, st ->
            Scheduler.plan(t, s, r, c, st)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ScheduleResult())

    init {
        // スケジュールが変わるたびにリマインドを張り直す
        viewModelScope.launch {
            result.collect { ReminderScheduler.reschedule(getApplication(), it.blocks) }
        }
        // 集中タイマーが動いている間は、フェーズ終了時刻に通知を出す
        viewModelScope.launch {
            _focus.collect { s ->
                val app = getApplication<Application>()
                if (s == null || s.isPaused) ReminderScheduler.cancelFocus(app)
                else if (s.phase == FocusPhase.WORK) {
                    ReminderScheduler.scheduleFocus(app, s.phaseEndAt, "🌳 集中おつかれさま！", "休憩しましょう")
                } else {
                    ReminderScheduler.scheduleFocus(app, s.phaseEndAt, "休憩おわり", "次の集中を始めましょう")
                }
            }
        }
    }

    // ---------- 課題 ----------
    fun addTask(t: Task) { _tasks.update { it + t }; repo.saveTasks(_tasks.value) }
    fun removeTask(id: String) { _tasks.update { l -> l.filterNot { it.id == id } }; repo.saveTasks(_tasks.value) }

    /** 完了チェックの切り替え。進捗で完了した課題を外すと進捗は0に戻る */
    fun toggleDone(id: String) {
        _tasks.update { l ->
            l.map {
                when {
                    it.id != id -> it
                    it.isComplete -> it.copy(done = false, progress = if (it.progress >= it.total) 0 else it.progress)
                    else -> it.copy(done = true)
                }
            }
        }
        repo.saveTasks(_tasks.value)
    }

    /** 進捗を記録する(負の値で取り消し)。consumed を渡すとその時間帯は使用済みになる */
    fun logProgress(taskId: String, amount: Int, consumed: Consumed? = null) {
        _tasks.update { l ->
            l.map { if (it.id == taskId) it.copy(progress = (it.progress + amount).coerceIn(0, it.total)) else it }
        }
        repo.saveTasks(_tasks.value)
        if (consumed != null) {
            _consumed.update { l -> (l + consumed).filter { it.end > System.currentTimeMillis() } }
            repo.saveConsumed(_consumed.value)
        }
    }

    /** スケジュール上の「やった」: そのコマの目安量を記録し、枠を使用済みにする */
    fun completeBlock(b: Block) = logProgress(b.taskId, b.units, Consumed(b.start, b.end))

    // ---------- 空き時間 ----------
    fun addSlot(s: FreeSlot) { _slots.update { it + s }; repo.saveSlots(_slots.value) }
    fun removeSlot(id: String) { _slots.update { l -> l.filterNot { it.id == id } }; repo.saveSlots(_slots.value) }
    fun addRecurring(r: RecurringSlot) { _recurring.update { it + r }; repo.saveRecurring(_recurring.value) }
    fun removeRecurring(id: String) { _recurring.update { l -> l.filterNot { it.id == id } }; repo.saveRecurring(_recurring.value) }

    private fun updateRecurring(id: String, change: (RecurringSlot) -> RecurringSlot) {
        _recurring.update { l -> l.map { r -> if (r.id == id) change(r) else r } }
        repo.saveRecurring(_recurring.value)
    }
    /** くり返しルールのうち、特定の日(yyyy-MM-dd)だけを除外する */
    fun addExcludedDate(id: String, date: String) = updateRecurring(id) { it.copy(excludedDates = it.excludedDates + date) }
    fun removeExcludedDate(id: String, date: String) = updateRecurring(id) { it.copy(excludedDates = it.excludedDates - date) }

    // ---------- 設定 ----------
    fun saveSettings(s: Settings) { _settings.value = s; repo.saveSettings(s) }

    // ---------- 集中タイマー ----------
    fun startFocus(taskId: String) {
        val task = _tasks.value.find { it.id == taskId } ?: return
        if (task.isComplete) return
        val st = _settings.value
        val now = System.currentTimeMillis()
        val work = st.workMin * 60_000L
        _focus.value = FocusSession(
            taskId = taskId, workMs = work, breakMs = st.breakMin * 60_000L,
            phaseTotalMs = work, phaseEndAt = now + work, workRunStart = now,
        )
    }

    private fun mutateFocus(change: (FocusSession, Long) -> FocusSession) {
        val s = _focus.value ?: return
        val now = System.currentTimeMillis()
        _focus.value = commitFocus(change(s, now), now)
    }

    /** 「時間(分)」課題は、作業した分数を進捗に反映する(問題数などは「終わった」ボタンで記録) */
    private fun commitFocus(s: FocusSession, now: Long): FocusSession {
        val task = _tasks.value.find { it.id == s.taskId }
        if (task == null || task.unit != ProgressUnit.MINUTES) return s
        val total = (s.workedMs(now) / 60_000).toInt()
        val delta = total - s.committedMin
        if (delta > 0) logProgress(s.taskId, delta)
        return s.copy(committedMin = maxOf(total, s.committedMin))
    }

    /** 作業フェーズが終わった(または終了した)とき、まだ記録していない作業時間を「森」に追加する */
    private fun logWork(s: FocusSession, now: Long, grown: Boolean): FocusSession {
        val delta = s.workedMs(now) - s.loggedWorkMs
        if (delta < 60_000) return s // 1分未満は記録しない(次回にまとめて記録される)
        val title = _tasks.value.find { it.id == s.taskId }?.title ?: "（削除された課題）"
        val minutes = ((delta + 30_000) / 60_000).toInt()
        _logs.update { it + FocusLog(endedAt = now, taskTitle = title, minutes = minutes, grown = grown) }
        repo.saveLogs(_logs.value)
        return s.copy(loggedWorkMs = s.loggedWorkMs + delta)
    }

    fun togglePauseFocus() = mutateFocus { s, now -> if (s.isPaused) s.resume(now) else s.pause(now) }
    fun skipFocusPhase() = mutateFocus { s, now -> logWork(s.advance(now, natural = false), now, grown = false) }

    /** UI から定期的に呼ぶ。時間が来ていたら次のフェーズへ進める */
    fun onFocusTick() {
        val s = _focus.value ?: return
        val now = System.currentTimeMillis()
        if (!s.isPaused && s.remainingMs(now) == 0L) {
            _focus.value = commitFocus(logWork(s.advance(now, natural = true), now, grown = s.phase == FocusPhase.WORK), now)
        }
    }

    fun finishFocus() {
        val s = _focus.value ?: return
        val now = System.currentTimeMillis()
        commitFocus(logWork(s, now, grown = false), now)
        _focus.value = null
    }

    /** 「1問終わった」「1ページ終わった」 */
    fun focusTap() {
        val s = _focus.value ?: return
        val t = _tasks.value.find { it.id == s.taskId } ?: return
        if (t.unit.step <= 0 || t.isComplete) return
        logProgress(t.id, t.unit.step)
        _focus.value = s.copy(taps = s.taps + t.unit.step)
    }

    fun focusUndo() {
        val s = _focus.value ?: return
        val t = _tasks.value.find { it.id == s.taskId } ?: return
        if (t.unit.step <= 0 || s.taps < t.unit.step) return
        logProgress(t.id, -t.unit.step)
        _focus.value = s.copy(taps = s.taps - t.unit.step)
    }
}
