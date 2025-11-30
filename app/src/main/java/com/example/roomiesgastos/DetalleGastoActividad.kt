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
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import androidx.activity.enableEdgeToEdge
import android.view.WindowManager
import androidx.core.view.WindowCompat

class DetalleGastoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadDetalleGastoBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private lateinit var expenseId: String

    // cache de nombres: uid -> nombre
    private val nombres = mutableMapOf<String, String>()

    // dueDate (ms) para recordatorios
    private var dueMs: Long? = null

    // Datos de casa / dueño
    private var houseIdActual: String? = null
    private var ownerUidCasa: String? = null
    private var soyDuenoCasa: Boolean = false

    // Adaptador de la lista de roomies
    private val adaptadorPagos = AdaptadorRoomie { roomie ->
        val yo = Firebase.auth.uid ?: return@AdaptadorRoomie

        when {
            // Soy dueño y el roomie tiene solicitud: puedo aprobar
            soyDuenoCasa && roomie.status == "REQUESTED" -> {
                confirmarAprobarPagoRoomie(roomie)
            }

            // Soy ese roomie (no dueño) → mismo flujo que botón principal
            !soyDuenoCasa && yo == roomie.uid -> {
                manejarClickMiPago(roomie)
            }

            else -> {
                snack("Solo puedes gestionar tu propio pago (o aprobar si eres dueño).")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadDetalleGastoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Para que la barra de estado se integre bien
        enableEdgeToEdge()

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

        // Casa actual
        houseIdActual = sesion.houseId

        // Cargar info de la casa para saber quién es el dueño
        cargarInfoCasaActual()

        // Recycler
        vb.listaPagos.layoutManager = LinearLayoutManager(this)
        vb.listaPagos.adapter = adaptadorPagos

        // Cargar datos de gasto y participantes
        cargarDatosGasto()
        cargarNombresRoomies()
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
            startActivity(Intent(this, InicioActividad::class.java))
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

    // ================== CARGA DE CASA / DUEÑO ==================

    private fun cargarInfoCasaActual() {
        val houseId = houseIdActual ?: return
        val miUid = Firebase.auth.uid

        db.collection("houses").document(houseId).get()
            .addOnSuccessListener { d ->
                ownerUidCasa = d.getString("ownerUid")
                soyDuenoCasa = (miUid != null && miUid == ownerUidCasa)
            }
            .addOnFailureListener {
                // Si falla, asumimos que no somos dueño
                soyDuenoCasa = false
            }
    }

    // ================== CABECERA DEL GASTO ==================

    private fun cargarDatosGasto() {
        db.collection("expenses").document(expenseId).get()
            .addOnSuccessListener { d ->
                val nf = NumberFormat.getCurrencyInstance()

                val titulo = d.getString("title") ?: "Sin título"
                vb.textoTitulo.text = titulo
                supportActionBar?.title = titulo

                vb.textoCategoria.text = (d.getString("category") ?: "General").uppercase()
                vb.textoMonto.text = nf.format(d.getDouble("amount") ?: 0.0)

                d.getTimestamp("dueDate")?.toDate()?.let { fecha ->
                    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                    vb.textoVencimiento.text = "Vence: ${sdf.format(fecha)}"
                    dueMs = fecha.time
                }
            }
            .addOnFailureListener { snack("No se pudo cargar el gasto") }
    }

    // ================== ROOMIES / PARTICIPANTES ==================

    /** Carga nombres de miembros de la casa para mostrar en lugar del UID */
    private fun cargarNombresRoomies() {
        val houseId = houseIdActual ?: return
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
                // ahora que tenemos los nombres, escuchamos los shares
                cargarParticipantes()
            }
            .addOnFailureListener {
                cargarParticipantes()
            }
    }

    /** Escucha en tiempo real los shares y refresca la lista + estado del botón + totales + recordatorios */
    private fun cargarParticipantes() {
        db.collection("expenses").document(expenseId)
            .collection("shares")
            .addSnapshotListener { snaps, _ ->
                val lista = snaps?.documents?.map { doc ->
                    roomieDesdeDoc(doc)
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

                // Botón principal según mi estado
                actualizarBotonSegunEstado(lista)

                // Recordatorios para MI usuario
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

    private fun roomieDesdeDoc(doc: DocumentSnapshot): RoomiePago {
        val uid = doc.id
        val status = doc.getString("status") ?: "PENDING"
        return RoomiePago(
            uid = uid,
            nombre = nombres[uid] ?: uid.take(6),
            monto = doc.getDouble("shareAmount") ?: 0.0,
            status = status
        )
    }

    // ================== BOTÓN PRINCIPAL (MI PAGO) ==================

    /** Decide qué hace el botón grande según si soy dueño o roomie y mi estado actual */
    private fun actualizarBotonSegunEstado(lista: List<RoomiePago>) {
        val yo = Firebase.auth.uid ?: return
        val miShare = lista.firstOrNull { it.uid == yo }

        if (miShare == null) {
            vb.botonMarcarPagado.isEnabled = false
            vb.botonMarcarPagado.text = "No tienes participación"
            vb.botonMarcarPagado.setOnClickListener(null)
            return
        }

        if (soyDuenoCasa) {
            // 🔹 Dueño: puede marcar su parte como pagada directamente
            if (miShare.pagado) {
                vb.botonMarcarPagado.isEnabled = false
                vb.botonMarcarPagado.text = "Ya marcado como pagado"
                vb.botonMarcarPagado.setOnClickListener(null)
            } else {
                vb.botonMarcarPagado.isEnabled = true
                vb.botonMarcarPagado.text = "Marcar mi parte como pagada"
                vb.botonMarcarPagado.setOnClickListener {
                    confirmarMarcarPagado(yo, esSolicitud = false)
                }
            }
        } else {
            // 🔹 Roomie normal: flujo con solicitud
            when (miShare.status) {
                "PAID" -> {
                    vb.botonMarcarPagado.isEnabled = false
                    vb.botonMarcarPagado.text = "Ya marcado como pagado"
                    vb.botonMarcarPagado.setOnClickListener(null)
                }
                "REQUESTED" -> {
                    vb.botonMarcarPagado.isEnabled = false
                    vb.botonMarcarPagado.text = "Solicitud enviada"
                    vb.botonMarcarPagado.setOnClickListener(null)
                }
                else -> { // PENDING u otro
                    vb.botonMarcarPagado.isEnabled = true
                    vb.botonMarcarPagado.text = "Solicitar marcar pagado"
                    vb.botonMarcarPagado.setOnClickListener {
                        manejarClickMiPago(miShare)
                    }
                }
            }
        }
    }

    /** Lógica cuando un ROOMIE (no dueño) intenta marcar su pago desde su botón o su fila */
    private fun manejarClickMiPago(miShare: RoomiePago) {
        val yo = Firebase.auth.uid ?: return

        when (miShare.status) {
            "PAID" -> {
                snack("Tu parte ya está marcada como pagada.")
            }
            "REQUESTED" -> {
                snack("Ya enviaste una solicitud. Espera la aprobación del dueño.")
            }
            else -> { // PENDING
                confirmarMarcarPagado(yo, esSolicitud = true)
            }
        }
    }

    // ================== DIÁLOGOS / ACCIONES ==================

    /** Roomie: manda solicitud  |  Dueño: marca directo como pagado */
    private fun confirmarMarcarPagado(uid: String, esSolicitud: Boolean) {
        val mensaje = if (esSolicitud) {
            "Se enviará una solicitud al dueño de la casa para que apruebe tu pago."
        } else {
            "¿Quieres marcar tu parte como pagada?"
        }

        val titulo = if (esSolicitud) "Solicitar marcación" else "Confirmar pago"

        MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setMessage(mensaje)
            .setPositiveButton(if (esSolicitud) "Enviar solicitud" else "Sí") { _, _ ->
                if (esSolicitud) {
                    enviarSolicitudPago(uid)
                } else {
                    marcarComoPagado(uid)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Roomie → status = REQUESTED */
    private fun enviarSolicitudPago(uid: String) {
        db.collection("expenses").document(expenseId)
            .collection("shares").document(uid)
            .update(
                mapOf(
                    "status" to "REQUESTED",
                    "requestedAt" to com.google.firebase.Timestamp.now()
                )
            )
            .addOnSuccessListener { snack("Solicitud enviada al dueño ✅") }
            .addOnFailureListener { snack("Error al enviar la solicitud") }
    }

    /** Dueño o sistema → status = PAID */
    private fun marcarComoPagado(uid: String) {
        db.collection("expenses").document(expenseId)
            .collection("shares").document(uid)
            .update(
                mapOf(
                    "status" to "PAID",
                    "paidAt" to com.google.firebase.Timestamp.now()
                )
            )
            .addOnSuccessListener { snack("✅ Pago marcado como pagado") }
            .addOnFailureListener { snack("Error al marcar el pago") }
    }

    /** Dueño aprobando la solicitud de un roomie desde la lista */
    private fun confirmarAprobarPagoRoomie(roomie: RoomiePago) {
        val nf = NumberFormat.getCurrencyInstance()
        val msg = "¿Aprobar que ${roomie.nombre} pagó ${nf.format(roomie.monto)}?"

        MaterialAlertDialogBuilder(this)
            .setTitle("Aprobar pago")
            .setMessage(msg)
            .setPositiveButton("Aprobar") { _, _ ->
                marcarComoPagado(roomie.uid)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ================== UTILS ==================

    private fun snack(msg: String) =
        Snackbar.make(vb.root, msg, Snackbar.LENGTH_LONG).show()
}
