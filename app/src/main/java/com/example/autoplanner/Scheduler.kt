package com.example.autoplanner

/**
 * 自動マッチングのアルゴリズム(貪欲法)
 *  1. 未完了の課題を「締切が早い順 → 優先度が高い順」に並べる
 *  2. 空き時間(過去分と「やった」記録済みの枠を除く)を、
 *     「集中 workMin 分 → 休憩 breakMin 分」のリズムで区切る(休憩は課題を入れない)
 *  3. 区切った枠を早い順に使い、課題の【残り量を換算した残り時間】を締切までに割り当てる
 *  4. 問題数・文字数などの課題は、各コマの時間に応じて目安量(units)を配分する
 */
object Scheduler {
    private const val MIN = 60_000L
    private const val DAY = 24 * 60 * MIN
    private const val MAX_HORIZON_DAYS = 90

    /** 単発の空き + くり返しの空き を合わせてマッチングする(アプリからはこちらを使う) */
    fun plan(
        tasks: List<Task>,
        slots: List<FreeSlot>,
        recurring: List<RecurringSlot>,
        consumed: List<Consumed>,
        settings: Settings = Settings(),
        now: Long = System.currentTimeMillis(),
    ): ScheduleResult {
        // くり返しは、未完了課題の最も遅い締切まで(最大90日)展開する
        val horizon = tasks.filterNot { it.isComplete }.maxOfOrNull { it.deadline }
            ?.coerceIn(now, now + MAX_HORIZON_DAYS * DAY) ?: now
        val expanded = Recurrence.expand(recurring, now, horizon)
        return schedule(
            tasks, slots + expanded, consumed, now,
            minChunkMin = minOf(15, settings.workMin),
            workMin = settings.workMin, breakMin = settings.breakMin,
        )
    }

    fun schedule(
        tasks: List<Task>,
        slots: List<FreeSlot>,
        consumed: List<Consumed> = emptyList(),
        now: Long = System.currentTimeMillis(),
        minChunkMin: Int = 15,
        workMin: Int = 0,   // 0 なら休憩を入れない
        breakMin: Int = 0,
    ): ScheduleResult {
        val allBreaks = mutableListOf<BreakBlock>()
        val free = withBreaks(buildFree(slots, consumed, now), workMin * MIN, breakMin * MIN, minChunkMin * MIN, allBreaks)
        val blocks = mutableListOf<Block>()
        val unscheduled = mutableListOf<Unscheduled>()
        val minChunk = minChunkMin * MIN

        val ordered = tasks.filter { it.remainingMinutes > 0 }.sortedWith(
            compareBy<Task> { it.deadline }.thenByDescending { it.priority }
        )
        for (task in ordered) {
            var remaining = task.remainingMinutes * MIN
            val totalUnits = task.remainingUnits
            var allocatedMs = 0L
            var unitsAssigned = 0
            for (i in free.indices) {
                if (remaining <= 0) break
                val s = free[i][0]
                val e = free[i][1]
                if (s >= task.deadline) break // 以降の枠は締切後
                val len = minOf(e, task.deadline) - s
                if (len < minOf(minChunk, remaining)) continue
                val take = minOf(len, remaining)
                allocatedMs += take
                remaining -= take
                // 累計の換算量との差分をこのコマの目安量にする(最後のコマで残りを使い切る)
                val cum = if (remaining <= 0) totalUnits
                else minOf(totalUnits, task.minutesToUnits((allocatedMs / MIN).toInt()))
                blocks += Block(task.id, task.title, s, s + take, cum - unitsAssigned, task.unit)
                unitsAssigned = cum
                free[i][0] = s + take
            }
            if (remaining > 0) {
                unscheduled += Unscheduled(task, ((remaining + MIN - 1) / MIN).toInt())
            }
        }
        val sorted = blocks.sortedBy { it.start }
        // 休憩は、直前と直後の両方に作業が入っているものだけを表示する
        val shown = allBreaks.filter { br -> sorted.any { it.end == br.start } && sorted.any { it.start == br.end } }
        return ScheduleResult(sorted, unscheduled, shown)
    }

    /** 各空き枠を「集中 work → 休憩 brk → 集中 work …」に区切る。端数が minChunk 未満の集中は使わない */
    private fun withBreaks(
        free: List<LongArray>, work: Long, brk: Long, minChunk: Long, breaksOut: MutableList<BreakBlock>,
    ): MutableList<LongArray> {
        if (work <= 0 || brk <= 0) return free.toMutableList()
        val out = mutableListOf<LongArray>()
        for (f in free) {
            var s = f[0]
            while (s < f[1]) {
                val e = minOf(s + work, f[1])
                if (e - s < minChunk) break
                out += longArrayOf(s, e)
                if (e >= f[1]) break
                val bEnd = minOf(e + brk, f[1])
                breaksOut += BreakBlock(e, bEnd)
                s = bEnd
            }
        }
        return out
    }

    /** 過去分を切り捨て → 重なる枠を結合 → 使用済み(consumed)の時間帯を除外 */
    private fun buildFree(slots: List<FreeSlot>, consumed: List<Consumed>, now: Long): MutableList<LongArray> {
        val sorted = slots
            .map { maxOf(it.start, now) to it.end }
            .filter { it.second > it.first }
            .sortedBy { it.first }
        var cur = mutableListOf<LongArray>()
        for ((s, e) in sorted) {
            val last = cur.lastOrNull()
            if (last != null && s <= last[1]) last[1] = maxOf(last[1], e)
            else cur += longArrayOf(s, e)
        }
        for (c in consumed) {
            val next = mutableListOf<LongArray>()
            for (f in cur) {
                if (c.end <= f[0] || c.start >= f[1]) { next += f; continue }
                if (c.start > f[0]) next += longArrayOf(f[0], c.start)
                if (c.end < f[1]) next += longArrayOf(c.end, f[1])
            }
            cur = next
        }
        return cur
    }
}
