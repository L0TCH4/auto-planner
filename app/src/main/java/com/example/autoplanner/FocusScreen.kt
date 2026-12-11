package com.example.autoplanner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** 課題に取り組む間の全画面タイマー。集中すると木が育ち、時間が来たら休憩へ切り替わる */
@Composable
fun FocusScreen(vm: PlannerViewModel, session: FocusSession) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val task = tasks.find { it.id == session.taskId }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmExit by remember { mutableStateOf(false) }

    // 表示の更新と、時間切れの検知
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            vm.onFocusTick()
            delay(250)
        }
    }
    // 画面を点けたままにする(Forest のように、置いて使う想定)
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { confirmExit = true }

    val isWork = session.phase == FocusPhase.WORK
    val remaining = session.remainingMs(now)
    val grown = if (session.phaseTotalMs > 0) 1f - remaining.toFloat() / session.phaseTotalMs else 0f
    val emoji = when {
        !isWork -> "☕"
        grown < 0.33f -> "🌱"
        grown < 0.66f -> "🌿"
        else -> "🌳"
    }
    val sec = ((remaining + 999) / 1000).toInt()
    // 集中はグリーン、休憩はアンバーで、背景とリングの色を切り替える
    val primary = if (isWork) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    val bgTop = if (isWork) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer
    val bgBrush = Brush.verticalGradient(listOf(bgTop.copy(alpha = 0.7f), MaterialTheme.colorScheme.background))
    val track = MaterialTheme.colorScheme.surfaceVariant

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().background(bgBrush).systemBarsPadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(task?.title ?: "", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(
                (if (isWork) "集中" else "休憩") + if (session.isPaused) "（一時停止中）" else "",
                style = MaterialTheme.typography.titleMedium,
            )

            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 14.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                    drawArc(primary, -90f, 360f * grown.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(emoji, fontSize = 56.sp)
                    Text("%02d:%02d".format(sec / 60, sec % 60), fontSize = 52.sp, fontWeight = FontWeight.Light)
                }
            }

            Text(
                if (session.trees > 0) "🌳".repeat(minOf(session.trees, 10)) + "  ${session.trees}本育てた"
                else "最後まで集中すると木が育ちます",
                style = MaterialTheme.typography.bodyMedium,
            )

            if (task != null) {
                val sfx = task.unit.suffix
                LinearProgressIndicator(
                    progress = { if (task.isComplete) 1f else (task.progress.toFloat() / task.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "進捗 ${minOf(task.progress, task.total)}/${task.total}$sfx（残り${task.remainingUnits}$sfx）",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (task.isComplete) {
                    Text("🎉 この課題は完了しました！", style = MaterialTheme.typography.titleMedium)
                } else if (task.unit.step > 0) {
                    // 1問・1ページ終わるたびに押す
                    Button(onClick = { vm.focusTap() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Text(task.unit.stepLabel, fontSize = 20.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("この回: ${session.taps}$sfx", style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            enabled = session.taps >= task.unit.step,
                            onClick = { vm.focusUndo() },
                        ) { Text("取り消し") }
                    }
                } else {
                    Text("作業した時間が進捗に記録されます", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.togglePauseFocus() }, modifier = Modifier.weight(1f)) {
                    Text(if (session.isPaused) "再開" else "一時停止")
                }
                OutlinedButton(onClick = { vm.skipFocusPhase() }, modifier = Modifier.weight(1f)) {
                    Text(if (isWork) "休憩へ" else "集中へ")
                }
                Button(onClick = { vm.finishFocus() }, modifier = Modifier.weight(1f)) { Text("終了") }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("終了しますか？") },
            text = { Text("ここまでの進捗は記録されています。") },
            confirmButton = { TextButton(onClick = { confirmExit = false; vm.finishFocus() }) { Text("終了する") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("続ける") } },
        )
    }
}

/** 集中と休憩のリズム設定。スケジュールの休憩とタイマーの両方に使われる */
@Composable
fun SettingsDialog(settings: Settings, onDismiss: () -> Unit, onSave: (Settings) -> Unit) {
    var work by remember { mutableStateOf(settings.workMin.toString()) }
    var brk by remember { mutableStateOf(settings.breakMin.toString()) }
    var theme by remember { mutableIntStateOf(settings.theme) }
    val w = work.toIntOrNull()
    val b = brk.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("集中と休憩のリズムです。スケジュールの休憩と、集中タイマーの両方に使われます。",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(work, { work = it.filter(Char::isDigit) }, label = { Text("集中(分) 5〜180") }, singleLine = true)
                OutlinedTextField(brk, { brk = it.filter(Char::isDigit) }, label = { Text("休憩(分) 0〜60（0で休憩なし）") }, singleLine = true)
                Text("画面の色", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("自動", "ライト", "ダーク").forEachIndexed { i, label ->
                        FilterChip(selected = theme == i, onClick = { theme = i }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = w != null && w in 5..180 && b != null && b in 0..60,
                onClick = { onSave(settings.copy(workMin = w!!, breakMin = b!!, theme = theme)) },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}
