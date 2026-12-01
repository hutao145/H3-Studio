package com.h3.studio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String) : Exception(message)

class Api(private val base: () -> String) {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    companion object {
        fun normalizeAddress(value: String): String {
            val address = value.trim().trimEnd('/')
            require(address.isNotEmpty()) { "请输入电脑的 ComfyUI 地址" }
            val candidate = if ("://" in address) address else "http://$address"
            val parsed = candidate.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("地址格式不正确，例如 192.168.1.10:8188")
            val authority = candidate.substringAfter("://").substringBefore('/')
            val portSpecified = Regex(":\\d+$").containsMatchIn(authority)
            val pagePath = parsed.encodedPath.trimEnd('/')
            val phonePage = pagePath == "/h3-phone" || pagePath == "/h3-phone/index.html" ||
                Regex("/extensions/ComfyUI-ximiao-H3-Toolbox(?:-main)?/phone(?:/index\\.html)?").matches(pagePath)
            return parsed.newBuilder().apply {
                if (!portSpecified && parsed.scheme == "http" && parsed.encodedPath == "/") port(8188)
                if (phonePage || pagePath == "/index.html") encodedPath("/")
                query(null)
                fragment(null)
            }.build().toString().trimEnd('/')
        }
    }

    fun url(path: String) = base().trimEnd('/') + path

    fun query(path: String, vararg params: Pair<String, Any?>): String =
        url(path) + if (params.isEmpty()) "" else "?" + params.joinToString("&") { (key, value) ->
            key + "=" + URLEncoder.encode(value?.toString() ?: "", "UTF-8").replace("+", "%20")
        }

    fun view(filename: String, subfolder: String, type: String) =
        query("/view", "filename" to filename, "subfolder" to subfolder, "type" to type)

    fun thumb(card: JSONObject) = query(
        "/amiaomiao_h3/lvm/image_thumbnail",
        "filename" to card.optString("filename"),
        "subfolder" to card.optString("subfolder"),
        "type" to card.optString("type", "input"),
    )

    fun absolute(path: String) = if (path.startsWith("http")) path else url(path)

    private suspend fun call(request: Request): JSONObject = withContext(Dispatchers.IO) {
        val origin = request.url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
        client.newCall(request.newBuilder().header("Origin", origin).build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = if (text.isBlank() && response.isSuccessful) JSONObject() else runCatching { JSONObject(text) }.getOrNull()
            if (!response.isSuccessful || json == null) {
                val error = json?.opt("error")
                val message = when (error) {
                    is String -> error
                    is JSONObject -> error.optString("message")
                    else -> json?.optJSONObject("node_errors")?.toString()
                }
                val nodes = json?.optJSONObject("node_errors")
                val details = nodes?.keys()?.asSequence()?.map { nodeId ->
                    val node = nodes.getJSONObject(nodeId)
                    val errors = node.cards("errors").joinToString("；") { entry ->
                        listOf(entry.optString("message"), entry.optString("details")).filter { it.isNotBlank() }.joinToString("：")
                    }
                    "节点 $nodeId · ${node.optString("class_type")}：$errors"
                }?.toList().orEmpty()
                val summary = message?.takeIf { it.isNotBlank() } ?: "请求失败（${response.code}）"
                throw ApiException((listOf(summary) + details).joinToString("\n"))
            }
            json
        }
    }

    suspend fun get(path: String, vararg params: Pair<String, Any?>) =
        call(Request.Builder().url(query(path, *params)).build())

    suspend fun post(path: String, body: JSONObject) = call(
        Request.Builder().url(url(path))
            .post(body.toString().toRequestBody("application/json".toMediaType())).build(),
    )

    suspend fun upload(path: String, fields: Map<String, String>, fileField: String, name: String, file: RequestBody): JSONObject {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            fields.forEach { (key, value) -> addFormDataPart(key, value) }
            addFormDataPart(fileField, name, file)
        }.build()
        return call(Request.Builder().url(url(path)).post(body).build())
    }

    fun socket(clientId: String, listener: WebSocketListener): WebSocket {
        val ws = url("/ws").toHttpUrl().newBuilder().addQueryParameter("clientId", clientId).build()
        val origin = ws.newBuilder().encodedPath("/").query(null).build().toString().trimEnd('/')
        return client.newWebSocket(Request.Builder().url(ws).header("Origin", origin).build(), listener)
    }
}
