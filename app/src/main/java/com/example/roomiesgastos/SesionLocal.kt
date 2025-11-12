package com.example.roomiesgastos

import android.content.Context

class SesionLocal(ctx: Context) {
    private val sp = ctx.getSharedPreferences("roomies_prefs", Context.MODE_PRIVATE)
    var houseId: String?
        get() = sp.getString("house_id", null)
        set(v) { sp.edit().putString("house_id", v).apply() }
}
