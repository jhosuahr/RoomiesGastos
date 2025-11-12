package com.example.roomiesgastos

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    fun schedule(context: Context, expenseId: String, title: String, dueAtMillis: Long) {
        val triggerAt = dueAtMillis - TimeUnit.DAYS.toMillis(1) // 1 día antes
        val delay = triggerAt - System.currentTimeMillis()
        if (delay <= 0) return // ya pasó

        val data = Data.Builder()
            .putString("expenseId", expenseId)
            .putString("title", title)
            .build()

        val req = OneTimeWorkRequestBuilder<DueReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()

        // Único por gasto (si reprogramas, lo reemplaza)
        WorkManager.getInstance(context).enqueueUniqueWork(
            "reminder_$expenseId",
            ExistingWorkPolicy.REPLACE,
            req
        )
    }

    fun cancel(context: Context, expenseId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("reminder_$expenseId")
    }
}
