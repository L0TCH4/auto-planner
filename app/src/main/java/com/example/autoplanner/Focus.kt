package com.example.autoplanner

enum class FocusPhase { WORK, BREAK }

/**
 * 集中タイマーの状態(Forest 風)。時刻(epoch ms)で持つので、画面を離れても正確に進む。
 * 作業時間の合計 = accumWorkMs + (動作中の作業フェーズなら 現在 - workRunStart)
 */
data class FocusSession(
    val taskId: String,
    val workMs: Long,
    val breakMs: Long,
    val phase: FocusPhase = FocusPhase.WORK,
    val phaseTotalMs: Long,
    val phaseEndAt: Long,                 // 動作中のみ有効
    val pausedRemainingMs: Long? = null,  // 一時停止中は残り時間が入る
    val accumWorkMs: Long = 0,
    val workRunStart: Long? = null,
    val committedMin: Int = 0,            // 「時間(分)」課題で、すでに進捗へ反映した分
    val trees: Int = 0,                   // 最後まで集中できた回数
    val taps: Int = 0,                    // この回に「終わった」ボタンで記録した量
    val loggedWorkMs: Long = 0,           // 「森」の記録に反映済みの作業時間
) {
    val isPaused: Boolean get() = pausedRemainingMs != null

    fun remainingMs(now: Long): Long = pausedRemainingMs ?: (phaseEndAt - now).coerceAtLeast(0)

    fun workedMs(now: Long): Long = accumWorkMs + (workRunStart?.let { (now - it).coerceAtLeast(0) } ?: 0L)

    fun pause(now: Long): FocusSession =
        if (isPaused) this
        else copy(pausedRemainingMs = remainingMs(now), accumWorkMs = workedMs(now), workRunStart = null)

    fun resume(now: Long): FocusSession {
        val rem = pausedRemainingMs ?: return this
        return copy(
            pausedRemainingMs = null,
            phaseEndAt = now + rem,
            workRunStart = if (phase == FocusPhase.WORK) now else null,
        )
    }

    /**
     * 今のフェーズを終えて次へ進む。
     * natural = 時間いっぱいまで続けた(木が育った)。false はスキップで、作業は「今」までを数え、木は増えない。
     */
    fun advance(now: Long, natural: Boolean): FocusSession {
        if (phase == FocusPhase.BREAK) return startWork(now)
        val endAt = if (natural) phaseEndAt else now
        val worked = accumWorkMs + (workRunStart?.let { (endAt - it).coerceAtLeast(0) } ?: 0L)
        val base = copy(accumWorkMs = worked, workRunStart = null, trees = trees + if (natural) 1 else 0)
        return if (breakMs > 0) {
            base.copy(phase = FocusPhase.BREAK, phaseTotalMs = breakMs, phaseEndAt = now + breakMs, pausedRemainingMs = null)
        } else base.startWork(now)
    }

    private fun startWork(now: Long): FocusSession = copy(
        phase = FocusPhase.WORK, phaseTotalMs = workMs, phaseEndAt = now + workMs,
        workRunStart = now, pausedRemainingMs = null,
    )
}
