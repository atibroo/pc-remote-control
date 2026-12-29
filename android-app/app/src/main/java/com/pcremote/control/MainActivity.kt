package com.pcremote.control

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val AppColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    secondary = Color(0xFFA855F7),
    background = Color(0xFF0B1120),
    surface = Color(0xFF111827),
    surfaceVariant = Color(0xFF1E293B),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    error = Color(0xFFEF4444)
)

class MainActivity : ComponentActivity() {
    private val pcClient = PcClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = AppColorScheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    PcRemoteApp(pcClient)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pcClient.disconnect()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PcRemoteApp(client: PcClient) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("pc_remote_prefs", Context.MODE_PRIVATE) }

    var savedIp by remember { mutableStateOf(prefs.getString("ip", "192.168.1.10") ?: "192.168.1.10") }
    var savedPort by remember { mutableStateOf(prefs.getString("port", "8765") ?: "8765") }
    var savedPin by remember { mutableStateOf(prefs.getString("pin", "1234") ?: "1234") }

    val connectionState by client.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showConnectDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Computer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "التحكم بالكمبيوتر",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            val subtitle = when (val s = connectionState) {
                                is ConnectionState.Connected -> "متصل بـ ${s.hostName}"
                                is ConnectionState.Connecting -> "جارٍ الاتصال..."
                                is ConnectionState.Error -> "خطأ: ${s.message}"
                                ConnectionState.Disconnected -> "غير متصل"
                            }
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                color = when (connectionState) {
                                    is ConnectionState.Connected -> Color(0xFF4ADE80)
                                    is ConnectionState.Error -> MaterialTheme.colorScheme.error
                                    else -> Color(0xFF94A3B8)
                                }
                            )
                        }
                    }
                },
                actions = {
                    val isConnected = connectionState is ConnectionState.Connected
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isConnected) Color(0xFF14532D) else Color(0xFF1E293B),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showConnectDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isConnected) Color(0xFF4ADE80) else Color(0xFFF59E0B))
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isConnected) "إعدادات" else "اتصال",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                    label = { Text("الشاشة") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Mouse, contentDescription = null) },
                    label = { Text("الماوس") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Keyboard, contentDescription = null) },
                    label = { Text("لوحة المفاتيح") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.SettingsRemote, contentDescription = null) },
                    label = { Text("الوسائط") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (selectedTab) {
                0 -> LiveScreenView(client, connectionState is ConnectionState.Connected) {
                    showConnectDialog = true
                }
                1 -> TouchpadScreen(client, connectionState is ConnectionState.Connected) {
                    showConnectDialog = true
                }
                2 -> KeyboardScreen(client)
                3 -> MediaPowerScreen(client)
            }
        }
    }

    if (showConnectDialog) {
        ConnectionDialog(
            initialIp = savedIp,
            initialPort = savedPort,
            initialPin = savedPin,
            connectionState = connectionState,
            client = client,
            onDismiss = { showConnectDialog = false },
            onConnect = { ip, port, pin ->
                savedIp = ip
                savedPort = port
                savedPin = pin
                prefs.edit()
                    .putString("ip", ip)
                    .putString("port", port)
                    .putString("pin", pin)
                    .apply()
                client.connect(ip, port.toIntOrNull() ?: 8765, pin)
            },
            onDisconnect = { client.disconnect() }
        )
    }
}

@Composable
fun LiveScreenView(
    client: PcClient,
    isConnected: Boolean,
    onOpenConnect: () -> Unit
) {
    val frame by client.screenFrame.collectAsState()
    val isStreaming by client.isStreaming.collectAsState()
    val pcSize by client.pcScreenSize.collectAsState()

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var qualityLevel by remember { mutableIntStateOf(1) } // 0: سريع, 1: متوسط, 2: عالي
    var quickText by remember { mutableStateOf("") }
    var showQuickInput by remember { mutableStateOf(false) }

    fun mapToPcCoords(offset: Offset, bmpW: Int, bmpH: Int): Pair<Int, Int>? {
        if (boxSize.width <= 0 || boxSize.height <= 0 || bmpW <= 0 || bmpH <= 0) return null
        val bw = boxSize.width.toFloat()
        val bh = boxSize.height.toFloat()
        val scale = minOf(bw / bmpW, bh / bmpH)
        val drawW = bmpW * scale
        val drawH = bmpH * scale
        val left = (bw - drawW) / 2f
        val top = (bh - drawH) / 2f
        val normX = ((offset.x - left) / drawW).coerceIn(0f, 1f)
        val normY = ((offset.y - top) / drawH).coerceIn(0f, 1f)
        return (normX * pcSize.first).roundToInt() to (normY * pcSize.second).roundToInt()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isConnected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenConnect() }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFFF59E0B))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "أنت غير متصل بالكمبيوتر. اضغط هنا للاتصال أولاً.",
                        fontSize = 13.sp,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }

        // Stream Controls Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (isStreaming) {
                        client.stopScreenStream()
                    } else {
                        val (q, w, fps) = when (qualityLevel) {
                            0 -> Triple(40, 720, 20)
                            2 -> Triple(75, 1280, 12)
                            else -> Triple(55, 960, 15)
                        }
                        client.startScreenStream(quality = q, maxWidth = w, fps = fps)
                    }
                },
                enabled = isConnected,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isStreaming) Color(0xFFDC2626) else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (isStreaming) "إيقاف البث" else "عرض الشاشة مباشرة")
            }

            listOf("سريع", "متوسط", "عالي").forEachIndexed { idx, label ->
                FilterChip(
                    selected = qualityLevel == idx,
                    onClick = {
                        qualityLevel = idx
                        if (isStreaming) {
                            val (q, w, fps) = when (idx) {
                                0 -> Triple(40, 720, 20)
                                2 -> Triple(75, 1280, 12)
                                else -> Triple(55, 960, 15)
                            }
                            client.startScreenStream(quality = q, maxWidth = w, fps = fps)
                        }
                    },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        // Live Screen Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF020617))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp))
                .onSizeChanged { boxSize = it }
                .pointerInput(frame, pcSize) {
                    detectTapGestures(
                        onTap = { offset ->
                            val bmp = frame ?: return@detectTapGestures
                            mapToPcCoords(offset, bmp.width, bmp.height)?.let { (x, y) ->
                                client.clickAt(x, y, "left")
                            }
                        },
                        onDoubleTap = { offset ->
                            val bmp = frame ?: return@detectTapGestures
                            mapToPcCoords(offset, bmp.width, bmp.height)?.let { (x, y) ->
                                client.clickAt(x, y, "left", doubleClick = true)
                            }
                        },
                        onLongPress = { offset ->
                            val bmp = frame ?: return@detectTapGestures
                            mapToPcCoords(offset, bmp.width, bmp.height)?.let { (x, y) ->
                                client.clickAt(x, y, "right")
                            }
                        }
                    )
                }
                .pointerInput(frame, pcSize) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val bmp = frame ?: return@detectDragGestures
                        mapToPcCoords(change.position, bmp.width, bmp.height)?.let { (x, y) ->
                            client.moveMouseAbs(x, y)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = frame
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "شاشة الكمبيوتر المباشرة",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.DesktopWindows,
                        contentDescription = null,
                        tint = Color(0xFF334155),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isStreaming) "جارٍ تحميل شاشة الكمبيوتر..." else "اضغط على «عرض الشاشة مباشرة»\nلرؤية الكمبيوتر والتحكم به باللمس",
                        color = Color(0xFF64748B),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (showQuickInput) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickText,
                    onValueChange = { quickText = it },
                    placeholder = { Text("اكتب نصاً للكمبيوتر...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (quickText.isNotEmpty()) {
                            client.sendText(quickText)
                            quickText = ""
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Quick Controls Below Live Screen
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(
                onClick = { client.click("left") },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text("أيسر", fontSize = 12.sp)
            }
            FilledTonalButton(
                onClick = { client.click("right") },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                Text("أيمن", fontSize = 12.sp)
            }
            FilledTonalButton(
                onClick = { client.scroll(3) },
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "تمرير لأعلى", modifier = Modifier.size(18.dp))
            }
            FilledTonalButton(
                onClick = { client.scroll(-3) },
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "تمرير لأسفل", modifier = Modifier.size(18.dp))
            }
            OutlinedButton(
                onClick = { showQuickInput = !showQuickInput },
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Default.Keyboard, contentDescription = "كتابة سريعة", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun TouchpadScreen(
    client: PcClient,
    isConnected: Boolean,
    onOpenConnect: () -> Unit
) {
    var sensitivity by remember { mutableFloatStateOf(1.6f) }
    var remainderX by remember { mutableFloatStateOf(0f) }
    var remainderY by remember { mutableFloatStateOf(0f) }
    var scrollRemainder by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isConnected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenConnect() }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFFF59E0B))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "أنت غير متصل بالكمبيوتر. اضغط هنا للاتصال.",
                        fontSize = 13.sp,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }

        // Sensitivity Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حساسية الماوس", fontSize = 13.sp, color = Color(0xFF94A3B8))
            Spacer(Modifier.width(12.dp))
            Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.5f..4.0f,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = String.format("%.1fx", sensitivity),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Main Touchpad + Right Scroll Strip
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Touchpad Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF162032), Color(0xFF0F172A))
                        )
                    )
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(20.dp))
                    .pointerInput(sensitivity) {
                        detectTapGestures(
                            onTap = { client.click("left") },
                            onDoubleTap = { client.click("left", doubleClick = true) },
                            onLongPress = { client.click("right") }
                        )
                    }
                    .pointerInput(sensitivity) {
                        detectDragGestures(
                            onDragEnd = {
                                remainderX = 0f
                                remainderY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val totalX = dragAmount.x * sensitivity + remainderX
                                val totalY = dragAmount.y * sensitivity + remainderY
                                val dx = totalX.roundToInt()
                                val dy = totalY.roundToInt()
                                remainderX = totalX - dx
                                remainderY = totalY - dy
                                if (dx != 0 || dy != 0) {
                                    client.moveMouse(dx, dy)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = null,
                        tint = Color(0xFF334155),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "اسحب للتحريك • نقرة لليسار\nنقرتان للفتح • مطوّلة لليمين",
                        color = Color(0xFF64748B),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Scroll Strip
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1E293B))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { scrollRemainder = 0f },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val total = (-dragAmount.y / 14f) + scrollRemainder
                                val step = total.roundToInt()
                                scrollRemainder = total - step
                                if (step != 0) {
                                    client.scroll(step)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 16.dp)
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = Color(0xFF94A3B8))
                    Text(
                        text = "تمرير",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Color(0xFF94A3B8))
                }
            }
        }

        // Mouse Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = { client.click("left") },
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("زر أيسر", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { client.click("middle") },
                modifier = Modifier.height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("وسط")
            }
            FilledTonalButton(
                onClick = { client.click("right") },
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("زر أيمن", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private data class ShortcutItem(
    val title: String,
    val subtitle: String,
    val category: String,
    val keys: List<String>
)

@Composable
fun KeyboardScreen(client: PcClient) {
    var textInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("الكل") }

    // Custom Shortcut Builder state
    var useCtrl by remember { mutableStateOf(true) }
    var useAlt by remember { mutableStateOf(false) }
    var useShift by remember { mutableStateOf(false) }
    var useWin by remember { mutableStateOf(false) }
    var customKey by remember { mutableStateOf("c") }

    val categories = listOf("الكل", "التحرير والملفات", "النظام والنوافذ", "المتصفح", "تركيب مخصص")

    val allShortcuts = remember {
        listOf(
            // التحرير والملفات
            ShortcutItem("تحديد الكل", "Ctrl+A", "التحرير والملفات", listOf("ctrl", "a")),
            ShortcutItem("نسخ", "Ctrl+C", "التحرير والملفات", listOf("ctrl", "c")),
            ShortcutItem("قص", "Ctrl+X", "التحرير والملفات", listOf("ctrl", "x")),
            ShortcutItem("لصق", "Ctrl+V", "التحرير والملفات", listOf("ctrl", "v")),
            ShortcutItem("تراجع", "Ctrl+Z", "التحرير والملفات", listOf("ctrl", "z")),
            ShortcutItem("إعادة", "Ctrl+Y", "التحرير والملفات", listOf("ctrl", "y")),
            ShortcutItem("حفظ", "Ctrl+S", "التحرير والملفات", listOf("ctrl", "s")),
            ShortcutItem("حفظ باسم", "Ctrl+Shift+S", "التحرير والملفات", listOf("ctrl", "shift", "s")),
            ShortcutItem("بحث", "Ctrl+F", "التحرير والملفات", listOf("ctrl", "f")),
            ShortcutItem("استبدال", "Ctrl+H", "التحرير والملفات", listOf("ctrl", "h")),
            ShortcutItem("جديد", "Ctrl+N", "التحرير والملفات", listOf("ctrl", "n")),
            ShortcutItem("فتح ملف", "Ctrl+O", "التحرير والملفات", listOf("ctrl", "o")),
            ShortcutItem("طباعة", "Ctrl+P", "التحرير والملفات", listOf("ctrl", "p")),
            ShortcutItem("تكبير", "Ctrl +", "التحرير والملفات", listOf("ctrl", "plus")),
            ShortcutItem("تصغير", "Ctrl -", "التحرير والملفات", listOf("ctrl", "minus")),
            ShortcutItem("حجم افتراضي", "Ctrl+0", "التحرير والملفات", listOf("ctrl", "0")),

            // النظام والنوافذ
            ShortcutItem("تبديل النوافذ", "Alt+Tab", "النظام والنوافذ", listOf("alt", "tab")),
            ShortcutItem("سطح المكتب", "Win+D", "النظام والنوافذ", listOf("win", "d")),
            ShortcutItem("مستكشف الملفات", "Win+E", "النظام والنوافذ", listOf("win", "e")),
            ShortcutItem("تشغيل (Run)", "Win+R", "النظام والنوافذ", listOf("win", "r")),
            ShortcutItem("الإعدادات", "Win+I", "النظام والنوافذ", listOf("win", "i")),
            ShortcutItem("البحث", "Win+S", "النظام والنوافذ", listOf("win", "s")),
            ShortcutItem("الحافظة", "Win+V", "النظام والنوافذ", listOf("win", "v")),
            ShortcutItem("لقطة شاشة", "Win+Shift+S", "النظام والنوافذ", listOf("win", "shift", "s")),
            ShortcutItem("قائمة النظام", "Win+X", "النظام والنوافذ", listOf("win", "x")),
            ShortcutItem("قفل الشاشة", "Win+L", "النظام والنوافذ", listOf("win", "l")),
            ShortcutItem("مدير المهام", "Ctrl+Shift+Esc", "النظام والنوافذ", listOf("ctrl", "shift", "esc")),
            ShortcutItem("إغلاق النافذة", "Alt+F4", "النظام والنوافذ", listOf("alt", "f4")),
            ShortcutItem("تكبير النافذة", "Win+▲", "النظام والنوافذ", listOf("win", "up")),
            ShortcutItem("تصغير النافذة", "Win+▼", "النظام والنوافذ", listOf("win", "down")),
            ShortcutItem("محاذاة يمين", "Win+▶", "النظام والنوافذ", listOf("win", "right")),
            ShortcutItem("محاذاة يسار", "Win+◀", "النظام والنوافذ", listOf("win", "left")),
            ShortcutItem("مكتب جديد", "Ctrl+Win+D", "النظام والنوافذ", listOf("ctrl", "win", "d")),
            ShortcutItem("مكتب تالي", "Ctrl+Win+▶", "النظام والنوافذ", listOf("ctrl", "win", "right")),
            ShortcutItem("مكتب سابق", "Ctrl+Win+◀", "النظام والنوافذ", listOf("ctrl", "win", "left")),

            // المتصفح
            ShortcutItem("تبويب جديد", "Ctrl+T", "المتصفح", listOf("ctrl", "t")),
            ShortcutItem("إغلاق التبويب", "Ctrl+W", "المتصفح", listOf("ctrl", "w")),
            ShortcutItem("إعادة فتح تبويب", "Ctrl+Shift+T", "المتصفح", listOf("ctrl", "shift", "t")),
            ShortcutItem("التبويب التالي", "Ctrl+Tab", "المتصفح", listOf("ctrl", "tab")),
            ShortcutItem("التبويب السابق", "Ctrl+Shift+Tab", "المتصفح", listOf("ctrl", "shift", "tab")),
            ShortcutItem("تحديث الصفحة", "Ctrl+R", "المتصفح", listOf("ctrl", "r")),
            ShortcutItem("شريط العنوان", "Ctrl+L", "المتصفح", listOf("ctrl", "l")),
            ShortcutItem("التنزيلات", "Ctrl+J", "المتصفح", listOf("ctrl", "j")),
            ShortcutItem("تصفح خفي", "Ctrl+Shift+N", "المتصفح", listOf("ctrl", "shift", "n")),
            ShortcutItem("إضافة للمفضلة", "Ctrl+D", "المتصفح", listOf("ctrl", "d"))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Text Sender Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("إرسال نص إلى الكمبيوتر", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text("اكتب النص هنا...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            if (textInput.isNotEmpty()) {
                                client.sendText(textInput)
                                textInput = ""
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("إرسال النص")
                    }
                    OutlinedButton(onClick = { textInput = "" }) {
                        Text("مسح")
                    }
                }
            }
        }

        // Essential Keys Row 1
        Text("أزرار سريعة ومفاتيح التحكم", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyButton("Enter", Modifier.weight(1f)) { client.sendKey("enter") }
            KeyButton("حذف", Modifier.weight(1f), Icons.AutoMirrored.Filled.Backspace) {
                client.sendKey("backspace")
            }
            KeyButton("مسافة", Modifier.weight(1f)) { client.sendKey("space") }
            KeyButton("Tab", Modifier.weight(0.8f)) { client.sendKey("tab") }
            KeyButton("Esc", Modifier.weight(0.8f)) { client.sendKey("esc") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyButton("Del", Modifier.weight(1f)) { client.sendKey("delete") }
            KeyButton("Home", Modifier.weight(1f)) { client.sendKey("home") }
            KeyButton("End", Modifier.weight(1f)) { client.sendKey("end") }
            KeyButton("PgUp", Modifier.weight(1f)) { client.sendKey("pageup") }
            KeyButton("PgDn", Modifier.weight(1f)) { client.sendKey("pagedown") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyButton("Win", Modifier.weight(1f)) { client.sendKey("win") }
            KeyButton("Caps", Modifier.weight(1f)) { client.sendKey("capslock") }
            KeyButton("Ins", Modifier.weight(1f)) { client.sendKey("insert") }
            KeyButton("PrtSc", Modifier.weight(1f)) { client.sendKey("printscreen") }
        }

        // Function Keys F1-F12 (Horizontal Scroll)
        Text("مفاتيح الوظائف (F1 - F12)", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (1..12).forEach { num ->
                FilledTonalButton(
                    onClick = { client.sendKey("f$num") },
                    modifier = Modifier.height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Text("F$num", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Arrow Keys D-Pad
        Text("الأسهم والتنقل", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { client.sendKey("up") },
                modifier = Modifier.size(width = 84.dp, height = 46.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(
                    onClick = { client.sendKey("right") },
                    modifier = Modifier.size(width = 84.dp, height = 46.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Right")
                }
                FilledTonalButton(
                    onClick = { client.sendKey("enter") },
                    modifier = Modifier.size(width = 84.dp, height = 46.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "Enter")
                }
                FilledTonalButton(
                    onClick = { client.sendKey("left") },
                    modifier = Modifier.size(width = 84.dp, height = 46.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Left")
                }
            }
            FilledTonalButton(
                onClick = { client.sendKey("down") },
                modifier = Modifier.size(width = 84.dp, height = 46.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down")
            }
        }

        // Shortcuts Category Filter
        Text("جميع اختصارات لوحة المفاتيح", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat, fontSize = 12.sp) }
                )
            }
        }

        // Custom Shortcut Builder
        if (selectedCategory == "تركيب مخصص" || selectedCategory == "الكل") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("تركيب اختصار مخصص", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = useCtrl,
                            onClick = { useCtrl = !useCtrl },
                            label = { Text("Ctrl") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = useAlt,
                            onClick = { useAlt = !useAlt },
                            label = { Text("Alt") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = useShift,
                            onClick = { useShift = !useShift },
                            label = { Text("Shift") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = useWin,
                            onClick = { useWin = !useWin },
                            label = { Text("Win") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = customKey,
                            onValueChange = { customKey = it.take(12) },
                            label = { Text("المفتاح (مثل: a, f4, tab)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val keys = buildList {
                                    if (useCtrl) add("ctrl")
                                    if (useAlt) add("alt")
                                    if (useShift) add("shift")
                                    if (useWin) add("win")
                                    val k = customKey.trim().lowercase()
                                    if (k.isNotEmpty()) add(k)
                                }
                                if (keys.isNotEmpty()) {
                                    client.sendShortcut(*keys.toTypedArray())
                                }
                            },
                            modifier = Modifier.height(54.dp)
                        ) {
                            Text("تنفيذ")
                        }
                    }
                }
            }
        }

        // Filtered Shortcuts Grid
        if (selectedCategory != "تركيب مخصص") {
            val filtered = if (selectedCategory == "الكل") {
                allShortcuts
            } else {
                allShortcuts.filter { it.category == selectedCategory }
            }
            filtered.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { item ->
                        FilledTonalButton(
                            onClick = { client.sendShortcut(*item.keys.toTypedArray()) },
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(item.subtitle, fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun KeyButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 6.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        } else {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun MediaPowerScreen(client: PcClient) {
    var pendingPowerAction by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Media Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("التحكم بالوسائط والصوت", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    FilledTonalButton(
                        onClick = { client.mediaAction("prev") },
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "السابق")
                    }
                    Button(
                        onClick = { client.mediaAction("play_pause") },
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape
                    ) {
                        Row {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Icon(Icons.Default.Pause, contentDescription = null)
                        }
                    }
                    FilledTonalButton(
                        onClick = { client.mediaAction("next") },
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = "التالي")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { client.mediaAction("vol_down") },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("خفض الصوت")
                    }
                    OutlinedButton(
                        onClick = { client.mediaAction("mute") },
                        modifier = Modifier.height(50.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = "كتم")
                    }
                    FilledTonalButton(
                        onClick = { client.mediaAction("vol_up") },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("رفع الصوت")
                    }
                }
            }
        }

        // Presentation & Screen
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("العرض والشاشة", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { client.sendKey("f11") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ملء الشاشة (F11)")
                    }
                    FilledTonalButton(
                        onClick = { client.sendKey("f5") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("بدء العرض (F5)")
                    }
                }
            }
        }

        // System Power
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("الطاقة والنظام", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { pendingPowerAction = "lock" to "قفل الشاشة" },
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("قفل الشاشة")
                    }
                    FilledTonalButton(
                        onClick = { pendingPowerAction = "sleep" to "وضع السكون" },
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    ) {
                        Icon(Icons.Default.NightsStay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("سكون")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { pendingPowerAction = "restart" to "إعادة تشغيل الكمبيوتر" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إعادة تشغيل", color = Color.White)
                    }
                    Button(
                        onClick = { pendingPowerAction = "shutdown" to "إيقاف تشغيل الكمبيوتر" },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إيقاف التشغيل", color = Color.White)
                    }
                }
            }
        }
    }

    pendingPowerAction?.let { (action, label) ->
        AlertDialog(
            onDismissRequest = { pendingPowerAction = null },
            title = { Text("تأكيد الإجراء") },
            text = { Text("هل أنت متأكد من تنفيذ: $label؟") },
            confirmButton = {
                Button(
                    onClick = {
                        client.powerAction(action)
                        pendingPowerAction = null
                    }
                ) {
                    Text("نعم، نفّذ")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPowerAction = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
fun ConnectionDialog(
    initialIp: String,
    initialPort: String,
    initialPin: String,
    connectionState: ConnectionState,
    client: PcClient,
    onDismiss: () -> Unit,
    onConnect: (String, String, String) -> Unit,
    onDisconnect: () -> Unit
) {
    var ip by remember { mutableStateOf(initialIp) }
    var port by remember { mutableStateOf(initialPort) }
    var pin by remember { mutableStateOf(initialPin) }
    var scanning by remember { mutableStateOf(false) }
    var discovered by remember { mutableStateOf<List<DiscoveredPc>>(emptyList()) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("الاتصال بالكمبيوتر") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedButton(
                    onClick = {
                        scanning = true
                        scope.launch {
                            discovered = client.discoverServers()
                            scanning = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !scanning
                ) {
                    if (scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("جارٍ البحث في الشبكة...")
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("بحث تلقائي في Wi-Fi")
                    }
                }

                if (discovered.isNotEmpty()) {
                    Text("الأجهزة المكتشفة:", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    discovered.forEach { pc ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ip = pc.ip
                                    port = pc.port.toString()
                                },
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Computer, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(pc.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${pc.ip}:${pc.port}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("عنوان IP للكمبيوتر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("المنفذ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it },
                        label = { Text("رمز PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            if (connectionState is ConnectionState.Connected) {
                Button(
                    onClick = {
                        onDisconnect()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("قطع الاتصال", color = Color.White)
                }
            } else {
                Button(
                    onClick = {
                        onConnect(ip, port, pin)
                        onDismiss()
                    }
                ) {
                    Text("اتصال")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
        }
    )
}
