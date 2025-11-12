package com.example.roomiesgastos

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.roomiesgastos.databinding.ActividadDetalleGastoBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class DetalleGastoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadDetalleGastoBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private lateinit var expenseId: String

    // cache de nombres: uid -> nombre
    private val nombres = mutableMapOf<String, String>()

    // guardar dueDate (ms) para programar/cancelar recordatorios según mi estado
    private var dueMs: Long? = null

    // Adaptador de la lista de pagos/roomies
    private val adaptadorPagos = AdaptadorRoomie { roomie ->
        val yo = Firebase.auth.uid
        if (yo == null || yo != roomie.uid) {
            snack("Solo puedes marcar tu propio pago.")
            return@AdaptadorRoomie
        }
        confirmarMarcarPagado(yo)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadDetalleGastoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        // ---- Toolbar unificada (igual que AgregarGasto) ----
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Detalle"
            setDisplayHomeAsUpEnabled(true) // flecha de regreso
            setHomeAsUpIndicator(R.drawable.ic_arrow_back) // opcional si quieres icono personalizado
        }

        expenseId = intent.getStringExtra("expenseId") ?: run { finish(); return }

        // Recycler
        vb.listaPagos.layoutManager = LinearLayoutManager(this)
        vb.listaPagos.adapter = adaptadorPagos

        // Cargar pantallas
        cargarDatosGasto()
        cargarNombresRoomies()      // cuando termine, llama a cargarParticipantes()
        configurarBotonMarcar()
    }

    // ---- Menú (mismo overflow que en AgregarGasto) ----
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { // flecha
            onBackPressedDispatcher.onBackPressed()
            true
        }
        R.id.action_home -> {
            startActivity(Intent(this, ActividadPrincipal::class.java))
            finish()
            true
        }
        R.id.action_casas -> {
            startActivity(Intent(this, CasaActividad::class.java))
            finish()
            true
        }
        R.id.action_logout -> {
            Firebase.auth.signOut()
            sesion.houseId = null
            startActivity(Intent(this, AccesoActividad::class.java))
            finish()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    /** Título, categoría, monto y fecha */
    private fun cargarDatosGasto() {
        db.collection("expenses").document(expenseId).get()
            .addOnSuccessListener { d ->
                val nf = NumberFormat.getCurrencyInstance()

                val titulo = d.getString("title") ?: "Sin título"
                vb.textoTitulo.text = titulo
                supportActionBar?.title = titulo // ← título también en la toolbar

                vb.textoCategoria.text = (d.getString("category") ?: "General").uppercase()
                vb.textoMonto.text = nf.format(d.getDouble("amount") ?: 0.0)

                d.getTimestamp("dueDate")?.toDate()?.let { fecha ->
                    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                    vb.textoVencimiento.text = "Vence: ${sdf.format(fecha)}"
                    dueMs = fecha.time // 👉 guardamos para programar/cancelar recordatorio
                }
            }
            .addOnFailureListener { snack("No se pudo cargar el gasto") }
    }

    /** Carga nombres de miembros de la casa para mostrar en lugar del UID */
    private fun cargarNombresRoomies() {
        val houseId = sesion.houseId ?: return
        db.collection("houses").document(houseId).collection("members")
            .get()
            .addOnSuccessListener { snaps ->
                nombres.clear()
                snaps.documents.forEach { d ->
                    val uid = d.id
                    val nombre = d.getString("name")
                        ?: d.getString("displayName")
                        ?: uid.take(6)
                    nombres[uid] = nombre
                }
                // una vez que tenemos los nombres, escuchamos los shares
                cargarParticipantes()
            }
            .addOnFailureListener {
                // si falla, igual cargamos participantes con UID recortado
                cargarParticipantes()
            }
    }

    /** Escucha en tiempo real los shares y refresca la lista + estado del botón + totales + recordatorios */
    private fun cargarParticipantes() {
        db.collection("expenses").document(expenseId)
            .collection("shares")
            .addSnapshotListener { snaps, _ ->
                val lista = snaps?.documents?.map { doc ->
                    val uid = doc.id
                    RoomiePago(
                        uid = uid,
                        nombre = nombres[uid] ?: uid.take(6),
                        monto = doc.getDouble("shareAmount") ?: 0.0,
                        pagado = doc.getString("status") == "PAID"
                    )
                }.orEmpty()

                // Lista
                adaptadorPagos.enviar(lista)

                // Totales + progreso
                val nf = NumberFormat.getCurrencyInstance()
                val totalPagado = lista.filter { it.pagado }.sumOf { it.monto }
                val totalPendiente = lista.filter { !it.pagado }.sumOf { it.monto }
                vb.textoTotalPagado.text = "Pagado: ${nf.format(totalPagado)}"
                vb.textoTotalPendiente.text = "Pendiente: ${nf.format(totalPendiente)}"
                val total = totalPagado + totalPendiente
                vb.progresoPagos.progress = if (total > 0.0) ((totalPagado / total) * 100).toInt() else 0

                // Botón según mi estado
                actualizarBotonSegunEstado(lista)

                // 👉 Reprogramar/cancelar recordatorio para MI usuario según estado
                val yo = Firebase.auth.uid
                val miShare = lista.firstOrNull { it.uid == yo }
                if (yo != null && miShare != null) {
                    if (!miShare.pagado && dueMs != null) {
                        ReminderScheduler.schedule(this, expenseId, vb.textoTitulo.text.toString(), dueMs!!)
                    } else {
                        ReminderScheduler.cancel(this, expenseId)
                    }
                }
            }
    }

    /** Configura el botón principal para marcar TU pago */
    private fun configurarBotonMarcar() {
        vb.botonMarcarPagado.setOnClickListener {
            val yo = Firebase.auth.uid ?: return@setOnClickListener
            confirmarMarcarPagado(yo)
        }
    }

    /** Habilita/Deshabilita el botón según si el usuario ya pagó */
    private fun actualizarBotonSegunEstado(lista: List<RoomiePago>) {
        val yo = Firebase.auth.uid ?: return
        val miShare = lista.firstOrNull { it.uid == yo }
        if (miShare == null) {
            vb.botonMarcarPagado.isEnabled = false
            vb.botonMarcarPagado.text = "No tienes participación"
            return
        }

        if (miShare.pagado) {
            vb.botonMarcarPagado.isEnabled = false
            vb.botonMarcarPagado.text = "Ya marcado como pagado"
        } else {
            vb.botonMarcarPagado.isEnabled = true
            vb.botonMarcarPagado.text = "Marcar mi parte como pagada"
        }
    }

    private fun confirmarMarcarPagado(uid: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Confirmar pago")
            .setMessage("¿Quieres marcar tu parte como pagada?")
            .setPositiveButton("Sí") { _, _ -> marcarComoPagado(uid) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun marcarComoPagado(uid: String) {
        db.collection("expenses").document(expenseId)
            .collection("shares").document(uid)
            .update(
                mapOf(
                    "status" to "PAID",
                    "paidAt" to com.google.firebase.Timestamp.now()
                )
            )
            .addOnSuccessListener { snack("✅ Pago marcado") }
            .addOnFailureListener { snack("Error al marcar el pago") }
    }

    private fun snack(msg: String) =
        Snackbar.make(vb.root, msg, Snackbar.LENGTH_LONG).show()
}
