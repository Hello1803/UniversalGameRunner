package com.gamerunner.sdk

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import com.gamerunner.runtime.GameRuntime
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Origin-bound request/reply bridge for imported games. Never exposes room credentials. */
class NativeGameSdk(
    private val activity: Activity,
    private val view: WebView,
    private val runtime: GameRuntime,
    private val lanEnabled: () -> Boolean,
    private val foreground: () -> Boolean,
    private val files: RunnerFiles
) {
    private val storage = SdkSaveStore(activity, requireNotNull(runtime.game).id)
    private val io = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(16))
    private var window = 0L
    private var requests = 0
    private var lastHaptic = 0L
    @Volatile private var closed = false

    fun install() {
        WebViewCompat.addWebMessageListener(view, "GameRunnerNative", setOf(runtime.origin),
            WebViewCompat.WebMessageListener { _, message, origin, mainFrame, proxy ->
                if (closed || !mainFrame || origin.scheme != "https" || origin.host != runtime.domain ||
                    (origin.port != -1 && origin.port != 443)) return@WebMessageListener
                val raw = runCatching { message.data }.getOrNull() ?: return@WebMessageListener
                if (raw.length > 180000 || raw.toByteArray(Charsets.UTF_8).size > 180000) return@WebMessageListener
                val req = runCatching { JSONObject(raw) }.getOrNull() ?: return@WebMessageListener
                if (req.optString("op")!="fileChunk" && raw.toByteArray(Charsets.UTF_8).size>32768) return@WebMessageListener
                val id = req.optString("id")
                if (!id.matches(Regex("[A-Za-z0-9_-]{1,48}"))) return@WebMessageListener
                val now = SystemClock.elapsedRealtime()
                if (now - window >= 1000) { window = now; requests = 0 }
                if (++requests > 40) {
                    respond(proxy, id, false, "Too many SDK requests"); return@WebMessageListener
                }
                when (req.optString("op")) {
                    "fileBegin","fileChunk","fileFinish","packList","packRead" -> {
                        if (!foreground() && req.optString("op").startsWith("file")) respond(proxy,id,false,"Resume the app first")
                        else files.request(req) { ok,result -> respond(proxy,id,ok,result) }
                    }
                    "capabilities" -> respond(proxy, id, true, capabilities())
                    "haptic" -> {
                        val type = req.optString("style", "tap")
                        val effect = when (type) {
                            "tap" -> HapticFeedbackConstants.VIRTUAL_KEY
                            "success" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
                            "error" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
                            else -> null
                        }
                        if (effect == null) respond(proxy, id, false, "Unknown haptic style")
                        else if (!foreground() || now - lastHaptic < 250L) respond(proxy, id, true, false)
                        else {
                            lastHaptic = now
                            respond(proxy, id, true, view.performHapticFeedback(effect))
                        }
                    }
                    "save", "load", "remove", "keys" -> {
                        try {
                            io.execute {
                                try {
                                    val key = req.optString("key")
                                    val result: Any = when (req.optString("op")) {
                                        "save" -> {
                                            require(req.has("value")) { "Missing save value" }
                                            storage.save(key, req.get("value"))
                                        }
                                        "load" -> storage.load(key)
                                        "remove" -> storage.remove(key)
                                        else -> storage.keys()
                                    }
                                    respond(proxy, id, true, result)
                                } catch (e: IllegalArgumentException) {
                                    respond(proxy, id, false, e.message ?: "Invalid save request")
                                } catch (_: Exception) {
                                    respond(proxy, id, false, "Save storage unavailable")
                                }
                            }
                        } catch (_: RejectedExecutionException) { respond(proxy, id, false, "Save queue is busy") }
                    }
                    else -> respond(proxy, id, false, "Unknown SDK operation")
                }
            })
    }

    private fun capabilities(): JSONObject {
        val cfg = activity.resources.configuration
        return JSONObject().put("apiVersion", 1).put("runnerVersion", "0.10.0")
            .put("internetAccess",runtime.internetEnabled).put("onlineMultiplayer",lanEnabled()).put("peerToPeer",lanEnabled()).put("fileExport",true).put("contentPacks",true)
            .put("platform", "android").put("androidApi", Build.VERSION.SDK_INT)
            .put("screenWidthDp", cfg.screenWidthDp).put("screenHeightDp", cfg.screenHeightDp)
            .put("lan", lanEnabled()).put("nativeSaves", true).put("haptics", true)
            .put("saveLimits", JSONObject().put("totalBytes", 65536).put("valueBytes", 16384).put("keys", 32))
    }

    private fun respond(proxy: JavaScriptReplyProxy, id: String, ok: Boolean, result: Any) {
        val envelope = JSONObject().put("id", id).put("ok", ok)
            .put(if (ok) "result" else "error", result)
        activity.runOnUiThread {
            if (!closed && !activity.isDestroyed && !activity.isFinishing)
                runCatching { proxy.postMessage(envelope.toString()) }
        }
    }
    fun close() {
        closed = true
        io.shutdown()
    }
}
