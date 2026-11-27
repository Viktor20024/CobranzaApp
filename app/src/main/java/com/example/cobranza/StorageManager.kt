package com.example.cobranza

import android.content.ContentResolver
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.tasks.await
import java.util.UUID

class StorageManager {
    private val storage = FirebaseStorage.getInstance()
    private val storageRef = storage.reference

    suspend fun uploadPhoto(contentResolver: ContentResolver, uri: Uri, folder: String): String {
        return try {
            val fileName = "${UUID.randomUUID()}.jpg"
            val photoRef = storageRef.child("$folder/$fileName")
            
            val inputStream = contentResolver.openInputStream(uri)
            if (inputStream != null) {
                photoRef.putStream(inputStream).await()
                photoRef.downloadUrl.await().toString()
            } else ""
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }
}
