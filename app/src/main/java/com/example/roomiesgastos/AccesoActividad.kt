package com.example.roomiesgastos

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import com.example.roomiesgastos.databinding.ActividadAccesoBinding
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuthEmailException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase

class AccesoActividad : AppCompatActivity() {

    private lateinit var vb: ActividadAccesoBinding
    private var modoRegistro = false

    private val db by lazy { Firebase.firestore }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        vb = ActividadAccesoBinding.inflate(layoutInflater)
        setContentView(vb.root)

        val user = Firebase.auth.currentUser
        if (user != null) {
            irDespuesDeLogin(auto = true)
            return
        }

        actualizarUI()

        vb.botonCambiarModo.setOnClickListener {
            modoRegistro = !modoRegistro
            actualizarUI()
        }

        vb.botonContinuar.setOnClickListener {
            val correo = vb.campoCorreo.text?.toString()?.trim().orEmpty()
            val pass = vb.campoContrasena.text?.toString()?.trim().orEmpty()

            if (correo.isEmpty() || pass.isEmpty()) {
                snack("Completa correo y contraseña"); return@setOnClickListener
            }
            if (pass.length < 6) {
                snack("La contraseña debe tener al menos 6 caracteres"); return@setOnClickListener
            }

            ocultarTeclado()
            vb.botonContinuar.isEnabled = false

            if (modoRegistro) {
                val usuario = vb.campoUsuario.text?.toString()?.trim().orEmpty()
                val errorUsuario = validarUsuario(usuario)
                if (errorUsuario != null) {
                    snack(errorUsuario)
                    vb.botonContinuar.isEnabled = true
                    return@setOnClickListener
                }

                Firebase.auth.createUserWithEmailAndPassword(correo, pass)
                    .addOnSuccessListener { authRes ->
                        val userNuevo = authRes.user ?: run {
                            vb.botonContinuar.isEnabled = true
                            return@addOnSuccessListener
                        }

                        val profile = UserProfileChangeRequest.Builder()
                            .setDisplayName(usuario)
                            .build()
                        userNuevo.updateProfile(profile).addOnCompleteListener {
                            val doc = mapOf(
                                "displayName" to usuario,
                                "displayNameLower" to usuario.lowercase(),
                                "email" to (userNuevo.email ?: ""),
                                "createdAt" to Timestamp.now()
                            )
                            db.collection("users").document(userNuevo.uid)
                                .set(doc)
                                .addOnCompleteListener {
                                    irDespuesDeLogin(auto = false)
                                }
                        }
                    }
                    .addOnFailureListener { e -> fallo(e) }

            } else {
                Firebase.auth.signInWithEmailAndPassword(correo, pass)
                    .addOnSuccessListener {
                        val uid = Firebase.auth.currentUser?.uid
                        if (uid != null && Firebase.auth.currentUser?.displayName.isNullOrEmpty()) {
                            db.collection("users").document(uid).get()
                                .addOnSuccessListener { d ->
                                    val dn = d.getString("displayName")
                                    if (!dn.isNullOrBlank()) {
                                        val prof = UserProfileChangeRequest.Builder()
                                            .setDisplayName(dn)
                                            .build()
                                        Firebase.auth.currentUser?.updateProfile(prof)
                                            ?.addOnCompleteListener {
                                                irDespuesDeLogin(auto = false)
                                            } ?: irDespuesDeLogin(auto = false)
                                    } else {
                                        irDespuesDeLogin(auto = false)
                                    }
                                }
                                .addOnFailureListener {
                                    irDespuesDeLogin(auto = false)
                                }
                        } else {
                            irDespuesDeLogin(auto = false)
                        }
                    }
                    .addOnFailureListener { e -> fallo(e) }
            }
        }
    }

    private fun validarUsuario(u: String): String? {
        if (u.isEmpty()) return "Escribe un nombre de usuario"
        if (u.length !in 3..30) return "El usuario debe tener entre 3 y 30 caracteres"
        val regex = Regex("^[A-Za-z0-9_\\.ñÑáéíóúÁÉÍÓÚ]+$")
        if (!regex.matches(u)) return "Solo letras, números, puntos y guiones bajos"
        return null
    }

    private fun actualizarUI() {
        vb.titulo.text = if (modoRegistro) "Crear cuenta" else "Iniciar sesión"
        vb.textoCambio.text = if (modoRegistro) "¿Ya tienes cuenta?" else "¿No tienes cuenta?"
        vb.botonCambiarModo.text = if (modoRegistro) "Iniciar sesión" else "Crear cuenta"
        vb.botonContinuar.text = "Continuar"

        vb.campoUsuarioLayout.visibility =
            if (modoRegistro) android.view.View.VISIBLE else android.view.View.GONE
        if (!modoRegistro) vb.campoUsuario.setText("")
    }

    private fun irDespuesDeLogin(auto: Boolean) {
        val user = Firebase.auth.currentUser
        if (user == null) {
            if (!auto) vb.botonContinuar.isEnabled = true
            return
        }

        val sesion = SesionLocal(this)

        val cached = sesion.houseId
        if (!cached.isNullOrEmpty()) {
            irASiguientePantalla(cached, auto)
            return
        }

        val uid = user.uid
        val email = user.email

        db.collection("houses")
            .whereEqualTo("ownerUid", uid)
            .limit(1)
            .get()
            .addOnSuccessListener { qOwner ->
                if (!qOwner.isEmpty) {
                    val houseIdOwner = qOwner.documents.first().id
                    sesion.houseId = houseIdOwner
                    irASiguientePantalla(houseIdOwner, auto)
                } else {
                    db.collectionGroup("members")
                        .whereEqualTo("uid", uid)
                        .limit(1)
                        .get()
                        .addOnSuccessListener { qMembers ->
                            if (!qMembers.isEmpty) {
                                val houseIdMember =
                                    qMembers.documents.first().reference.parent.parent?.id
                                sesion.houseId = houseIdMember
                                irASiguientePantalla(houseIdMember, auto)
                            } else if (!email.isNullOrEmpty()) {
                                db.collectionGroup("members")
                                    .whereEqualTo("email", email)
                                    .limit(1)
                                    .get()
                                    .addOnSuccessListener { qEmail ->
                                        val houseIdEmail = if (!qEmail.isEmpty) {
                                            qEmail.documents.first().reference.parent.parent?.id
                                        } else null
                                        sesion.houseId = houseIdEmail
                                        irASiguientePantalla(houseIdEmail, auto)
                                    }
                                    .addOnFailureListener {
                                        irASiguientePantalla(null, auto)
                                    }
                            } else {
                                irASiguientePantalla(null, auto)
                            }
                        }
                        .addOnFailureListener {
                            if (!email.isNullOrEmpty()) {
                                db.collectionGroup("members")
                                    .whereEqualTo("email", email)
                                    .limit(1)
                                    .get()
                                    .addOnSuccessListener { qEmail ->
                                        val houseIdEmail = if (!qEmail.isEmpty) {
                                            qEmail.documents.first().reference.parent.parent?.id
                                        } else null
                                        sesion.houseId = houseIdEmail
                                        irASiguientePantalla(houseIdEmail, auto)
                                    }
                                    .addOnFailureListener {
                                        irASiguientePantalla(null, auto)
                                    }
                            } else {
                                irASiguientePantalla(null, auto)
                            }
                        }
                }
            }
            .addOnFailureListener {
                if (!email.isNullOrEmpty()) {
                    db.collectionGroup("members")
                        .whereEqualTo("email", email)
                        .limit(1)
                        .get()
                        .addOnSuccessListener { qEmail ->
                            val houseIdEmail = if (!qEmail.isEmpty) {
                                qEmail.documents.first().reference.parent.parent?.id
                            } else null
                            sesion.houseId = houseIdEmail
                            irASiguientePantalla(houseIdEmail, auto)
                        }
                        .addOnFailureListener {
                            irASiguientePantalla(null, auto)
                        }
                } else {
                    irASiguientePantalla(null, auto)
                }
            }
    }

    private fun irASiguientePantalla(houseId: String?, auto: Boolean) {
        if (!auto) vb.botonContinuar.isEnabled = true

        val destino = if (houseId.isNullOrEmpty()) {
            CasaActividad::class.java
        } else {
            InicioActividad::class.java
        }

        startActivity(Intent(this, destino))
        finish()
    }

    private fun fallo(e: Exception) {
        vb.botonContinuar.isEnabled = true

        val msg = when (e) {
            is FirebaseAuthInvalidCredentialsException -> "Correo o contraseña incorrectos"
            is FirebaseAuthInvalidUserException -> "El usuario no existe o fue deshabilitado"
            is FirebaseAuthUserCollisionException -> "Ese correo ya está registrado"
            is FirebaseAuthEmailException -> "Correo con formato inválido"
            else -> when {
                e.message?.contains("badly formatted", true) == true -> "Correo con formato inválido"
                e.message?.contains("password is invalid", true) == true ||
                        e.message?.contains("INVALID_LOGIN_CREDENTIALS", true) == true -> "Correo o contraseña incorrectos"
                e.message?.contains("already in use", true) == true -> "Ese correo ya está registrado"
                else -> e.localizedMessage ?: "Error de autenticación"
            }
        }
        snack(msg)
    }

    private fun ocultarTeclado() {
        currentFocus?.let { view ->
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    private fun snack(m: String) =
        Snackbar.make(vb.root, m, Snackbar.LENGTH_LONG).show()
}
