package com.example.yeliscake

import android.Manifest
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.example.yeliscake.cloud.FirebaseService
import com.example.yeliscake.database.AppDatabase
import com.example.yeliscake.model.UsuarioEntity
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.util.*

class RegisterActivity : AppCompatActivity() {

    private var fechaSeleccionada: String = ""
    private lateinit var fusedLocationProviderClient: FusedLocationProviderClient
    private var latitud: Double? = null
    private var longitud: Double? = null
    private var yaMostroPermisoBloqueado = false
    private lateinit var btnRegistrar: Button
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        auth = FirebaseAuth.getInstance()

        val edtNombre = findViewById<EditText>(R.id.edtNombre)
        val edtFechaNacimiento = findViewById<EditText>(R.id.edtFechaNacimiento)
        val edtDireccion = findViewById<EditText>(R.id.edtDireccion)
        val edtEmail = findViewById<EditText>(R.id.edtEmail)
        val edtPassword = findViewById<EditText>(R.id.edtPasswordRegistro)
        btnRegistrar = findViewById(R.id.btnRegistrar)

        btnRegistrar.isEnabled = false
        btnRegistrar.alpha = 0.5f
        fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(this)

        // Abrir selector de fecha
        edtFechaNacimiento.setOnClickListener {
            val hoy = Calendar.getInstance()
            val anio = hoy.get(Calendar.YEAR)
            val mes = hoy.get(Calendar.MONTH)
            val dia = hoy.get(Calendar.DAY_OF_MONTH)

            val picker = DatePickerDialog(
                this,
                { _, y, m, d ->
                    // m es base 0
                    val fecha = "%02d/%02d/%04d".format(d, m + 1, y)
                    edtFechaNacimiento.setText(fecha)
                    fechaSeleccionada = fecha
                },
                anio, mes, dia
            )

            // Sin fechas futuras
            picker.datePicker.maxDate = hoy.timeInMillis
            picker.show()
        }

        btnRegistrar.setOnClickListener {
            val nombre = edtNombre.text.toString().trim()
            val direccion = edtDireccion.text.toString().trim()
            val email = edtEmail.text.toString().trim()
            val password = edtPassword.text.toString().trim()

            // Validaciones
            if (nombre.isEmpty()) {
                edtNombre.error = "Ingrese su nombre"
                edtNombre.requestFocus()
                return@setOnClickListener
            }

            if (fechaSeleccionada.isEmpty()) {
                Toast.makeText(this, "Seleccione su fecha de nacimiento", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (direccion.isEmpty() || direccion.length < 5) {
                edtDireccion.error = "Ingrese una dirección válida"
                edtDireccion.requestFocus()
                return@setOnClickListener
            }

            if (email.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                edtEmail.error = "Ingrese un correo válido"
                edtEmail.requestFocus()
                return@setOnClickListener
            }

            if (password.isEmpty() || password.length < 7) {
                edtPassword.error = "La contraseña debe tener al menos 7 caracteres"
                edtPassword.requestFocus()
                return@setOnClickListener
            }

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (task.isSuccessful) {
                        val firebaseUser = auth.currentUser
                        val uid = firebaseUser?.uid

                        val usuario = UsuarioEntity(
                            uid = uid,
                            nombre = nombre,
                            fechaNacimiento = fechaSeleccionada,
                            direccion = direccion,
                            email = email,
                            password = password, // Consider encrypting the password before saving
                            latitud = latitud,
                            longitud = longitud
                        )

                        // Guardar en Room y Firebase
                        val dao = AppDatabase.getInstance(this).usuarioDao()

                        lifecycleScope.launch {
                            try {
                                val usuarioExistente = dao.buscarPorEmail(email)
                                if (usuarioExistente != null) {
                                    runOnUiThread {
                                        Toast.makeText(
                                            this@RegisterActivity,
                                            "El email ya está registrado",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    return@launch
                                }

                                dao.insertar(usuario)
                                FirebaseService.guardarUsuario(usuario)

                                runOnUiThread {
                                    Toast.makeText(
                                        this@RegisterActivity,
                                        "Usuario registrado",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    limpiarCampos(edtNombre, edtDireccion, edtEmail, edtPassword)
                                    finish()
                                }
                            } catch (e: Exception) {
                                runOnUiThread {
                                    Toast.makeText(
                                        this@RegisterActivity,
                                        "Error al registrar: ${e.message}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }

                    } else {
                        Toast.makeText(
                            baseContext, "Fallo de autenticación: ${task.exception?.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                100
            )
        } else {
            obtenerUbicacion()
        }
    }

    private fun obtenerUbicacion() {
        val tvUbicacion = findViewById<TextView>(R.id.tvUbicacion)
        tvUbicacion.text = "Ubicación: Obtenienda..."
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            tvUbicacion.text = "Ubicacion: Permiso denegado"
            btnRegistrar.isEnabled = true
            btnRegistrar.alpha = 1.0f
            return
        }

        fusedLocationProviderClient.lastLocation.addOnCompleteListener { task ->
            // Enable the button after the task is complete
            btnRegistrar.isEnabled = true
            btnRegistrar.alpha = 1.0f

            if (task.isSuccessful && task.result != null) {
                val location = task.result
                latitud = location.latitude
                longitud = location.longitude
                tvUbicacion.text = "Ubicacion: $latitud, $longitud"
            } else {
                tvUbicacion.text = "Ubicacion: No disponible"
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions,
            grantResults)
        if (requestCode == 100) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                obtenerUbicacion()
            } else {
                findViewById<TextView>(R.id.tvUbicacion).text = "Ubicacion: Permiso denegado"
                // Allow user to register even if permission is denied
                btnRegistrar.isEnabled = true
                btnRegistrar.alpha = 1.0f
                val permisoBloqueado =
                    !ActivityCompat.shouldShowRequestPermissionRationale(
                        this, Manifest.permission.ACCESS_FINE_LOCATION)
                if (permisoBloqueado && !yaMostroPermisoBloqueado) {
                    yaMostroPermisoBloqueado = true
                    mostrarDialogoIrAjustes()
                }
            }
        }
    }

    private fun mostrarDialogoIrAjustes() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Permiso bloqueado")
        builder.setMessage(
            "Debes ir a Ajustes > Aplicaciones > YelisCake > Permisos y permitir la ubicación manualmente."
        )
        builder.setPositiveButton("Ir a Ajustes") { _, _ ->
            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            val uri = Uri.fromParts("package", packageName, null)
            intent.data = uri
            startActivity(intent)
        }
        builder.setNegativeButton("Cancelar") { dialog, _ ->
            dialog.dismiss()
        }
        builder.setCancelable(false)
        builder.show()
    }

    private fun irAHome() {
        val intent = Intent(this, LoginActivity::class.java)
        startActivity(intent)
        finish()
    }

    private fun limpiarCampos(vararg campos: EditText) {
        campos.forEach { it.setText("") }
        fechaSeleccionada = ""
    }
}