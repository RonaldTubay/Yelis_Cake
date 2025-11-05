package com.example.yeliscake

import android.os.Bundle
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.gson.Gson

class MapaUsuariosActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_mapa_usuarios)

        webView = findViewById(R.id.webViewMapa)
        configurarWebView()
        cargarUsuarios()
    }

    private fun configurarWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowContentAccess = true
            allowFileAccess = true
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Cuando la página termine de cargar, inyectamos los usuarios
                cargarUsuarios()
            }
        }
        webView.loadUrl("file:///android_asset/mapa.html")
    }

    private fun cargarUsuarios() {
        db.collection("usuarios").get()
            .addOnSuccessListener { documentos ->
                try {
                    val lista = documentos.mapNotNull { doc ->
                        val nombre = doc.getString("nombre") ?: return@mapNotNull null
                        val pais = doc.getString("pais") ?: ""

                        // Intentar leer lat/lng desde múltiples formatos
                        fun toDoubleSafe(value: Any?): Double? {
                            return when (value) {
                                is Number -> value.toDouble()
                                is String -> value.toDoubleOrNull()
                                else -> null
                            }
                        }

                        var lat: Double? = null
                        var lon: Double? = null

                        // 1) Campos directos esperados
                        if (doc.contains("latitud") || doc.contains("longitud")) {
                            lat = toDoubleSafe(doc.get("latitud"))
                            lon = toDoubleSafe(doc.get("longitud"))
                        }

                        // 2) Campos alternativos comunes
                        if ((lat == null || lon == null) && (doc.contains("lat") || doc.contains("lng") || doc.contains("lon"))) {
                            lat = toDoubleSafe(doc.get("lat") ?: doc.get("latitude"))
                            lon = toDoubleSafe(doc.get("lng") ?: doc.get("lon") ?: doc.get("longitude"))
                        }

                        // 3) Campo 'location' que puede ser GeoPoint o mapa
                        if (lat == null || lon == null) {
                            val loc = doc.get("location")
                            when (loc) {
                                is GeoPoint -> {
                                    lat = loc.latitude
                                    lon = loc.longitude
                                }
                                is Map<*, *> -> {
                                    lat = toDoubleSafe(loc["lat"] ?: loc["latitude"])
                                    lon = toDoubleSafe(loc["lng"] ?: loc["lon"] ?: loc["longitude"])
                                }
                            }
                        }

                        if (lat != null && lon != null) {
                            UsuarioMapa(nombre, pais, lat, lon)
                        } else {
                            null
                        }
                    }

                    if (lista.isEmpty()) {
                        Toast.makeText(this, "No se encontraron usuarios con ubicación en Firestore", Toast.LENGTH_LONG).show()
                        Log.d("MAPA_USUARIOS", "Lista de usuarios con ubicación está vacía")
                    } else {
                        val json = Gson().toJson(lista)
                        Log.d("MAPA_JSON", json)

                        // Pasamos la estructura JSON directamente a la página JS (sin intentar escapar manualmente)
                        // Evaluamos como: cargarUsuariosDesdeAndroid(<JSON>);
                        val js = "cargarUsuariosDesdeAndroid($json);"
                        webView.post {
                            webView.evaluateJavascript(js, null)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("MAPA_USUARIOS", "Error procesando documentos para el mapa", e)
                    Toast.makeText(this, "Error al procesar datos del mapa: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener { excepcion ->
                val errorMsg = excepcion.message ?: "Error desconocido"
                Log.e("MAPA_USUARIOS", "Error al leer collection usuarios: $errorMsg", excepcion)
                Toast.makeText(this, "Error al cargar los datos del usuario: $errorMsg", Toast.LENGTH_LONG).show()
            }
    }

    data class UsuarioMapa(
        val nombre: String,
        val pais: String,
        val latitud: Double,
        val longitud: Double
    )
}
