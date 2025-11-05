package com.example.yeliscake.cloud

import android.util.Log
import com.example.yeliscake.model.UsuarioEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore

object FirebaseService {
    // Evitar mantener FirebaseFirestore como campo estático. Obtener la instancia bajo demanda.
    private fun getDb(): FirebaseFirestore = FirebaseFirestore.getInstance()
    private const val COLLECTION_USUARIOS = "usuarios"

    fun guardarUsuario(usuario: UsuarioEntity) {
        // Preparar datos, incluyendo uid si está disponible
        val data = hashMapOf<String, Any?>(
            "uid" to usuario.uid,
            "nombre" to usuario.nombre,
            "fechaNacimiento" to usuario.fechaNacimiento,
            "direccion" to usuario.direccion,
            "email" to usuario.email,
            "fechaRegistro" to usuario.fechaRegistro
        )

        // Añadir coordenadas si existen (pueden ser null)
        data["latitud"] = usuario.latitud
        data["longitud"] = usuario.longitud

        // Si tenemos uid del usuario, usamos ese uid como document id para persistencia estable
        val docRef = if (!usuario.uid.isNullOrEmpty()) {
            getDb().collection(COLLECTION_USUARIOS).document(usuario.uid!!)
        } else {
            getDb().collection(COLLECTION_USUARIOS).document()
        }

        docRef.set(data)
            .addOnSuccessListener {
                Log.d("FirebaseService", "Usuario guardado/actualizado en Firestore: ${usuario.email} (docId=${docRef.id})")
            }
            .addOnFailureListener { e ->
                Log.e("FirebaseService", "Error al guardar usuario", e)
            }
    }

    /**
     * Obtiene la lista de usuarios desde Firestore.
     * callback: (lista, errorMessage?) — errorMessage será null si la operación fue exitosa.
     */
    fun obtenerUsuarios(callback: (List<com.example.yeliscake.model.UsuarioEntity>, String?) -> Unit) {
        getDb().collection(COLLECTION_USUARIOS)
            .get()
            .addOnSuccessListener { result ->
                try {
                    // Log sobre los documentos recuperados para depuración
                    val ids = result.documents.joinToString(",") { it.id }
                    Log.d("FirebaseService", "obtenerUsuarios: documentos=${result.size()} ids=$ids")

                    val lista = result.map { doc ->
                        // Log del contenido bruto del documento para depuración
                        Log.d("FirebaseService", "doc.id=${doc.id} data=${doc.data}")

                        // fechaRegistro puede ser Timestamp, Double o Long en Firestore; parseamos de forma segura
                        val fechaAny = doc.get("fechaRegistro")
                        val fechaLong = when (fechaAny) {
                            is Long -> fechaAny
                            is Double -> fechaAny.toLong()
                            is Int -> fechaAny.toLong()
                            is Number -> fechaAny.toLong()
                            is Timestamp -> fechaAny.toDate().time
                            else -> 0L
                        }

                        // Parseo seguro de latitud/longitud (pueden venir como Number o String o no existir)
                        val latAny = doc.get("latitud")
                        val lngAny = doc.get("longitud")
                        val lat = when (latAny) {
                            is Number -> latAny.toDouble()
                            is String -> latAny.toDoubleOrNull()
                            else -> null
                        }
                        val lng = when (lngAny) {
                            is Number -> lngAny.toDouble()
                            is String -> lngAny.toDoubleOrNull()
                            else -> null
                        }

                        com.example.yeliscake.model.UsuarioEntity(
                            id = 0, // ID local no controlado por Firestore
                            uid = doc.getString("uid") ?: doc.id,
                            nombre = doc.getString("nombre") ?: "",
                            fechaNacimiento = doc.getString("fechaNacimiento") ?: "",
                            direccion = doc.getString("direccion") ?: "",
                            email = doc.getString("email") ?: "",
                            password = "", // No recuperamos la contraseña por seguridad
                            fechaRegistro = fechaLong,
                            latitud = lat,
                            longitud = lng
                        )
                    }
                    Log.d("FirebaseService", "obtenerUsuarios: encontrados=${lista.size}")
                    callback(lista, null)
                } catch (e: Exception) {
                    Log.e("FirebaseService", "Error procesando documentos de Firestore", e)
                    callback(emptyList(), e.message ?: "Error procesando datos de Firestore")
                }
            }
            .addOnFailureListener { e ->
                Log.e("FirebaseService", "Error al obtener usuarios", e)
                callback(emptyList(), e.message ?: "Error al obtener usuarios desde Firestore")
            }
    }

    fun buscarPorEmail(email: String, callback: (com.example.yeliscake.model.UsuarioEntity?) -> Unit) {
        getDb().collection(COLLECTION_USUARIOS)
            .whereEqualTo("email", email)
            .limit(1)
            .get()
            .addOnSuccessListener { result ->
                if (!result.isEmpty) {
                    val doc = result.documents[0]
                    val fechaAny = doc.get("fechaRegistro")
                    val fechaLong = when (fechaAny) {
                        is Long -> fechaAny
                        is Double -> fechaAny.toLong()
                        is Int -> fechaAny.toLong()
                        is Number -> fechaAny.toLong()
                        is Timestamp -> fechaAny.toDate().time
                        else -> 0L
                    }

                    val latAny = doc.get("latitud")
                    val lngAny = doc.get("longitud")
                    val lat = when (latAny) {
                        is Number -> latAny.toDouble()
                        is String -> latAny.toDoubleOrNull()
                        else -> null
                    }
                    val lng = when (lngAny) {
                        is Number -> lngAny.toDouble()
                        is String -> lngAny.toDoubleOrNull()
                        else -> null
                    }

                    val usuario = com.example.yeliscake.model.UsuarioEntity(
                        id = 0,
                        uid = doc.getString("uid") ?: doc.id,
                        nombre = doc.getString("nombre") ?: "",
                        fechaNacimiento = doc.getString("fechaNacimiento") ?: "",
                        direccion = doc.getString("direccion") ?: "",
                        email = doc.getString("email") ?: "",
                        password = "",
                        fechaRegistro = fechaLong,
                        latitud = lat,
                        longitud = lng
                    )
                    callback(usuario)
                } else {
                    callback(null)
                }
            }
            .addOnFailureListener { e ->
                Log.e("FirebaseService", "Error al buscar usuario", e)
                callback(null)
            }
    }

    /**
     * Migración: añade campo 'uid' = documentId a documentos que no lo tengan.
     * callback: (updatedCount, errorMessage?)
     */
    fun migrateAddUidField(callback: (Int, String?) -> Unit) {
        val db = getDb()
        db.collection(COLLECTION_USUARIOS)
            .get()
            .addOnSuccessListener { snapshot ->
                var updated = 0
                val batch = db.batch()
                for (doc in snapshot.documents) {
                    val hasUid = doc.getString("uid")
                    if (hasUid.isNullOrEmpty()) {
                        val ref = db.collection(COLLECTION_USUARIOS).document(doc.id)
                        batch.update(ref, mapOf("uid" to doc.id))
                        updated++
                    }
                }
                if (updated == 0) {
                    Log.d("FirebaseService", "migrateAddUidField: no documents to update")
                    callback(0, null)
                    return@addOnSuccessListener
                }
                batch.commit()
                    .addOnSuccessListener {
                        Log.d("FirebaseService", "migrateAddUidField: updated=$updated")
                        callback(updated, null)
                    }
                    .addOnFailureListener { e ->
                        Log.e("FirebaseService", "migrateAddUidField: error", e)
                        callback(0, e.message ?: "Error committing batch")
                    }
            }
            .addOnFailureListener { e ->
                Log.e("FirebaseService", "migrateAddUidField: error fetching docs", e)
                callback(0, e.message ?: "Error fetching documents")
            }
    }

    /**
     * Para el usuario actualmente autenticado, busca documentos cuya propiedad 'email' coincida
     * con su email y mueve esos documentos a un nuevo documento con id = currentUser.uid (set + delete).
     * Esto ayuda a recuperar datos antiguos tras reinstalaciones donde el documento original no estaba bajo el UID.
     * callback: (movedCount, errorMessage?)
     */
    fun migrateLinkDocsToUidForCurrentUser(callback: (Int, String?) -> Unit) {
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val current = auth.currentUser
        if (current == null) {
            Log.e("FirebaseService", "migrateLinkDocs: no authenticated user")
            callback(0, "No hay usuario autenticado")
            return
        }
        val userEmail = current.email
        val userUid = current.uid
        if (userEmail.isNullOrEmpty()) {
            callback(0, "Usuario autenticado no tiene email")
            return
        }

        val db = getDb()
        db.collection(COLLECTION_USUARIOS)
            .whereEqualTo("email", userEmail)
            .get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.isEmpty) {
                    Log.d("FirebaseService", "migrateLinkDocs: no docs match email=$userEmail")
                    callback(0, null)
                    return@addOnSuccessListener
                }

                val batch = db.batch()
                var moved = 0
                val targetRef = db.collection(COLLECTION_USUARIOS).document(userUid)

                // Strategy: if there's exactly one doc with this email and its id != userUid, copy its data to targetRef and delete old doc
                // If multiple docs, we will merge by taking the first as source (could be refined)
                val sourceDoc = snapshot.documents[0]
                if (sourceDoc.id == userUid) {
                    Log.d("FirebaseService", "migrateLinkDocs: source already has uid as id ($userUid)")
                    // Ensure the uid field exists
                    batch.update(sourceDoc.reference, mapOf("uid" to userUid))
                    moved = 1
                } else {
                    val data = sourceDoc.data ?: emptyMap<String, Any?>()
                    val newData = HashMap(data)
                    newData["uid"] = userUid
                    // write to target id (overwrite or create)
                    batch.set(targetRef, newData)
                    // delete source
                    batch.delete(sourceDoc.reference)
                    moved = 1
                }

                batch.commit()
                    .addOnSuccessListener {
                        Log.d("FirebaseService", "migrateLinkDocs: moved=$moved for email=$userEmail to uid=$userUid")
                        callback(moved, null)
                    }
                    .addOnFailureListener { e ->
                        Log.e("FirebaseService", "migrateLinkDocs: error committing batch", e)
                        callback(0, e.message ?: "Error committing batch")
                    }
            }
            .addOnFailureListener { e ->
                Log.e("FirebaseService", "migrateLinkDocs: error fetching docs by email", e)
                callback(0, e.message ?: "Error fetching documents")
            }
    }
}