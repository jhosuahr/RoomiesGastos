package com.example.roomiesgastos

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.roomiesgastos.databinding.ActividadInicioBinding
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.text.SimpleDateFormat
import java.util.*
import android.view.WindowManager
import androidx.core.view.WindowCompat

class InicioActividad : AppCompatActivity() {

    private lateinit var vb: ActividadInicioBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadInicioBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Toolbar + bottom nav
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.title = "Inicio"
        NavBottom.attach(this, vb.includeBottomNav.bottomNav)
        vb.includeBottomNav.bottomNav.selectedItemId = R.id.nav_home

        // Botones
        vb.btnCrearCasa.setOnClickListener {
            startActivity(Intent(this, CasaActividad::class.java))
        }
        vb.btnUnirseCasa.setOnClickListener {
            startActivity(Intent(this, CasaActividad::class.java))
        }
        vb.btnVerGastos.setOnClickListener {
            startActivity(Intent(this, ActividadPrincipal::class.java))
        }
        vb.btnVerSaldo.setOnClickListener {
            startActivity(Intent(this, SaldoActividad::class.java))
        }
        vb.btnBuscarCasas.setOnClickListener {
            startActivity(Intent(this, BuscarCasasActividad::class.java))
        }
        vb.btnAgregarGasto.setOnClickListener {
            startActivity(Intent(this, AgregarGastoActividad::class.java))
        }

        // Lista de vencimientos compacta
        vb.listaVencimientos.layoutManager = LinearLayoutManager(this)

        // Estado según casa
        val houseId = sesion.houseId
        if (houseId.isNullOrEmpty()) {
            mostrarSinCasa()
        } else {
            mostrarConCasa(houseId)
            cargarVencimientos(houseId)
        }
    }

    private fun mostrarSinCasa() {
        vb.textoCasaTitulo.text = "Aún no te unes a una casa"
        vb.textoCasaSub.text = "Crea una casa o únete con un código."
        vb.grupoAccionesSinCasa.visibility = android.view.View.VISIBLE
        vb.grupoAccionesConCasa.visibility = android.view.View.GONE
    }

    private fun mostrarConCasa(houseId: String) {
        db.collection("houses").document(houseId).get()
            .addOnSuccessListener { doc ->
                val nombre = doc.getString("name") ?: "Tu casa"
                vb.textoCasaTitulo.text = nombre
                vb.textoCasaSub.text = "Administración de gastos compartidos"
                vb.grupoAccionesSinCasa.visibility = android.view.View.GONE
                vb.grupoAccionesConCasa.visibility = android.view.View.VISIBLE
            }
    }

    /** Carga 5 próximos gastos por vencer y renderiza con TextoAdapter */
    private fun cargarVencimientos(houseId: String) {
        val sdf = java.text.SimpleDateFormat("dd MMM", java.util.Locale.getDefault())
        val ahora = com.google.firebase.Timestamp.now()

        db.collection("expenses")
            .whereEqualTo("houseId", houseId)
            .whereGreaterThanOrEqualTo("dueDate", ahora)
            .orderBy("dueDate", com.google.firebase.firestore.Query.Direction.ASCENDING)
            .limit(5)
            .get()
            .addOnSuccessListener { snap ->
                val filas = snap.documents.map { d ->
                    val titulo = d.getString("title") ?: "Gasto"
                    val due = d.getTimestamp("dueDate")?.toDate()
                    val fecha = due?.let { sdf.format(it) } ?: "-"
                    "• $titulo  —  vence: $fecha"
                }
                if (filas.isEmpty()) {
                    // Estado vacío visible y profesional
                    vb.listaVencimientos.adapter = TextoAdapter(
                        listOf("No hay vencimientos próximos")
                    )
                } else {
                    vb.listaVencimientos.adapter = TextoAdapter(filas)
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("VENCIMIENTOS", "Error consultando próximos", e)
                val msg = e.message ?: "Error cargando próximos vencimientos"
                // Si el mensaje sugiere índice, muéstralo claro
                val tip = if (msg.contains("index", ignoreCase = true) ||
                    msg.contains("FAILED_PRECONDITION", ignoreCase = true))
                    "\nRequiere índice compuesto: houseId ASC, dueDate ASC."
                else
                    ""
                com.google.android.material.snackbar.Snackbar
                    .make(vb.root, "$msg$tip", com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                    .show()
            }
    }

}
