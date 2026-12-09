package com.mobilestudio.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

interface EditorEvents {
    fun onEditorReady()
    fun onDirtyChanged(id: String, dirty: Boolean)
    fun onCursorChanged(id: String, line: Int, column: Int, selected: Int)
    fun onSaveShortcut()
}

class EditorController(private val context: Context, private val events: EditorEvents) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ArrayList<String>()
    private var ready = false
    var webView: WebView? = null
        private set

    private inner class Bridge {
        @JavascriptInterface
        fun onReady() {
            mainHandler.post {
                ready = true
                pending.forEach { webView?.evaluateJavascript(it, null) }
                pending.clear()
                events.onEditorReady()
            }
        }

        @JavascriptInterface
        fun onDirty(id: String, dirty: Boolean) {
            mainHandler.post { events.onDirtyChanged(id, dirty) }
        }

        @JavascriptInterface
        fun onCursor(id: String, line: Int, column: Int, selected: Int) {
            mainHandler.post { events.onCursorChanged(id, line, column, selected) }
        }

        @JavascriptInterface
        fun onSaveShortcut() {
            mainHandler.post { events.onSaveShortcut() }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun obtainWebView(): WebView {
        webView?.let { return it }
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        val view = WebView(context)
        view.setBackgroundColor(Color.parseColor("#17191F"))
        view.settings.javaScriptEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.domStorageEnabled = false
        view.settings.setSupportZoom(false)
        view.settings.builtInZoomControls = false
        view.overScrollMode = WebView.OVER_SCROLL_NEVER
        view.isLongClickable = true
        view.addJavascriptInterface(Bridge(), "Android")
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                return loader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        view.loadUrl("https://appassets.androidplatform.net/assets/editor/index.html")
        webView = view
        return view
    }

    fun destroy() {
        webView?.apply {
            removeJavascriptInterface("Android")
            destroy()
        }
        webView = null
        ready = false
        pending.clear()
    }

    private fun js(script: String) {
        val view = webView
        if (ready && view != null) view.evaluateJavascript(script, null) else pending.add(script)
    }

    private fun q(value: String): String = JSONObject.quote(value)

    fun openDoc(id: String, text: String, language: String) = js("Studio.openDoc(${q(id)},${q(text)},${q(language)})")

    fun activate(id: String) = js("Studio.activate(${q(id)})")

    fun closeDoc(id: String) = js("Studio.closeDoc(${q(id)})")

    fun markSaved(id: String) = js("Studio.markSaved(${q(id)})")

    fun insert(text: String) = js("Studio.insert(${q(text)})")

    fun gotoLine(line: Int, column: Int) = js("Studio.gotoLine($line,$column)")

    fun command(name: String) = js("Studio.run(${q(name)})")

    fun setConfig(dark: Boolean, fontSize: Int, wordWrap: Boolean, tabSize: Int, palette: JSONObject?, snippets: JSONArray) {
        val config = JSONObject()
            .put("dark", dark)
            .put("fontSize", fontSize)
            .put("wordWrap", wordWrap)
            .put("tabSize", tabSize)
            .put("palette", palette ?: JSONObject.NULL)
            .put("snippets", snippets)
        js("Studio.setConfig(${q(config.toString())})")
    }

    fun getText(id: String, callback: (String?) -> Unit) {
        val view = webView
        if (view == null || !ready) {
            callback(null)
            return
        }
        view.evaluateJavascript("Studio.getText(${q(id)})") { raw ->
            if (raw == null || raw == "null") {
                callback(null)
            } else {
                callback(runCatching { JSONArray("[$raw]").getString(0) }.getOrNull())
            }
        }
    }
}
