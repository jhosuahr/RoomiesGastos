package com.example.roomiesgastos

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                "vencimientos",
                "Recordatorios de vencimiento",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            ch.description = "Avisos antes de que venza un gasto"
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }
}
