package com.example.mobileapp.api

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL

object PhotoUploader {

    /** Адрес эндпоинта загрузки фото — держим рядом с SERVER_URL из SyncManager. */
    private const val SERVER_URL = "http://10.199.83.102:5000"

    /**
     * Загружает локальный файл на сервер (multipart/form-data).
     * Возвращает серверный URL фото или null, если загрузка не удалась.
     */
    fun upload(filePath: String): String? = try {
        val file = java.io.File(filePath)
        val boundary = "----HazardPhoto${System.currentTimeMillis()}"
        val crlf = "\r\n"

        val conn = URL("$SERVER_URL/photo/upload").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

        DataOutputStream(conn.outputStream).apply {
            writeBytes("--$boundary$crlf")
            writeBytes("Content-Disposition: form-data; name=\"photo\"; filename=\"${file.name}\"$crlf")
            writeBytes("Content-Type: image/jpeg$crlf$crlf")
            file.inputStream().use { it.copyTo(this) }
            writeBytes("$crlf--$boundary--$crlf")
            flush()
        }

        val code = conn.responseCode
        if (code in 200..299) {
            val body = conn.inputStream.bufferedReader().readText()
            JSONObject(body).optString("url").takeIf { it.isNotEmpty() }
        } else {
            Log.e("PhotoUploader", "Загрузка фото: HTTP $code")
            null
        }
    } catch (e: Exception) {
        Log.e("PhotoUploader", "Загрузка фото не удалась", e)
        null
    }
}
