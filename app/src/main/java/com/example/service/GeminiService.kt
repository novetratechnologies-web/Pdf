package com.example.service

import android.graphics.Bitmap
import android.util.Base64
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

sealed class AiOperationResult {
    data class Success(val text: String) : AiOperationResult()
    data class Error(val message: String) : AiOperationResult()
}

object GeminiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        val byteArray = stream.toByteArray()
        return Base64.encodeToString(byteArray, Base64.NO_WRAP)
    }

    private fun getConfiguredApiKey(): String? {
        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (_: Exception) {
            ""
        }
        return if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") null else apiKey
    }

    /**
     * Performs AI-assisted OCR on a real captured/selected bitmap.
     */
    suspend fun performOcrOnBitmap(bitmap: Bitmap): AiOperationResult = withContext(Dispatchers.IO) {
        val apiKey = getConfiguredApiKey()
            ?: return@withContext AiOperationResult.Error(
                "Gemini API key is not configured. Add GEMINI_API_KEY in AI Studio Secrets to enable AI OCR text extraction, or save your scanned image directly as a PDF."
            )

        try {
            val base64Image = bitmapToBase64(bitmap)

            val textPart = JSONObject().put(
                "text",
                "Extract all text accurately from this scanned document. Preserve headings, line breaks, numbers, and bullet points. Return only the extracted text."
            )
            val inlineData = JSONObject().put("mimeType", "image/jpeg").put("data", base64Image)
            val imagePart = JSONObject().put("inlineData", inlineData)

            val partsArray = JSONArray().put(textPart).put(imagePart)
            val contentObj = JSONObject().put("parts", partsArray)
            val contentsArray = JSONArray().put(contentObj)
            val requestObj = JSONObject().put("contents", contentsArray)

            val requestBody = requestObj.toString().toRequestBody("application/json".toMediaType())
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val request = Request.Builder().url(url).post(requestBody).build()

            client.newCall(request).execute().use { response ->
                val responseString = response.body?.string().orEmpty()
                if (response.isSuccessful && responseString.isNotBlank()) {
                    val text = extractTextFromGeminiJson(responseString)
                    if (!text.isNullOrBlank()) {
                        return@withContext AiOperationResult.Success(text)
                    }
                    return@withContext AiOperationResult.Error("No text could be detected in this image.")
                }
                return@withContext AiOperationResult.Error("OCR request failed (HTTP ${response.code}). Check your network connection or API key.")
            }
        } catch (e: Exception) {
            AiOperationResult.Error("OCR request failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    /**
     * Summarizes a PDF page image + metadata using Gemini Vision/Text.
     */
    suspend fun summarizePdfPage(
        pdfTitle: String,
        pdfMetadata: String,
        pageBitmap: Bitmap?
    ): AiOperationResult = withContext(Dispatchers.IO) {
        val apiKey = getConfiguredApiKey()
            ?: return@withContext AiOperationResult.Error(
                "Gemini API key is not configured. Add GEMINI_API_KEY in AI Studio Secrets to generate AI document summaries."
            )

        try {
            val promptText = "Analyze the provided PDF page image and metadata for '$pdfTitle' and provide a concise, accurate summary with key takeaways based ONLY on what is visible in the document:\n\n$pdfMetadata"
            val partsArray = JSONArray().put(JSONObject().put("text", promptText))
            if (pageBitmap != null) {
                val base64Image = bitmapToBase64(pageBitmap)
                partsArray.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", base64Image)
                    )
                )
            }

            val contentObj = JSONObject().put("parts", partsArray)
            val contentsArray = JSONArray().put(contentObj)
            val requestObj = JSONObject().put("contents", contentsArray)
            val requestBody = requestObj.toString().toRequestBody("application/json".toMediaType())

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val request = Request.Builder().url(url).post(requestBody).build()

            client.newCall(request).execute().use { response ->
                val responseString = response.body?.string().orEmpty()
                if (response.isSuccessful && responseString.isNotBlank()) {
                    val text = extractTextFromGeminiJson(responseString)
                    if (!text.isNullOrBlank()) {
                        return@withContext AiOperationResult.Success(text)
                    }
                    return@withContext AiOperationResult.Error("Gemini returned an empty summary.")
                }
                return@withContext AiOperationResult.Error("Summary request failed (HTTP ${response.code}).")
            }
        } catch (e: Exception) {
            AiOperationResult.Error("Summary request failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    private fun extractTextFromGeminiJson(responseString: String): String? {
        val jsonRes = JSONObject(responseString)
        val candidates = jsonRes.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
        val parts = content.optJSONArray("parts") ?: return null
        if (parts.length() == 0) return null
        return parts.getJSONObject(0).optString("text")
    }
}
