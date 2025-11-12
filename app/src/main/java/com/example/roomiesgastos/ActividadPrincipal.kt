package com.example.roomiesgastos

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.roomiesgastos.databinding.ActividadPrincipalBinding
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import android.content.pm.PackageManager
import androidx.core.widget.doOnTextChanged


class ActividadPrincipal : AppCompatActivity() {

    private lateinit var vb: ActividadPrincipalBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private val adaptador = AdaptadorGasto { gasto -> irADetalle(gasto.id) }
    private var listaCompleta: List<GastoUI> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge (barra de estado / gestos)
        enableEdgeToEdge()

        // Sesión / casa
        if (Firebase.auth.currentUser == null) {
            startActivity(Intent(this, AccesoActividad::class.java))
            finish(); return
        }
        if (sesion.houseId.isNullOrEmpty()) {
            startActivity(Intent(this, CasaActividad::class.java))
            finish(); return
        }

        vb = ActividadPrincipalBinding.inflate(layoutInflater)
        setContentView(vb.root)

        // Toolbar unificada
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Gastos"
            setDisplayHomeAsUpEnabled(true) // o false si no quieres flecha en esta pantalla
        }

        // Bottom nav unificado
        NavBottom.attach(this, vb.includeBottomNav.bottomNav, selectedItemId = R.id.nav_gastos)

        // Ajuste de insets para que el contenido no quede debajo del bottom nav / barra de gestos
        ViewCompat.setOnApplyWindowInsetsListener(vb.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Top padding por la barra de estado (si hace falta)
            vb.contenedorPrincipal.setPadding(
                vb.contenedorPrincipal.paddingLeft,
                bars.top,
                vb.contenedorPrincipal.paddingRight,
                vb.contenedorPrincipal.paddingBottom
            )
            // Extra bottom padding en la lista para no quedar bajo el bottom nav
            val extra = resources.getDimensionPixelSize(
                resources.getIdentifier("bottom_nav_height", "dimen", packageName)
                    .takeIf { it != 0 } ?: android.R.dimen.app_icon_size // fallback
            )
            vb.listaGastos.setPadding(
                vb.listaGastos.paddingLeft,
                vb.listaGastos.paddingTop,
                vb.listaGastos.paddingRight,
                bars.bottom + extra
            )
            insets
        }

        // (Android 13+) permiso notificaciones
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val p = android.Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(p), 1001)
            }
        }

        // Lista
        vb.listaGastos.layoutManager = LinearLayoutManager(this)
        vb.listaGastos.addItemDecoration(
            DividerItemDecoration(this, DividerItemDecoration.VERTICAL)
        )
        vb.listaGastos.adapter = adaptador

        // Filtros
        vb.campoBusqueda.doOnTextChanged { _, _, _, _ ->
            aplicarFiltros()
        }
        vb.grupoCategorias.setOnCheckedStateChangeListener { _, _ -> aplicarFiltros() }

        // Cargar gastos
        db.collection("expenses")
            .whereEqualTo("houseId", sesion.houseId!!)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snaps, _ ->
                val base = snaps?.documents?.map {
                    GastoUI(
                        id = it.id,
                        titulo = it.getString("title") ?: "Sin título",
                        categoria = it.getString("category") ?: "general",
                        monto = it.getDouble("amount") ?: 0.0,
                        vencimientoMs = it.getTimestamp("dueDate")?.toDate()?.time
                    )
                } ?: emptyList()

                val miUid = Firebase.auth.uid
                if (miUid == null || base.isEmpty()) {
                    listaCompleta = base
                    aplicarFiltros()
                    return@addSnapshotListener
                }

                val tareas = base.map { g ->
                    db.collection("expenses").document(g.id)
                        .collection("shares").document(miUid).get()
                        .continueWith { t -> g to t.result }
                }

                Tasks.whenAllComplete(tareas).addOnSuccessListener {
                    val conEstado = tareas.mapNotNull { task ->
                        val (g, shareDoc) = task.result as Pair<GastoUI, DocumentSnapshot?>
                        val miPagado = shareDoc?.getString("status")?.equals("PAID") ?: false
                        g.copy(miPagado = miPagado)
                    }
                    listaCompleta = conEstado
                    aplicarFiltros()
                }.addOnFailureListener {
                    listaCompleta = base
                    aplicarFiltros()
                }
            }

        // FAB nuevo gasto
        vb.botonAgregar.setOnClickListener {
            startActivity(Intent(this, AgregarGastoActividad::class.java))
        }
    }

    // ===== Menú superior =====
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { onBackPressedDispatcher.onBackPressed(); true }
        R.id.action_home -> { true }
        R.id.action_add -> { startActivity(Intent(this, AgregarGastoActividad::class.java)); true }
        R.id.action_saldo -> { startActivity(Intent(this, SaldoActividad::class.java)); true }
        R.id.action_casas -> { startActivity(Intent(this, CasaActividad::class.java)); true }
        R.id.action_logout -> { cerrarSesion(); true }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    // Navega al detalle
    private fun irADetalle(expenseId: String) {
        val intent = Intent(this, DetalleGastoActividad::class.java)
        intent.putExtra("expenseId", expenseId)
        startActivity(intent)
    }

    // ---- Filtros ----
    private fun categoriaSeleccionada(): String? {
        return when (vb.grupoCategorias.checkedChipId) {
            R.id.chipLuz -> "luz"
            R.id.chipAgua -> "agua"
            R.id.chipInternet -> "internet"
            R.id.chipGeneral -> "general"
            else -> null
        }
    }

    private fun aplicarFiltros() {
        val q = vb.campoBusqueda.text?.toString()?.trim()?.lowercase().orEmpty()
        val cat = categoriaSeleccionada()

        val filtrados = listaCompleta.filter { g ->
            val okCat = cat?.let { g.categoria.lowercase() == it } ?: true
            val okTexto = if (q.isEmpty()) true else g.titulo.lowercase().contains(q)
            okCat && okTexto
        }
        adaptador.enviar(filtrados)
    }

    // ---- Sesión ----
    private fun cerrarSesion() {
        Firebase.auth.signOut()
        sesion.houseId = null
        startActivity(Intent(this, AccesoActividad::class.java))
        finish()
    }
}
