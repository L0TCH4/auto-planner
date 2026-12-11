package com.example.autoplanner

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil

private val dateFmt = SimpleDateFormat("M/d(E)", Locale.JAPAN)
private val dateTimeFmt = SimpleDateFormat("M/d(E) HH:mm", Locale.JAPAN)
private val timeFmt = SimpleDateFormat("HH:mm", Locale.JAPAN)
private const val HOUR = 3_600_000L
private val dayLabels = listOf("月", "火", "水", "木", "金", "土", "日") // index+1 = DayOfWeek.value

// ---------- 表示用ヘルパー ----------
private fun fmtMinutes(m: Int): String = when {
    m >= 60 && m % 60 == 0 -> "${m / 60}時間"
    m >= 60 -> "${m / 60}時間${m % 60}分"
    else -> "${m}分"
}

private fun fmtHm(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

private fun fmtDays(days: Set<Int>): String = when {
    days.size == 7 -> "毎日"
    days == setOf(1, 2, 3, 4, 5) -> "平日"
    days == setOf(6, 7) -> "土日"
    else -> days.sorted().joinToString("") { dayLabels[it - 1] }
}

// ---------- 日時ピッカー ----------
private fun pickDateTime(context: Context, initial: Long, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = initial }
    DatePickerDialog(context, { _, y, m, d ->
        TimePickerDialog(context, { _, h, min ->
            val r = Calendar.getInstance().apply {
                set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0)
            }
            onPicked(r.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

private fun pickTime(context: Context, initialMinute: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, initialMinute / 60, initialMinute % 60, true).show()
}

private val isoDateFmt = DateTimeFormatter.ofPattern("M/d(E)", Locale.JAPAN)
private fun fmtIsoDate(iso: String): String = runCatching { LocalDate.parse(iso).format(isoDateFmt) }.getOrDefault(iso)

/** 日付だけを選び、yyyy-MM-dd 形式で返す */
private fun pickDate(context: Context, onPicked: (String) -> Unit) {
    val c = Calendar.getInstance()
    DatePickerDialog(context, { _, y, m, d -> onPicked(LocalDate.of(y, m + 1, d).toString()) },
        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

// ---------- ルート ----------
// ---------- 共通パーツ ----------
private val taskPalette = listOf(
    Color(0xFF4CAF86), Color(0xFF5B9BD5), Color(0xFFE59B4B),
    Color(0xFFB57EDC), Color(0xFFE57373), Color(0xFF4DB6C8),
)

/** 課題ごとに決まった色(ライト/ダークどちらでも見やすい中間色) */
private fun taskColor(id: String): Color = taskPalette[(id.hashCode() and 0x7fffffff) % taskPalette.size]

private fun dayLabel(ms: Long): String {
    val d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val diff = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), d)
    val prefix = when (diff) { 0L -> "今日・"; 1L -> "明日・"; else -> "" }
    return prefix + dateFmt.format(ms)
}

@Composable
private fun EmptyState(emoji: String, title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(emoji, fontSize = 56.sp)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Text(
            body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** 左端に色の帯が付いたカード */
@Composable
private fun AccentCard(color: Color, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.fillMaxHeight().width(6.dp).background(color))
            Column(Modifier.weight(1f).padding(14.dp), content = content)
        }
    }
}

// ---------- ルート ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: PlannerViewModel = viewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val slots by vm.slots.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val focus by vm.focus.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var showDialog by remember { mutableStateOf(false) }
    var progressTask by remember { mutableStateOf<Task?>(null) }
    var excludeRuleId by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    // (アイコン, タブ名, 画面タイトル)
    val tabs = listOf(
        Triple("📅", "予定", "スケジュール"),
        Triple("📝", "課題", "課題"),
        Triple("⏰", "空き時間", "空き時間"),
        Triple("🌳", "森", "森"),
    )

    // 集中タイマー中は全画面で表示する
    val focusSession = focus
    if (focusSession != null) {
        FocusScreen(vm, focusSession)
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tabs[tab].third, style = MaterialTheme.typography.titleLarge) },
                actions = { IconButton(onClick = { showSettings = true }) { Text("⚙️", fontSize = 20.sp) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(t.first, fontSize = 22.sp, modifier = Modifier.alpha(if (tab == i) 1f else 0.55f)) },
                        label = { Text(t.second) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 1 || tab == 2) {
                ExtendedFloatingActionButton(
                    onClick = { showDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Text(if (tab == 1) "＋ 課題を追加" else "＋ 空き時間を追加", style = MaterialTheme.typography.labelLarge) }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> ScheduleScreen(result, vm::completeBlock) { vm.startFocus(it.taskId) }
                1 -> TaskList(tasks, vm::toggleDone, { progressTask = it }, vm::removeTask) { vm.startFocus(it) }
                2 -> SlotList(slots, recurring, vm::removeSlot, vm::removeRecurring) { excludeRuleId = it }
                else -> ForestScreen(logs)
            }
        }
    }
    if (showDialog && tab == 1) AddTaskDialog({ showDialog = false }) { vm.addTask(it); showDialog = false }
    if (showDialog && tab == 2) {
        AddSlotDialog(
            onDismiss = { showDialog = false },
            onAddOnce = { vm.addSlot(it); showDialog = false },
            onAddRecurring = { vm.addRecurring(it); showDialog = false },
        )
    }
    progressTask?.let { t ->
        ProgressDialog(t, { progressTask = null }) { vm.logProgress(t.id, it); progressTask = null }
    }
    if (showSettings) SettingsDialog(settings, { showSettings = false }) { vm.saveSettings(it); showSettings = false }
    // 常に最新のルールを参照する(日付の追加・削除が即座に画面へ反映される)
    recurring.find { it.id == excludeRuleId }?.let { r ->
        ExcludeDialog(
            rule = r,
            onDismiss = { excludeRuleId = null },
            onAdd = { vm.addExcludedDate(r.id, it) },
            onRemove = { vm.removeExcludedDate(r.id, it) },
        )
    }
}

// ---------- スケジュール ----------
private sealed interface Entry { val start: Long }
private data class WorkEntry(val block: Block) : Entry { override val start: Long get() = block.start }
private data class RestEntry(val rest: BreakBlock) : Entry { override val start: Long get() = rest.start }

@Composable
fun ScheduleScreen(result: ScheduleResult, onComplete: (Block) -> Unit, onStart: (Block) -> Unit) {
    if (result.blocks.isEmpty() && result.unscheduled.isEmpty()) {
        EmptyState("🌱", "まだ予定がありません", "「課題」と「空き時間」を登録すると、\nここに「この時間にこれをやる」が自動で並びます。")
        return
    }
    val entries: List<Entry> =
        (result.blocks.map { WorkEntry(it) } + result.breaks.map { RestEntry(it) }).sortedBy { it.start }
    val grouped = entries.groupBy { dayLabel(it.start) }
    val next = result.blocks.firstOrNull()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (next != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text("次にやること", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        Text(next.title, style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = 4.dp))
                        Text(
                            "${dayLabel(next.start)}  ${timeFmt.format(next.start)} – ${timeFmt.format(next.end)}" +
                                if (next.unit != ProgressUnit.MINUTES && next.units > 0) "  ・目安 ${next.units}${next.unit.suffix}" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                        )
                        Button(onClick = { onStart(next) }) { Text("▶ 今すぐ始める") }
                    }
                }
            }
        }
        if (result.unscheduled.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("⚠ 時間が足りません", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                        result.unscheduled.forEach {
                            Text(
                                "・${it.task.title}：あと${fmtMinutes(it.shortageMinutes)}（締切 ${dateTimeFmt.format(it.task.deadline)}）",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        grouped.forEach { (day, list) ->
            item {
                Text(
                    day, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                )
            }
            items(list) { e ->
                when (e) {
                    is WorkEntry -> {
                        val b = e.block
                        AccentCard(taskColor(b.taskId)) {
                            Text(b.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${timeFmt.format(b.start)} – ${timeFmt.format(b.end)}" +
                                    if (b.unit != ProgressUnit.MINUTES && b.units > 0) "  ・目安 ${b.units}${b.unit.suffix}" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { onComplete(b) }) { Text("やった") }
                                FilledTonalButton(onClick = { onStart(b) }) { Text("▶ 進める") }
                            }
                        }
                    }
                    is RestEntry -> {
                        val r = e.rest
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                            ),
                        ) {
                            Text(
                                "☕ 休憩  ${timeFmt.format(r.start)} – ${timeFmt.format(r.end)}（${((r.end - r.start) / 60_000).toInt()}分）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- 課題 ----------
@Composable
fun TaskList(
    tasks: List<Task>,
    onToggle: (String) -> Unit,
    onProgress: (Task) -> Unit,
    onDelete: (String) -> Unit,
    onStart: (String) -> Unit,
) {
    if (tasks.isEmpty()) {
        EmptyState("📝", "課題がまだありません", "右下の「＋ 課題を追加」から登録しましょう。\n問題数やページ数でも進捗を管理できます。")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(tasks, key = { it.id }) { t ->
            val sfx = t.unit.suffix
            val overdue = !t.isComplete && t.deadline < System.currentTimeMillis()
            AccentCard(taskColor(t.id)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = t.isComplete, onCheckedChange = { onToggle(t.id) })
                    Column(Modifier.weight(1f)) {
                        Text(
                            t.title,
                            style = MaterialTheme.typography.titleMedium,
                            textDecoration = if (t.isComplete) TextDecoration.LineThrough else null,
                        )
                        Text(
                            "${t.unit.label} ・ 優先度 ${"★".repeat(t.priority)} ・ 締切 ${dateTimeFmt.format(t.deadline)}" +
                                if (overdue) "（期限切れ）" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { onDelete(t.id) }) { Text("削除") }
                }
                LinearProgressIndicator(
                    progress = { if (t.isComplete) 1f else (t.progress.toFloat() / t.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                val timeNote = if (t.unit == ProgressUnit.MINUTES) "" else "・約${fmtMinutes(t.remainingMinutes)}"
                Text(
                    "進捗 ${minOf(t.progress, t.total)}/${t.total}$sfx（残り${t.remainingUnits}$sfx$timeNote）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (!t.isComplete) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { onProgress(t) }) { Text("進捗を記録") }
                        Button(onClick = { onStart(t.id) }) { Text("▶ 課題を進める") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTaskDialog(onDismiss: () -> Unit, onAdd: (Task) -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(ProgressUnit.MINUTES) }
    var amount by remember { mutableStateOf(ProgressUnit.MINUTES.defaultTotal.toString()) }
    var rate by remember { mutableStateOf(ProgressUnit.MINUTES.defaultRate.toString()) }
    var priority by remember { mutableIntStateOf(2) }
    var deadline by remember { mutableLongStateOf(System.currentTimeMillis() + 3 * 24 * HOUR) }

    val total = amount.toIntOrNull()
    val perHour = if (unit == ProgressUnit.MINUTES) 60 else rate.toIntOrNull()
    val estimate = if (total != null && perHour != null && perHour > 0) ceil(total * 60.0 / perHour).toInt() else null
    val isMinutes = unit == ProgressUnit.MINUTES

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("課題を追加") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("課題名") }, singleLine = true)
                Text("課題の種類（進捗の数え方）", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgressUnit.entries.forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = {
                                unit = u
                                amount = u.defaultTotal.toString()
                                rate = u.defaultRate.toString()
                            },
                            label = { Text(u.label) },
                        )
                    }
                }
                OutlinedTextField(
                    amount, { amount = it.filter(Char::isDigit) },
                    label = { Text(if (isMinutes) "所要時間(分)" else "${unit.label}（合計・${unit.suffix}）") },
                    singleLine = true,
                )
                if (!isMinutes) {
                    OutlinedTextField(
                        rate, { rate = it.filter(Char::isDigit) },
                        label = { Text("作業ペース（1時間で何${unit.suffix}）") },
                        singleLine = true,
                    )
                    Text(
                        if (estimate != null) "目安: 約${fmtMinutes(estimate)}" else "ペースを入力してください",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = { pickDateTime(ctx, deadline) { deadline = it } }) {
                    Text("締切: ${dateTimeFmt.format(deadline)}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "低", 2 to "中", 3 to "高").forEach { (p, label) ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && total != null && total > 0 && perHour != null && perHour > 0,
                onClick = {
                    onAdd(
                        Task(
                            title = title.trim(), total = total!!, deadline = deadline,
                            priority = priority, unit = unit, unitsPerHour = perHour!!,
                        )
                    )
                },
            ) { Text("追加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

@Composable
fun ProgressDialog(task: Task, onDismiss: () -> Unit, onAdd: (Int) -> Unit) {
    val sfx = task.unit.suffix
    var amount by remember { mutableStateOf(task.unit.quick[1].toString()) }
    val m = amount.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("進捗を記録") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${task.title}（残り${task.remainingUnits}$sfx）")
                OutlinedTextField(
                    amount, { amount = it.filter(Char::isDigit) },
                    label = { Text("今回やった量(${task.unit.label}：$sfx)") }, singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    task.unit.quick.forEach { q ->
                        FilterChip(selected = amount == q.toString(), onClick = { amount = q.toString() }, label = { Text("$q$sfx") })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = m != null && m > 0, onClick = { onAdd(m!!) }) { Text("記録") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

// ---------- 空き時間 ----------
@Composable
fun SlotList(
    slots: List<FreeSlot>,
    recurring: List<RecurringSlot>,
    onDelete: (String) -> Unit,
    onDeleteRecurring: (String) -> Unit,
    onEditExcluded: (String) -> Unit,
) {
    if (slots.isEmpty() && recurring.isEmpty()) {
        EmptyState("⏰", "空き時間がまだありません", "右下の「＋ 空き時間を追加」から登録しましょう。\n「毎週くり返す」にすると、一度の登録で済みます。")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (recurring.isNotEmpty()) {
            item { Text("毎週くり返す", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            items(recurring, key = { it.id }) { r ->
                AccentCard(MaterialTheme.colorScheme.primary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${fmtDays(r.days)}　${fmtHm(r.startMinute)}〜${fmtHm(r.endMinute)}", style = MaterialTheme.typography.titleMedium)
                            if (r.excludedDates.isNotEmpty()) {
                                Text(
                                    "除外: " + r.excludedDates.sorted().joinToString("、") { fmtIsoDate(it) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        TextButton(onClick = { onEditExcluded(r.id) }) { Text("除外日") }
                        TextButton(onClick = { onDeleteRecurring(r.id) }) { Text("削除") }
                    }
                }
            }
        }
        if (slots.isNotEmpty()) {
            item { Text("単発", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
            items(slots.sortedBy { it.start }, key = { it.id }) { s ->
                AccentCard(MaterialTheme.colorScheme.secondary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${dateTimeFmt.format(s.start)} 〜 ${timeFmt.format(s.end)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { onDelete(s.id) }) { Text("削除") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddSlotDialog(
    onDismiss: () -> Unit,
    onAddOnce: (FreeSlot) -> Unit,
    onAddRecurring: (RecurringSlot) -> Unit,
) {
    val ctx = LocalContext.current
    val base = (System.currentTimeMillis() / HOUR + 1) * HOUR
    var repeat by remember { mutableStateOf(false) }
    // 単発
    var start by remember { mutableLongStateOf(base) }
    var end by remember { mutableLongStateOf(base + HOUR) }
    // くり返し
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var startMin by remember { mutableIntStateOf(20 * 60) }
    var endMin by remember { mutableIntStateOf(22 * 60) }

    val valid = if (repeat) days.isNotEmpty() && endMin > startMin else end > start

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("空き時間を追加") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("毎週くり返す", Modifier.weight(1f))
                    Switch(checked = repeat, onCheckedChange = { repeat = it })
                }
                if (repeat) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        dayLabels.forEachIndexed { i, label ->
                            val d = i + 1
                            FilterChip(
                                selected = d in days,
                                onClick = { days = if (d in days) days - d else days + d },
                                label = { Text(label) },
                            )
                        }
                    }
                    Row {
                        TextButton(onClick = { days = setOf(1, 2, 3, 4, 5) }) { Text("平日") }
                        TextButton(onClick = { days = setOf(6, 7) }) { Text("土日") }
                        TextButton(onClick = { days = (1..7).toSet() }) { Text("毎日") }
                    }
                    OutlinedButton(onClick = {
                        pickTime(ctx, startMin) { startMin = it; if (endMin <= it) endMin = minOf(it + 60, 24 * 60 - 1) }
                    }) { Text("開始: ${fmtHm(startMin)}") }
                    OutlinedButton(onClick = { pickTime(ctx, endMin) { endMin = it } }) {
                        Text("終了: ${fmtHm(endMin)}")
                    }
                    if (days.isEmpty()) Text("曜日を選んでください", color = MaterialTheme.colorScheme.error)
                    if (endMin <= startMin) Text("終了は開始より後にしてください", color = MaterialTheme.colorScheme.error)
                } else {
                    OutlinedButton(onClick = { pickDateTime(ctx, start) { start = it; if (end <= it) end = it + HOUR } }) {
                        Text("開始: ${dateTimeFmt.format(start)}")
                    }
                    OutlinedButton(onClick = { pickDateTime(ctx, end) { end = it } }) {
                        Text("終了: ${dateTimeFmt.format(end)}")
                    }
                    if (end <= start) Text("終了は開始より後にしてください", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (repeat) onAddRecurring(RecurringSlot(days = days, startMinute = startMin, endMinute = endMin))
                    else onAddOnce(FreeSlot(start = start, end = end))
                },
            ) { Text("追加") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

/** くり返しルールの「この日だけ休み」を編集するダイアログ */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExcludeDialog(
    rule: RecurringSlot,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("除外する日") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${fmtDays(rule.days)}　${fmtHm(rule.startMinute)}〜${fmtHm(rule.endMinute)} を休みにする日")
                if (rule.excludedDates.isEmpty()) {
                    Text("除外日はありません", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("タップすると除外を取り消します", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rule.excludedDates.sorted().forEach { d ->
                            FilterChip(selected = true, onClick = { onRemove(d) }, label = { Text("${fmtIsoDate(d)} ×") })
                        }
                    }
                }
                OutlinedButton(onClick = { pickDate(ctx) { onAdd(it) } }) { Text("＋ 日付を追加") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}
