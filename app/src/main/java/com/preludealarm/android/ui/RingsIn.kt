package com.preludealarm.android.ui

import android.content.Context
import android.widget.Toast
import com.preludealarm.android.R
import com.preludealarm.android.app

fun ringsIn(context: Context, epochMillis: Long, now: Long): String = context.getString(R.string.rings_in, formatTimeUntil(context, epochMillis, now))

/** Tells when an alarm that was just set rings, so that a wrong day or time is noticed at once. */
fun showRingsIn(context: Context, alarmId: Long) {
    val scheduler = context.app.scheduler
    val ringsAt = scheduler.state.value.ringsAt(alarmId) ?: return
    Toast.makeText(context, ringsIn(context, ringsAt, scheduler.now()), Toast.LENGTH_SHORT).show()
}
