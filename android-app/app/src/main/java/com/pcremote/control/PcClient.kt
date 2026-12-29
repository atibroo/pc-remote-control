package com.pcremote.control

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.DataInputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

data class DiscoveredPc(
    val name: String,
    val ip: String,
    val port: Int
)

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data object Connecting : ConnectionState()
    data class Connected(val hostName: String, val ip: String) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

class PcClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val writeLock = Any()

    private var streamSocket: Socket? = null
    private var streamJob: Job? = null

    private var connectedIp: String = ""
    private var connectedPort: Int = 8765
    private var connectedPin: String = ""

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _screenFrame = MutableStateFlow<Bitmap?>(null)
    val screenFrame: StateFlow<Bitmap?> = _screenFrame.asStateFlow()

    private val _pcScreenSize = MutableStateFlow(1920 to 1080)
    val pcScreenSize: StateFlow<Pair<Int, Int>> = _pcScreenSize.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    fun connect(ip: String, port: Int, pin: String) {
        scope.launch {
            disconnectInternal()
            _state.value = ConnectionState.Connecting
            try {
                val cleanIp = ip.trim()
                val cleanPin = pin.trim()
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(cleanIp, port), 4000)
                s.soTimeout = 4000

                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))

                val authJson = JSONObject().apply {
                    put("type", "auth")
                    put("pin", cleanPin)
                }.toString()

                w.write(authJson)
                w.newLine()
                w.flush()

                val responseLine = r.readLine()
                    ?: throw IllegalStateException("لم يستجب الخادم على الكمبيوتر")
                val resp = JSONObject(responseLine)
                if (resp.optString("status") != "ok") {
                    val msg = resp.optString("message", "رمز PIN غير صحيح")
                    s.close()
                    _state.value = ConnectionState.Error(msg)
                    return@launch
                }

                s.soTimeout = 0
                socket = s
                writer = w
                connectedIp = cleanIp
                connectedPort = port
                connectedPin = cleanPin

                val sw = resp.optInt("screen_w", 1920)
                val sh = resp.optInt("screen_h", 1080)
                _pcScreenSize.value = sw to sh

                val hostName = resp.optString("hostname", cleanIp)
                _state.value = ConnectionState.Connected(hostName, cleanIp)

                while (s.isConnected && !s.isClosed) {
                    val line = r.readLine() ?: break
                    if (line.isEmpty()) continue
                }
                if (_state.value is ConnectionState.Connected) {
                    _state.value = ConnectionState.Disconnected
                }
            } catch (e: Exception) {
                disconnectInternal()
                _state.value = ConnectionState.Error(
                    e.localizedMessage ?: "تعذر الاتصال بالكمبيوتر"
                )
            }
        }
    }

    fun startScreenStream(quality: Int = 55, maxWidth: Int = 960, fps: Int = 15) {
        if (_state.value !is ConnectionState.Connected) return
        stopScreenStream()
        streamJob = scope.launch {
            _isStreaming.value = true
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(connectedIp, connectedPort + 2), 4000)
                streamSocket = s

                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                val authJson = JSONObject().apply {
                    put("type", "auth")
                    put("pin", connectedPin)
                    put("quality", quality)
                    put("max_width", maxWidth)
                    put("fps", fps)
                }.toString()
                w.write(authJson)
                w.newLine()
                w.flush()

                val dis = DataInputStream(BufferedInputStream(s.getInputStream(), 65536))
                while (isActive && s.isConnected && !s.isClosed) {
                    val len = dis.readInt()
                    val origW = dis.readInt()
                    val origH = dis.readInt()
                    if (len <= 0 || len > 10_000_000) break
                    val bytes = ByteArray(len)
                    dis.readFully(bytes)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, len)
                    if (bmp != null) {
                        _pcScreenSize.value = origW to origH
                        _screenFrame.value = bmp
                    }
                }
            } catch (_: Exception) {
            } finally {
                stopStreamSocketOnly()
                _isStreaming.value = false
            }
        }
    }

    fun stopScreenStream() {
        streamJob?.cancel()
        streamJob = null
        stopStreamSocketOnly()
        _isStreaming.value = false
    }

    private fun stopStreamSocketOnly() {
        try {
            streamSocket?.close()
        } catch (_: Exception) {
        }
        streamSocket = null
    }

    fun disconnect() {
        scope.launch {
            disconnectInternal()
            _state.value = ConnectionState.Disconnected
        }
    }

    private fun disconnectInternal() {
        stopScreenStream()
        _screenFrame.value = null
        synchronized(writeLock) {
            try {
                writer?.close()
            } catch (_: Exception) {
            }
            try {
                socket?.close()
            } catch (_: Exception) {
            }
            writer = null
            socket = null
        }
    }

    private fun sendJson(json: JSONObject) {
        scope.launch {
            val ok = synchronized(writeLock) {
                val w = writer ?: return@synchronized false
                try {
                    w.write(json.toString())
                    w.newLine()
                    w.flush()
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (!ok && _state.value is ConnectionState.Connected) {
                disconnectInternal()
                _state.value = ConnectionState.Error("انقطع الاتصال بالكمبيوتر")
            }
        }
    }

    fun moveMouse(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        sendJson(JSONObject().apply {
            put("type", "mouse_move")
            put("dx", dx)
            put("dy", dy)
        })
    }

    fun moveMouseAbs(x: Int, y: Int) {
        sendJson(JSONObject().apply {
            put("type", "mouse_move_abs")
            put("x", x)
            put("y", y)
        })
    }

    fun click(button: String = "left", doubleClick: Boolean = false) {
        sendJson(JSONObject().apply {
            put("type", "mouse_click")
            put("button", button)
            put("double", doubleClick)
        })
    }

    fun clickAt(x: Int, y: Int, button: String = "left", doubleClick: Boolean = false) {
        sendJson(JSONObject().apply {
            put("type", "mouse_click_at")
            put("x", x)
            put("y", y)
            put("button", button)
            put("double", doubleClick)
        })
    }

    fun scroll(amount: Int) {
        if (amount == 0) return
        sendJson(JSONObject().apply {
            put("type", "mouse_scroll")
            put("dy", amount)
        })
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        sendJson(JSONObject().apply {
            put("type", "text")
            put("text", text)
        })
    }

    fun sendKey(key: String) {
        sendJson(JSONObject().apply {
            put("type", "key")
            put("key", key)
        })
    }

    fun sendShortcut(vararg keys: String) {
        sendJson(JSONObject().apply {
            put("type", "shortcut")
            put("keys", JSONArray(keys.toList()))
        })
    }

    fun mediaAction(action: String) {
        sendJson(JSONObject().apply {
            put("type", "media")
            put("action", action)
        })
    }

    fun powerAction(action: String) {
        sendJson(JSONObject().apply {
            put("type", "power")
            put("action", action)
        })
    }

    suspend fun discoverServers(discoveryPort: Int = 8766): List<DiscoveredPc> =
        withContext(Dispatchers.IO) {
            val found = mutableListOf<DiscoveredPc>()
            val seenIps = mutableSetOf<String>()
            var udpSocket: DatagramSocket? = null
            try {
                udpSocket = DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 1500
                }
                val message = "PC_REMOTE_DISCOVER".toByteArray(Charsets.UTF_8)
                val packet = DatagramPacket(
                    message,
                    message.size,
                    InetAddress.getByName("255.255.255.255"),
                    discoveryPort
                )
                udpSocket.send(packet)

                val buf = ByteArray(1024)
                val deadline = System.currentTimeMillis() + 1500
                while (System.currentTimeMillis() < deadline) {
                    val recv = DatagramPacket(buf, buf.size)
                    try {
                        udpSocket.receive(recv)
                        val body = String(recv.data, 0, recv.length, Charsets.UTF_8)
                        val json = JSONObject(body)
                        val ip = recv.address.hostAddress ?: continue
                        if (seenIps.add(ip)) {
                            found.add(
                                DiscoveredPc(
                                    name = json.optString("name", ip),
                                    ip = ip,
                                    port = json.optInt("port", 8765)
                                )
                            )
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    udpSocket?.close()
                } catch (_: Exception) {
                }
            }
            found
        }
}
