package com.example.yeliscake

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.example.yeliscake.cloud.FirebaseService
import com.google.android.material.navigation.NavigationView
import com.google.firebase.auth.FirebaseAuth

class HomeActivity : AppCompatActivity(), NavigationView.OnNavigationItemSelectedListener, SensorEventListener {

    private lateinit var auth: FirebaseAuth
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navView: NavigationView
    private lateinit var toggle: ActionBarDrawerToggle

    // Sensor fields
    private lateinit var sensorManager: SensorManager
    private var lastShakeTime = 0L
    private var shakeCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        auth = FirebaseAuth.getInstance()

        // Toolbar y Drawer
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)

        drawerLayout = findViewById(R.id.drawer_layout)
        navView = findViewById(R.id.nav_view)

        toggle = ActionBarDrawerToggle(
            this,
            drawerLayout,
            toolbar,
            R.string.open_drawer,
            R.string.close_drawer
        )
        drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        navView.setNavigationItemSelectedListener(this)

        // Header del Navigation Drawer
        val header: View? = try {
            navView.getHeaderView(0)
        } catch (e: Exception) {
            Log.w("HomeActivity", "Header no disponible, inflando header", e)
            navView.inflateHeaderView(R.layout.nav_header_home)
        }

        header?.findViewById<View>(R.id.btnCerrarSesionDrawer)?.setOnClickListener {
            auth.signOut()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        // Sensor manager inicialización
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        // Acción de retroceso
        onBackPressedDispatcher.addCallback(this) {
            if (this@HomeActivity::drawerLayout.isInitialized &&
                drawerLayout.isDrawerOpen(GravityCompat.START)
            ) {
                drawerLayout.closeDrawer(GravityCompat.START)
            } else {
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val currentUser = auth.currentUser
        if (currentUser == null) {
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finish()
        } else {
            // Vincular documentos antiguos por email al UID del usuario actual
            FirebaseService.migrateLinkDocsToUidForCurrentUser { _, _ -> }
        }
    }

    // Sensor callbacks
    override fun onResume() {
        super.onResume()
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        accel?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val now = System.currentTimeMillis()
            // Detectar sacudida fuerte hacia la izquierda (X negativo)
            if (x < -8f) {
                if (now - lastShakeTime > 1000L) {
                    shakeCount = 1
                } else {
                    shakeCount++
                    if (shakeCount >= 2) {
                        Toast.makeText(
                            this,
                            "Se cerró la app por sacudir 2 veces a la izquierda",
                            Toast.LENGTH_LONG
                        ).show()
                        finishAffinity()
                    }
                }
                lastShakeTime = now
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // no-op
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_registro -> startActivity(Intent(this, RegisterActivity::class.java))
            R.id.nav_lista_usuarios -> startActivity(Intent(this, ListaUsuariosActivity::class.java))
            R.id.nav_mapa -> startActivity(Intent(this, MapaUsuariosActivity::class.java))
        }
        drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }
}
