package com.pcremote.control

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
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

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    fun connect(ip: String, port: Int, pin: String) {
        scope.launch {
            disconnectInternal()
            _state.value = ConnectionState.Connecting
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(ip.trim(), port), 4000)
                s.soTimeout = 4000

                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))

                val authJson = JSONObject().apply {
                    put("type", "auth")
                    put("pin", pin.trim())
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
                val hostName = resp.optString("hostname", ip)
                _state.value = ConnectionState.Connected(hostName, ip)

                // Listen for unexpected disconnect
                while (s.isConnected && !s.isClosed) {
                    val line = r.readLine() ?: break
                    // Future server messages can be handled here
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

    fun disconnect() {
        scope.launch {
            disconnectInternal()
            _state.value = ConnectionState.Disconnected
        }
    }

    private fun disconnectInternal() {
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

    fun click(button: String = "left", doubleClick: Boolean = false) {
        sendJson(JSONObject().apply {
            put("type", "mouse_click")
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
