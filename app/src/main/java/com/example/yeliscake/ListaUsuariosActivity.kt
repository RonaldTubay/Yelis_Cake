package com.example.yeliscake

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.yeliscake.cloud.FirebaseService
import com.example.yeliscake.database.AppDatabase
import com.example.yeliscake.model.UsuarioEntity
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ListaUsuariosActivity : AppCompatActivity() {

    private lateinit var rvUsuarios: RecyclerView
    private lateinit var adapter: UsuarioAdapter
    private lateinit var btnRoom: Button
    private lateinit var btnFirebase: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lista_usuarios)

        // Inicializar vistas
        rvUsuarios = findViewById(R.id.rvUsuarios)
        btnRoom = findViewById(R.id.btnRoom)
        btnFirebase = findViewById(R.id.btnFirebase)

        // Configurar RecyclerView y adapter con callback para abrir Maps
        rvUsuarios.layoutManager = LinearLayoutManager(this)
        adapter = UsuarioAdapter { usuario -> abrirUbicacionEnMaps(usuario) }
        rvUsuarios.adapter = adapter

        // Obtener DAO de Room
        val dao = AppDatabase.getInstance(this).usuarioDao()

        // Botón ver usuarios desde Room
        btnRoom.setOnClickListener {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    dao.obtenerTodos().collectLatest { listaUsuarios ->
                        adapter.submitList(listaUsuarios)
                    }
                }
            }
        }

        // Botón ver usuarios desde Firebase
        btnFirebase.setOnClickListener {
            FirebaseService.obtenerUsuarios { listaFirestore, errorMsg ->
                runOnUiThread {
                    if (errorMsg != null) {
                        Toast.makeText(this, "Error al obtener usuarios: $errorMsg", Toast.LENGTH_LONG).show()
                    } else {
                        adapter.submitList(listaFirestore)
                    }
                }
            }
        }
    }

    private fun abrirUbicacionEnMaps(usuario: UsuarioEntity) {
        val lat = usuario.latitud
        val lng = usuario.longitud
        if (lat != null && lng != null) {
            // Usar geo URI con query para mostrar pin y etiqueta
            val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(usuario.nombre)})")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            intent.setPackage("com.google.android.apps.maps")
            // Si no hay Google Maps, dejar que el sistema elija
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
            } else {
                // Fallback: abrir en navegador con Google Maps web
                val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
                startActivity(Intent(Intent.ACTION_VIEW, webUri))
            }
        } else {
            Toast.makeText(this, "Este usuario no tiene ubicación registrada", Toast.LENGTH_SHORT).show()
        }
    }
}
