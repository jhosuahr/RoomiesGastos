package com.example.roomiesgastos

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase

object NavBar {
    fun attach(activity: AppCompatActivity, toolbar: MaterialToolbar, title: String? = null) {
        activity.setSupportActionBar(toolbar)
        toolbar.title = title ?: toolbar.title
        toolbar.menu.clear()
        toolbar.inflateMenu(R.menu.menu_principal)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_home -> {
                    activity.startActivity(
                        Intent(activity, ActividadPrincipal::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                    true
                }
                R.id.action_add -> {
                    activity.startActivity(Intent(activity, AgregarGastoActividad::class.java))
                    true
                }
                R.id.action_saldo -> {
                    activity.startActivity(Intent(activity, SaldoActividad::class.java))
                    true
                }
                R.id.action_casas -> {
                    activity.startActivity(Intent(activity, CasaActividad::class.java))
                    true
                }
                R.id.action_logout -> {
                    Firebase.auth.signOut()
                    SesionLocal(activity).houseId = null

                    val intent = Intent(activity, AccesoActividad::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    activity.startActivity(intent)
                    true
                }
                else -> false
            }
        }
    }
}
