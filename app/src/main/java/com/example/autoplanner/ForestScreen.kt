package com.example.autoplanner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("M/d(E)", Locale.JAPAN)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPAN)

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
private fun clockOf(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(clockFormat)
private fun formatMin(m: Int): String = if (m >= 60) "${m / 60}時間${m % 60}分" else "${m}分"
private fun treeOf(l: FocusLog): String = if (l.grown) "🌳" else "🌱"

/** 集中の記録を「森」として見る画面。最後まで集中できた回は 🌳、途中で終えた回は 🌱 */
@Composable
fun ForestScreen(logs: List<FocusLog>) {
    var range by remember { mutableIntStateOf(1) } // 0=今日 1=7日間 2=30日間
    val today = LocalDate.now()
    val days = when (range) { 0 -> 1; 1 -> 7; else -> 30 }
    val from = today.minusDays((days - 1).toLong())
    val inRange = logs.filter { dayOf(it.endedAt) >= from }.sortedBy { it.endedAt }

    // 連続日数(今日まだ記録がなければ昨日から数える)
    val active = logs.map { dayOf(it.endedAt) }.toSet()
    var d = if (today in active) today else today.minusDays(1)
    var streak = 0
    while (d in active) { streak++; d = d.minusDays(1) }

    val trees = inRange.count { it.grown }
    val totalMin = inRange.sumOf { it.minutes }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("今日", "7日間", "30日間").forEachIndexed { i, label ->
                    FilterChip(selected = range == i, onClick = { range = i }, label = { Text(label) })
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("🌳", "${trees}本", "育てた木")
                    Stat("⏱", if (totalMin == 0) "0分" else formatMin(totalMin), "集中時間")
                    Stat("🔥", "${streak}日", "連続")
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (inRange.isEmpty()) {
                        Text("まだ木がありません。課題を進めて、最初の木を育てましょう 🌱")
                    } else {
                        val emojis = inRange.map(::treeOf)
                        val shown = emojis.take(150).joinToString("")
                        Text(
                            shown + if (emojis.size > 150) " …他${emojis.size - 150}本" else "",
                            fontSize = 28.sp, lineHeight = 38.sp,
                        )
                        Text("🌳 最後まで集中　🌱 途中で終えた回", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }

        if (range == 0) {
            // 今日は1回ずつ表示
            items(inRange.reversed()) { l ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(treeOf(l), fontSize = 28.sp, modifier = Modifier.padding(end = 12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(l.taskTitle, style = MaterialTheme.typography.bodyLarge)
                            Text("${clockOf(l.endedAt)} まで ・ ${formatMin(l.minutes)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            // 日ごとの一覧(新しい日が上)
            val byDay = inRange.groupBy { dayOf(it.endedAt) }.toList().sortedByDescending { it.first }
            val maxMin = (byDay.maxOfOrNull { (_, list) -> list.sumOf { it.minutes } } ?: 1).coerceAtLeast(1)
            items(byDay, key = { it.first.toString() }) { (date, list) ->
                val sum = list.sumOf { it.minutes }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(date.format(dayFormat), Modifier.width(84.dp), style = MaterialTheme.typography.titleSmall)
                            Text(list.joinToString("") { treeOf(it) }, Modifier.weight(1f), fontSize = 18.sp)
                            Text(formatMin(sum), style = MaterialTheme.typography.bodyMedium)
                        }
                        LinearProgressIndicator(progress = { sum.toFloat() / maxMin }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (inRange.isNotEmpty()) {
            val byTask = inRange.groupBy { it.taskTitle }
                .map { (title, list) -> title to list.sumOf { it.minutes } }
                .sortedByDescending { it.second }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("課題ごとの集中時間", style = MaterialTheme.typography.titleSmall)
                        byTask.forEach { (title, min) ->
                            Row {
                                Text(title, Modifier.weight(1f))
                                Text(formatMin(min))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 24.sp)
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
