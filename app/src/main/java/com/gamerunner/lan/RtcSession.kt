package com.gamerunner.lan

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Base64

/** Validated, private, single-guest signaling code. Contains SDP/ICE secrets; never log it. */
object RtcSignal {
    const val MAX_CODE = 34000
    const val DEFAULT_STUN = "stun:stun.l.google.com:19302"
    private val hex64 = Regex("[a-f0-9]{64}")
    private val hex32 = Regex("[a-f0-9]{32}")
    private val b64 = Regex("[A-Za-z0-9_-]+")
    fun validate(raw: String, game: String, offer: Boolean): String {
        val code = raw.trim()
        require(code.length <= MAX_CODE) { "Code is too long." }
        val fields = code.split(':')
        require(fields.size == 4 &&
            fields[0] == (if (offer) "UGR10O" else "UGR10A")) { "Paste a complete WebRTC ${if (offer) "offer" else "answer"}." }
        require(hex64.matches(fields[1]) && fields[1] == game) { "Game or enabled content packs do not match." }
        require(hex32.matches(fields[2]) && b64.matches(fields[3])) { "Invalid WebRTC code." }
        val bytes = Base64.getUrlDecoder().decode(fields[3])
        require(bytes.size in 1..24576) { "Invalid SDP size." }
        val sdp = bytes.toString(Charsets.UTF_8)
        require(sdp.startsWith("v=0\r\n") && sdp.lineSequence().count { it.startsWith("m=") } == 1 &&
            Regex("(?m)^m=application [0-9]+ UDP/DTLS/SCTP webrtc-datachannel\\r?$").containsMatchIn(sdp) &&
            Regex("(?m)^a=fingerprint:sha-256 (?:[a-fA-F0-9]{2}:){31}[a-fA-F0-9]{2}\\r?$").containsMatchIn(sdp) &&
            sdp.lineSequence().any { it.startsWith("a=ice-ufrag:") } &&
            sdp.lineSequence().any { it.startsWith("a=ice-pwd:") } &&
            sdp.lineSequence().any { it.startsWith("a=candidate:") }) { "Invalid data-only WebRTC description." }
        return code
    }
    // ICE server addresses are supplied by the user; do not accept embedded credentials.
    private val ice = Regex("(stun|stuns|turn|turns):([a-zA-Z0-9.-]{1,253}|\\[[0-9a-fA-F:]{2,45}\\])(?::([0-9]{1,5}))?(?:\\?transport=(udp|tcp))?")
    fun config(stun: String, turn: String, username: String, password: String): JSONArray {
        val result = JSONArray()
        fun check(raw: String, isTurn: Boolean): String {
            val s = raw.trim()
            val match = ice.matchEntire(s) ?: error("Invalid ICE server URL.")
            val scheme = match.groupValues[1]
            require(if (isTurn) scheme.startsWith("turn") else scheme.startsWith("stun")) { "Wrong ICE server scheme." }
            val port = match.groupValues[3]
            require(port.isEmpty() || port.toInt() in 1..65535) { "Invalid ICE port." }
            require(isTurn || match.groupValues[4].isEmpty()) { "STUN URL cannot include transport." }
            return s
        }
        if (stun.isNotBlank()) result.put(JSONObject().put("urls", check(stun,false)))
        if (turn.isNotBlank()) {
            require(username.isNotEmpty() && password.isNotEmpty() && username.length <= 256 && password.length <= 256) {
                "TURN needs a username and password (max 256 characters)."
            }
            result.put(JSONObject().put("urls",check(turn,true)).put("username",username).put("credential",password))
        }
        return result
    }
}

/**
 * Dedicated local, trusted WebView owns WebRTC. Imported game JS never receives
 * signaling codes or ICE credentials. All public methods run on the UI thread.
 */
class RtcSession(
    private val activity: Activity,
    private val container: FrameLayout,
    private val hosting: Boolean,
    private val fingerprint: String,
    private val listener: LanSession.Listener,
    private val changed: (RtcSession) -> Unit
) : RoomSession {
    companion object {
        private const val ORIGIN = "https://ugr-rtc.invalid"
        private const val ENTRY = "$ORIGIN/index.html"
        private const val SCRIPT = "$ORIGIN/transport.js"
    }
    private val handler = Handler(Looper.getMainLooper())
    private var view: WebView? = null
    private var proxy: JavaScriptReplyProxy? = null
    private var init: JSONObject? = null
    private var closed = false
    private var connected = false
    private var count = 0
    private var self = ""
    var stage = "starting"
        private set
    var signal = ""
        private set
    var detail = ""
        private set
    private val startupTimeout = Runnable {
        if (proxy == null && !closed) fail("WebRTC engine did not start. Update Android System WebView.")
    }
    override fun isHost() = hosting
    override fun getPlayers() = count
    override fun isClosed() = closed
    override fun getInvitation(): String? = null
    private fun update() { changed(this) }

    fun start(iceServers: JSONArray, offer: String? = null) {
        check(view == null && !closed)
        require(fingerprint.matches(Regex("[a-f0-9]{64}")))
        require(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) { "Unsupported WebView." }
        init = JSONObject().put("op","init").put("host",hosting).put("game",fingerprint)
            .put("iceServers",iceServers).put("code",offer ?: "")
        val w = WebView(activity)
        view = w
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
            // Ordinary web requests are intercepted below; ICE uses its own transport.
            blockNetworkLoads = false
        }
        w.alpha=0f
        w.isFocusable=false
        w.isClickable=false
        w.importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val uri = request.url.toString()
                val name = when {
                    request.method != "GET" -> null
                    uri == ENTRY -> "index.html"
                    uri == SCRIPT -> "transport.js"
                    else -> null
                }
                if (name == null) return WebResourceResponse("text/plain","UTF-8",403,"Blocked",
                    mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(ByteArray(0)))
                val headers = mapOf("Cache-Control" to "no-store",
                    "Content-Security-Policy" to "default-src 'none'; script-src 'self'; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-src 'none'",
                    "X-Content-Type-Options" to "nosniff")
                return WebResourceResponse(if(name=="index.html") "text/html" else "application/javascript",
                    "UTF-8",200,"OK",headers,activity.assets.open("rtc/$name"))
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.toString() != ENTRY
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (url != ENTRY) { view.stopLoading(); fail("Unexpected WebRTC page navigation.") }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                fail("WebRTC renderer stopped. Reopen the room.")
                return true
            }
        }
        WebViewCompat.addWebMessageListener(w,"UgrRtcNative",setOf(ORIGIN),
            WebViewCompat.WebMessageListener { _,message,origin,main,reply ->
                if (!closed && main && origin.scheme=="https" && origin.host=="ugr-rtc.invalid" &&
                    (origin.port==-1 || origin.port==443)) {
                    val raw=runCatching { message.data }.getOrNull() ?: return@WebMessageListener
                    if (raw.length > 100000) return@WebMessageListener
                    val data=runCatching { JSONObject(raw) }.getOrNull() ?: return@WebMessageListener
                    when(data.optString("type")) {
                        "ready" -> if(proxy==null) {
                            proxy=reply
                            handler.removeCallbacks(startupTimeout)
                            init?.let { command(it) }
                            init=null
                        }
                        "state" -> {
                            val status=data.optString("state")
                            if(status !in setOf("connected","reconnecting","disconnected")) return@WebMessageListener
                            self=data.optString("self")
                            count=data.optInt("players").coerceIn(0,8)
                            connected=status=="connected"
                            listener.state(status,self,hosting,count)
                        }
                        "progress" -> {
                            stage=data.optString("stage")
                            signal=data.optString("code").take(RtcSignal.MAX_CODE)
                            detail=data.optString("detail").take(200)
                            update()
                        }
                        "message" -> {
                            val sender=data.optString("sender")
                            val payload=data.optString("payload")
                            if ((sender=="host"||sender.matches(Regex("[a-f0-9]{32}"))) &&
                                payload.toByteArray(Charsets.UTF_8).size<=LanSession.MAX_MESSAGE)
                                listener.message(sender,payload)
                        }
                        "error" -> {
                            detail=data.optString("message").take(200)
                            listener.error(detail)
                            update()
                        }
                        "ended" -> handler.post { close() }
                    }
                }
            })
        container.addView(w,0,FrameLayout.LayoutParams(1,1))
        handler.postDelayed(startupTimeout,15000)
        w.loadUrl(ENTRY)
    }
    private fun command(value: JSONObject) {
        if (!closed) runCatching { proxy?.postMessage(value.toString()) }
    }
    fun offer() { if(!closed && hosting && stage=="idle" && count < 8) command(JSONObject().put("op","offer")) }
    fun accept(code: String) {
        require(hosting && stage=="offer") { "No active offer." }
        val parsed=RtcSignal.validate(code,fingerprint,false)
        require(parsed.split(':')[2]==signal.split(':')[2]) { "This answer is for another invitation." }
        command(JSONObject().put("op","accept").put("code",parsed))
    }
    fun cancelOffer() { if(hosting) command(JSONObject().put("op","cancel")) }
    override fun send(payload: String) {
        if(!connected || closed || payload.toByteArray(Charsets.UTF_8).size>LanSession.MAX_MESSAGE) return
        val data=runCatching { org.json.JSONTokener(payload).nextValue() }.getOrNull()
        if(data is JSONObject || data is JSONArray) command(JSONObject().put("op","send").put("data",data))
    }
    private fun fail(description: String) {
        if(closed)return
        detail=description
        listener.error(description)
        handler.post { close() }
    }
    override fun close() {
        if(closed)return
        // Give the trusted page a chance to send leave/close before destruction.
        command(JSONObject().put("op","close"))
        closed=true
        handler.removeCallbacks(startupTimeout)
        init=null
        proxy=null
        val w=view
        view=null
        count=0
        connected=false
        signal=""
        stage="closed"
        listener.state("disconnected","",hosting,0)
        update()
        if(w!=null) {
            (w.parent as? ViewGroup)?.removeView(w)
            handler.postDelayed({ runCatching { w.destroy() } }, 200)
        }
    }
}
