package uk.jj.oneemulator.emu

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One game on two (up to four) phones over Wi-Fi or a hotspot. The game runs on one of them, which sends its picture and
 * sound; the others send their buttons back, so they need no copy of the game. Nothing leaves the network the phones share,
 * nothing listens until the player asks for it, and a code shown on the first phone lets the others in.
 *
 * Each message is a letter, its length and its contents.
 */
object Party {
    const val TYPE = "_oneemulator._tcp"; const val PORT = 47711; const val VERSION = 1
    /** Machines with their picture drawn a dot at a time, small enough to send whole, and sockets for more than one player. */
    private val systems = setOf("nes", "snes", "sg", "sms", "md", "mcd", "s32x", "pce", "arcade", "a26", "a78", "c64", "amiga", "zx")
    fun offered(sys: GameSystem) = sys.id in systems && sys.maxPlayers > 1

    fun phoneName(c: Context): String = (runCatching { Settings.Global.getString(c.contentResolver, "device_name") }.getOrNull() ?: Build.MODEL ?: "").replace(Regex("\\p{Cntrl}"), "").trim().take(40).ifEmpty { "Android" }

    /** This phone's address on the network it shares, for typing in when it can't be found by itself. */
    fun address(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }.sortedBy { n -> listOf("wlan", "ap", "swlan", "softap", "eth").indexOfFirst { n.name.startsWith(it) }.let { if (it < 0) 9 else it } }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    internal fun DataOutputStream.message(kind: Char, body: ByteArray) { writeByte(kind.code); writeInt(body.size); write(body); flush() }
    internal fun DataInputStream.message(most: Int): Pair<Char, ByteArray> { val k = readUnsignedByte().toChar(); val n = readInt(); if (n < 0 || n > most) throw EOFException("too long"); val b = ByteArray(n); readFully(b); return k to b }
    internal fun json(vararg a: Pair<String, Any>) = JSONObject().apply { a.forEach { put(it.first, it.second) } }.toString().toByteArray()
    internal fun tuned(s: Socket) = s.apply { tcpNoDelay = true; sendBufferSize = 256 * 1024; trafficClass = 0x10 }

    /** What a phone that lets others in says about its game. */
    class Welcome(val system: String, val title: String, val fps: Float, val host: String, val player: Int)
    /** Why it said no: "code", "full", "version", or "gone" when it couldn't be reached. */
    class Refused(val why: String) : Exception(why)

    /** Knocks: asks about the game ([join] false), or takes a place in it. The socket comes back open only when joining. */
    internal fun knock(host: String, port: Int, code: String, name: String, join: Boolean): Pair<Socket, Welcome> {
        val s = Socket()
        try {
            s.connect(InetSocketAddress(host, port), 5000); tuned(s); s.soTimeout = 8000
            DataOutputStream(s.getOutputStream()).message(if (join) 'J' else 'I', json("v" to VERSION, "code" to code, "name" to name))
            val (k, b) = DataInputStream(s.getInputStream()).message(4096)
            if (k != 'W') throw Refused(String(b))
            val j = JSONObject(String(b)); return s to Welcome(j.getString("system"), j.getString("title"), j.getDouble("fps").toFloat(), j.getString("host"), j.getInt("player"))
        } catch (e: Refused) { s.close(); throw e } catch (e: Exception) { s.close(); throw Refused("gone") }
    }
    fun ask(host: String, port: Int, code: String, name: String): Welcome = knock(host, port, code, name, false).let { it.first.close(); it.second }
}

/** The phone the game is on. */
class PartyHost(private val c: Context, private val game: Game, private val fps: Float, private val limit: () -> Int, private val taken: () -> Set<Int>,
    /** A guest's buttons and sticks: the player, the buttons, four axes. Null buttons when it's gone. */
    private val pads: (Int, Int?, IntArray) -> Unit, private val changed: (joined: String?, left: String?) -> Unit) {
    /** What has to be typed on the other phone. */
    @Volatile var code = fresh(); private set
    val name = Party.phoneName(c)
    var port = 0; private set
    private var server: ServerSocket? = null; private val open = AtomicBoolean(true); private var wrong = 0; @Volatile private var paused = false
    private val guests = CopyOnWriteArrayList<Guest>()
    /** Who's here: the player number and the phone's name. */
    val people: List<Pair<Int, String>> get() = guests.map { it.player + 1 to it.name }.sortedBy { it.first }
    private fun fresh() = "%04d".format(java.util.Locale.ROOT, SecureRandom().nextInt(10000))

    /** Starts listening. False when the phone won't let it. */
    fun start(): Boolean {
        val s = runCatching { ServerSocket(Party.PORT) }.recoverCatching { ServerSocket(0) }.getOrNull() ?: return false
        server = s; port = s.localPort; tell()
        Thread({ while (open.get()) { val x = try { s.accept() } catch (_: Exception) { break }; Thread({ greet(x) }, "guest").start() } }, "party").start()
        Thread(::send, "party-send").apply { priority = Thread.MAX_PRIORITY - 2 }.start()
        return true
    }

    // ------------------------------------------------------------------ being found
    private var nsd: NsdManager? = null; private var listener: NsdManager.RegistrationListener? = null
    private fun tell() = runCatching {
        nsd = c.getSystemService(NsdManager::class.java); val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) { Log.w("Party", "not announced: $e"); listener = null }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }
        nsd?.registerService(NsdServiceInfo().apply { serviceName = name; serviceType = Party.TYPE; port = this@PartyHost.port }, NsdManager.PROTOCOL_DNS_SD, l); listener = l
    }

    // ------------------------------------------------------------------ letting people in
    private inner class Guest(val socket: Socket, val player: Int, val name: String) {
        private val waiting = java.util.ArrayDeque<Pair<Char, ByteArray>>(); private var pictures = 0; private var whole = true
        /** Queues something to send. A phone that falls behind skips pictures and starts again from a whole one. */
        fun put(k: Char, b: ByteArray) = synchronized(waiting) {
            if (k == 'V') {
                if (whole && b[5].toInt() == 0) return
                if (pictures > 8) { waiting.removeAll { it.first == 'V' }; pictures = 0; whole = true; Native.castWhole(); return }
                whole = false; pictures++
            }
            if (k == 'A' && waiting.size > 120) return
            waiting.add(k to b); (waiting as Object).notifyAll()
        }
        fun write() {
            val o = DataOutputStream(java.io.BufferedOutputStream(socket.getOutputStream(), 64 * 1024))
            with(Party) { while (open.get()) { val (k, b) = synchronized(waiting) { while (waiting.isEmpty()) (waiting as Object).wait(); waiting.poll()!!.also { if (it.first == 'V') pictures-- } }; o.message(k, b); if (k == 'E') return } }
        }
    }

    private fun greet(s: Socket) {
        var g: Guest? = null
        try {
            Party.tuned(s); s.soTimeout = 8000; val i = DataInputStream(BufferedInputStream(s.getInputStream())); val o = DataOutputStream(s.getOutputStream())
            with(Party) {
                val (k, b) = i.message(2048); val j = JSONObject(String(b)); fun no(why: String) { o.message('N', why.toByteArray()) }
                if (j.optInt("v") != Party.VERSION) return no("version")
                if (j.optString("code") != code) { synchronized(this@PartyHost) { if (++wrong >= 6) { wrong = 0; code = fresh(); changed(null, null) } }; Thread.sleep(400); return no("code") }
                fun welcome(p: Int) = json("v" to Party.VERSION, "system" to game.system, "title" to game.title, "fps" to fps.toDouble(), "host" to name, "player" to p)
                if (k == 'I') { o.message('W', welcome(0)); return }
                if (k != 'J') return
                g = synchronized(guests) {
                    val p = (1 until limit()).firstOrNull { n -> n !in taken() && guests.none { it.player == n } } ?: return no("full")
                    Guest(s, p, j.optString("name").replace(Regex("\\p{Cntrl}"), "").trim().take(40).ifEmpty { "Android" }).also { guests += it }
                }
                val me = g!!
                o.message('W', welcome(me.player + 1)); Native.castOn(true); Native.castWhole(); if (paused) me.put('S', byteArrayOf(1))
                changed(me.name, null)
                Thread({ runCatching { me.write() }; runCatching { s.close() } }, "guest-send").apply { priority = Thread.MAX_PRIORITY - 2 }.start()
                s.soTimeout = 6000
                while (open.get()) {
                    val (what, d) = i.message(64)
                    if (what == 'P' && d.size == 12) { val x = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN); val m = x.int; pads(me.player, m and 0xFFFF, IntArray(4) { x.short.toInt() }) }
                    if (what == 'B') break
                }
            }
        } catch (e: Exception) { if (g != null) Log.i("Party", "guest: ${e.message}") }
        finally {
            runCatching { s.close() }
            g?.let { x -> x.put('E', ByteArray(0)); guests -= x; pads(x.player, null, IntArray(4)); if (guests.isEmpty()) Native.castOn(false); if (open.get()) changed(null, x.name) }
        }
    }

    private fun send() {
        while (open.get()) {
            if (guests.isEmpty()) { Thread.sleep(60); continue }
            var any = false
            Native.takeCastSound()?.takeIf { it.isNotEmpty() }?.let { b -> any = true; guests.forEach { it.put('A', b) } }
            Native.takeCast()?.let { b -> any = true; guests.forEach { it.put('V', b) } }
            if (!any) Thread.sleep(2)
        }
    }

    /** The game's waiting (the menu's up), or going again. */
    fun pause(on: Boolean) { if (paused == on) return; paused = on; guests.forEach { it.put('S', byteArrayOf(if (on) 1 else 0)) } }

    fun stop() {
        guests.forEach { it.put('E', ByteArray(0)) }
        listener?.let { l -> runCatching { nsd?.unregisterService(l) } }; listener = null
        Thread { Thread.sleep(150); open.set(false); runCatching { server?.close() }; guests.forEach { runCatching { it.socket.close() } }; guests.clear(); Native.castOn(false) }.start()
    }
}

/** A phone that has joined a game on another. */
class PartyGuest(private val host: String, private val port: Int, private val code: String, private val name: String, private val told: (Told) -> Unit) {
    sealed interface Told { data class In(val w: Party.Welcome) : Told; data class Paused(val on: Boolean) : Told; data class Gone(val why: String) : Told }
    private var socket: Socket? = null; private val open = AtomicBoolean(true)
    private val lock = Object(); private var mask = 0; private val axes = IntArray(4); private var news = true

    fun start() = Thread(::run, "party-guest").apply { priority = Thread.MAX_PRIORITY - 2 }.start()
    private fun run() {
        val (s, w) = try { Party.knock(host, port, code, name, true) } catch (e: Party.Refused) { told(Told.Gone(e.why)); return }
        socket = s; if (!open.get()) { s.close(); return }
        s.soTimeout = 0; told(Told.In(w)); Thread({ talk(s) }, "party-pads").start()
        try {
            val i = DataInputStream(BufferedInputStream(s.getInputStream(), 256 * 1024))
            with(Party) { while (open.get()) { val (k, b) = i.message(4 shl 20); when (k) {
                'V' -> if (!Native.guestPicture(b)) throw EOFException("picture")
                'A' -> Native.guestSound(b)
                'S' -> told(Told.Paused(b.firstOrNull() == 1.toByte()))
                'E' -> { if (open.getAndSet(false)) told(Told.Gone("over")); return }
            } } }
        } catch (_: Exception) { if (open.getAndSet(false)) told(Told.Gone("lost")) } finally { runCatching { s.close() }; synchronized(lock) { lock.notifyAll() } }
    }
    /** Sends the buttons whenever they change, and once a second to say we're still here. */
    private fun talk(s: Socket) = runCatching {
        val o = DataOutputStream(s.getOutputStream()); val b = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        while (open.get()) {
            synchronized(lock) { if (!news) lock.wait(1000); news = false; b.clear(); b.putInt(mask); axes.forEach { b.putShort(it.toShort()) } }
            with(Party) { o.message('P', b.array()) }
        }
        with(Party) { o.message('B', ByteArray(0)) }
    }
    fun buttons(m: Int) = synchronized(lock) { if (m != mask) { mask = m; news = true; lock.notifyAll() } }
    fun axis(a: Int, v: Int) = synchronized(lock) { if (axes[a] != v) { axes[a] = v; news = true; lock.notifyAll() } }
    fun stop() { if (open.getAndSet(false)) { synchronized(lock) { lock.notifyAll() }; Thread { Thread.sleep(120); runCatching { socket?.close() } }.start() } }
}

/** Phones nearby that are letting others in. */
class PartyFinder(c: Context) {
    data class Found(val name: String, val host: String, val port: Int)
    val found = MutableStateFlow<List<Found>>(emptyList())
    private val nsd = c.getSystemService(NsdManager::class.java); private var listening: NsdManager.DiscoveryListener? = null
    private val queue = java.util.ArrayDeque<NsdServiceInfo>(); private var busy = false

    fun start() {
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { Log.w("Party", "can't look: $e") }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) { synchronized(queue) { queue.add(i) }; next() }
            override fun onServiceLost(i: NsdServiceInfo) { found.value = found.value.filter { it.name != i.serviceName } }
        }
        listening = l; runCatching { nsd.discoverServices(Party.TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { listening = null }
    }
    /** Android looks up one address at a time. */
    @Suppress("DEPRECATION")
    private fun next() {
        val i = synchronized(queue) { if (busy) return; queue.poll()?.also { busy = true } } ?: return
        fun over() { synchronized(queue) { busy = false }; next() }
        runCatching { nsd.resolveService(i, object : NsdManager.ResolveListener {
            override fun onResolveFailed(x: NsdServiceInfo, e: Int) = over()
            override fun onServiceResolved(x: NsdServiceInfo) { val a: InetAddress? = x.host; if (a != null) { val f = Found(x.serviceName, a.hostAddress ?: "", x.port); found.value = found.value.filter { it.name != f.name } + f }; over() }
        }) }.onFailure { over() }
    }
    fun stop() { listening?.let { l -> runCatching { nsd.stopServiceDiscovery(l) } }; listening = null }
}
