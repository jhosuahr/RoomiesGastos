package com.example.roomiesgastos

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.roomiesgastos.databinding.ActividadCasaBinding
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.util.Locale
import android.view.WindowManager
import androidx.core.view.WindowCompat

data class CasaUI(val id: String, val name: String, val inviteCode: String)

class CasaActividad : AppCompatActivity() {

    private lateinit var vb: ActividadCasaBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private val adaptador by lazy {
        CasaAdapter { casa ->
            // Unirse con el botón del item
            unirsePorInvite(casa.inviteCode)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadCasaBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Toolbar + bottom nav unificados
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Casas"
            setDisplayHomeAsUpEnabled(true)
        }
        pedirPermisoUbicacionSiHaceFalta()

        NavBottom.attach(this, vb.includeBottomNav.bottomNav)
        vb.includeBottomNav.bottomNav.selectedItemId = R.id.nav_casas

        // Mostrar “Casa actual” si existe
        val houseId = sesion.houseId
        if (!houseId.isNullOrEmpty()) {
            vb.cardCasaActual.visibility = View.VISIBLE
            cargarNombreCasaActual(houseId)
            vb.botonCambiarCasa.setOnClickListener {
                sesion.houseId = null
                snack("Has salido de tu casa actual. Elige o crea una nueva.")
                vb.cardCasaActual.visibility = View.GONE
                cargarPopulares()
            }
        } else {
            vb.cardCasaActual.visibility = View.GONE
        }

        // Crear / Unirse por código
        vb.botonCrearCasa.setOnClickListener { crearCasa() }
        vb.botonUnirseCasa.setOnClickListener { unirseCasaPorCodigo() }

        // Lista + búsqueda
        vb.listaCasas.layoutManager = LinearLayoutManager(this)
        vb.listaCasas.adapter = adaptador

        // Popular por defecto
        cargarPopulares()

        // Búsqueda reactiva (ID correcto del XML: campoBusquedaCasa)
        vb.campoBuscar.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = Unit
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (q.isEmpty()) {
                    cargarPopulares()
                } else {
                    buscarCasas(q)
                }
            }
        })
    }

    // ===== Toolbar menu superior =====
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { onBackPressedDispatcher.onBackPressed(); true }
        R.id.action_home   -> { startActivity(Intent(this, InicioActividad::class.java)); true }
        R.id.action_add    -> { startActivity(Intent(this, AgregarGastoActividad::class.java)); true }
        R.id.action_saldo  -> { startActivity(Intent(this, SaldoActividad::class.java)); true }
        R.id.action_casas  -> { true }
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

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun pedirPermisoUbicacionSiHaceFalta() {
        val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
        val okFine  = androidx.core.content.ContextCompat.checkSelfPermission(this, fine)  == android.content.pm.PackageManager.PERMISSION_GRANTED
        val okCoarse= androidx.core.content.ContextCompat.checkSelfPermission(this, coarse)== android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!okFine && !okCoarse) {
            androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(coarse, fine), 2002)
        }
    }


    // ===== Cargar “Casa actual” =====
    private fun cargarNombreCasaActual(houseId: String) {
        db.collection("houses").document(houseId).get()
            .addOnSuccessListener { d ->
                vb.txtCasaActualNombre.text = d.getString("name") ?: "—"
            }
    }

    // ===== Listas =====
    private fun cargarPopulares() {
        db.collection("houses")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .get()
            .addOnSuccessListener { snaps ->
                val items = snaps.documents.map { d ->
                    CasaUI(
                        id = d.id,
                        name = d.getString("name") ?: "(Sin nombre)",
                        inviteCode = d.getString("inviteCode") ?: "—"
                    )
                }
                adaptador.enviar(items)
            }
            .addOnFailureListener { snack("No se pudieron cargar casas populares") }
    }

    private fun buscarCasas(q: String) {
        val fin = q + '\uf8ff'
        db.collection("houses")
            .orderBy("nameLower")
            .startAt(q)
            .endAt(fin)
            .limit(30)
            .get()
            .addOnSuccessListener { snaps ->
                val items = snaps.documents.map { d ->
                    CasaUI(
                        id = d.id,
                        name = d.getString("name") ?: "(Sin nombre)",
                        inviteCode = d.getString("inviteCode") ?: "—"
                    )
                }
                adaptador.enviar(items)
            }
            .addOnFailureListener { snack("No se pudo buscar casas") }
    }

    // ===== Ubicación → ciudad (opcional, para “cerca de ti”) =====
    private fun ciudadActualLower(): String? {
        val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
        val hasPerm =
            androidx.core.content.ContextCompat.checkSelfPermission(this, fine) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    androidx.core.content.ContextCompat.checkSelfPermission(this, coarse) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED

        if (!hasPerm) return null  // sin permisos, no intentes leer ubicación

        return try {
            val lm = getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager

            // Intenta obtener la última ubicación conocida de cualquier proveedor disponible
            val loc = lm.getProviders(true)
                .asSequence()
                .mapNotNull { provider ->
                    try { lm.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
                }
                .firstOrNull() ?: return null

            val g = android.location.Geocoder(this, java.util.Locale.getDefault())
            val r = try { g.getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull() } catch (_: Exception) { null }

            (r?.locality ?: r?.subAdminArea)?.lowercase(java.util.Locale.ROOT)
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2002 && grantResults.any { it == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            // vuelve a cargar “cerca de ti” o reintenta crear casa con cityLower
            // por ejemplo:
            // cargarPopulares()  // o tu método que usa ciudadActualLower()
        }
    }


    // ===== Crear / Unirse =====
    private fun crearCasa() {
        val nombre = vb.campoNombreCasa.text?.toString()?.trim().orEmpty()
        if (nombre.isEmpty()) { snack("Escribe un nombre para la casa"); return }

        val uid = Firebase.auth.currentUser?.uid ?: run { snack("Sesión no válida"); return }
        bloquear(true)

        val codigo = generarCodigo()
        val casaRef = db.collection("houses").document()

        val cityLower = ciudadActualLower()
        val datosCasa = mapOf(
            "name" to nombre,
            "nameLower" to nombre.lowercase(Locale.ROOT),
            "inviteCode" to codigo,
            "ownerUid" to uid,
            "createdAt" to Timestamp.now(),
            "cityLower" to (cityLower ?: "")
        )

        val miembroOwner = mapOf(
            "uid" to uid, // 👈 nuevo
            "role" to "OWNER",
            "displayName" to (Firebase.auth.currentUser?.email ?: "Propietario"),
            "email" to (Firebase.auth.currentUser?.email ?: ""),
            "activeFrom" to Timestamp.now(),
            "activeTo" to null
        )


        db.runBatch { b ->
            b.set(casaRef, datosCasa)
            b.set(casaRef.collection("members").document(uid), miembroOwner)
        }.addOnSuccessListener {
            sesion.houseId = casaRef.id
            snack("Casa creada ✅  Código: $codigo")
            startActivity(Intent(this, ActividadPrincipal::class.java))
            finish()
        }.addOnFailureListener { e ->
            snack(e.localizedMessage ?: "Error al crear casa")
            bloquear(false)
        }
    }

    private fun unirseCasaPorCodigo() {
        val codigo = vb.campoCodigo.text?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (codigo.length < 5) { snack("Código inválido"); return }
        unirsePorInvite(codigo)
    }

    private fun unirsePorInvite(codigo: String) {
        val uid = Firebase.auth.currentUser?.uid ?: run {
            snack("Sesión no válida")
            return
        }

        bloquear(true)

        db.collection("houses")
            .whereEqualTo("inviteCode", codigo)
            .limit(1)
            .get()
            .addOnSuccessListener { q ->
                if (q.isEmpty) {
                    snack("No se encontró la casa con ese código")
                    bloquear(false)
                    return@addOnSuccessListener
                }

                val casa = q.documents.first()
                val miembroRef = casa.reference.collection("members").document(uid)

                // 👇 REVISAR SI YA ES OWNER ANTES DE ESCRIBIR
                miembroRef.get()
                    .addOnSuccessListener { m ->
                        val rolExistente = m.getString("role")

                        if (m.exists() && rolExistente == "OWNER") {
                            // Ya era dueño, NO cambiar el rol
                            sesion.houseId = casa.id
                            snack("Bienvenido de nuevo, dueño de la casa")
                            startActivity(Intent(this, ActividadPrincipal::class.java))
                            finish()
                        } else {
                            // Nuevo miembro o rol diferente → lo dejamos como ROOMIE
                            val user = Firebase.auth.currentUser
                            val nombreMostrar = user?.displayName ?: user?.email ?: "Roomie"

                            val datosMiembro = mapOf(
                                "uid" to uid, // 👈 nuevo
                                "role" to "ROOMIE",
                                "displayName" to (Firebase.auth.currentUser?.email ?: "Roomie"),
                                "email" to (Firebase.auth.currentUser?.email ?: ""),
                                "activeFrom" to Timestamp.now(),
                                "activeTo" to null
                            )


                            miembroRef.set(datosMiembro, SetOptions.merge())
                                .addOnSuccessListener {
                                    sesion.houseId = casa.id
                                    snack("🎉 Te uniste correctamente")
                                    startActivity(Intent(this, ActividadPrincipal::class.java))
                                    finish()
                                }
                                .addOnFailureListener { e ->
                                    snack(e.localizedMessage ?: "Error al unirse")
                                    bloquear(false)
                                }
                        }
                    }
                    .addOnFailureListener { e ->
                        snack(e.localizedMessage ?: "Error verificando tu rol en la casa")
                        bloquear(false)
                    }
            }
            .addOnFailureListener { e ->
                snack(e.localizedMessage ?: "Error buscando casa")
                bloquear(false)
            }
    }


    // ===== Utils =====
    private fun bloquear(b: Boolean) {
        vb.botonCrearCasa.isEnabled = !b
        vb.botonUnirseCasa.isEnabled = !b
        vb.botonCambiarCasa.isEnabled = !b
    }

    private fun generarCodigo(n: Int = 7): String {
        val abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..n).map { abc.random() }.joinToString("")
    }

    private fun snack(m: String) =
        Snackbar.make(vb.root, m, Snackbar.LENGTH_LONG).show()
}
