package com.dev.phpserver

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServerManager.init(this)
        if (ServerManager.isAutoStartEnabled(this)) {
            ServerForegroundService.start(this)
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                MainAppScreen()
            }
        }
    }
}

fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

fun hasAllFilesPermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Server", "Logs", "SQL", "Config", "Device", "Dev")

    var showGuideDialog by remember {
        mutableStateOf(!ServerManager.isOnboardingSeen(context))
    }
    var notifGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
        if (granted) {
            ServerForegroundService.refreshNotification(context)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission(context)) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (showGuideDialog) {
        UserGuideDialog(
            notifGranted = notifGranted,
            onRequestNotif = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = {
                ServerManager.setOnboardingSeen(context, true)
                showGuideDialog = false
                ServerForegroundService.refreshNotification(context)
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "Logo Aplikasi",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("PocketPHP & MySQL", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                actions = {
                    TextButton(onClick = { showGuideDialog = true }) {
                        Icon(Icons.Default.HelpOutline, contentDescription = "Panduan")
                        Spacer(Modifier.width(4.dp))
                        Text("Panduan")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, title ->
                    val icon = when (index) {
                        0 -> Icons.Default.Dns
                        1 -> Icons.Default.Terminal
                        2 -> Icons.Default.Storage
                        3 -> Icons.Default.Settings
                        4 -> Icons.Default.Memory
                        else -> Icons.Default.Person
                    }
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, contentDescription = title) },
                        label = {
                            Text(
                                text = title,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> ServerControlTab(
                    notifGranted = notifGranted,
                    onRequestNotif = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenGuide = { showGuideDialog = true }
                )
                1 -> ServerLogsTab()
                2 -> SqlConsoleTab()
                3 -> ConfigAndToolsTab()
                4 -> DiagnosticsTab()
                5 -> DeveloperInfoTab()
            }
        }
    }
}

@Composable
fun UserGuideDialog(
    notifGranted: Boolean,
    onRequestNotif: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var currentStep by remember { mutableIntStateOf(0) }
    var storageGranted by remember { mutableStateOf(hasAllFilesPermission()) }
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            storageGranted = hasAllFilesPermission()
            batteryIgnored = isBatteryOptimizationIgnored(context)
            delay(1000L)
        }
    }

    val totalSteps = 4

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1F24))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header Panduan
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Panduan PocketPHP & MySQL",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup")
                        }
                    }

                    // Indikator Langkah
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(totalSteps) { idx ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .background(
                                        color = if (idx <= currentStep) MaterialTheme.colorScheme.primary else Color(0xFF343A40),
                                        shape = RoundedCornerShape(4.dp)
                                    )
                            )
                        }
                    }
                    Text(
                        "Langkah ${currentStep + 1} dari $totalSteps",
                        fontSize = 12.sp,
                        color = Color(0xFF90A4AE)
                    )
                }

                // Isi Langkah Panduan
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (currentStep) {
                        0 -> {
                            GuideSectionHeader(Icons.Default.NotificationsActive, "1. Server Aktif di Latar Belakang & Notifikasi")
                            GuideBulletCard(
                                title = "Tetap Hidup Walau Aplikasi Ditutup",
                                desc = "Saat aplikasi dibuka, server PHP (port 8080) dan MySQL (port 3306) otomatis menyala. Jika kamu menutup/menghapus aplikasi dari Recent Apps, server TETAP BERJALAN di latar belakang."
                            )
                            GuideBulletCard(
                                title = "Tombol 'Berhenti' di Bar Notifikasi",
                                desc = "Tarik panel notifikasi HP dari atas layar. Akan muncul notifikasi 'PocketPHP & MySQL Server' lengkap dengan tombol 'Berhenti' untuk mematikan server kapan saja tanpa perlu membuka aplikasi lagi."
                            )
                            GuideBulletCard(
                                title = "Cek Status Server",
                                desc = "Buka tab 'Logs' di bagian bawah untuk melihat log PHP dan MySQL secara langsung (real-time)."
                            )
                        }
                        1 -> {
                            GuideSectionHeader(Icons.Default.Security, "2. Aktifkan Izin Wajib Agar Lancar")
                            Text(
                                "Tekan tombol di bawah ini untuk memberikan izin yang dibutuhkan Android:",
                                fontSize = 13.sp,
                                color = Color(0xFFCFD8DC)
                            )

                            // Izin Notifikasi
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252A30))) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Izin Notifikasi (Bar Status)", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(
                                            if (notifGranted) "AKTIF" else "BELUM",
                                            color = if (notifGranted) Color(0xFF4CAF50) else Color(0xFFFFB74D),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text("Wajib agar tombol 'Berhenti' muncul di bar notifikasi HP.", fontSize = 12.sp)
                                    if (!notifGranted) {
                                        Button(onClick = onRequestNotif, modifier = Modifier.fillMaxWidth()) {
                                            Text("Izinkan Notifikasi")
                                        }
                                    }
                                }
                            }

                            // Izin Penyimpanan
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252A30))) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Izin Akses Semua File", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(
                                            if (storageGranted) "AKTIF" else "BELUM",
                                            color = if (storageGranted) Color(0xFF4CAF50) else Color(0xFFFFB74D),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text("Wajib agar PHP bisa membaca & menjalankan file project di memori HP.", fontSize = 12.sp)
                                    if (!storageGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        Button(
                                            onClick = {
                                                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                                    data = Uri.parse("package:${context.packageName}")
                                                }
                                                context.startActivity(intent)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Izinkan Akses File") }
                                    }
                                }
                            }
                        }
                        2 -> {
                            GuideSectionHeader(Icons.Default.Code, "3. Cara Menjalankan Project PHP & MySQL")
                            GuideBulletCard(
                                title = "1. Lokasi Folder Project (DocumentRoot)",
                                desc = "Secara default folder web berada di /storage/emulated/0/htdocs. Kamu bisa menggantinya ke folder mana pun lewat tombol 'Pilih Folder Root Manual' di tab Server."
                            )
                            GuideBulletCard(
                                title = "2. Buka Website di Browser HP",
                                desc = "Buka Chrome dan ketik http://127.0.0.1:8080 (atau tekan tombol 'Buka Web'). Perangkat lain dalam 1 jaringan WiFi juga bisa mengakses lewat alamat IP WiFi yang tertera di tab Server."
                            )
                            GuideBulletCard(
                                title = "3. Koneksi Database MySQL & phpMyAdmin",
                                desc = "Gunakan konfigurasi koneksi berikut di script PHP kamu:\n• Host: 127.0.0.1\n• Port: 3306\n• Username: root\n• Password: (kosongkan)\n\nUntuk mengelola tabel secara visual, buka tab Config -> tekan 'Install phpMyAdmin' -> tekan 'Buka PMA'."
                            )
                        }
                        3 -> {
                            GuideSectionHeader(Icons.Default.BatteryChargingFull, "4. Tips Agar Server Tidak Dimatikan Sistem HP")
                            GuideBulletCard(
                                title = "Bebaskan dari Pembatasan Baterai",
                                desc = "Beberapa merek HP (Xiaomi, Oppo, Vivo, Realme, Samsung) sering mematikan aplikasi latar belakang untuk menghemat baterai. Tekan tombol di bawah agar sistem tidak mematikan server saat aplikasi ditutup."
                            )
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252A30))) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Status Optimasi Baterai", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(
                                            if (batteryIgnored) "BEBAS (AMAN)" else "DIBATASI",
                                            color = if (batteryIgnored) Color(0xFF4CAF50) else Color(0xFFFFB74D),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (!batteryIgnored) {
                                        Button(
                                            onClick = {
                                                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                                    data = Uri.parse("package:${context.packageName}")
                                                }
                                                context.startActivity(intent)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Nonaktifkan Pembatasan Baterai") }
                                    }
                                }
                            }
                            GuideBulletCard(
                                title = "Kunci Aplikasi di Recent Apps (Opsional)",
                                desc = "Buka tampilan Recent Apps di HP kamu, tekan tahan ikon PocketPHP Server, lalu pilih ikon Gembok (Lock) agar server tetap aktif 24 jam."
                            )
                        }
                    }
                }

                // Navigasi Bawah Panduan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (currentStep > 0) {
                        OutlinedButton(
                            onClick = { currentStep-- },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Sebelumnya")
                        }
                    } else {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Lewati")
                        }
                    }

                    Button(
                        onClick = {
                            if (currentStep < totalSteps - 1) {
                                currentStep++
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (currentStep < totalSteps - 1) "Lanjut" else "Mulai Gunakan")
                    }
                }
            }
        }
    }
}

@Composable
fun GuideSectionHeader(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun GuideBulletCard(title: String, desc: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252A30))) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            Text(desc, fontSize = 12.sp, color = Color(0xFFCFD8DC), lineHeight = 17.sp)
        }
    }
}

@Composable
fun ServerControlTab(
    notifGranted: Boolean,
    onRequestNotif: () -> Unit,
    onOpenGuide: () -> Unit
) {
    val context = LocalContext.current
    val phpRunning by ServerManager.isPhpRunning.collectAsState()
    val mysqlRunning by ServerManager.isMysqlRunning.collectAsState()
    val docRoot by ServerManager.documentRoot.collectAsState()
    val phpPort by ServerManager.phpPort.collectAsState()
    val mysqlPort by ServerManager.mysqlPort.collectAsState()
    var autoStart by remember { mutableStateOf(ServerManager.isAutoStartEnabled(context)) }
    val lanIp = remember { ServerManager.getLocalIpAddress() }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { ServerManager.setDocumentRootFromUri(context, it) }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Banner Izin Notifikasi Android 13+
        if (!notifGranted) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1D3557))) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Aktifkan izin notifikasi agar tombol 'Berhenti' tampil di bar notifikasi HP.",
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onRequestNotif) { Text("Aktifkan") }
                }
            }
        }

        // Banner Izin Akses Semua File Android 11+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF4A2511))) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Berikan izin akses semua file agar PHP dapat membaca folder project.",
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    }) { Text("Izinkan") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Kontrol Server Utama",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    AssistChip(
                        onClick = onOpenGuide,
                        label = { Text("Cara Pakai", fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Default.MenuBook, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { ServerForegroundService.start(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Start Semua")
                    }
                    OutlinedButton(
                        onClick = { ServerForegroundService.stop(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Stop, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Stop Semua")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-Start PHP & MySQL saat dibuka")
                    Switch(checked = autoStart, onCheckedChange = {
                        autoStart = it
                        ServerManager.setAutoStart(context, it)
                    })
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PHP Web Server", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        if (phpRunning) "AKTIF" else "MATI",
                        color = if (phpRunning) Color(0xFF4CAF50) else Color(0xFFE57373),
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("Lokal: http://127.0.0.1:$phpPort", fontSize = 13.sp)
                Text("Jaringan WiFi: http://$lanIp:$phpPort", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { if (phpRunning) ServerManager.stopPhp() else ServerManager.startPhp(context) },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (phpRunning) "Stop PHP" else "Start PHP") }

                    FilledTonalButton(
                        enabled = phpRunning,
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:$phpPort")))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Buka Web")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MySQL / MariaDB Server", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        if (mysqlRunning) "AKTIF" else "MATI",
                        color = if (mysqlRunning) Color(0xFF4CAF50) else Color(0xFFE57373),
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("Host: 127.0.0.1 | Port: $mysqlPort | User: root | Pass: (kosong)", fontSize = 13.sp)
                Button(
                    onClick = { if (mysqlRunning) ServerManager.stopMysql() else ServerManager.startMysql(context) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (mysqlRunning) "Stop MySQL" else "Start MySQL") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Folder Root Project (DocumentRoot)", fontWeight = FontWeight.Bold)
                Text(
                    docRoot,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Button(
                    onClick = { folderPicker.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih Folder Root Manual")
                }
            }
        }
    }
}

@Composable
fun ConfigAndToolsTab() {
    val context = LocalContext.current
    val phpRunning by ServerManager.isPhpRunning.collectAsState()
    val mysqlRunning by ServerManager.isMysqlRunning.collectAsState()
    val phpPort by ServerManager.phpPort.collectAsState()
    val mysqlPort by ServerManager.mysqlPort.collectAsState()
    val docRoot by ServerManager.documentRoot.collectAsState()
    val pmaStatus by ServerManager.pmaStatus.collectAsState()
    val isInstallingPma by ServerManager.isInstallingPma.collectAsState()

    var phpPortInput by remember(phpPort) { mutableStateOf(phpPort.toString()) }
    var mysqlPortInput by remember(mysqlPort) { mutableStateOf(mysqlPort.toString()) }
    var portSavedMsg by remember { mutableStateOf<String?>(null) }

    var selectedConfigType by remember { mutableStateOf("php.ini") }
    var configEditorText by remember { mutableStateOf(ServerManager.getPhpIniContent(context)) }
    var configSavedMsg by remember { mutableStateOf<String?>(null) }

    var pmaInstalled by remember(docRoot, isInstallingPma) {
        mutableStateOf(ServerManager.isPhpMyAdminInstalled())
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("phpMyAdmin Otomatis", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        if (pmaInstalled) "TERPASANG" else "BELUM ADA",
                        color = if (pmaInstalled) Color(0xFF4CAF50) else Color(0xFFFFB74D),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Pasang otomatis ke $docRoot/phpmyadmin dengan auto-login root.",
                    fontSize = 12.sp
                )
                pmaStatus?.let {
                    Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
                if (isInstallingPma) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isInstallingPma,
                        onClick = { ServerManager.installPhpMyAdmin(context) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (pmaInstalled) "Pasang Ulang" else "Install phpMyAdmin")
                    }
                    FilledTonalButton(
                        enabled = pmaInstalled && phpRunning && mysqlRunning,
                        onClick = {
                            val url = "http://127.0.0.1:$phpPort/phpmyadmin"
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Buka PMA")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pengaturan Port Server", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phpPortInput,
                        onValueChange = { phpPortInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Port PHP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mysqlPortInput,
                        onValueChange = { mysqlPortInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Port MySQL") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                portSavedMsg?.let {
                    Text(it, color = Color(0xFF4CAF50), fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        val pPort = phpPortInput.toIntOrNull() ?: 8080
                        val mPort = mysqlPortInput.toIntOrNull() ?: 3306
                        ServerManager.updatePorts(context, pPort, mPort)
                        portSavedMsg = "Port disimpan (PHP: $pPort, MySQL: $mPort) & server di-restart."
                        configEditorText = if (selectedConfigType == "php.ini") {
                            ServerManager.getPhpIniContent(context)
                        } else {
                            ServerManager.getMyCnfContent(context)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Simpan Port & Restart Server")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Editor Konfigurasi", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("php.ini", "my.cnf").forEach { file ->
                        FilterChip(
                            selected = selectedConfigType == file,
                            onClick = {
                                selectedConfigType = file
                                configSavedMsg = null
                                configEditorText = if (file == "php.ini") {
                                    ServerManager.getPhpIniContent(context)
                                } else {
                                    ServerManager.getMyCnfContent(context)
                                }
                            },
                            label = { Text(file) }
                        )
                    }
                }

                OutlinedTextField(
                    value = configEditorText,
                    onValueChange = { configEditorText = it },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                )

                configSavedMsg?.let {
                    Text(it, color = Color(0xFF4CAF50), fontSize = 12.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            configEditorText = if (selectedConfigType == "php.ini") {
                                ServerManager.getDefaultPhpIni(context)
                            } else {
                                ServerManager.getDefaultMyCnf(context)
                            }
                            configSavedMsg = "Dikembalikan ke default (tekan Simpan untuk menerapkan)."
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reset Default")
                    }
                    Button(
                        onClick = {
                            if (selectedConfigType == "php.ini") {
                                ServerManager.savePhpIniContent(context, configEditorText)
                                if (phpRunning) {
                                    ServerManager.stopPhp()
                                    ServerManager.startPhp(context)
                                }
                            } else {
                                ServerManager.saveMyCnfContent(context, configEditorText)
                                if (mysqlRunning) {
                                    ServerManager.stopMysql()
                                    ServerManager.startMysql(context)
                                }
                            }
                            configSavedMsg = "$selectedConfigType disimpan & layanan terkait di-restart."
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Simpan & Terapkan")
                    }
                }
            }
        }
    }
}

@Composable
fun ServerLogsTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logs by ServerManager.logs.collectAsState()
    var filter by remember { mutableStateOf("ALL") }
    var copiedFeedback by remember { mutableStateOf(false) }

    val filteredLogs = remember(logs, filter) {
        if (filter == "ALL") logs else logs.filter { it.source == filter }
    }

    fun copyToClipboard(label: String, text: String, toastMessage: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("ALL", "PHP", "MYSQL", "SYS").forEach { tag ->
                    FilterChip(
                        selected = filter == tag,
                        onClick = { filter = tag },
                        label = { Text(tag, fontSize = 12.sp) }
                    )
                }
            }

            FilledTonalButton(
                enabled = filteredLogs.isNotEmpty(),
                onClick = {
                    val allText = filteredLogs.joinToString("\n") {
                        "[${it.timestamp}] [${it.source}] ${it.message}"
                    }
                    copyToClipboard(
                        label = "PocketPHP Logs ($filter)",
                        text = allText,
                        toastMessage = "Semua log ($filter) berhasil disalin (${filteredLogs.size} baris)"
                    )
                    copiedFeedback = true
                    scope.launch {
                        delay(1500L)
                        copiedFeedback = false
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = if (copiedFeedback) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = "Salin Log",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copiedFeedback) "Tersalin" else "Salin Log",
                    fontSize = 12.sp
                )
            }

            IconButton(onClick = { ServerManager.clearLogs() }) {
                Icon(Icons.Default.DeleteSweep, contentDescription = "Hapus Log")
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF101214), RoundedCornerShape(8.dp))
                .padding(8.dp)
        ) {
            items(filteredLogs) { entry ->
                val lineText = "[${entry.timestamp}] [${entry.source}] ${entry.message}"
                val color = when {
                    entry.isError -> Color(0xFFFF6B6B)
                    entry.source == "PHP" -> Color(0xFF64B5F6)
                    entry.source == "MYSQL" -> Color(0xFF81C784)
                    else -> Color(0xFFB0BEC5)
                }
                Text(
                    text = lineText,
                    color = color,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            copyToClipboard(
                                label = "Log Entry",
                                text = lineText,
                                toastMessage = "Baris log disalin ke clipboard"
                            )
                        }
                        .padding(vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
fun SqlConsoleTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sqlInput by remember { mutableStateOf("SHOW DATABASES;") }
    var result by remember { mutableStateOf<SqlResult?>(null) }
    var isExecuting by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val presets = listOf(
                "SHOW DATABASES;",
                "SELECT VERSION();",
                "CREATE DATABASE db_project;",
                "USE db_project; SHOW TABLES;"
            )
            presets.forEach { preset ->
                AssistChip(
                    onClick = { sqlInput = preset },
                    label = { Text(preset, fontSize = 11.sp) }
                )
            }
        }

        OutlinedTextField(
            value = sqlInput,
            onValueChange = { sqlInput = it },
            modifier = Modifier.fillMaxWidth().height(120.dp),
            label = { Text("Tulis SQL Query") },
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        )

        Button(
            onClick = {
                scope.launch {
                    isExecuting = true
                    result = ServerManager.executeSql(context, sqlInput)
                    isExecuting = false
                }
            },
            enabled = !isExecuting && sqlInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text(if (isExecuting) "Mengeksekusi..." else "Jalankan SQL Query")
        }

        result?.let { res ->
            Text(
                text = "${res.message} (${res.executionTimeMs} ms)",
                color = if (res.success) Color(0xFF4CAF50) else Color(0xFFFF6B6B),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            if (res.columns.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF14171A))
                        .horizontalScroll(rememberScrollState())
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp)
                ) {
                    Column {
                        Row(modifier = Modifier.background(Color(0xFF263238))) {
                            res.columns.forEach { col ->
                                Text(
                                    text = col,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    modifier = Modifier.width(140.dp).padding(8.dp)
                                )
                            }
                        }
                        res.rows.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.background(
                                    if (idx % 2 == 0) Color(0xFF1A1E22) else Color(0xFF14171A)
                                )
                            ) {
                                row.forEach { cell ->
                                    Text(
                                        text = cell,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        modifier = Modifier.width(140.dp).padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticsTab() {
    val context = LocalContext.current
    var data by remember { mutableStateOf(DeviceDiagnostics.collect(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            data = DeviceDiagnostics.collect(context)
            delay(1500L)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Identitas Perangkat", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Nama Perangkat: ${data.deviceName}")
                Text("Brand / Model: ${data.manufacturerModel}")
                Text("Codename: ${data.codename}")
                Text("SoC / Hardware: ${data.socHardware}")
                Text("OS: ${data.androidVersion}")
                Text("Kernel: ${data.kernelVersion}", fontSize = 12.sp)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Penggunaan RAM", fontWeight = FontWeight.Bold)
                    Text("${data.ramUsedMb} MB / ${data.ramTotalMb} MB (${(data.ramPercent * 100).toInt()}%)")
                }
                LinearProgressIndicator(
                    progress = { data.ramPercent },
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Penyimpanan Internal", fontWeight = FontWeight.Bold)
                    Text(
                        String.format(
                            Locale.US,
                            "%.1f GB / %.1f GB (%d%%)",
                            data.storageUsedGb, data.storageTotalGb, (data.storagePercent * 100).toInt()
                        )
                    )
                }
                LinearProgressIndicator(
                    progress = { data.storagePercent },
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Baterai (${data.batteryStatus})", fontWeight = FontWeight.Bold)
                    Text("${data.batteryPercent}% • ${data.batteryTempCelsius}°C")
                }
                LinearProgressIndicator(
                    progress = { data.batteryPercent / 100f },
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                )
                Text("Kesehatan: ${data.batteryHealth} | Tegangan: ${data.batteryVoltageMv} mV", fontSize = 12.sp)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Status Thermal & Sensor Suhu", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Thermal State: ${data.thermalStatusLabel}", fontWeight = FontWeight.SemiBold)
                if (data.thermalZones.isEmpty()) {
                    Text("Sensor thermal sistem dibatasi oleh vendor kernel.", fontSize = 12.sp)
                } else {
                    data.thermalZones.forEach { zone ->
                        Text(
                            String.format(Locale.US, "• %s: %.1f °C", zone.name, zone.tempCelsius),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("CPU (${data.cpuCores} Core • ${data.cpuAbi})", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                data.cpuFrequenciesMhz.forEach { freq ->
                    Text(freq, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }
    }
}


@Composable
fun DeveloperInfoTab() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        Image(
            painter = painterResource(id = R.drawable.app_logo),
            contentDescription = "Logo PocketPHP & MySQL Server",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(136.dp)
                .clip(RoundedCornerShape(26.dp))
                .border(
                    BorderStroke(2.dp, Color(0xFF7C4DFF)),
                    RoundedCornerShape(26.dp)
                )
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "PocketPHP & MySQL Server",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Versi 1.0.0 • Ar Dev",
                fontSize = 13.sp,
                color = Color(0xFF90CAF9)
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Informasi Developer",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary
                )

                HorizontalDivider(color = Color(0xFF2E343B))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Nama Developer", fontSize = 12.sp, color = Color(0xFF90A4AE))
                    Text(
                        text = "Ardy Lasro Ganda Sihombing",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Brand / Studio", fontSize = 12.sp, color = Color(0xFF90A4AE))
                    Text(
                        text = "Ar Dev",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Tanggal Dibuat", fontSize = 12.sp, color = Color(0xFF90A4AE))
                    Text(
                        text = "Create 2026, 30 Nov",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
