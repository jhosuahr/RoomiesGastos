package com.example.roomiesgastos

import android.graphics.Color
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.roomiesgastos.databinding.ActividadSaldoBinding
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase

class SaldoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadSaldoBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    // mini helper para dp
    private val Float.dp get() = (this * resources.displayMetrics.density).toInt()
    private val Int.dp get() = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadSaldoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Saldo"
            setDisplayHomeAsUpEnabled(true)
        }

        NavBottom.attach(this, vb.includeBottomNav.bottomNav)
        vb.includeBottomNav.bottomNav.selectedItemId = R.id.nav_saldo

        // Acción del botón
        vb.botonVerMovimientos.setOnClickListener {
            startActivity(android.content.Intent(this, ActividadPrincipal::class.java))
        }

        cargarSaldo()
    }

    private fun cargarSaldo() {
        val houseId = sesion.houseId ?: return
        val uid = Firebase.auth.currentUser?.uid ?: return

        db.collection("expenses")
            .whereEqualTo("houseId", houseId)
            .get()
            .addOnSuccessListener { gastos ->
                var totalPendiente = 0.0
                var totalPagado = 0.0

                val tareas = gastos.map { gastoDoc ->
                    gastoDoc.reference.collection("shares").document(uid)
                        .get()
                        .continueWith { shareTask ->
                            val s = shareTask.result
                            if (s != null && s.exists()) {
                                val parte = s.getDouble("shareAmount") ?: 0.0
                                val pagado = s.getString("status") == "PAID"
                                if (pagado) totalPagado += parte else totalPendiente += parte
                            }
                        }
                }

                com.google.android.gms.tasks.Tasks.whenAllComplete(tareas).addOnSuccessListener {
                    // Saldo = lo que te deben (0 por ahora) – lo que tú debes
                    val saldo = 0.0 - totalPendiente
                    actualizarUI(totalPagado, totalPendiente, saldo)
                }
            }
    }

    private fun actualizarUI(totalPagado: Double, totalPendiente: Double, saldo: Double) {
        vb.txtSaldo.text = "$ %.2f".format(saldo)
        vb.txtPagado.text = "Pagado: $%.2f".format(totalPagado)
        vb.txtPendiente.text = "Pendiente: $%.2f".format(totalPendiente)

        val rojo = android.graphics.Color.parseColor("#EF4444")
        val verde = android.graphics.Color.parseColor("#10B981")
        val gris = android.graphics.Color.parseColor("#6B7280")

        when {
            saldo < 0 -> {
                vb.txtEstadoSaldo.text = "Debes"
                vb.cardSaldo.setStrokeColor(rojo)
                vb.txtSaldo.setTextColor(rojo)
                vb.iconSaldo.setColorFilter(rojo)
                vb.txtPendiente.setTextColor(rojo)
                vb.txtPagado.setTextColor(gris)
            }
            saldo > 0 -> {
                vb.txtEstadoSaldo.text = "Te deben"
                vb.cardSaldo.setStrokeColor(verde)
                vb.txtSaldo.setTextColor(verde)
                vb.iconSaldo.setColorFilter(verde)
                vb.txtPagado.setTextColor(verde)
                vb.txtPendiente.setTextColor(gris)
            }
            else -> {
                vb.txtEstadoSaldo.text = "Estás al corriente"
                vb.cardSaldo.setStrokeColor(gris)
                vb.txtSaldo.setTextColor(gris)
                vb.iconSaldo.setColorFilter(gris)
                vb.txtPagado.setTextColor(gris)
                vb.txtPendiente.setTextColor(gris)
            }
        }
    }

}

// -------- extensiones utilitarias pequeñas --------
private fun android.view.View.marginTopIfNeeded(newMarginTopPx: Int) {
    val lp = layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
    if (lp.topMargin < newMarginTopPx) {
        lp.topMargin = newMarginTopPx
        layoutParams = lp
    }
}
