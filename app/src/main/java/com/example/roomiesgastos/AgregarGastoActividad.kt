package com.example.roomiesgastos

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.inputmethod.InputMethodManager
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.example.roomiesgastos.databinding.ActividadAgregarGastoBinding
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Calendar
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.math.round

data class Miembro(val uid: String, val nombre: String)

class AgregarGastoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadAgregarGastoBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private var fechaSeleccionada: Long? = null
    private val miembrosCasa = mutableListOf<Miembro>()

    /** Categoría normalizada (minúsculas) para coincidir con filtros */
    private fun categoriaElegida(): String = when (vb.grupoCategoria.checkedChipId) {
        R.id.chipCatAgua -> "agua"
        R.id.chipCatLuz -> "luz"
        R.id.chipCatInternet -> "internet"
        else -> "general"
    }

    // ---------------- Toolbar + menú ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContentView(R.layout.actividad_agregar_gasto)
        vb = ActividadAgregarGastoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        // Configurar toolbar del include
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Nuevo gasto"
            setDisplayHomeAsUpEnabled(true) // flecha de regreso
            setHomeAsUpIndicator(R.drawable.ic_arrow_back) // opcional si quieres icono personalizado

        }

        // Cargar participantes y chips
        cargarParticipantes()

        // Fecha
        vb.botonFecha.setOnClickListener { abrirCalendario() }

        // Guardar
        vb.botonGuardar.setOnClickListener { guardarGastoSeleccionados() }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { // flecha
            onBackPressedDispatcher.onBackPressed()
            true
        }
        R.id.action_home -> { // Ir al listado
            startActivity(Intent(this, ActividadPrincipal::class.java))
            finish()
            true
        }
        R.id.action_casas -> { // Cambiar de casa
            startActivity(Intent(this, CasaActividad::class.java))
            finish()
            true
        }
        R.id.action_logout -> { // Cerrar sesión
            Firebase.auth.signOut()
            sesion.houseId = null
            startActivity(Intent(this, AccesoActividad::class.java))
            finish()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    // ---------------- UX: enfocar título ----------------
    override fun onResume() {
        super.onResume()
        vb.campoTitulo.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(vb.campoTitulo, InputMethodManager.SHOW_IMPLICIT)
    }

    // ---------------- Participantes ----------------
    private fun cargarParticipantes() {
        val houseId = sesion.houseId ?: return
        db.collection("houses").document(houseId).collection("members")
            .get()
            .addOnSuccessListener { snaps ->
                miembrosCasa.clear()
                snaps.documents.forEach { d ->
                    if (d.getTimestamp("activeTo") == null) {
                        val uid = d.id
                        val nombre = d.getString("displayName")
                            ?: d.getString("name")
                            ?: d.getString("email")
                            ?: uid.take(6)
                        miembrosCasa.add(Miembro(uid, nombre))
                    }
                }
                pintarChipsParticipantes()
            }
            .addOnFailureListener { snack("No se pudieron cargar participantes") }
    }

    private fun pintarChipsParticipantes() {
        val cg = vb.grupoParticipantes
        cg.removeAllViews()
        miembrosCasa.forEach { m ->
            val chip = com.google.android.material.chip.Chip(this).apply {
                text = m.nombre
                isCheckable = true
                isChecked = true
                tag = m.uid
                setEnsureMinTouchTargetSize(false)
            }
            cg.addView(chip)
        }
    }

    private fun participantesSeleccionados(): List<String> {
        val cg = vb.grupoParticipantes
        val uids = mutableListOf<String>()
        for (i in 0 until cg.childCount) {
            val v = cg.getChildAt(i)
            if (v is com.google.android.material.chip.Chip && v.isChecked) {
                (v.tag as? String)?.let { uids.add(it) }
            }
        }
        return uids
    }

    // ---------------- Fecha ----------------
    private fun abrirCalendario() {
        val hoy = Calendar.getInstance()
        DatePickerDialog(
            this,
            { _, y, m, d ->
                val cal = Calendar.getInstance()
                cal.set(y, m, d, 0, 0, 0)
                cal.set(Calendar.MILLISECOND, 0)
                fechaSeleccionada = cal.timeInMillis
                vb.textoFechaSeleccionada.text = "Vence: $d/${m + 1}/$y"
            },
            hoy.get(Calendar.YEAR),
            hoy.get(Calendar.MONTH),
            hoy.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    // ---------------- Guardado (solo seleccionados) ----------------
    private fun guardarGastoSeleccionados() {
        val houseId = sesion.houseId
        if (houseId.isNullOrEmpty()) { snack("Primero crea o únete a una casa"); return }

        val titulo = vb.campoTitulo.text?.toString()?.trim().orEmpty()
        val monto = vb.campoMonto.text?.toString()?.toDoubleOrNull() ?: 0.0
        if (titulo.isEmpty() || monto <= 0.0) { snack("Completa título y un monto válido"); return }
        if (fechaSeleccionada == null) { snack("Selecciona una fecha de vencimiento"); return }

        val seleccionados = participantesSeleccionados()
        if (seleccionados.isEmpty()) { snack("Selecciona al menos un participante"); return }

        val uid = Firebase.auth.currentUser?.uid ?: run { snack("Sesión inválida"); return }

        val fechaCreacion = Timestamp.now()
        val fechaVencimiento = Timestamp(Date(fechaSeleccionada!!))
        val categoria = categoriaElegida()

        val porCabeza = kotlin.math.round((monto / seleccionados.size) * 100.0) / 100.0

        val expenseRef = db.collection("expenses").document()
        val datosGasto = mapOf(
            "houseId" to houseId,
            "title" to titulo,
            "category" to categoria,
            "amount" to monto,
            "billDate" to fechaCreacion,
            "dueDate" to fechaVencimiento,
            "splitMethod" to "EQUAL_SELECTED",
            "createdBy" to uid,
            "createdAt" to fechaCreacion
        )

        db.runBatch { b ->
            b.set(expenseRef, datosGasto)
            var acumulado = 0.0
            seleccionados.forEachIndexed { i, mUid ->
                val ultimo = i == seleccionados.lastIndex
                val parte = if (!ultimo) porCabeza else redondear2(monto - acumulado)
                acumulado += parte
                b.set(
                    expenseRef.collection("shares").document(mUid),
                    mapOf(
                        "shareAmount" to parte,
                        "status" to "PENDING",
                        "paidAt" to null
                    )
                )
            }
        }.addOnSuccessListener {
            programarRecordatorio(expenseRef.id, titulo, fechaVencimiento.toDate().time)
            snack("✅ Gasto guardado")
            finish()
        }.addOnFailureListener { e ->
            snack(e.localizedMessage ?: "Error al guardar el gasto")
        }
    }

    private fun programarRecordatorio(expenseId: String, title: String, dueAtMillis: Long) {
        val triggerAt = dueAtMillis - TimeUnit.DAYS.toMillis(1)
        val delay = triggerAt - System.currentTimeMillis()
        if (delay <= 0) return
        val data = Data.Builder()
            .putString("expenseId", expenseId)
            .putString("title", title)
            .build()
        val req = OneTimeWorkRequestBuilder<DueReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()
        WorkManager.getInstance(this).enqueueUniqueWork(
            "reminder_$expenseId",
            ExistingWorkPolicy.REPLACE,
            req
        )
    }

    private fun redondear2(x: Double) = kotlin.math.round(x * 100.0) / 100.0
    private fun snack(m: String) = Snackbar.make(vb.root, m, Snackbar.LENGTH_LONG).show()
}
