package com.example.roomiesgastos

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class DueReminderWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val expenseId = inputData.getString("expenseId") ?: return Result.failure()
        val title = inputData.getString("title") ?: "Gasto por vencer"

        val notif = NotificationCompat.Builder(applicationContext, "vencimientos")
            .setSmallIcon(R.mipmap.ic_launcher) // tu ícono
            .setContentTitle("Mañana vence: $title")
            .setContentText("Recuerda marcar tu parte como pagada.")
            .setAutoCancel(true)
            .build()

        with(NotificationManagerCompat.from(applicationContext)) {
            notify(expenseId.hashCode(), notif)
        }
        return Result.success()
    }
}
