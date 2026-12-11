package com.example.autoplanner

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.ceil

/** 課題の種類(進捗の単位)。defaultRate は「1時間あたりの処理量」の初期値 */
@Serializable
enum class ProgressUnit(
    val label: String,
    val suffix: String,
    val defaultTotal: Int,
    val defaultRate: Int,
    val quick: List<Int>,
    val step: Int,          // 「1問終わった」ボタン1回で進む量(0ならボタンなし)
    val stepLabel: String,
) {
    MINUTES("時間(分)", "分", 60, 60, listOf(15, 30, 60), 0, ""),
    PROBLEMS("問題数", "問", 20, 10, listOf(5, 10, 20), 1, "1問終わった"),
    CHARS("文字数", "字", 2000, 1000, listOf(500, 1000, 2000), 100, "100字書けた"),
    PAGES("ページ数", "ページ", 20, 10, listOf(5, 10, 20), 1, "1ページ終わった"),
}

/**
 * 課題。total / progress は unit で数える量(例: 50問、4000字、120分)。
 * unitsPerHour = 1時間でこなせる量。これで量を作業時間に換算する(MINUTES は 60 固定)。
 * ※ 旧バージョンのデータと互換にするため、保存名は minutes / doneMinutes のまま。
 */
@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    @SerialName("minutes") val total: Int,
    val deadline: Long,
    val priority: Int = 2,
    val done: Boolean = false,
    @SerialName("doneMinutes") val progress: Int = 0,
    val unit: ProgressUnit = ProgressUnit.MINUTES,
    val unitsPerHour: Int = 60,
) {
    val isComplete: Boolean get() = done || progress >= total
    val remainingUnits: Int get() = if (isComplete) 0 else total - progress
    val remainingMinutes: Int get() = unitsToMinutes(remainingUnits)
    val totalMinutes: Int get() = unitsToMinutes(total)

    fun unitsToMinutes(units: Int): Int = ceil(units * 60.0 / unitsPerHour.coerceAtLeast(1)).toInt()
    fun minutesToUnits(minutes: Int): Int = (minutes.toLong() * unitsPerHour / 60).toInt()
}

/** 単発の空き時間(epoch ms) */
@Serializable
data class FreeSlot(
    val id: String = UUID.randomUUID().toString(),
    val start: Long,
    val end: Long,
)

/** 毎週くり返す空き時間。days は 1(月)〜7(日)、時刻は 0時からの分 */
@Serializable
data class RecurringSlot(
    val id: String = UUID.randomUUID().toString(),
    val days: Set<Int>,
    val startMinute: Int,
    val endMinute: Int,
    val excludedDates: Set<String> = emptySet(), // 除外する日 (yyyy-MM-dd)。その日だけこのルールを無効にする
)

/** 「やった」と記録した枠。この時間帯は使用済みとして空き時間から除外する */
@Serializable
data class Consumed(val start: Long, val end: Long)

/** 「この時間にこれをやる」という1コマ。units はそのコマでこなす目安量 */
data class Block(
    val taskId: String,
    val title: String,
    val start: Long,
    val end: Long,
    val units: Int = 0,
    val unit: ProgressUnit = ProgressUnit.MINUTES,
)

/** 締切までに入りきらなかった課題と不足分(分) */
data class Unscheduled(val task: Task, val shortageMinutes: Int)

/** スケジュール上の休憩 */
data class BreakBlock(val start: Long, val end: Long)

data class ScheduleResult(
    val blocks: List<Block> = emptyList(),
    val unscheduled: List<Unscheduled> = emptyList(),
    val breaks: List<BreakBlock> = emptyList(),
)

/** 「森」に残す集中の記録。作業フェーズ1回につき1件。grown = 最後まで集中できた(木が育った) */
@Serializable
data class FocusLog(
    val endedAt: Long,
    val taskTitle: String,
    val minutes: Int,
    val grown: Boolean,
)

/** 集中タイマーとスケジュールで共通の、集中と休憩のリズム(分)。breakMin = 0 で休憩なし */
@Serializable
data class Settings(val workMin: Int = 25, val breakMin: Int = 5, val theme: Int = 0) // theme: 0=端末に合わせる 1=ライト 2=ダーク
