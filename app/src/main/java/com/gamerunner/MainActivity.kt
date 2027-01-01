package com.gamerunner

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import com.gamerunner.ui.LauncherUi as U
import com.gamerunner.ui.LauncherIcon
import com.gamerunner.ui.LanRoomPanel
import com.gamerunner.sdk.NativeGameSdk
import com.google.zxing.integration.android.IntentIntegrator
import android.content.Intent
import android.view.Gravity
import android.os.Handler
import android.os.Looper
import com.gamerunner.lan.RoomDiscovery
import java.util.ArrayDeque
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.graphics.Color
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gamerunner.ui.GameSafeArea
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.gamerunner.runtime.GameRuntime
import com.gamerunner.lan.LanSession
import com.gamerunner.lan.AndroidLanIdentity
import com.gamerunner.lan.RoomInvite
import com.gamerunner.lan.RoomSession
import com.gamerunner.lan.RemoteInvite
import com.gamerunner.lan.RemoteSession
import com.gamerunner.lan.RtcSession
import com.gamerunner.lan.RtcSignal
import com.gamerunner.runtime.InternetAccess
import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.atomic.AtomicLong

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var runtime: GameRuntime
    private lateinit var layout: LinearLayout
    private lateinit var gameFrame: FrameLayout
    private var rtcPanelActive = false
    private var lan: RoomSession? = null
    private var reply: JavaScriptReplyProxy? = null
    private var lanAvailable = false
    private var lastState = JSONObject().put("type", "state").put("state", "disconnected")
        .put("self", "").put("host", false).put("players", 0)
    private val generation = AtomicLong()
    private var rateStart = 0L
    private var rateCount = 0
    private var rendererGone = false
    private lateinit var toolbar: LinearLayout
    private lateinit var showToolbar: TextView
    private lateinit var fpsLabel: TextView
    private var fullscreen = false
    private var lastWindowInsets: WindowInsetsCompat? = null
    private var fpsEnabled = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private var discovery: RoomDiscovery? = null
    private var lanPanel: LanRoomPanel? = null
    private var lanStatus: TextView? = null
    private var lanContinue: TextView? = null
    private var lanProblem: String? = null
    private var onlineQrPending = false
    private var scanIp = ""
    private var scanPort: Int? = null
    private var fileService: com.gamerunner.sdk.RunnerFiles? = null
    private var sdk: NativeGameSdk? = null
    private var foreground = false
    private val diagnostics = ArrayDeque<String>()
    private var pendingSave: String? = null
    private val backgroundRoomTimeout = Runnable { closeLan() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Target SDK 36 uses edge-to-edge. Own the insets explicitly on every Android version.
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        scanIp = savedInstanceState?.getString("scanIp").orEmpty()
        scanPort = savedInstanceState?.getInt("scanPort", -1)?.takeIf { it in 1..65535 }
        try {
            runtime = GameRuntime(this, intent.getStringExtra(GameRuntime.EXTRA_GAME_ID),
                intent.getStringExtra(GameRuntime.EXTRA_BUILTIN))
            requestedOrientation = when (runtime.game?.orientation) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val uiPrefs = getSharedPreferences("launcher_ui", MODE_PRIVATE)
            if (uiPrefs.getBoolean("awake", true))
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            webView = WebView(this)
            configureWebView()
            layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
            toolbar = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(U.bg)
                setPadding(U.dp(this@MainActivity,8), U.dp(this@MainActivity,6), U.dp(this@MainActivity,8), U.dp(this@MainActivity,6))
            }
            fun gap() { toolbar.addView(View(this), LinearLayout.LayoutParams(U.dp(this,6),1)) }
            toolbar.addView(U.control(this,"Menu") { gameMenu() },LinearLayout.LayoutParams(U.dp(this,64),U.dp(this,44)))
            gap()
            val title = U.text(this, runtime.game?.name ?: "Built-in test", 15f,U.ink,true).apply {
                maxLines=1; ellipsize=TextUtils.TruncateAt.END
            }
            toolbar.addView(title,LinearLayout.LayoutParams(0,-2,1f))
            gap()
            if (runtime.game?.multiplayer == true) {
                toolbar.addView(U.control(this,"Rooms") { showLan() }, LinearLayout.LayoutParams(U.dp(this,66),U.dp(this,44)))
                gap()
            }
            toolbar.addView(U.control(this,"Exit") { finish() },LinearLayout.LayoutParams(U.dp(this,55),U.dp(this,44)))
            layout.addView(toolbar)
            val frame = FrameLayout(this)
            gameFrame = frame
            frame.addView(webView, FrameLayout.LayoutParams(-1, -1))
            showToolbar = U.control(this,"Menu") { gameMenu() }.apply {
                alpha = 0.92f; visibility = View.GONE
            }
            frame.addView(showToolbar, FrameLayout.LayoutParams(U.dp(this,68), U.dp(this,48), Gravity.TOP or Gravity.END).apply {
                topMargin=U.dp(this@MainActivity,8);rightMargin=U.dp(this@MainActivity,8)
            })
            fpsLabel = TextView(this).apply {
                text = "Frames: —"; setTextColor(Color.WHITE); textSize = 12f
                background=U.panel(this@MainActivity,0xcc0a0f19.toInt(),8)
                setPadding(U.dp(this@MainActivity,12),U.dp(this@MainActivity,7),U.dp(this@MainActivity,12),U.dp(this@MainActivity,7))
                visibility = View.GONE
            }
            frame.addView(fpsLabel, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                topMargin=U.dp(this@MainActivity,8);leftMargin=U.dp(this@MainActivity,8)
            })
            layout.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
            ViewCompat.setOnApplyWindowInsetsListener(layout) { _, insets ->
                lastWindowInsets = insets
                applyGameInsets(insets)
                // Root padding/overlay margins already account for the system UI and keyboard.
                WindowInsetsCompat.CONSUMED
            }
            setContentView(layout)
            setFullscreen(uiPrefs.getBoolean("fullscreen", false))
            webView.loadUrl(runtime.gameUrl)
            if (uiPrefs.getBoolean("fps", false)) toggleFps()
            val launchAction = intent.getStringExtra("lan_action")
            if (savedInstanceState == null && launchAction != null) webView.post {
                if (isFinishing || isDestroyed || rendererGone) return@post
                if (!lanAvailable) showLan()
                else when (launchAction) {
                    "host" -> confirmHost()
                    "online_host" -> onlineHostDialog()
                    "rtc_host" -> rtcSetup(true)
                    "rooms" -> showLan()
                    "find" -> findRooms()
                    "join" -> showJoinOptions()
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            Log.e("GameRunner", "Unable to launch game", e)
            Toast.makeText(this, "Unable to launch game: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    @Suppress("DEPRECATION")
    private fun configureWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            blockNetworkLoads = !runtime.internetEnabled
            setGeolocationEnabled(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        // Service worker requests have a separate interception path. Not supported yet.
        val workers = ServiceWorkerController.getInstance()
        workers.serviceWorkerWebSettings.apply {
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
        }
        workers.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse =
                GameRuntime.blocked()
        })
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val response = runtime.intercept(request.url, request.method, request.isForMainFrame)
                if (response != null && response.statusCode >= 400)
                    record("HTTP ${response.statusCode}: ${resourceLabel(request.url)}")
                return response
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val blocked = !runtime.allows(request.url)
                if (blocked) record("External navigation blocked: ${resourceLabel(request.url)}")
                return blocked
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (!runtime.allows(android.net.Uri.parse(url))) {
                    view.stopLoading()
                    record("Unexpected main-frame navigation blocked")
                    finish()
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                record("Resource error: ${resourceLabel(request.url)} — ${error.description}")
                if (request.isForMainFrame) {
                    Toast.makeText(this@MainActivity, "Game page failed to load: ${error.description}", Toast.LENGTH_LONG).show()
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                record("HTTP ${response.statusCode}: ${resourceLabel(request.url)}")
                if (request.isForMainFrame)
                    Toast.makeText(this@MainActivity, "Game page blocked or missing.", Toast.LENGTH_LONG).show()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                rendererGone = true
                (view.parent as? android.view.ViewGroup)?.removeView(view)
                view.destroy()
                Toast.makeText(this@MainActivity, "Game renderer stopped. Try reopening the game.", Toast.LENGTH_LONG).show()
                finish()
                return true
            }
        }
        fileService = runtime.game?.let { game ->
            com.gamerunner.sdk.RunnerFiles(this, game, { lan?.isClosed == false }) {
                if (!rendererGone) { reply=null; webView.reload() }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<android.net.Uri>>,
                params: WebChromeClient.FileChooserParams): Boolean =
                foreground && runtime.allows(android.net.Uri.parse(view.url ?: "")) &&
                    fileService?.choose(callback,params) == true
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                Log.d("GameRunner", "${message.message()} at line ${message.lineNumber()}")
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR ||
                    message.messageLevel() == ConsoleMessage.MessageLevel.WARNING) {
                    record("${message.messageLevel()}: ${message.message()} (line ${message.lineNumber()})")
                }
                return true
            }
            override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
        }
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        if (runtime.game?.multiplayer == true && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            lanAvailable = true
            WebViewCompat.addWebMessageListener(webView, "GameRunnerLan", setOf(runtime.origin),
                WebViewCompat.WebMessageListener { _, message, sourceOrigin, isMainFrame, replyProxy ->
                    if (isMainFrame && sourceOrigin.scheme == "https" && sourceOrigin.host == runtime.domain &&
                        (sourceOrigin.port == -1 || sourceOrigin.port == 443)) {
                        val raw = runCatching { message.data }.getOrNull() ?: return@WebMessageListener
                        if (raw.length > LanSession.MAX_MESSAGE + 256) return@WebMessageListener
                        val data = runCatching { JSONObject(raw) }.getOrNull() ?: return@WebMessageListener
                        when (data.optString("op")) {
                            "ready" -> { reply = replyProxy; deliver(lastState) }
                            "send" -> {
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - rateStart >= 1000L) { rateStart = now; rateCount = 0 }
                                if (++rateCount <= 120) {
                                    val payload = data.opt("data")?.toString() ?: return@WebMessageListener
                                    if (payload.toByteArray(Charsets.UTF_8).size <= LanSession.MAX_MESSAGE)
                                        lan?.send(payload)
                                }
                            }
                        }
                    }
                })
        }
        if (runtime.game != null && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            sdk = NativeGameSdk(this, webView, runtime, { lanAvailable }, { foreground }, requireNotNull(fileService)).also { it.install() }
        }
    }

    private fun deliver(data: JSONObject) {
        if (rendererGone) return
        runCatching { reply?.postMessage(data.toString()) }
    }

    private fun newSession(host: Boolean, online: Boolean = false, rtc: Boolean = false): RoomSession {
        closeLan()
        val token = generation.incrementAndGet()
        val listener = object : LanSession.Listener {
            private fun ui(action: () -> Unit) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && token == generation.get()) action()
                }
            }
            override fun state(state: String, self: String, host: Boolean, players: Int) = ui {
                lastState = JSONObject().put("type", "state").put("state", state)
                    .put("self", self).put("host", host).put("players", players)
                    .put("transport", if (rtc) "webrtc" else if (online) "online" else "lan")
                deliver(lastState)
                refreshLanStatus()
                if (state == "disconnected") discovery?.stopAdvertising()
                // Online host's QR becomes available after relay authentication.
                if (online && host && state == "connected" && lan?.invitation != null && onlineQrPending) {
                    onlineQrPending = false
                    if (lanPanel?.dialog?.isShowing == true) showLan()
                }
            }
            override fun message(sender: String, payload: String) = ui {
                val value = runCatching { JSONTokener(payload).nextValue() }.getOrElse { payload }
                deliver(JSONObject().put("type", "message").put("sender", sender).put("data", value))
            }
            override fun error(description: String) = ui {
                lanProblem = description
                refreshLanStatus()
                Toast.makeText(this@MainActivity, description, Toast.LENGTH_LONG).show()
                deliver(JSONObject().put("type", "error").put("message", description))
            }
        }
        val fingerprint = requireNotNull(fileService).fingerprint
        val session: RoomSession = if (rtc) RtcSession(this,gameFrame,host,fingerprint,listener) { current ->
            if (lan === current) syncFriend(current)
            if (lan === current && current.detail.isBlank()) lanProblem = null
            if (lan === current && rtcPanelActive && lanPanel?.dialog?.isShowing == true && !isFinishing && !isDestroyed)
                showRtc(current)
        } else if (online) RemoteSession(host, fingerprint, listener)
            else LanSession(host, fingerprint, listener)
        lan = session
        return session
    }

    private fun closeLan() {
        friendLink?.close();friendLink=null;friendName=""
        uiHandler.removeCallbacks(backgroundRoomTimeout)
        generation.incrementAndGet()
        discovery?.close()
        lanPanel?.dialog?.dismiss()
        lanPanel = null
        lanStatus = null
        lanContinue = null
        lanProblem = null
        onlineQrPending = false
        rtcPanelActive = false
        lan?.close()
        lan = null
        lastState = JSONObject().put("type", "state").put("state", "disconnected")
            .put("players", 0).put("host", false).put("self", "")
        deliver(lastState)
    }

    private fun openLanPanel(title: String, subtitle: String? = null): LanRoomPanel {
        rtcPanelActive = false
        lanPanel?.dialog?.dismiss()
        lanStatus = null
        lanContinue = null
        val panel = LanRoomPanel(this,title,subtitle)
        lanPanel = panel
        panel.dialog.setOnDismissListener {
            if (lanPanel === panel) { lanPanel = null; lanStatus = null; lanContinue = null }
        }
        return panel
    }

    private fun refreshLanStatus() {
        val session = lan ?: return
        val state = lastState.optString("state")
        val value = when {
            lanProblem != null && (session.isClosed || state == "disconnected") -> lanProblem!!
            session.isClosed -> "Room disconnected"
            state == "reconnecting" -> "Reconnecting…"
            state == "connected" -> "${session.players} connected"
            else -> if(session.isHost) "Starting room…" else "Connecting…"
        }
        lanContinue?.text = if (session.isClosed) "Back to multiplayer" else "Continue playing"
        lanStatus?.apply {
            text = value
            setTextColor(if (session.isClosed || lanProblem != null) U.danger else U.accent)
        }
    }

    private fun showLan() {
        if (fileService?.canJoin() == false) { Toast.makeText(this,"Wait for pack installation",Toast.LENGTH_SHORT).show(); return }
        if (!lanAvailable) {
            Toast.makeText(this, "This WebView does not support multiplayer.", Toast.LENGTH_LONG).show()
            return
        }
        val current = lan
        if (current is RtcSession && !current.isClosed()) { showRtc(current); return }
        if (current != null && !current.isClosed) {
            val invitation = current.invitation
            val online = current is RemoteSession
            val panel = openLanPanel(if (current.isHost) "Your room" else "Multiplayer",
                (runtime.game?.name ?: "") + (if (online) " · Online relay" else " · Local Wi-Fi"))
            lanStatus = panel.status("")
            refreshLanStatus()
            if (current.isHost && invitation != null) {
                runCatching { panel.qr(invitation) }.onFailure {
                    panel.text("QR unavailable. Copy or share the invitation.", color = U.danger)
                }
                panel.text(if (online) "Share this private invite with your friend on any network." else "Ask your friend to tap Join room → Scan QR.")
                panel.buttons("Copy invite", "Share invite", {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("Private game invitation", invitation)
                    clip.description.extras = PersistableBundle().apply {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(this, "Private invitation copied.", Toast.LENGTH_SHORT).show()
                }, {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, invitation)
                    }, "Share invitation"))
                })
            }
            lanContinue = U.control(this, "Continue playing", true) {
                if (current.isClosed) { closeLan(); showLan() } else panel.dialog.dismiss()
            }.also { panel.add(it) }
            refreshLanStatus()
            panel.button(if (current.isHost) "End room" else "Leave room") { closeLan(); showLan() }
            panel.show()
            return
        }
        val panel = openLanPanel("Multiplayer", runtime.game?.name)
        panel.action("Trusted friends","Pair once, then connect without exchanging offers.","lan"){friendsMenu()}
        panel.action("Host on Wi-Fi", "Create an encrypted local room.", "plus") { confirmHost() }
        panel.action("Host online (relay)", "Play across networks using your trusted relay.", "plus") { onlineHostDialog() }
        panel.action("Host peer-to-peer", "Connect phones directly with WebRTC; no UGR relay required.", "lan") { rtcSetup(true) }
        panel.action("Join room", "Scan the host QR or enter an invitation.", "qr") { showJoinOptions() }
        panel.action("Nearby rooms", "Find compatible rooms on this network.", "lan") { findRooms() }
        panel.show()
    }

    private fun confirmHost() { chooseHost() }

    private fun chooseHost() {
        val addresses = runCatching { LanSession.localAddresses() }.getOrDefault(emptyArray())
        if (addresses.isEmpty()) {
            val panel = openLanPanel("No local network")
            panel.text("Connect to Wi-Fi or a hotspot, then try again.")
            panel.button("Try again", true) { chooseHost() }
            panel.show(); return
        }
        if (addresses.size == 1) { startHosting(addresses[0]); return }
        val panel = openLanPanel("Choose network", "Select your Wi-Fi or hotspot address.")
        addresses.forEach { ip -> panel.action(ip, "Host on this network", "lan") { startHosting(ip) } }
        panel.show()
    }

    private fun startHosting(address: String) {
        val session = newSession(true) as LanSession
        showLan()
        Thread {
            try {
                session.startHost(address, AndroidLanIdentity.load())
                runOnUiThread {
                    if (lan === session && !isFinishing && !isDestroyed && !session.isClosed) {
                        runCatching {
                            roomDiscovery().advertise(session, requireNotNull(fileService).fingerprint, runtime.game!!.name) {
                                Toast.makeText(this, "Discovery unavailable. QR joining still works.", Toast.LENGTH_SHORT).show()
                            }
                        }
                        showLan()
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("UGR-LAN", "Host identity or room initialization failed", e)
                runOnUiThread {
                    if (lan === session && !isFinishing) {
                        closeLan()
                        val panel = openLanPanel("Could not host")
                        panel.text("Check the local network and try again.", color = U.danger)
                        panel.button("Retry",true) { chooseHost() }; panel.show()
                    }
                }
            }
        }.start()
    }

    private fun onlineHostDialog() {
        if (!lanAvailable || fileService?.canJoin() != true) {
            Toast.makeText(this,"Multiplayer unavailable or content is changing.",Toast.LENGTH_SHORT).show()
            return
        }
        val panel = openLanPanel("Host online", "Trusted TLS relay")
        panel.text("Run your relay first. Paste its private UGR9R setup code. Only the host needs this code. The relay operator can see game messages.")
        val input = inviteInput("UGR9R:…")
        panel.add(input,14)
        panel.button("Create online room",true) {
            val setup = runCatching { RemoteInvite.Setup.parse(input.text.toString()) }.getOrNull()
            if (setup == null) input.error = "Invalid relay setup code"
            else {
                val session = newSession(true, true) as RemoteSession
                onlineQrPending = true
                showLan()
                runCatching { session.startHost(setup) }.onFailure {
                    closeLan()
                    Toast.makeText(this,"Unable to start online room.",Toast.LENGTH_LONG).show()
                }
            }
        }
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private val friends by lazy { com.gamerunner.lan.Friends(applicationContext) }
    private var friendLink: com.gamerunner.lan.FriendLink? = null
    private var friendName=""
    private fun friendsMenu() {
        val panel=openLanPanel("Trusted friends",runtime.game?.name)
        panel.text("Both players open this game and tap the same friendship. This authorizes this game for one session. Google STUN and your friend may see your IP.")
        for(id in friends.names()) {
            panel.action(friends.name(id),if(friends.host(id)) "Connect as host" else "Connect as guest","lan") {
                AlertDialog.Builder(this).setTitle(friends.name(id))
                    .setMessage("Allow this game to connect via "+friends.endpoint(id)+" for this session? Only approve trusted games.")
                    .setPositiveButton("Connect"){_,_->connectFriend(id)}
                    .setNegativeButton("Cancel",null)
                    .setNeutralButton("Forget"){_,_->
                        AlertDialog.Builder(this).setMessage("Remove this pairing? A new token will be needed.")
                            .setPositiveButton("Remove"){_,_->friends.remove(id);friendsMenu()}
                            .setNegativeButton("Cancel",null).show()
                    }.show()
            }
        }
        panel.button("Create pairing",true){pairFriend(true)}
        panel.button("Import pairing"){pairFriend(false)}
        panel.show()
    }

    private fun pairFriend(owner:Boolean) {
        val panel=openLanPanel(if(owner)"Create pairing" else "Import pairing")
        val label=inviteInput("Friend's nickname",40).apply { minLines=1;maxLines=1 }
        val value=inviteInput(if(owner)"https://your-signaling-server" else "UGRF1:…")
        if(owner)value.setText(friends.lastUrl().ifBlank { getString(R.string.friend_service) })
        panel.add(label);panel.add(value)
        panel.text("Share only through a verified private chat. Anyone keeping this token can impersonate either device. Use a fresh token for each friend.")
        panel.button(if(owner)"Generate token" else "Review pairing",true){
            runCatching {
                val token=if(owner)friends.create(value.text.toString()) else value.text.toString().trim()
                val url=friends.inspect(token)
                val name=label.text.toString().trim()
                require(name.isNotBlank())
                val review=openLanPanel("Confirm pairing",name)
                review.text("Signaling service: "+url)
                review.text("Verify this pairing ID with your friend: "+java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).take(12).joinToString("") { "%02x".format(it) })
                review.button("Save friend",true){
                    runCatching { friends.save(name,token,owner) }.fold({
                        if(owner) {
                            val share=openLanPanel("Share once",name)
                            share.text("Send this token to the intended friend now. It cannot be displayed again after closing.")
                            share.buttons("Copy","Share",{shareRtcCode(token,false)},{shareRtcCode(token,true)})
                            share.button("Done",true){friendsMenu()}
                            share.show()
                            share.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        } else friendsMenu()
                    },{Toast.makeText(this,"Could not save. Check nickname, duplicate pairing or device Keystore.",Toast.LENGTH_LONG).show()})
                }
                review.button("Cancel"){friendsMenu()}
                review.show()
            }.onFailure { value.error="Enter a unique nickname and valid HTTPS origin or pairing token." }
        }
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun connectFriend(id:String) {
        if(fileService?.canJoin()!=true || !lanAvailable)return
        val host=friends.host(id)
        val game=requireNotNull(fileService).fingerprint
        val key=runCatching { friends.key(id) }.getOrNull()
        if(key==null){Toast.makeText(this,"Pairing key unavailable. Pair again.",Toast.LENGTH_LONG).show();return}
        val session=newSession(host,rtc=true) as RtcSession
        friendName=friends.name(id)
        val config=RtcSignal.config(RtcSignal.DEFAULT_STUN,"","","")
        fun stop() {
            if(lan===session) {
                closeLan()
                if(!isFinishing && !isDestroyed) {
                    Toast.makeText(this,"Friend connection failed. Check server, matching games and both phones. Manual WebRTC remains available.",Toast.LENGTH_LONG).show()
                    friendsMenu()
                }
            }
        }
        val link=com.gamerunner.lan.FriendLink(friends.endpoint(id),id,key,game,host,{ code ->
            if(lan===session && !session.isClosed())runCatching {
                if(host)session.accept(code) else session.start(config,code)
            }.onFailure { stop() }
        },{stop()})
        friendLink=link
        showRtc(session)
        link.start()
        if(host)runCatching { session.start(config) }.onFailure { stop() }
    }

    private fun syncFriend(session:RtcSession) {
        val link=friendLink ?: return
        when(session.stage) {
            "idle" -> if(session.getPlayers()==1 && session.detail.isBlank() && link.outbound.isEmpty())session.offer()
                else { link.close();friendLink=null }
            "offer","answer" -> link.outbound=session.signal
            "connected","closed" -> {link.close();friendLink=null}
        }
    }

    private fun rtcSetup(host: Boolean, offer: String? = null) {
        if (!lanAvailable || fileService?.canJoin() != true) {
            Toast.makeText(this,"Multiplayer unavailable or content is changing.",Toast.LENGTH_SHORT).show()
            return
        }
        val panel=openLanPanel(if(host) "Host peer-to-peer" else "Join peer-to-peer","WebRTC · no permanent UGR server")
        panel.text("Exchange private codes with friends through your messaging app. Connections use the listed ICE servers to discover a route. Your peers and ICE services may see your IP address. Some networks require TURN. Only connect with people you trust.")
        fun field(label: String, hint: String, initial: String = "", secret: Boolean = false): EditText {
            panel.text(label,13f,U.ink)
            val input=inviteInput(hint,256).apply {
                minLines=1; maxLines=1; setSingleLine(true); setText(initial)
                inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                    (if(secret) android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            }
            panel.add(input,10)
            return input
        }
        val stun=field("STUN server (optional)","stun:server:3478",RtcSignal.DEFAULT_STUN)
        val turn=field("TURN server (optional)","turn:server:3478")
        val user=field("TURN username","Username")
        val pass=field("TURN password","Password",secret=true)
        panel.text("Leave TURN blank to attempt a direct connection. For an offline local test, clear STUN too. Credentials stay on this device for the session.")
        panel.button(if(host) "Create peer-to-peer room" else "Generate answer",true) {
            val config=runCatching { RtcSignal.config(stun.text.toString(),turn.text.toString(),user.text.toString(),pass.text.toString()) }
            if(config.isFailure) {
                Toast.makeText(this,config.exceptionOrNull()?.message ?: "Invalid ICE settings.",Toast.LENGTH_LONG).show()
            } else {
                val session=newSession(host,rtc=true) as RtcSession
                showRtc(session)
                runCatching { session.start(config.getOrThrow(),offer) }.onFailure {
                    closeLan()
                    Toast.makeText(this,"Unable to start WebRTC. Update Android System WebView.",Toast.LENGTH_LONG).show()
                    showLan()
                }
            }
        }
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun shareRtcCode(code: String, share: Boolean) {
        if(share) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type="text/plain";putExtra(Intent.EXTRA_TEXT,code)
            },"Share private WebRTC code"))
        } else {
            val clipboard=getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip=ClipData.newPlainText("Private WebRTC pairing code",code)
            clip.description.extras=PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE",true) }
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this,"Private pairing code copied.",Toast.LENGTH_SHORT).show()
        }
    }

    private fun showRtc(session: RtcSession) {
        val panel=openLanPanel(if(session.isHost()) "Peer-to-peer room" else "Peer-to-peer join",
            runtime.game?.name)
        rtcPanelActive=true
        lanStatus=panel.status(if(session.isClosed()) "Room closed" else "${session.getPlayers()} connected")
        if(session.isClosed()) {
            panel.text(session.detail.ifBlank { "The connection ended. Pair again or use the online relay." })
            panel.button("Back to rooms",true) { closeLan();showLan() }
        } else {
            if(friendName.isNotBlank()) {
                panel.text(if(session.getPlayers()>=2) "Connected with $friendName" else if(friendLink!=null)
                    "Waiting for $friendName. Both players must tap Connect in the same game. Keep this screen open."
                    else "Pairing ended. Leave this room to reconnect.")
            } else when(session.stage) {
                "starting" -> panel.text("Starting trusted WebRTC engine…")
                "gathering" -> panel.text("Gathering connection candidates. This can take up to 20 seconds…")
                "offer" -> {
                    panel.text("1. Share this offer with one friend. They open the same game, join by pasting it and share their answer back.")
                    val code=session.signal
                    panel.buttons("Copy offer","Share offer",{shareRtcCode(code,false)},{shareRtcCode(code,true)})
                    panel.button("Paste friend's answer",true) { rtcAnswerDialog(session) }
                    panel.text("The offer expires in five minutes. Keep the game open and return within three minutes after sharing.")
                }
                "answer" -> {
                    panel.text("Share this answer back to the host. Ask them to paste it in their active room. Return to the game promptly and wait for connection.")
                    val code=session.signal
                    panel.buttons("Copy answer","Share answer",{shareRtcCode(code,false)},{shareRtcCode(code,true)})
                }
                "connecting" -> panel.text("Connecting directly using WebRTC… If it cannot connect, retry with TURN or the online relay.")
                "connected" -> panel.text("Connected to the host. Continue playing.", color=U.accent)
                "idle" -> if(session.isHost()) {
                    panel.text("Invite one friend at a time, up to seven guests. Each guest needs the exact same ZIP and active packs.")
                    if(session.getPlayers()<8) panel.button("Create invite for friend",true) { session.offer() }
                    else panel.text("Room is full.")
                }
            }
            if(session.detail.isNotBlank()) panel.text(session.detail,color=U.danger)
            if(friendName.isBlank() && session.isHost() && session.stage in setOf("gathering","offer","connecting"))
                panel.button("Cancel pending invite") { session.cancelOffer() }
            panel.button("Continue playing") { panel.dialog.dismiss() }
            panel.button(if(session.isHost()) "End room" else "Leave room") { closeLan();showLan() }
        }
        refreshLanStatus()
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun rtcAnswerDialog(session: RtcSession) {
        val panel=openLanPanel("Paste WebRTC answer","From the friend you invited")
        val input=inviteInput("UGR10A:…",RtcSignal.MAX_CODE)
        panel.add(input,14)
        panel.button("Connect friend",true) {
            runCatching { session.accept(input.text.toString()) }.fold({
                showRtc(session)
            },{ input.error=it.message ?: "Invalid answer." })
        }
        panel.button("Back") { showRtc(session) }
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun roomDiscovery(): RoomDiscovery = discovery ?: RoomDiscovery(this).also { discovery = it }

    private fun showJoinOptions(hostIp: String = "", hostPort: Int? = null) {
        val panel = openLanPanel("Join room", if (hostPort != null) "$hostIp:$hostPort" else runtime.game?.name)
        panel.action("Scan QR code", "Point the camera at your friend's room QR.", "qr") {
            scanInvite(hostIp,hostPort)
        }
        panel.action("Paste invitation", "Use a shared invitation instead.", "more") { joinDialog(hostIp,hostPort) }
        if (hostPort == null) panel.action("Nearby rooms", "Find a host on the same network.", "lan") { findRooms() }
        panel.show()
    }

    @Suppress("DEPRECATION")
    private fun scanInvite(hostIp: String = "", hostPort: Int? = null) {
        scanIp = hostIp; scanPort = hostPort
        // Plain Activity uses ZXing's supported legacy intent integration.
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)) {
            Toast.makeText(this,"No camera available. Paste an invitation.",Toast.LENGTH_SHORT).show()
            joinDialog(hostIp,hostPort); return
        }
        lanPanel?.dialog?.dismiss()
        runCatching<Unit> {
            val scanner = IntentIntegrator(this)
            scanner.setCaptureActivity(com.gamerunner.ui.RoomQrCaptureActivity::class.java)
            scanner.setDesiredBarcodeFormats(listOf("QR_CODE"))
            scanner.setPrompt("Scan your friend's room QR")
            scanner.setBeepEnabled(false)
            scanner.setBarcodeImageEnabled(false)
            scanner.setOrientationLocked(false)
            scanner.initiateScan()
        }.onFailure {
            Toast.makeText(this,"Scanner unavailable. Paste an invitation.",Toast.LENGTH_SHORT).show()
            joinDialog(hostIp,hostPort)
        }
    }

    private fun tryJoin(raw: String, hostIp: String, hostPort: Int?): String? {
        if (fileService?.canJoin() != true) return "Wait for content installation to finish."
        if (raw.trim().startsWith("UGR10O:")) {
            if(hostPort!=null) return "WebRTC invitation does not match a nearby LAN room."
            val offer=runCatching { RtcSignal.validate(raw,requireNotNull(fileService).fingerprint,true) }
            if(offer.isFailure) return offer.exceptionOrNull()?.message ?: "Invalid WebRTC offer."
            rtcSetup(false,offer.getOrThrow())
            return null
        }
        if (raw.trim().startsWith("UGR10A:")) return "This is an answer. The host must paste it in the active peer-to-peer room."
        if (raw.trim().startsWith("UGR9:")) {
            if (hostPort != null) return "Online invitation does not match a nearby LAN room."
            val invite = runCatching { RemoteInvite.parse(raw.trim()) }.getOrNull()
                ?: return "Invalid online invitation."
            // User explicitly approves the relay endpoint before any remote connection.
            AlertDialog.Builder(this).setTitle("Join online room?")
                .setMessage("Connect to ${invite.address}:${invite.port}? The relay operator may see game messages. Only join invitations from people you trust.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Join") { _,_ ->
                    val session = newSession(false, true) as RemoteSession
                    showLan()
                    session.join(invite)
                }.show()
            return null
        }
        val invite = runCatching { RoomInvite.parse(raw.trim()) }.getOrNull()
            ?: return "Invalid invitation. Scan a room QR or paste the complete invitation."
        if (hostPort != null && (invite.address != hostIp || invite.port != hostPort))
            return "Invitation does not match the selected nearby room."
        val session = newSession(false) as LanSession
        showLan()
        session.join(invite.toString())
        return null
    }

    private fun findRooms() {
        val roomScan = runCatching { roomDiscovery() }.getOrElse {
            showJoinOptions(); return
        }
        val scanning = openLanPanel("Nearby rooms", "Looking for compatible rooms…")
        scanning.add(ProgressBar(this).apply { isIndeterminate = true },16)
        scanning.button("Scan QR instead",true) { scanInvite() }
        scanning.dialog.setOnDismissListener {
            roomScan.stopScan()
            if (lanPanel === scanning) { lanPanel = null; lanStatus = null }
        }
        scanning.show()
        roomScan.scan(requireNotNull(fileService).fingerprint) { rooms ->
            if (isFinishing || isDestroyed || !scanning.dialog.isShowing || lanPanel !== scanning) return@scan
            val panel = openLanPanel("Nearby rooms", if (rooms.isEmpty()) "No compatible rooms found." else "Select a room to scan its invitation.")
            if (rooms.isEmpty()) {
                panel.text("Check that both devices are on the same Wi-Fi. You can still join by QR.")
                panel.button("Refresh",true) { findRooms() }
            } else rooms.forEach { room ->
                panel.action(room.name, "${room.address}:${room.port}", "lan") { showJoinOptions(room.address,room.port) }
            }
            panel.button("Scan QR") { scanInvite() }
            panel.button("Paste invitation") { joinDialog() }
            panel.show()
        }
    }

    private fun inviteInput(placeholder: String, limit: Int = 512) = EditText(this).apply {
            hint = placeholder
            setTextColor(U.ink); setHintTextColor(U.muted)
            background = U.panel(this@MainActivity,U.surfaceHigh,12,U.stroke)
            setPadding(U.dp(this@MainActivity,12),U.dp(this@MainActivity,12),U.dp(this@MainActivity,12),U.dp(this@MainActivity,12))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3; maxLines = 5
            filters = arrayOf(android.text.InputFilter.LengthFilter(limit))
    }

    private fun joinDialog(hostIp: String = "", hostPort: Int? = null) {
        val panel = openLanPanel("Paste invitation", if (hostPort != null) "$hostIp:$hostPort" else "LAN, relay or WebRTC offer")
        val input = inviteInput("UGR5:… / UGR9:… / UGR10O:…",RtcSignal.MAX_CODE)
        panel.add(input,14)
        panel.button("Join room",true) {
            val problem = tryJoin(input.text.toString(),hostIp,hostPort)
            if (problem != null) input.error = problem
        }
        panel.button("Scan QR instead") { scanInvite(hostIp,hostPort) }
        panel.show()
        panel.dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        toolbar.visibility = if (enabled) View.GONE else View.VISIBLE
        showToolbar.visibility = if (enabled) View.VISIBLE else View.GONE
        layout.setBackgroundColor(if (enabled) Color.BLACK else U.bg)
        lastWindowInsets?.let { applyGameInsets(it) }
        updateSystemUI()
    }

    private fun gameMenu() {
        val dialog = Dialog(this)
        val panel = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            background=U.panel(this@MainActivity,U.surface,24,U.stroke)
            setPadding(U.dp(this@MainActivity,20),U.dp(this@MainActivity,22),U.dp(this@MainActivity,20),U.dp(this@MainActivity,18))
        }
        fun add(view: View, bottom: Int=12) {
            panel.addView(view,LinearLayout.LayoutParams(-1,-2).apply {bottomMargin=U.dp(this@MainActivity,bottom)})
        }
        add(U.text(this,runtime.game?.name ?: "Game menu",24f,U.ink,true),5)
        add(U.text(this,"Gameplay controls",13f,U.muted),22)
        fun item(label:String, action:()->Unit) {
            add(U.control(this,label) { dialog.dismiss(); action() },8)
        }
        add(U.control(this,"Back to game",true) { dialog.dismiss() },12)
        if (runtime.game?.multiplayer == true) item("Multiplayer rooms") { showLan() }
        item(if (fullscreen) "Show toolbar" else "Fullscreen") { setFullscreen(!fullscreen) }
        item(if (fpsEnabled) "Hide frame rate" else "Show frame rate") { toggleFps() }
        item("Reload game") { if(!rendererGone){reply=null;webView.reload()} }
        runtime.game?.let { game ->
            item(if (runtime.internetEnabled) "Internet access: On" else "Internet access: Off") {
                InternetAccess.confirm(this, game) {
                    closeLan()
                    intent.removeExtra("lan_action")
                    // Recreate WebView to terminate old connections and reapply CSP.
                    recreate()
                }
            }
        }
        if (runtime.game != null) {
            if (runtime.game?.format=="ZIP") item("Mods & DLC") { fileService?.menu() }
            item("Export local save") { exportSave() }
            item("Import local save") { chooseSave() }
        }
        item("Game diagnostics") { showDiagnostics() }
        add(U.text(this,"Exit to library",15f,U.danger,true).apply {
            gravity=Gravity.CENTER;minHeight=U.dp(this@MainActivity,48)
            background=U.ripple(this@MainActivity,U.bg,12)
            isClickable=true;isFocusable=true;setOnClickListener{dialog.dismiss();finish()}
        },0)
        val scroll=ScrollView(this).apply {isFillViewport=false;addView(panel)}
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply {dimAmount=0.65f}
        }
        dialog.show()
        dialog.window?.setLayout(-1,-2)
    }

    private fun resourceLabel(uri: android.net.Uri): String {
        return if (uri.host == runtime.domain) uri.path.orEmpty().take(180)
        else (uri.host ?: uri.scheme ?: "external resource").take(120)
    }

    private fun record(message: String) {
        val line = message.replace(Regex("[\\p{Cntrl}]"), " ").take(300)
        synchronized(diagnostics) {
            if (diagnostics.contains(line)) return
            if (diagnostics.size >= 40) diagnostics.removeFirst()
            diagnostics.addLast(line)
        }
    }

    private fun showDiagnostics() {
        val lines = synchronized(diagnostics) { diagnostics.toList() }
        val panel = LanRoomPanel(this,"Game diagnostics",runtime.game?.name ?: "Built-in test")
        panel.text(if(lines.isEmpty()) "No recent warnings or errors." else "${lines.size} recent unique warnings or errors.")
        lines.forEach { panel.text(it, 13f, U.ink) }
        if (lines.isNotEmpty()) {
            panel.button("Copy diagnostics") {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Game diagnostics",lines.joinToString("\n")))
                Toast.makeText(this,"Diagnostics copied. Review before sharing.",Toast.LENGTH_SHORT).show()
            }
            panel.button("Clear") {
                synchronized(diagnostics) { diagnostics.clear() }
                panel.dialog.dismiss()
            }
        }
        panel.show()
    }

    // requestAnimationFrame callback frequency; not a GPU profiler.
    private val fpsTask = object : Runnable {
        override fun run() {
            if (!fpsEnabled || rendererGone || isFinishing || isDestroyed) return
            val script = """
                (() => {
                  if (!window.__ugrFrameStats || !window.__ugrFrameStats.active) {
                    const stat = {active:true, count:0, start:performance.now(), fps:0};
                    window.__ugrFrameStats=stat;
                    const tick = now => {
                      if (!stat.active) return;
                      stat.count++;
                      if(now-stat.start>=1000) {
                        stat.fps=Math.round(stat.count*1000/(now-stat.start));
                        stat.start=now; stat.count=0;
                      }
                      requestAnimationFrame(tick);
                    };
                    requestAnimationFrame(tick);
                  }
                  return window.__ugrFrameStats.fps || 0;
                })()
            """.trimIndent()
            webView.evaluateJavascript(script) { result ->
                if (fpsEnabled && !rendererGone) fpsLabel.text = "Frames/s: " + (result.toIntOrNull()?.takeIf { it > 0 }?.toString() ?: "—")
            }
            uiHandler.postDelayed(this, 1000)
        }
    }

    private fun toggleFps() {
        fpsEnabled = !fpsEnabled
        fpsLabel.visibility = if (fpsEnabled) View.VISIBLE else View.GONE
        uiHandler.removeCallbacks(fpsTask)
        if (fpsEnabled) uiHandler.post(fpsTask)
        else if (!rendererGone) webView.evaluateJavascript("if(window.__ugrFrameStats)window.__ugrFrameStats.active=false;", null)
    }

    private fun exportSave() {
        val game = runtime.game ?: return
        if (rendererGone) return
        webView.evaluateJavascript("""
            (() => JSON.stringify(Array.from({length:localStorage.length},(_,i)=>{
                const k=localStorage.key(i); return [k,localStorage.getItem(k)];
            })))()
        """.trimIndent()) { encoded ->
            try {
                val raw = JSONTokener(encoded).nextValue() as? String ?: error("Unable to read localStorage")
                val entries = org.json.JSONArray(raw)
                val backup = JSONObject().put("format", "ugr-localstorage-v1")
                    .put("id", game.id).put("fingerprint", game.fingerprint)
                    .put("name", game.name).put("entries", entries).toString()
                require(backup.toByteArray(Charsets.UTF_8).size <= 1024 * 1024) { "Save exceeds 1 MiB export limit" }
                pendingSave = backup
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "game-save.json")
                }, 2001)
            } catch (e: Exception) { Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show() }
        }
    }

    private fun chooseSave() {
        AlertDialog.Builder(this).setTitle("Restore local save?")
            .setMessage("This replaces only this game's localStorage. IndexedDB, cookies and other save types are not included.")
            .setPositiveButton("Choose backup") { _, _ ->
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, 2002)
            }.setNegativeButton("Cancel", null).show()
    }

    @Deprecated("Platform activity result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (fileService?.result(requestCode,resultCode==RESULT_OK,data)==true) return
        @Suppress("DEPRECATION")
        val scan = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (scan != null) {
            if (isFinishing || isDestroyed || !::runtime.isInitialized || !lanAvailable) return
            val ip = scanIp; val port = scanPort
            scanIp = ""; scanPort = null
            val contents = scan.contents
            if (contents == null) { showJoinOptions(ip,port); return }
            val failure = tryJoin(contents,ip,port)
            if (failure != null) {
                Toast.makeText(this,failure,Toast.LENGTH_LONG).show()
                showJoinOptions(ip,port)
            }
            return
        }

        if (requestCode == 2001) {
            val save = pendingSave; pendingSave = null
            val uri = data?.data
            if (resultCode != RESULT_OK || uri == null) return
            if (save == null) { Toast.makeText(this, "Backup expired. Try again.", Toast.LENGTH_LONG).show(); return }
            Thread {
                val result = runCatching {
                    (contentResolver.openOutputStream(uri) ?: error("Cannot open document")).use {
                        it.write(save.toByteArray(Charsets.UTF_8))
                    }
                }
                runOnUiThread { if (!isDestroyed) Toast.makeText(this,
                    if (result.isSuccess) "Local save exported" else "Export failed", Toast.LENGTH_LONG).show() }
            }.start()
        }
        if (requestCode == 2002 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val game = runtime.game ?: return
            Thread {
                val result = runCatching {
                    val bytes = (contentResolver.openInputStream(uri) ?: error("Cannot read document")).use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer); if (n < 0) break
                            require(output.size() + n <= 1024 * 1024) { "Save file exceeds 1 MiB" }
                            output.write(buffer, 0, n)
                        }
                        output.toByteArray()
                    }
                    val backup = JSONObject(bytes.toString(Charsets.UTF_8))
                    require(backup.optString("format") == "ugr-localstorage-v1") { "Unsupported backup format" }
                    require(backup.optString("id") == game.id ||
                        (game.fingerprint.isNotBlank() && backup.optString("fingerprint") == game.fingerprint)) {
                        "Backup is for a different game/package"
                    }
                    val entries = backup.getJSONArray("entries")
                    require(entries.length() <= 10000) { "Too many save entries" }
                    val keys = HashSet<String>()
                    for (i in 0 until entries.length()) {
                        val pair = entries.getJSONArray(i)
                        require(pair.length() == 2 && pair.get(0) is String && pair.get(1) is String &&
                            keys.add(pair.getString(0))) { "Invalid save entry" }
                    }
                    entries.toString()
                }
                runOnUiThread {
                    if (isDestroyed || isFinishing || rendererGone) return@runOnUiThread
                    result.fold({ entries ->
                        val literal = JSONObject.quote(entries)
                        val script = """
                            (() => {
                                const wanted=JSON.parse($literal);
                                const old=Array.from({length:localStorage.length},(_,i)=>{
                                    const k=localStorage.key(i); return [k,localStorage.getItem(k)];
                                });
                                try {
                                    localStorage.clear();
                                    for(const [k,v] of wanted) localStorage.setItem(k,v);
                                    return true;
                                } catch(e) {
                                    try {
                                      localStorage.clear();
                                      for(const [k,v] of old) localStorage.setItem(k,v);
                                    } catch(_) {}
                                    return false;
                                }
                            })()
                        """.trimIndent()
                        webView.evaluateJavascript(script) { ok ->
                            if (ok == "true") {
                                Toast.makeText(this, "Local save restored", Toast.LENGTH_LONG).show()
                                reply = null; webView.reload()
                            } else Toast.makeText(this, "Restore failed; attempted to recover previous save.", Toast.LENGTH_LONG).show()
                        }
                    }, { e -> Toast.makeText(this, "Restore rejected: ${e.message}", Toast.LENGTH_LONG).show() })
                }
            }.start()
        }
    }

    private fun applyGameInsets(insets: WindowInsetsCompat) {
        fun edges(i: Insets) = GameSafeArea.Edges(i.left, i.top, i.right, i.bottom)
        val systemBars = WindowInsetsCompat.Type.systemBars()
        val safe = GameSafeArea.calculate(
            fullscreen,
            edges(insets.getInsetsIgnoringVisibility(systemBars)),
            edges(insets.getInsets(systemBars)),
            edges(insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.displayCutout())),
            edges(insets.getInsets(WindowInsetsCompat.Type.captionBar())),
            edges(insets.getInsets(WindowInsetsCompat.Type.ime()))
        )
        val root = safe.root
        if (layout.paddingLeft != root.left || layout.paddingTop != root.top ||
            layout.paddingRight != root.right || layout.paddingBottom != root.bottom) {
            layout.setPadding(root.left, root.top, root.right, root.bottom)
        }
        // The game itself can fill the screen in immersive mode. Native controls
        // stay clear of a revealed status bar, call chip, cutout or side navigation bar.
        val gap = U.dp(this, 8)
        fun positionOverlay(view: View) {
            val lp = view.layoutParams as FrameLayout.LayoutParams
            val left = gap + safe.overlay.left
            val top = gap + safe.overlay.top
            val right = gap + safe.overlay.right
            if (lp.leftMargin != left || lp.topMargin != top || lp.rightMargin != right) {
                lp.leftMargin = left
                lp.topMargin = top
                lp.rightMargin = right
                view.layoutParams = lp
            }
        }
        positionOverlay(showToolbar)
        positionOverlay(fpsLabel)
    }

    private fun updateSystemUI() {
        if (!::layout.isInitialized) return
        layout.post {
            if (isFinishing || isDestroyed || !layout.isAttachedToWindow) return@post
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            if (fullscreen) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                // Toolbar mode uses ordinary visible bars; fullscreen remains opt-in.
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            ViewCompat.requestApplyInsets(layout)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus); if (hasFocus) updateSystemUI()
    }
    override fun onResume() {
        super.onResume()
        foreground = true
        uiHandler.removeCallbacks(backgroundRoomTimeout)
        if (::webView.isInitialized && !rendererGone) {
            updateSystemUI(); webView.onResume()
            if (fpsEnabled) { uiHandler.removeCallbacks(fpsTask); uiHandler.post(fpsTask) }
        }
    }
    override fun onPause() {
        foreground = false
        uiHandler.removeCallbacks(fpsTask)
        if (::webView.isInitialized && !rendererGone) webView.onPause()
        super.onPause()
    }
    override fun onStop() {
        // Allow a short trip to the share sheet or Wi-Fi settings. No background service.
        uiHandler.removeCallbacks(backgroundRoomTimeout)
        if (isFinishing || rendererGone) closeLan()
        else if (lan != null) uiHandler.postDelayed(backgroundRoomTimeout, if (lan is RtcSession) 180_000L else 60_000L)
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("scanIp", scanIp)
        outState.putInt("scanPort", scanPort ?: -1)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        fileService?.close()
        sdk?.close()
        sdk = null
        uiHandler.removeCallbacks(backgroundRoomTimeout)
        uiHandler.removeCallbacks(fpsTask)
        closeLan()
        if (::webView.isInitialized && !rendererGone) {
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.stopLoading(); webView.destroy()
        }
        reply = null
        super.onDestroy()
    }
}
