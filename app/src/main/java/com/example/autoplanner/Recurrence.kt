package com.example.autoplanner

import java.time.Instant
import java.time.ZoneId

/** くり返しルールを、期間内の具体的な FreeSlot に展開する */
object Recurrence {
    fun expand(rules: List<RecurringSlot>, from: Long, to: Long): List<FreeSlot> {
        if (rules.isEmpty() || to <= from) return emptyList()
        val zone = ZoneId.systemDefault()
        var date = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val last = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
        val out = mutableListOf<FreeSlot>()
        while (!date.isAfter(last)) {
            val dayStart = date.atStartOfDay(zone)
            for (r in rules) {
                if (date.dayOfWeek.value !in r.days || date.toString() in r.excludedDates) continue
                val s = dayStart.plusMinutes(r.startMinute.toLong()).toInstant().toEpochMilli()
                val e = dayStart.plusMinutes(r.endMinute.toLong()).toInstant().toEpochMilli()
                if (e > from && s < to) out += FreeSlot(id = "${r.id}:$date", start = s, end = e)
            }
            date = date.plusDays(1)
        }
        return out
    }
}
