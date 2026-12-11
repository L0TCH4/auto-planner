package com.example.autoplanner

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Locale

/** 予定の5分前の通知と、集中タイマーのフェーズ終了通知を管理する */
object ReminderScheduler {
    const val CHANNEL_ID = "reminders"
    private const val LEAD_MS = 5 * 60_000L
    private const val MAX_ALARMS = 60
    private const val FOCUS_CODE = 7_700_001

    fun reschedule(context: Context, blocks: List<Block>, now: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(AlarmManager::class.java)
        val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)

        // 前回登録したアラームを全て取り消す
        prefs.getStringSet("codes", emptySet())!!.forEach { code ->
            am.cancel(pendingIntent(context, code.toInt(), null))
        }

        val codes = mutableSetOf<String>()
        blocks.filter { it.start > now }.take(MAX_ALARMS).forEach { b ->
            val code = (b.taskId + b.start).hashCode()
            val triggerAt = maxOf(b.start - LEAD_MS, now + 1_000)
            // 正確なアラーム権限を要求しないよう、省電力下でも動く非正確版を使用
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context, code, b))
            codes += code.toString()
        }
        prefs.edit().putStringSet("codes", codes).apply()
    }

    /** 集中/休憩の終わりを通知する。画面を閉じていても気づける */
    fun scheduleFocus(context: Context, at: Long, heading: String, text: String) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, focusIntent(context, heading, text))
    }

    fun cancelFocus(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(focusIntent(context, "", ""))
    }

    private fun focusIntent(context: Context, heading: String, text: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("heading", heading)
            putExtra("text", text)
            putExtra("code", FOCUS_CODE)
        }
        return PendingIntent.getBroadcast(
            context, FOCUS_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun pendingIntent(context: Context, code: Int, b: Block?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            if (b != null) {
                putExtra("title", b.title)
                putExtra("start", b.start)
                putExtra("code", code)
            }
        }
        return PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // 集中タイマー: heading/text をそのまま表示。予定リマインド: title/start から組み立てる
        val heading = intent.getStringExtra("heading")
            ?: intent.getStringExtra("title")?.let { "まもなく: $it" }
            ?: return
        val text = intent.getStringExtra("text")
            ?: (SimpleDateFormat("HH:mm", Locale.JAPAN).format(intent.getLongExtra("start", 0L)) + " から開始です")

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(ReminderScheduler.CHANNEL_ID, "予定のリマインド", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tree)
            .setContentTitle(heading)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(intent.getIntExtra("code", 0), n) // 通知権限が無い場合は表示されないだけ
    }
}

/** 再起動でアラームが消えるので、起動時に再登録する */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val repo = Repository(context)
        val result = Scheduler.plan(
            repo.loadTasks(), repo.loadSlots(), repo.loadRecurring(), repo.loadConsumed(), repo.loadSettings()
        )
        ReminderScheduler.reschedule(context, result.blocks)
    }
}
