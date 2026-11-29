package com.dev.phpserver

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen() {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Server", "Logs", "SQL", "Config", "Device")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PocketPHP & MySQL Server", fontWeight = FontWeight.Bold) },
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
                        else -> Icons.Default.Memory
                    }
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, contentDescription = title) },
                        label = { Text(title, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> ServerControlTab()
                1 -> ServerLogsTab()
                2 -> SqlConsoleTab()
                3 -> ConfigAndToolsTab()
                4 -> DiagnosticsTab()
            }
        }
    }
}

@Composable
fun ServerControlTab() {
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
                Text("Kontrol Server Utama", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
    val logs by ServerManager.logs.collectAsState()
    var filter by remember { mutableStateOf("ALL") }

    val filteredLogs = remember(logs, filter) {
        if (filter == "ALL") logs else logs.filter { it.source == filter }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("ALL", "PHP", "MYSQL", "SYS").forEach { tag ->
                FilterChip(
                    selected = filter == tag,
                    onClick = { filter = tag },
                    label = { Text(tag) }
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { ServerManager.clearLogs() }) {
                Icon(Icons.Default.DeleteSweep, contentDescription = "Hapus Log")
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF101214))
                .padding(8.dp)
        ) {
            items(filteredLogs) { entry ->
                val color = when {
                    entry.isError -> Color(0xFFFF6B6B)
                    entry.source == "PHP" -> Color(0xFF64B5F6)
                    entry.source == "MYSQL" -> Color(0xFF81C784)
                    else -> Color(0xFFB0BEC5)
                }
                Text(
                    text = "[${entry.timestamp}] [${entry.source}] ${entry.message}",
                    color = color,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(vertical = 2.dp)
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
