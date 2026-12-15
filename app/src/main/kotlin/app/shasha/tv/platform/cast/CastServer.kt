package app.shasha.tv.platform.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.provider.Settings
import android.util.Log
import app.shasha.core.cast.Pairing
import app.shasha.core.cast.PhoneForm
import app.shasha.core.cast.PhoneProtocol
import app.shasha.tv.BuildConfig
import app.shasha.tv.platform.LocaleController
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Shasha Connect server (docs/CASTING.md §1): Ktor CIO with WebSockets on the LAN, default port 8571 (the next
 * free one if taken), running while the app is visible. Serves the phone companion from `assets/web/`, pairs
 * phones (4-digit code or the QR secret → device token, kept hashed) and passes their messages to [PhoneLink].
 *
 * Nothing about requests is logged: bodies carry logins and links.
 */
@Singleton
class CastServer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val link: PhoneLink,
    private val devices: CastDevices,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pairing = Pairing()
    private val phones = AtomicInteger()
    private var server: EmbeddedServer<*, *>? = null
    private var port = 0
    private var starting: Job? = null
    private var pendingStop: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        pairing.onChange { scope.launch { publishPairing() } }
    }

    /** Called when the app becomes visible. Cancels a stop that is still in its grace period. */
    fun start() {
        pendingStop?.cancel()
        pendingStop = null
        if (server != null || starting?.isActive == true) return
        starting = scope.launch {
            val engine = bind() ?: return@launch
            server = engine
            watchNetwork()
            publishPairing()
        }
    }

    /**
     * Called when the app is no longer visible. Waits a few seconds first, so an activity recreated for a
     * language change (01-02, possibly picked on the phone) keeps the phone connected.
     */
    fun stop() {
        pendingStop?.cancel()
        pendingStop = scope.launch {
            delay(STOP_GRACE_MS)
            starting?.cancel()
            starting = null
            networkCallback?.let { runCatching { cm().unregisterNetworkCallback(it) } }
            networkCallback = null
            server?.stop(500, 1_000)
            server = null
            withContext(Dispatchers.Main) { link.setPairing(null); link.setPhones(0) }
        }
    }

    private fun bind(): EmbeddedServer<*, *>? {
        for (p in PORTS) {
            val engine = embeddedServer(CIO, port = p, host = "0.0.0.0") { module() }
            try {
                engine.start(wait = false)
                port = p
                return engine
            } catch (e: Exception) {
                runCatching { engine.stop(0, 0) }
                Log.w(TAG, "Port $p unavailable: ${e.javaClass.simpleName}")
            }
        }
        Log.w(TAG, "No free port for Shasha Connect")
        return null
    }

    private fun io.ktor.server.application.Application.module() {
        install(WebSockets) {
            pingPeriod = 15.seconds
            timeout = 30.seconds
            maxFrameSize = 64L * 1024
        }
        routing {
            get("/") { call.asset("index.html") }
            get("/pair") { call.asset("index.html") }
            get("/{file}") { call.asset(call.parameters["file"].orEmpty()) }

            get("/api/hello") {
                if (!call.hostOk()) return@get call.forbidden()
                val body = buildJsonObject {
                    put("tv", tvName())
                    put("lang", LocaleController.effective(context).substringBefore('-'))
                    pairing.codeFor(call.request.queryParameters["code"])?.let { put("code", it) }
                }
                call.json(body.toString())
            }

            post("/api/pair") {
                if (!call.hostOk()) return@post call.forbidden()
                val o = runCatching { PhoneProtocol.json.parseToJsonElement(call.receiveText().take(2048)).jsonObject }.getOrNull()
                fun str(k: String) = runCatching { o?.get(k)?.jsonPrimitive?.contentOrNull }.getOrNull()
                when (val r = pairing.pair(secret = str("secret"), code = str("code"))) {
                    is Pairing.Result.Paired -> {
                        devices.add(r.tokenHash, str("name").orEmpty().ifBlank { "Phone" })
                        call.json(buildJsonObject { put("token", r.token); put("tv", tvName()) }.toString())
                    }
                    Pairing.Result.WrongCode -> call.json("""{"error":"wrong"}""", HttpStatusCode.Forbidden)
                    Pairing.Result.NewCode -> call.json("""{"error":"newCode"}""", HttpStatusCode.Forbidden)
                }
            }

            webSocket("/ws") {
                if (!call.hostOk()) { close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "host")); return@webSocket }
                val hello = withTimeoutOrNull(10_000) { incoming.receive() } as? Frame.Text
                val token = hello?.let { PhoneProtocol.helloToken(it.readText()) }
                if (!Pairing.verify(token, devices.hashes())) {
                    send(Frame.Text("""{"type":"unpaired"}"""))
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unpaired"))
                    return@webSocket
                }
                val count = phones.incrementAndGet()
                withContext(Dispatchers.Main) { link.setPhones(count) }
                val sender = launch {
                    val name = tvName()
                    link.form.collect { f -> send(Frame.Text(PhoneProtocol.state(f?.copy(tvName = name) ?: remoteForm()))) }
                }
                try {
                    for (frame in incoming) {
                        if (frame !is Frame.Text) continue
                        val event = PhoneProtocol.parse(frame.readText()) ?: continue
                        withContext(Dispatchers.Main) { link.deliver(event) }
                    }
                } finally {
                    sender.cancel()
                    val left = phones.decrementAndGet()
                    withContext(Dispatchers.Main) { link.setPhones(left) }
                }
            }
        }
    }

    /** No form on screen: the phone shows its keyboard and arrows, in the TV's language. */
    private fun remoteForm(): PhoneForm {
        val lang = LocaleController.effective(context).substringBefore('-')
        return PhoneForm(screen = "remote", lang = lang, rtl = lang == "ar", tvName = tvName())
    }

    private suspend fun publishPairing() {
        val host = qrHost() ?: run { withContext(Dispatchers.Main) { link.setPairing(null) }; return }
        val offer = pairing.current()
        val info = PhoneLink.Pairing(Pairing.pairUrl(host, port, offer.secret), offer.code)
        withContext(Dispatchers.Main) { link.setPairing(info) }
    }

    /** The address phones use: the TV's LAN IPv4, or in debug builds the relay address from the build. */
    private fun qrHost(): String? {
        if (BuildConfig.DEBUG && BuildConfig.CAST_HOST.isNotBlank()) return BuildConfig.CAST_HOST
        val cm = cm()
        val fromActive = cm.activeNetwork?.let(cm::getLinkProperties)?.linkAddresses
            ?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        val address: InetAddress? = fromActive ?: runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        }.getOrNull()
        return address?.hostAddress
    }

    private fun watchNetwork() {
        if (networkCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { scope.launch { publishPairing() } }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { scope.launch { publishPairing() } }
            override fun onLost(network: Network) { scope.launch { publishPairing() } }
        }
        runCatching { cm().registerDefaultNetworkCallback(cb) }.onSuccess { networkCallback = cb }
    }

    private fun cm() = context.getSystemService(ConnectivityManager::class.java)

    private fun tvName(): String =
        (if (Build.VERSION.SDK_INT >= 25) Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) else null)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL

    private val assetCache = HashMap<String, ByteArray>()

    private suspend fun ApplicationCall.asset(name: String) {
        if (!hostOk()) return forbidden()
        val type = ASSETS[name] ?: return respondText("", status = HttpStatusCode.NotFound)
        val bytes = synchronized(assetCache) {
            assetCache.getOrPut(name) { context.assets.open("web/$name").use { it.readBytes() } }
        }
        response.header("Cache-Control", "no-cache")
        response.header("X-Content-Type-Options", "nosniff")
        response.header("Referrer-Policy", "no-referrer")
        respondBytes(bytes, type)
    }

    private suspend fun ApplicationCall.json(text: String, status: HttpStatusCode = HttpStatusCode.OK) {
        response.header("Cache-Control", "no-store")
        respondText(text, ContentType.Application.Json, status)
    }

    private suspend fun ApplicationCall.forbidden() = respondText("", status = HttpStatusCode.Forbidden)

    /**
     * Only requests addressed to an IP literal (or localhost) are served: a web page on a domain that is made to
     * resolve to this TV (DNS rebinding) gets nothing.
     */
    private fun ApplicationCall.hostOk(): Boolean {
        val host = request.headers["Host"] ?: return false
        val name = if (host.startsWith("[")) host.substringAfter('[').substringBefore(']') else host.substringBeforeLast(':')
        return name == "localhost" || IPV4.matches(name) || (host.startsWith("[") && name.all { it.isLetterOrDigit() || it == ':' || it == '.' || it == '%' })
    }

    private companion object {
        const val TAG = "CastServer"
        const val STOP_GRACE_MS = 8_000L
        val PORTS = (8571..8590).toList()
        val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        val ASSETS = mapOf(
            "index.html" to ContentType.Text.Html.withParameter("charset", "utf-8"),
            "app.css" to ContentType.Text.CSS.withParameter("charset", "utf-8"),
            "app.js" to ContentType.Application.JavaScript.withParameter("charset", "utf-8"),
            "icon.svg" to ContentType.Image.SVG,
        )
    }
}
