package ru.nexora.client

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF030916)
private val Panel = Color(0xE6101D34)
private val Blue = Color(0xFF176BFF)
private val Cyan = Color(0xFF35D6FF)
private val Muted = Color(0xFFA8B9D2)

class MainActivity : ComponentActivity() {
    private var updateAvailable by mutableStateOf(false)
    private var updateLabel by mutableStateOf("Проверяем обновления…")
    private var latestApkUrl: String? = null
    private var latestPackUrl: String? = null
    private var latestVersion = ""
    private var serverOnline by mutableStateOf(false)
    private var serverPlayers by mutableStateOf("--/--")
    private var serverStatus by mutableStateOf("Проверяем сервер…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(3, 9, 22)
        window.navigationBarColor = android.graphics.Color.rgb(3, 9, 22)
        setContent {
            MaterialTheme {
                NexoraHome(
                    onPlay = ::launchMinecraft,
                    onAddServer = ::addNexoraServer,
                    onImportPack = ::openPackInMinecraft,
                    onInstallNexoraPack = ::installLatestPack,
                    onUpdateClient = ::installLatestApk,
                    updateAvailable = updateAvailable,
                    updateLabel = updateLabel,
                    serverOnline = serverOnline,
                    serverPlayers = serverPlayers,
                    serverStatus = serverStatus,
                    onRefreshServer = ::refreshServerStatus
                )
            }
        }
        refreshLatestRelease()
        refreshServerStatus()
    }

    private fun refreshServerStatus() {
        lifecycleScope.launch {
            serverStatus = "Проверяем сервер…"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val magic = byteArrayOf(
                        0x00, 0xFF.toByte(), 0xFF.toByte(), 0x00, 0xFE.toByte(), 0xFE.toByte(),
                        0xFE.toByte(), 0xFE.toByte(), 0xFD.toByte(), 0xFD.toByte(), 0xFD.toByte(),
                        0xFD.toByte(), 0x12, 0x34, 0x56, 0x78
                    )
                    DatagramSocket().use { socket ->
                        socket.soTimeout = 2500
                        val ping = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
                            .put(0x01)
                            .putLong(System.currentTimeMillis())
                            .put(magic)
                            .putLong(System.nanoTime())
                            .array()
                        val address = InetAddress.getByName("nexor.mcbe.in")
                        socket.send(DatagramPacket(ping, ping.size, address, 20200))
                        val response = ByteArray(2048)
                        val packet = DatagramPacket(response, response.size)
                        socket.receive(packet)
                        if (packet.length < 35 || response[0] != 0x1c.toByte()) {
                            error("Некорректный ответ сервера")
                        }
                        val buffer = ByteBuffer.wrap(response, 33, packet.length - 33).order(ByteOrder.BIG_ENDIAN)
                        val textLength = buffer.short.toInt() and 0xFFFF
                        if (textLength <= 0 || textLength > buffer.remaining()) error("Пустой ответ сервера")
                        val motd = ByteArray(textLength)
                        buffer.get(motd)
                        val fields = String(motd, StandardCharsets.UTF_8).split(';')
                        if (fields.size < 6) error("Не удалось прочитать статус")
                        val online = fields[4].toIntOrNull() ?: 0
                        val maximum = fields[5].toIntOrNull() ?: 0
                        Triple(online, maximum, fields.getOrNull(1).orEmpty())
                    }
                }
            }
            result.onSuccess { (online, maximum, motd) ->
                serverOnline = true
                serverPlayers = "$online/$maximum"
                serverStatus = if (motd.isBlank()) "Сервер доступен" else motd
            }.onFailure {
                serverOnline = false
                serverPlayers = "--/--"
                serverStatus = "Нет ответа от сервера"
            }
        }
    }

    private fun launchMinecraft() {
        val connectIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("minecraft://connect?serverUrl=nexor.mcbe.in&serverPort=20200")
        )
        try {
            startActivity(connectIntent)
        } catch (_: ActivityNotFoundException) {
            val launchIntent = packageManager.getLaunchIntentForPackage("com.mojang.minecraftpe")
            if (launchIntent == null) {
                Toast.makeText(this, "Сначала установи Minecraft Bedrock из официального магазина", Toast.LENGTH_LONG).show()
                return
            }
            try {
                startActivity(launchIntent)
                Toast.makeText(this, "Minecraft открыт. Если подключение не началось, добавь NEXORA вручную: nexor.mcbe.in:20200", Toast.LENGTH_LONG).show()
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "Не удалось открыть Minecraft", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addNexoraServer() {
        val addServerIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("minecraft://?addExternalServer=NEXORA|nexor.mcbe.in:20200")
        )
        try {
            startActivity(addServerIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Не удалось открыть Minecraft. Добавь сервер вручную: nexor.mcbe.in:20200", Toast.LENGTH_LONG).show()
        }
    }

    private fun openPackInMinecraft(uri: Uri) {
        openWithMinecraft(uri, "application/octet-stream", "Открыть ресурс-пак в Minecraft")
    }

    private fun openWithMinecraft(uri: Uri, mime: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, chooserTitle))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Minecraft не найден или не поддерживает этот тип файла", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshLatestRelease() {
        lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    val connection = (URL("https://api.github.com/repos/xboxmainqq-ctrl/Nexora-svoi-rejim/releases/latest").openConnection() as HttpURLConnection)
                    connection.connectTimeout = 10000
                    connection.readTimeout = 15000
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    connection.setRequestProperty("User-Agent", "NEXORA-Client-Android")
                    try {
                        JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    } finally {
                        connection.disconnect()
                    }
                }
                val tag = release.optString("tag_name")
                val version = tag.removePrefix("nexora-client-v")
                val assets = release.optJSONArray("assets")
                var apk: String? = null
                var pack: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        when (asset.optString("name")) {
                            "app-debug.apk", "NEXORA_Client.apk" -> apk = asset.optString("browser_download_url")
                            "NEXORA.mcpack" -> pack = asset.optString("browser_download_url")
                        }
                    }
                }
                latestVersion = version
                latestApkUrl = apk
                latestPackUrl = pack
                updateAvailable = version.isNotBlank() && compareVersions(version, BuildConfig.VERSION_NAME) > 0 && apk != null
                updateLabel = when {
                    updateAvailable -> "Доступно обновление v$version"
                    version.isNotBlank() -> "Клиент актуален • v${BuildConfig.VERSION_NAME}"
                    else -> "Не удалось проверить обновления"
                }
            } catch (_: Exception) {
                updateLabel = "Нет соединения для проверки обновлений"
            }
        }
    }

    private fun compareVersions(left: String, right: String): Int {
        val a = left.split(".").map { it.toIntOrNull() ?: 0 }
        val b = right.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    private fun installLatestPack() {
        val url = latestPackUrl
        if (url == null) {
            Toast.makeText(this, "Пак пока недоступен. Проверь интернет и попробуй ещё раз.", Toast.LENGTH_LONG).show()
            refreshLatestRelease()
            return
        }
        downloadAndOpen(url, "packs", "NEXORA.mcpack", "application/octet-stream", "Импортировать NEXORA UI в Minecraft")
    }

    private fun installLatestApk() {
        if (!updateAvailable) {
            refreshLatestRelease()
            Toast.makeText(this, updateLabel, Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Разреши установку приложений для NEXORA Client и нажми обновить ещё раз.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val url = latestApkUrl ?: return
        downloadAndOpen(url, "updates", "NEXORA_Client.apk", "application/vnd.android.package-archive", "Установить обновление NEXORA Client")
    }

    private fun downloadAndOpen(url: String, folder: String, filename: String, mime: String, title: String) {
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, "Загружаю $filename…", Toast.LENGTH_SHORT).show()
            try {
                val file = withContext(Dispatchers.IO) {
                    val directory = File(cacheDir, folder).apply { mkdirs() }
                    val target = File(directory, filename)
                    val connection = (URL(url).openConnection() as HttpURLConnection)
                    connection.connectTimeout = 15000
                    connection.readTimeout = 30000
                    connection.instanceFollowRedirects = true
                    connection.setRequestProperty("User-Agent", "NEXORA-Client-Android")
                    try {
                        connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                    } finally {
                        connection.disconnect()
                    }
                    target
                }
                val contentUri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                if (mime == "application/vnd.android.package-archive") {
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(installIntent)
                } else {
                    openWithMinecraft(contentUri, mime, title)
                }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Не удалось загрузить файл: ${e.localizedMessage ?: "ошибка сети"}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
private fun NexoraHome(
    onPlay: () -> Unit,
    onAddServer: () -> Unit,
    onImportPack: (Uri) -> Unit,
    onInstallNexoraPack: () -> Unit,
    onUpdateClient: () -> Unit,
    updateAvailable: Boolean,
    updateLabel: String,
    serverOnline: Boolean,
    serverPlayers: String,
    serverStatus: String,
    onRefreshServer: () -> Unit
) {
    val context = LocalContext.current
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportPack(uri)
    }
    val background = remember(context) {
        runCatching {
            context.assets.open("nexora_bg.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() }
        }.getOrNull()
    }
    val entrance = remember { true }
    val pulse = rememberInfiniteTransition(label = "playGlow")
    val glow = pulse.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "glow"
    )
    val drift = pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.045f,
        animationSpec = infiniteRepeatable(tween(14000), RepeatMode.Reverse),
        label = "backgroundDrift"
    )

    Surface(modifier = Modifier.fillMaxSize(), color = Night) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF0B1C3A), Night, Color(0xFF02050D))))
            )
            if (background != null) {
                Image(
                    bitmap = background,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(390.dp)
                        .graphicsLayer { scaleX = drift.value; scaleY = drift.value; alpha = 0.43f },
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter
                )
            }
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                ) {
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Brush.linearGradient(listOf(Blue, Color(0xFF762EFF)))),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("N", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("NEXORA", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                                Text("BEDROCK CLIENT", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            }
                        }
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(Color(0x99101F35))
                                .border(1.dp, Color(0x553D7CDA), CircleShape)
                                .clickable(onClick = onRefreshServer)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(if (serverOnline) Color(0xFF28E6A0) else Color(0xFFFF657A)))
                            Spacer(Modifier.width(7.dp))
                            Text(if (serverOnline) "СЕРВЕР ОНЛАЙН" else "НЕТ СВЯЗИ", color = Color(0xFFB8CBE0), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    AnimatedVisibility(
                        visible = entrance,
                        enter = fadeIn(tween(700)) + slideInVertically(tween(700)) { it / 7 }
                    ) {
                        Column {
                            Spacer(Modifier.height(22.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(250.dp)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(Brush.verticalGradient(listOf(Color(0x55336FFF), Color(0xCC030916))))
                                    .border(1.dp, Color(0x553D8EFF), RoundedCornerShape(28.dp))
                            ) {
                                if (background != null) {
                                    Image(
                                        bitmap = background,
                                        contentDescription = "Фон NEXORA",
                                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = drift.value; scaleY = drift.value },
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(
                                            0f to Color(0x22030A19),
                                            0.48f to Color(0x44030A19),
                                            1f to Color(0xF5030916)
                                        )
                                    )
                                )
                                Column(
                                    Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        "NEXORA",
                                        color = Color.White,
                                        fontSize = 38.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 4.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.shadow(18.dp, ambientColor = Blue, spotColor = Cyan)
                                    )
                                    Text("PLAY  •  CREATE  •  CONQUER", color = Color(0xFFD4E5FF), fontSize = 10.sp, letterSpacing = 2.4.sp)
                                    Spacer(Modifier.height(13.dp))
                                    Text(
                                        "ТВОЙ МИР. ТВОИ ПРАВИЛА.",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    Text("Добро пожаловать на NEXORA", color = Muted, fontSize = 12.sp)
                                }
                                Row(
                                    Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    repeat(4) { index ->
                                        Box(
                                            Modifier
                                                .width(if (index == 0) 20.dp else 5.dp)
                                                .height(5.dp)
                                                .clip(CircleShape)
                                                .background(if (index == 0) Cyan else Color(0x668DA7CC))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        StatCard("ИГРОКИ ОНЛАЙН", serverPlayers, serverStatus, Modifier.weight(1f))
                        StatCard("ПЛАТФОРМА", "Bedrock", "Android / PE", Modifier.weight(1f))
                        StatCard("КЛИЕНТ", "NEXORA", "v0.2 preview", Modifier.weight(1f))
                    }

                    Spacer(Modifier.height(16.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x5540A5FF))
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("ТВОЙ СЕРВЕР", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                                Spacer(Modifier.height(4.dp))
                                Text("nexor.mcbe.in", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Text("Порт 20200 • Minecraft Bedrock", color = Muted, fontSize = 10.sp)
                            }
                            OutlinedButton(onClick = onAddServer) {
                                Text("ДОБАВИТЬ", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    SectionTitle("БЫСТРЫЙ ДОСТУП", "Твои возможности")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FeatureCard(
                            icon = "▧",
                            title = "Ресурсы",
                            subtitle = "Текстуры и паки",
                            modifier = Modifier.weight(1f),
                            onClick = { packPicker.launch(arrayOf("*/*")) }
                        )
                        FeatureCard(
                            icon = "✧",
                            title = "Аддоны",
                            subtitle = "Миры и дополнения",
                            modifier = Modifier.weight(1f),
                            onClick = { packPicker.launch(arrayOf("*/*")) }
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FeatureCard(
                            icon = "N",
                            title = "Пак NEXORA",
                            subtitle = "Установить в Minecraft",
                            modifier = Modifier.weight(1f),
                            onClick = onInstallNexoraPack
                        )
                        FeatureCard(
                            icon = "↻",
                            title = if (updateAvailable) "Обновить клиент" else "Версия клиента",
                            subtitle = updateLabel,
                            modifier = Modifier.weight(1f),
                            onClick = onUpdateClient
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x332D6CCB))
                    ) {
                        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x332C78FF)),
                                contentAlignment = Alignment.Center
                            ) { Text("♜", color = Cyan, fontSize = 23.sp) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Панель администрации", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Spacer(Modifier.height(3.dp))
                                Text("Защищённый вход для команды NEXORA", color = Muted, fontSize = 11.sp)
                            }
                            Text("СКОРО", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "NEXORA CLIENT  •  НЕ ВХОДИТ В СОСТАВ MINECRAFT",
                        Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        color = Color(0xFF657D9C),
                        fontSize = 8.sp,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Surface(
                    color = Color(0xF9061022),
                    shadowElevation = 18.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 11.dp, bottom = 14.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(62.dp)
                                .graphicsLayer { alpha = glow.value }
                                .shadow(18.dp, RoundedCornerShape(19.dp), ambientColor = Blue, spotColor = Cyan)
                                .clip(RoundedCornerShape(19.dp))
                                .background(Brush.horizontalGradient(listOf(Color(0xFF164EFF), Color(0xFF087DFF), Color(0xFF1743D8))))
                                .border(1.dp, Color(0xFF69D8FF), RoundedCornerShape(19.dp))
                                .clickable(onClick = onPlay),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("▶", color = Color.White, fontSize = 21.sp)
                                Spacer(Modifier.width(12.dp))
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("ИГРАТЬ", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                                    Text("Запустить Minecraft Bedrock", color = Color(0xFFDCEBFF), fontSize = 9.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Text("➜", color = Color.White, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xD9102039)),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x332D73C9))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 13.dp)) {
            Text(label, color = Cyan, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(caption, color = Muted, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun SectionTitle(eyebrow: String, title: String) {
    Column {
        Text(eyebrow, color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(4.dp))
        Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(11.dp))
    }
}

@Composable
private fun FeatureCard(
    icon: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x443D75D0))
    ) {
        Column(Modifier.padding(15.dp)) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x332A6EFF)),
                contentAlignment = Alignment.Center
            ) { Text(icon, color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(11.dp))
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 10.sp)
        }
    }
}
