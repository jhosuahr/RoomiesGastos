package com.example.roomiesgastos

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.roomiesgastos.databinding.ActividadBuscarCasasBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.util.Locale
import android.view.WindowManager
import androidx.core.view.WindowCompat

class BuscarCasasActividad : AppCompatActivity() {

    private lateinit var vb: ActividadBuscarCasasBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private val adaptador = CasaAdapter(
        onClickUnirse = { casa -> confirmarUnirse(casa) }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadBuscarCasasBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Toolbar
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Buscar casas"
            setDisplayHomeAsUpEnabled(true)
        }

        // Bottom nav
        NavBottom.attach(this, vb.includeBottomNav.bottomNav)
        vb.includeBottomNav.bottomNav.selectedItemId = R.id.nav_buscar

        // Lista
        vb.listaCasas.layoutManager = LinearLayoutManager(this)
        vb.listaCasas.adapter = adaptador

        // Buscador en vivo (simple, sin debounce para mantenerlo directo)
        vb.campoBusqueda.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                hacerBusqueda(q)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun hacerBusqueda(qRaw: String) {
        val q = qRaw.trim()
        if (q.isEmpty()) {
            vb.progreso.visibility = android.view.View.GONE
            vb.estadoVacio.text = "Empieza a escribir para buscar casas…"
            vb.estadoVacio.visibility = android.view.View.VISIBLE
            adaptador.enviar(emptyList())
            return
        }

        vb.estadoVacio.visibility = android.view.View.GONE
        vb.progreso.visibility = android.view.View.VISIBLE

        // 1) Búsqueda por nombre (nameLower)
        val qLower = q.lowercase(Locale.ROOT)
        val porNombre = db.collection("houses")
            .orderBy("nameLower", Query.Direction.ASCENDING)
            .startAt(qLower)
            .endAt(qLower + "\uf8ff")
            .limit(20)
            .get()

        // 2) Búsqueda por código exacto si parece un código (>= 5 alfanumérico)
        val esCodigo = q.length >= 5 && q.uppercase(Locale.ROOT).all { it.isLetterOrDigit() }
        val porCodigo = if (esCodigo) {
            db.collection("houses")
                .whereEqualTo("inviteCode", q.uppercase(Locale.ROOT))
                .limit(1)
                .get()
        } else null

        if (porCodigo == null) {
            porNombre.addOnSuccessListener { res ->
                val lista = res.documents.map {
                    CasaUI(
                        id = it.id,
                        name = it.getString("name") ?: "(Sin nombre)",
                        inviteCode = it.getString("inviteCode") ?: "—"
                    )
                }
                vb.progreso.visibility = android.view.View.GONE
                if (lista.isEmpty()) {
                    vb.estadoVacio.text = "No se encontraron casas."
                    vb.estadoVacio.visibility = android.view.View.VISIBLE
                }
                adaptador.enviar(lista)
            }.addOnFailureListener {
                vb.progreso.visibility = android.view.View.GONE
                snack("Error al buscar casas")
            }
        } else {
            com.google.android.gms.tasks.Tasks.whenAllComplete(listOf(porNombre, porCodigo))
                .addOnSuccessListener {
                    val nombreDocs = porNombre.result?.documents ?: emptyList()
                    val codigoDocs = porCodigo.result?.documents ?: emptyList()

                    // Merge sin duplicados
                    val mapa = linkedMapOf<String, CasaUI>()
                    nombreDocs.forEach { d ->
                        mapa[d.id] = CasaUI(
                            id = d.id,
                            name = d.getString("name") ?: "(Sin nombre)",
                            inviteCode = d.getString("inviteCode") ?: "—"
                        )
                    }
                    codigoDocs.forEach { d ->
                        mapa[d.id] = CasaUI(
                            id = d.id,
                            name = d.getString("name") ?: "(Sin nombre)",
                            inviteCode = d.getString("inviteCode") ?: "—"
                        )
                    }

                    val lista = mapa.values.toList()
                    vb.progreso.visibility = android.view.View.GONE
                    if (lista.isEmpty()) {
                        vb.estadoVacio.text = "No se encontraron casas."
                        vb.estadoVacio.visibility = android.view.View.VISIBLE
                    }
                    adaptador.enviar(lista)
                }
                .addOnFailureListener {
                    vb.progreso.visibility = android.view.View.GONE
                    snack("Error al buscar casas")
                }
        }
    }

    private fun confirmarUnirse(casa: CasaUI) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Unirse a \"${casa.name}\"")
            .setMessage("¿Deseas unirte a esta casa?")
            .setPositiveButton("Unirme") { _, _ -> unirse(casa) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun unirse(casa: CasaUI) {
        val uid = Firebase.auth.currentUser?.uid ?: run {
            snack("Sesión no válida"); return
        }
        val miembro = mapOf(
            "role" to "ROOMIE",
            "displayName" to (Firebase.auth.currentUser?.email ?: "Roomie"),
            "email" to (Firebase.auth.currentUser?.email ?: ""),
            "activeFrom" to Timestamp.now(),
            "activeTo" to null
        )

        db.collection("houses").document(casa.id)
            .collection("members").document(uid)
            .set(miembro)
            .addOnSuccessListener {
                sesion.houseId = casa.id
                snack("Te uniste a \"${casa.name}\" ✅")
                // opcional: navegar a gastos
                startActivity(android.content.Intent(this, ActividadPrincipal::class.java))
                finish()
            }
            .addOnFailureListener { e ->
                snack(e.localizedMessage ?: "Error al unirse")
            }
    }

    // Menú superior
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { onBackPressedDispatcher.onBackPressed(); true }
        else -> super.onOptionsItemSelected(item)
    }

    private fun snack(m: String) = Snackbar.make(vb.root, m, Snackbar.LENGTH_LONG).show()
}
