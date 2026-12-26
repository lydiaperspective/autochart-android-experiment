package dev.lydia.autochart

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.*
import java.io.ByteArrayInputStream
import java.io.File

private const val HOST = "appassets.androidplatform.net"
private const val HOME = "https://$HOST/index.html"

// Only packaged scripts can access the bridge. Model requests resolve
// to verified local files. The WebView itself never connects to the internet.
@SuppressLint("SetJavaScriptEnabled")
fun engine(context: Context, song: File, models: Models, receive: (String) -> Unit, crashed: () -> Unit): WebView {
    val assets = context.assets
    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        addJavascriptInterface(object {
            @JavascriptInterface fun post(value: String) { receive(value) }
        }, "Tablet")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                crashed()
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val uri = request.url
                fun missing(code: Int = 404) = WebResourceResponse("text/plain","UTF-8",code,
                    "Unavailable",emptyMap(),ByteArrayInputStream(byteArrayOf()))
                if (uri.scheme != "https" || uri.host != HOST || request.method !in listOf("GET","HEAD")) return missing()
                val path = uri.path?.removePrefix("/") ?: return missing()
                return try {
                    when {
                        path == "song" -> WebResourceResponse("audio/mpeg",null,song.inputStream())
                        path.startsWith("models/") -> {
                            val file = models.local(path.removePrefix("models/")) ?: return missing()
                            WebResourceResponse("application/octet-stream",null,200,"OK",
                                mapOf("Cache-Control" to "no-store","Content-Length" to file.length().toString()),
                                file.inputStream())
                        }
                        path.matches(Regex("[a-zA-Z0-9.-]+")) -> {
                            val mime = when(path.substringAfterLast('.')) {
                                "html" -> "text/html"
                                "mjs" -> "text/javascript"
                                "wasm" -> "application/wasm"
                                else -> "text/plain"
                            }
                            WebResourceResponse(mime,null,200,"OK",mapOf(
                                "Content-Security-Policy" to "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self' blob:; object-src 'none'; frame-src 'none'",
                                "Cache-Control" to "no-store"
                            ),assets.open("engine/$path"))
                        }
                        else -> missing()
                    }
                } catch (_: Exception) { missing(502) }
            }
        }
        loadUrl(HOME)
    }
}
