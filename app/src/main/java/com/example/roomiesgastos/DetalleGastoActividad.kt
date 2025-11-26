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
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

class DetalleGastoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadDetalleGastoBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private lateinit var expenseId: String

    // dueño del gasto (para aprobar solicitudes)
    private var ownerUid: String? = null

    // cache de nombres: uid -> nombre
    private val nombres = mutableMapOf<String, String>()

    // guardar dueDate (ms) para recordatorios
    private var dueMs: Long? = null

    // última lista de roomies (para usar en el botón grande)
    private var ultimaLista: List<RoomiePago> = emptyList()

    // Adaptador de la lista de pagos/roomies
    private val adaptadorPagos = AdaptadorRoomie { roomie ->
        val yo = Firebase.auth.uid ?: run {
            snack("Sesión no válida")
            return@AdaptadorRoomie
        }
        val soyOwner = (yo == ownerUid)

        when {
            // Soy el roomie y está pendiente -> enviar solicitud
            yo == roomie.uid && roomie.status == "PENDING" -> {
                confirmarSolicitarMarcado(roomie)
            }
            // Soy el roomie y ya solicité
            yo == roomie.uid && roomie.status == "REQUESTED" -> {
                snack("Ya enviaste una solicitud, espera la aprobación del dueño.")
            }
            // Soy el owner y alguien ha solicitado -> aprobar
            soyOwner && roomie.status == "REQUESTED" -> {
                confirmarAprobarPago(roomie)
            }
            else -> {
                snack("Solo tú puedes gestionar tu parte, y el dueño aprueba solicitudes.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadDetalleGastoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        // ---- Toolbar unificada ----
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Detalle"
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.ic_arrow_back) // opcional
        }

        expenseId = intent.getStringExtra("expenseId") ?: run { finish(); return }

        // Recycler
        vb.listaPagos.layoutManager = LinearLayoutManager(this)
        vb.listaPagos.adapter = adaptadorPagos

        // Cargar datos generales y nombres
        cargarDatosGasto()
        cargarNombresRoomies()
        configurarBotonPrincipal()
    }

    // ---- Menú ----
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> {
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

            val intent = Intent(this, AccesoActividad::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            true
        }

        else -> super.onOptionsItemSelected(item)
    }

    // ===== DATOS DEL GASTO =====
    private fun cargarDatosGasto() {
        db.collection("expenses").document(expenseId).get()
            .addOnSuccessListener { d ->
                val nf = NumberFormat.getCurrencyInstance()

                val titulo = d.getString("title") ?: "Sin título"
                vb.textoTitulo.text = titulo
                supportActionBar?.title = titulo

                vb.textoCategoria.text = (d.getString("category") ?: "General").uppercase()
                vb.textoMonto.text = nf.format(d.getDouble("amount") ?: 0.0)

                // dueño del gasto
                ownerUid = d.getString("ownerUid")

                d.getTimestamp("dueDate")?.toDate()?.let { fecha ->
                    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                    vb.textoVencimiento.text = "Vence: ${sdf.format(fecha)}"
                    dueMs = fecha.time
                }
            }
            .addOnFailureListener { snack("No se pudo cargar el gasto") }
    }

    // ===== NOMBRES DE ROOMIES =====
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
                // Luego de tener nombres, escuchamos shares
                cargarParticipantes()
            }
            .addOnFailureListener {
                cargarParticipantes()
            }
    }

    // ===== SHARES / PARTICIPANTES =====
    private fun cargarParticipantes() {
        db.collection("expenses").document(expenseId)
            .collection("shares")
            .addSnapshotListener { snaps, _ ->
                val lista = snaps?.documents?.map { doc ->
                    mapRoomiePago(doc)
                }.orEmpty()

                ultimaLista = lista
                adaptadorPagos.enviar(lista)

                // Totales + progreso
                val nf = NumberFormat.getCurrencyInstance()
                val totalPagado = lista.filter { it.status == "PAID" }.sumOf { it.monto }
                val totalPendiente = lista.filter { it.status != "PAID" }.sumOf { it.monto }
                vb.textoTotalPagado.text = "Pagado: ${nf.format(totalPagado)}"
                vb.textoTotalPendiente.text = "Pendiente: ${nf.format(totalPendiente)}"
                val total = totalPagado + totalPendiente
                vb.progresoPagos.progress = if (total > 0.0) ((totalPagado / total) * 100).toInt() else 0

                // Botón principal según mi estado
                actualizarBotonSegunEstado(lista)

                // Recordatorios solo si mi parte sigue pendiente
                val yo = Firebase.auth.uid
                val miShare = lista.firstOrNull { it.uid == yo }
                if (yo != null && miShare != null) {
                    if (!miShare.pagado && dueMs != null) {
                        ReminderScheduler.schedule(
                            this,
                            expenseId,
                            vb.textoTitulo.text.toString(),
                            dueMs!!
                        )
                    } else {
                        ReminderScheduler.cancel(this, expenseId)
                    }
                }
            }
    }

    private fun mapRoomiePago(doc: DocumentSnapshot): RoomiePago {
        val uid = doc.id
        val nombre = nombres[uid] ?: uid.take(6)
        val monto = doc.getDouble("shareAmount") ?: 0.0
        val status = doc.getString("status") ?: "PENDING" // PENDING / REQUESTED / PAID

        return RoomiePago(
            uid = uid,
            nombre = nombre,
            monto = monto,
            status = status
        )
    }

    // ===== BOTÓN PRINCIPAL (debajo de la lista) =====
    private fun configurarBotonPrincipal() {
        vb.botonMarcarPagado.setOnClickListener {
            val yo = Firebase.auth.uid ?: return@setOnClickListener
            val miShare = ultimaLista.firstOrNull { it.uid == yo }

            if (miShare == null) {
                snack("No tienes participación en este gasto.")
                return@setOnClickListener
            }

            when (miShare.status) {
                "PENDING" -> confirmarSolicitarMarcado(miShare)
                "REQUESTED" -> snack("Ya enviaste una solicitud, espera la aprobación.")
                "PAID" -> snack("Tu parte ya está marcada como pagada.")
            }
        }
    }

    private fun actualizarBotonSegunEstado(lista: List<RoomiePago>) {
        val yo = Firebase.auth.uid ?: return
        val miShare = lista.firstOrNull { it.uid == yo }
        val soyOwner = (yo == ownerUid)

        when {
            soyOwner -> {
                vb.botonMarcarPagado.isEnabled = false
                vb.botonMarcarPagado.text = "Aprueba desde la lista de roomies"
            }
            miShare == null -> {
                vb.botonMarcarPagado.isEnabled = false
                vb.botonMarcarPagado.text = "No tienes participación"
            }
            miShare.status == "PAID" -> {
                vb.botonMarcarPagado.isEnabled = false
                vb.botonMarcarPagado.text = "Ya marcado como pagado"
            }
            miShare.status == "REQUESTED" -> {
                vb.botonMarcarPagado.isEnabled = false
                vb.botonMarcarPagado.text = "Solicitud enviada"
            }
            else -> { // PENDING
                vb.botonMarcarPagado.isEnabled = true
                vb.botonMarcarPagado.text = "Solicitar marcar mi parte como pagada"
            }
        }
    }

    // ===== FLUJO: ROOMIE SOLICITA =====
    private fun confirmarSolicitarMarcado(roomie: RoomiePago) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Solicitar marcar como pagado")
            .setMessage("¿Quieres enviar una solicitud al dueño para marcar tu parte como pagada?")
            .setPositiveButton("Enviar") { _, _ ->
                solicitarMarcado(roomie.uid)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun solicitarMarcado(uid: String) {
        db.collection("expenses").document(expenseId)
            .collection("shares").document(uid)
            .update(
                mapOf(
                    "status" to "REQUESTED",
                    "requestedAt" to Timestamp.now()
                )
            )
            .addOnSuccessListener { snack("Solicitud enviada al dueño ✅") }
            .addOnFailureListener { snack("Error al enviar la solicitud") }
    }

    // ===== FLUJO: OWNER APRUEBA =====
    private fun confirmarAprobarPago(roomie: RoomiePago) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Aprobar pago")
            .setMessage("¿Confirmas que ${roomie.nombre} ya pagó su parte (${NumberFormat.getCurrencyInstance().format(roomie.monto)})?")
            .setPositiveButton("Aprobar") { _, _ ->
                marcarComoPagado(roomie.uid)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun marcarComoPagado(uid: String) {
        db.collection("expenses").document(expenseId)
            .collection("shares").document(uid)
            .update(
                mapOf(
                    "status" to "PAID",
                    "paidAt" to Timestamp.now()
                )
            )
            .addOnSuccessListener { snack("Pago aprobado ✅") }
            .addOnFailureListener { snack("Error al aprobar el pago") }
    }

    // ===== Utils =====
    private fun snack(msg: String) =
        Snackbar.make(vb.root, msg, Snackbar.LENGTH_LONG).show()
}
