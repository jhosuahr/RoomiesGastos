// NavBottom.kt
package com.example.roomiesgastos

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView

object NavBottom {
    fun attach(
        activity: AppCompatActivity,
        bottomNav: BottomNavigationView,
        selectedItemId: Int? = null
    ) {
        // Marca el item seleccionado en esta pantalla (si lo mandas)
        selectedItemId?.let { bottomNav.selectedItemId = it }

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    if (activity !is InicioActividad) {
                        activity.startActivity(
                            Intent(activity, InicioActividad::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                    }
                    true
                }
                R.id.nav_gastos -> {
                    if (activity !is ActividadPrincipal) {
                        activity.startActivity(
                            Intent(activity, ActividadPrincipal::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                    }
                    true
                }
                R.id.nav_buscar -> {
                    if (activity !is BuscarCasasActividad) {
                        activity.startActivity(Intent(activity, BuscarCasasActividad::class.java))
                    }
                    true
                }
                R.id.nav_casas -> {
                    if (activity !is CasaActividad) {
                        activity.startActivity(Intent(activity, CasaActividad::class.java))
                    }
                    true
                }
                R.id.nav_saldo -> {
                    if (activity !is SaldoActividad) {
                        activity.startActivity(Intent(activity, SaldoActividad::class.java))
                    }
                    true
                }

                R.id.nav_perfil -> {
                    if (activity !is MiPerfilActividad) {
                        activity.startActivity(Intent(activity, MiPerfilActividad::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    }
                    true
                }
                else -> false


            }
        }
    }
}
