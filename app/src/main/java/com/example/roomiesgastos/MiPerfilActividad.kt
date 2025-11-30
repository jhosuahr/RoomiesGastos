package com.example.roomiesgastos

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.example.roomiesgastos.databinding.ActividadMiPerfilBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase

class MiPerfilActividad : AppCompatActivity() {

    private lateinit var vb: ActividadMiPerfilBinding
    private val db by lazy { Firebase.firestore }
    private val sesion by lazy { SesionLocal(this) }

    private var houseIdActual: String? = null
    private var uid: String? = null
    private var ownerUidCasa: String? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActividadMiPerfilBinding.inflate(layoutInflater)
        setContentView(vb.root)

        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Toolbar + bottom nav
        setSupportActionBar(vb.includeToolbar.toolbar)
        supportActionBar?.apply {
            title = "Mi perfil"
            setDisplayHomeAsUpEnabled(true)
        }
        NavBottom.attach(this, vb.includeBottomNav.bottomNav)
        vb.includeBottomNav.bottomNav.selectedItemId = R.id.nav_perfil

        // Datos base
        uid = Firebase.auth.currentUser?.uid
        houseIdActual = sesion.houseId

        // Cargar perfil
        cargarPerfil()

        // Acciones
        vb.botonEditarNombre.setOnClickListener { mostrarDialogoEditarNombre() }

        vb.botonCambiarCasa.setOnClickListener {
            startActivity(Intent(this, CasaActividad::class.java))
        }

        vb.botonCerrarSesion.setOnClickListener {
            Firebase.auth.signOut()
            sesion.houseId = null

            val intent = Intent(this, AccesoActividad::class.java).apply {
                // Limpia el backstack y deja solo AccesoActividad
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)

        }
    }

    private fun cargarPerfil() {
        val uid = Firebase.auth.currentUser?.uid ?: return
        val email = Firebase.auth.currentUser?.email ?: "—"
        vb.txtCorreo.text = email

        val houseId = houseIdActual
        if (houseId.isNullOrEmpty()) {
            vb.txtBienvenida.text = "Bienvenido, —"
            vb.txtRol.text = "Rol: —"
            vb.txtCasaActual.text = "Casa: —"
            return
        }

        // 1) Leemos la casa para obtener nombre y ownerUid
        db.collection("houses").document(houseId).get()
            .addOnSuccessListener { dCasa ->
                val nombreCasa = dCasa.getString("name") ?: "—"
                vb.txtCasaActual.text = "Casa: $nombreCasa"
                ownerUidCasa = dCasa.getString("ownerUid")

                // 2) Leemos MI miembro dentro de esa casa
                db.collection("houses").document(houseId)
                    .collection("members").document(uid)
                    .get()
                    .addOnSuccessListener { m ->
                        val nombre = m.getString("displayName")
                            ?: Firebase.auth.currentUser?.displayName
                            ?: (Firebase.auth.currentUser?.email ?: "—")

                        val rolFirestore = m.getString("role") ?: "ROOMIE"
                        val esDueno = (ownerUidCasa == uid)

                        // Si soy el owner según la casa, pero en members no está como OWNER, lo corregimos
                        if (esDueno && rolFirestore != "OWNER") {
                            db.collection("houses").document(houseId)
                                .collection("members").document(uid)
                                .update("role", "OWNER")
                        }

                        val rolMostrar = when {
                            esDueno -> "DUEÑO"
                            else -> rolFirestore
                        }

                        vb.txtBienvenida.text = "Bienvenido, $nombre"
                        vb.txtRol.text = "Rol: $rolMostrar"
                    }
                    .addOnFailureListener {
                        snack("No se pudo cargar tu perfil")
                    }
            }
            .addOnFailureListener {
                snack("No se pudo cargar la casa actual")
            }
    }


    /** Diálogo para editar el displayName */
    private fun mostrarDialogoEditarNombre() {
        val contexto = this
        val til = TextInputLayout(contexto).apply {
            isHintEnabled = true
            hint = "Nombre de usuario"
            setPadding(24, 12, 24, 0)
        }
        val et = TextInputEditText(contexto).apply {
            setText(
                vb.txtBienvenida.text?.toString()
                    ?.removePrefix("Bienvenido, ")
                    ?.trim()
            )
        }
        til.addView(et)

        MaterialAlertDialogBuilder(contexto)
            .setTitle("Editar nombre")
            .setView(til)
            .setPositiveButton("Guardar") { dialog, _ ->
                val nuevo = et.text?.toString()?.trim().orEmpty()
                if (nuevo.length < 2) {
                    snack("El nombre debe tener al menos 2 caracteres")
                    return@setPositiveButton
                }
                guardarNombre(nuevo)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Guarda el nombre en FirebaseAuth.displayName y en houses/{houseId}/members/{uid}.displayName */
    private fun guardarNombre(nuevoNombre: String) {
        val uid = this.uid ?: return
        val houseId = this.houseIdActual

        vb.botonEditarNombre.isEnabled = false

        // 1) FirebaseAuth (perfil público)
        val req = UserProfileChangeRequest.Builder()
            .setDisplayName(nuevoNombre)
            .build()
        val tareaAuth = Firebase.auth.currentUser?.updateProfile(req)

        // 2) Miembro de la casa actual (si existe)
        val tareaMiembro = houseId?.let {
            db.collection("houses").document(it)
                .collection("members").document(uid)
                .update("displayName", nuevoNombre)
        }

        val onDone: () -> Unit = {
            vb.botonEditarNombre.isEnabled = true
            snack("Nombre actualizado")
            cargarPerfil()
        }

        // Combinar resultados
        when {
            tareaAuth != null && tareaMiembro != null -> {
                Tasks.whenAllComplete(tareaAuth, tareaMiembro)
                    .addOnSuccessListener { onDone() }
                    .addOnFailureListener { e ->
                        vb.botonEditarNombre.isEnabled = true
                        snack(e.localizedMessage ?: "No se pudo actualizar el nombre")
                    }
            }
            tareaAuth != null -> {
                tareaAuth.addOnSuccessListener { onDone() }
                    .addOnFailureListener { e ->
                        vb.botonEditarNombre.isEnabled = true
                        snack(e.localizedMessage ?: "No se pudo actualizar el nombre")
                    }
            }
            tareaMiembro != null -> {
                tareaMiembro.addOnSuccessListener { onDone() }
                    .addOnFailureListener { e ->
                        vb.botonEditarNombre.isEnabled = true
                        snack(e.localizedMessage ?: "No se pudo actualizar el nombre")
                    }
            }
            else -> onDone()
        }
    }

    // Menú superior
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_principal, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { onBackPressedDispatcher.onBackPressed(); true }
        R.id.action_home   -> { startActivity(Intent(this, InicioActividad::class.java)); true }
        R.id.action_add    -> { startActivity(Intent(this, AgregarGastoActividad::class.java)); true }
        R.id.action_saldo  -> { startActivity(Intent(this, SaldoActividad::class.java)); true }
        R.id.action_casas  -> { startActivity(Intent(this, CasaActividad::class.java)); true }
        R.id.action_logout -> {
            Firebase.auth.signOut()
            sesion.houseId = null
            startActivity(Intent(this, AccesoActividad::class.java))
            finish()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun snack(m: String) =
        Snackbar.make(vb.root, m, Snackbar.LENGTH_LONG).show()
}
