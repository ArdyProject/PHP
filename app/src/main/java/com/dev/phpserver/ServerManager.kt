package com.dev.phpserver

import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipInputStream

data class LogEntry(
    val timestamp: String,
    val source: String,
    val message: String,
    val isError: Boolean = false
)

data class SqlResult(
    val success: Boolean,
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val message: String = "",
    val executionTimeMs: Long = 0
)

object ServerManager {
    private const val PREFS_NAME = "php_server_prefs"
    private const val KEY_ROOT_PATH = "document_root"
    private const val KEY_AUTO_START = "auto_start"
    private const val KEY_PHP_PORT = "php_port"
    private const val KEY_MYSQL_PORT = "mysql_port"
    private const val KEY_ONBOARDING_SEEN = "onboarding_seen"

    private var appContext: Context? = null

    private var phpProcess: Process? = null
    private var mysqlProcess: Process? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _isPhpRunning = MutableStateFlow(false)
    val isPhpRunning = _isPhpRunning.asStateFlow()

    private val _isMysqlRunning = MutableStateFlow(false)
    val isMysqlRunning = _isMysqlRunning.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs = _logs.asStateFlow()

    private val _documentRoot = MutableStateFlow("/storage/emulated/0/htdocs")
    val documentRoot = _documentRoot.asStateFlow()

    private val _phpPort = MutableStateFlow(8080)
    val phpPort = _phpPort.asStateFlow()

    private val _mysqlPort = MutableStateFlow(3306)
    val mysqlPort = _mysqlPort.asStateFlow()

    private val _pmaStatus = MutableStateFlow<String?>(null)
    val pmaStatus = _pmaStatus.asStateFlow()

    private val _isInstallingPma = MutableStateFlow(false)
    val isInstallingPma = _isInstallingPma.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaultRoot = File(Environment.getExternalStorageDirectory(), "htdocs").absolutePath
        _documentRoot.value = prefs.getString(KEY_ROOT_PATH, defaultRoot) ?: defaultRoot
        _phpPort.value = prefs.getInt(KEY_PHP_PORT, 8080)
        _mysqlPort.value = prefs.getInt(KEY_MYSQL_PORT, 3306)

        ensureDefaultWebRoot(_documentRoot.value)
        ensureDefaultConfigs(context)
    }

    fun isOnboardingSeen(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_SEEN, false)

    fun setOnboardingSeen(context: Context, seen: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ONBOARDING_SEEN, seen).apply()
    }

    fun isAutoStartEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_START, true)

    fun setAutoStart(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_START, enabled).apply()
    }

    fun getPhpPort(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_PHP_PORT, 8080)

    fun getMysqlPort(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_MYSQL_PORT, 3306)

    fun updatePorts(context: Context, newPhpPort: Int, newMysqlPort: Int) {
        val validPhp = newPhpPort.coerceIn(1024, 65535)
        val validMysql = newMysqlPort.coerceIn(1024, 65535)

        _phpPort.value = validPhp
        _mysqlPort.value = validMysql

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PHP_PORT, validPhp)
            .putInt(KEY_MYSQL_PORT, validMysql)
            .apply()

        val phpIni = getPhpIniContent(context).replace(
            Regex("""mysqli\.default_port\s*=\s*\d+"""),
            "mysqli.default_port = $validMysql"
        )
        savePhpIniContent(context, phpIni)

        val myCnf = getMyCnfContent(context).replace(
            Regex("""(?m)^port\s*=\s*\d+"""),
            "port = $validMysql"
        )
        saveMyCnfContent(context, myCnf)

        val pmaDir = File(_documentRoot.value, "phpmyadmin")
        if (pmaDir.exists()) {
            writePmaConfig(context, pmaDir, validMysql)
        }

        addLog("SYS", "Port diperbarui -> PHP: $validPhp | MySQL: $validMysql")

        if (_isPhpRunning.value || _isMysqlRunning.value) {
            stopAll()
            startAll(context)
        }
    }

    private fun getConfigFile(context: Context, filename: String): File {
        val dir = File(context.filesDir, "config").apply { mkdirs() }
        return File(dir, filename)
    }

    fun getDefaultPhpIni(context: Context): String {
        val tmpPath = context.cacheDir.absolutePath
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val mysqlPort = getMysqlPort(context)
        val extLines = try {
            context.assets.open("php_extensions.txt").bufferedReader().readLines()
                .filter { it.isNotBlank() && !it.contains("opcache") }
                .joinToString("\n") { "extension=$it" }
        } catch (_: Exception) { "" }
        return """
            memory_limit = 256M
            upload_max_filesize = 64M
            post_max_size = 64M
            max_execution_time = 120
            display_errors = On
            error_reporting = E_ALL
            extension_dir = "$nativeDir"
            $extLines
            sys_temp_dir = "$tmpPath"
            session.save_path = "$tmpPath"
            upload_tmp_dir = "$tmpPath"
            opcache.enable = 0
            opcache.enable_cli = 0
            opcache.lockfile_path = "$tmpPath"
            opcache.file_cache = "$tmpPath"
            openssl.capath = "/system/etc/security/cacerts"
            mysqli.default_host = 127.0.0.1
            mysqli.default_port = $mysqlPort
            mysqli.default_user = root
            pdo_mysql.default_socket =
        """.trimIndent()
    }

    fun getDefaultMyCnf(context: Context): String {
        val mysqlDataDir = File(context.filesDir, "mysql_data").apply { mkdirs() }
        val tmpDir = File(context.cacheDir, "mysql_tmp").apply { mkdirs() }
        val shareDir = File(context.filesDir, "mysql_share").apply { mkdirs() }
        val mysqlPort = getMysqlPort(context)
        val sockPath = File(tmpDir, "mysqld.sock").absolutePath
        val pidPath = File(tmpDir, "mysqld.pid").absolutePath
        return """
            [client]
            port = $mysqlPort
            socket = $sockPath

            [mysqld]
            datadir = ${mysqlDataDir.absolutePath}
            tmpdir = ${tmpDir.absolutePath}
            socket = $sockPath
            pid-file = $pidPath
            lc-messages-dir = ${shareDir.absolutePath}
            port = $mysqlPort
            bind-address = 127.0.0.1
            skip-grant-tables
            skip-name-resolve
            performance-schema = OFF
            innodb-buffer-pool-size = 64M
            max-connections = 30
            character-set-server = utf8mb4
            collation-server = utf8mb4_unicode_ci
        """.trimIndent()
    }

    private fun ensureDefaultConfigs(context: Context) {
        val errmsgTarget = File(context.filesDir, "mysql_share/english/errmsg.sys")
        if (!errmsgTarget.exists()) {
            try {
                errmsgTarget.parentFile?.mkdirs()
                context.assets.open("mysql_share/english/errmsg.sys").use { input ->
                    errmsgTarget.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
                addLog("MYSQL", "Info errmsg.sys: ${e.message}", isError = false)
            }
        }

        val phpIni = getConfigFile(context, "php.ini")
        if (!phpIni.exists() || !phpIni.readText().contains("opcache.lockfile_path")) {
            phpIni.writeText(getDefaultPhpIni(context))
        }

        val myCnf = getConfigFile(context, "my.cnf")
        if (!myCnf.exists() || !myCnf.readText().contains("socket =")) {
            myCnf.writeText(getDefaultMyCnf(context))
        }
    }

    fun getPhpIniContent(context: Context): String {
        ensureDefaultConfigs(context)
        return getConfigFile(context, "php.ini").readText()
    }

    fun savePhpIniContent(context: Context, content: String) {
        getConfigFile(context, "php.ini").writeText(content)
        addLog("SYS", "Konfigurasi php.ini disimpan.")
    }

    fun getMyCnfContent(context: Context): String {
        ensureDefaultConfigs(context)
        return getConfigFile(context, "my.cnf").readText()
    }

    fun saveMyCnfContent(context: Context, content: String) {
        getConfigFile(context, "my.cnf").writeText(content)
        addLog("SYS", "Konfigurasi my.cnf disimpan.")
    }

    fun isPhpMyAdminInstalled(): Boolean =
        File(_documentRoot.value, "phpmyadmin/index.php").exists()

    fun installPhpMyAdmin(context: Context) {
        if (_isInstallingPma.value) return
        _isInstallingPma.value = true
        _pmaStatus.value = "Menghubungi server phpMyAdmin..."

        scope.launch {
            try {
                val url = URL("https://www.phpmyadmin.net/downloads/phpMyAdmin-latest-english.zip")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                conn.connect()

                val totalBytes = conn.contentLength
                val targetDir = File(_documentRoot.value, "phpmyadmin")
                if (targetDir.exists()) {
                    _pmaStatus.value = "Membersihkan instalasi lama..."
                    targetDir.deleteRecursively()
                }
                targetDir.mkdirs()

                val targetCanonical = targetDir.canonicalPath
                var downloadedBytes = 0L
                var fileCount = 0

                ZipInputStream(BufferedInputStream(conn.inputStream)).use { zis ->
                    var entry = zis.nextEntry
                    val buffer = ByteArray(8192)
                    while (entry != null) {
                        val relativePath = entry.name.substringAfter("/", "")
                        if (relativePath.isNotEmpty()) {
                            val outFile = File(targetDir, relativePath)
                            if (outFile.canonicalPath.startsWith(targetCanonical)) {
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    outFile.outputStream().use { out ->
                                        var len: Int
                                        while (zis.read(buffer).also { len = it } > 0) {
                                            out.write(buffer, 0, len)
                                            downloadedBytes += len
                                        }
                                    }
                                    fileCount++
                                    if (fileCount % 50 == 0) {
                                        val mb = String.format(Locale.US, "%.1f", downloadedBytes / (1024f * 1024f))
                                        val pct = if (totalBytes > 0) " (${(downloadedBytes * 100 / totalBytes)}%)" else ""
                                        _pmaStatus.value = "Mengekstrak phpMyAdmin... $mb MB$pct ($fileCount file)"
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                writePmaConfig(context, targetDir, getMysqlPort(context))
                _pmaStatus.value = "phpMyAdmin siap digunakan ($fileCount file terpasang)."
                addLog("SYS", "phpMyAdmin berhasil dipasang di ${targetDir.absolutePath}")
            } catch (e: Exception) {
                _pmaStatus.value = "Gagal memasang phpMyAdmin: ${e.message}"
                addLog("SYS", "Error install phpMyAdmin: ${e.message}", isError = true)
            } finally {
                _isInstallingPma.value = false
            }
        }
    }

    private fun writePmaConfig(context: Context, pmaDir: File, mysqlPort: Int) {
        val tempDir = File(context.cacheDir, "pma_tmp").apply { mkdirs() }.absolutePath
        val configPhp = File(pmaDir, "config.inc.php")
        configPhp.writeText(
            """
            <?php
            declare(strict_types=1);
            ${'$'}cfg['blowfish_secret'] = 'PocketPhpServerSecretKey2026!@#';
            ${'$'}i = 1;
            ${'$'}cfg['Servers'][${'$'}i]['auth_type'] = 'config';
            ${'$'}cfg['Servers'][${'$'}i]['host'] = '127.0.0.1';
            ${'$'}cfg['Servers'][${'$'}i]['port'] = '$mysqlPort';
            ${'$'}cfg['Servers'][${'$'}i]['connect_type'] = 'tcp';
            ${'$'}cfg['Servers'][${'$'}i]['user'] = 'root';
            ${'$'}cfg['Servers'][${'$'}i]['password'] = '';
            ${'$'}cfg['Servers'][${'$'}i]['AllowNoPassword'] = true;
            ${'$'}cfg['TempDir'] = '$tempDir';
            ${'$'}cfg['CheckConfigurationPermissions'] = false;
            """.trimIndent()
        )
    }

    fun setDocumentRootFromUri(context: Context, treeUri: Uri) {
        val resolvedPath = resolveTreeUriToPath(treeUri) ?: return
        _documentRoot.value = resolvedPath
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ROOT_PATH, resolvedPath).apply()
        ensureDefaultWebRoot(resolvedPath)
        addLog("SYS", "DocumentRoot diubah ke: $resolvedPath")

        if (_isPhpRunning.value) {
            stopPhp()
            startPhp(context)
        }
    }

    private fun resolveTreeUriToPath(uri: Uri): String? {
        val docId = uri.lastPathSegment ?: return null
        val parts = docId.split(":")
        return when {
            parts.size == 2 && parts[0].equals("primary", ignoreCase = true) ->
                "${Environment.getExternalStorageDirectory().absolutePath}/${parts[1]}"
            parts.size == 1 && parts[0].equals("primary", ignoreCase = true) ->
                Environment.getExternalStorageDirectory().absolutePath
            parts.size == 2 -> "/storage/${parts[0]}/${parts[1]}"
            else -> null
        }
    }

    private fun ensureDefaultWebRoot(path: String) {
        try {
            val dir = File(path)
            if (!dir.exists()) dir.mkdirs()
            val indexFile = File(dir, "index.php")
            if (!indexFile.exists()) {
                val mPort = _mysqlPort.value
                indexFile.writeText(
                    """
                    <?php
                    echo "<h2>PocketPHP Server Aktif!</h2>";
                    echo "<p>PHP Version: " . phpversion() . "</p>";
                    echo "<p>Document Root: " . ${'$'}_SERVER['DOCUMENT_ROOT'] . "</p>";
                    ${'$'}conn = @new mysqli('127.0.0.1', 'root', '', '', $mPort);
                    echo ${'$'}conn->connect_error 
                        ? "<p style='color:red'>MySQL: " . ${'$'}conn->connect_error . "</p>"
                        : "<p style='color:green'>MySQL Terkoneksi (Server: " . ${'$'}conn->server_info . ")</p>";
                    if (is_dir(__DIR__ . '/phpmyadmin')) {
                        echo "<p><a href='/phpmyadmin'>Buka phpMyAdmin</a></p>";
                    }
                    ?>
                    """.trimIndent()
                )
            }
        } catch (e: Exception) {
            addLog("SYS", "Gagal membuat folder root: ${e.message}", isError = true)
        }
    }

    fun startAll(context: Context) {
        startMysql(context)
        startPhp(context)
    }

    fun stopAll() {
        stopPhp()
        stopMysql()
    }

    fun startPhp(context: Context) {
        if (_isPhpRunning.value) return
        scope.launch {
            try {
                ensureDefaultConfigs(context)
                val nativeDir = context.applicationInfo.nativeLibraryDir
                val phpBin = File(nativeDir, "libphp.so")
                if (!phpBin.exists()) {
                    addLog("PHP", "Binary libphp.so tidak ditemukan di $nativeDir", isError = true)
                    return@launch
                }

                val phpIni = getConfigFile(context, "php.ini")
                val port = getPhpPort(context)
                val root = _documentRoot.value

                val pb = ProcessBuilder(
                    phpBin.absolutePath,
                    "-c", phpIni.absolutePath,
                    "-S", "0.0.0.0:$port",
                    "-t", root
                )
                pb.environment()["LD_LIBRARY_PATH"] = nativeDir
                pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
                pb.directory(File(root))

                phpProcess = pb.start()
                _isPhpRunning.value = true
                appContext?.let { ServerForegroundService.refreshNotification(it) }
                addLog("PHP", "PHP Server berjalan di http://0.0.0.0:$port (Root: $root)")

                streamOutput(phpProcess!!, "PHP") {
                    _isPhpRunning.value = false
                    addLog("PHP", "Proses PHP berhenti.")
                }
            } catch (e: Exception) {
                _isPhpRunning.value = false
                addLog("PHP", "Error start PHP: ${e.message}", isError = true)
            }
        }
    }

    fun stopPhp() {
        phpProcess?.destroy()
        phpProcess = null
        _isPhpRunning.value = false
        appContext?.let { ServerForegroundService.refreshNotification(it) }
    }

    fun startMysql(context: Context) {
        if (_isMysqlRunning.value) return
        scope.launch {
            try {
                ensureDefaultConfigs(context)
                val nativeDir = context.applicationInfo.nativeLibraryDir
                val mysqldBin = File(nativeDir, "libmysqld.so")
                if (!mysqldBin.exists()) {
                    addLog("MYSQL", "Binary libmysqld.so tidak ditemukan di $nativeDir", isError = true)
                    return@launch
                }

                val mysqlDataDir = File(context.filesDir, "mysql_data").apply { mkdirs() }
                val tmpDir = File(context.cacheDir, "mysql_tmp").apply { mkdirs() }
                val myCnf = getConfigFile(context, "my.cnf")
                val port = getMysqlPort(context)

                if (!File(mysqlDataDir, "mysql").exists()) {
                    addLog("MYSQL", "Menginisialisasi database sistem MySQL pertama kali...")
                    val initPb = ProcessBuilder(
                        mysqldBin.absolutePath,
                        "--no-defaults",
                        "--initialize-insecure",
                        "--datadir=${mysqlDataDir.absolutePath}",
                        "--tmpdir=${tmpDir.absolutePath}"
                    )
                    initPb.environment()["LD_LIBRARY_PATH"] = nativeDir
                    initPb.start().waitFor()
                    addLog("MYSQL", "Inisialisasi database selesai (User: root, Password: kosong).")
                }

                val pb = ProcessBuilder(
                    mysqldBin.absolutePath,
                    "--defaults-file=${myCnf.absolutePath}"
                )
                pb.environment()["LD_LIBRARY_PATH"] = nativeDir

                mysqlProcess = pb.start()
                _isMysqlRunning.value = true
                appContext?.let { ServerForegroundService.refreshNotification(it) }
                addLog("MYSQL", "MySQL/MariaDB aktif di 127.0.0.1:$port")

                streamOutput(mysqlProcess!!, "MYSQL") {
                    _isMysqlRunning.value = false
                    addLog("MYSQL", "Proses MySQL berhenti.")
                }
            } catch (e: Exception) {
                _isMysqlRunning.value = false
                addLog("MYSQL", "Error start MySQL: ${e.message}", isError = true)
            }
        }
    }

    fun stopMysql() {
        mysqlProcess?.destroy()
        mysqlProcess = null
        _isMysqlRunning.value = false
        appContext?.let { ServerForegroundService.refreshNotification(it) }
    }

    suspend fun executeSql(context: Context, query: String): SqlResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        if (!_isMysqlRunning.value) {
            return@withContext SqlResult(false, message = "MySQL belum aktif. Jalankan server MySQL terlebih dahulu.")
        }

        val nativeDir = context.applicationInfo.nativeLibraryDir
        val phpBin = File(nativeDir, "libphp.so")
        val port = getMysqlPort(context)

        val runnerScript = """
            ${'$'}q = base64_decode(${'$'}argv[1]);
            ${'$'}mysqli = @new mysqli('127.0.0.1', 'root', '', '', $port);
            if (${'$'}mysqli->connect_error) {
                echo json_encode(['ok' => false, 'msg' => ${'$'}mysqli->connect_error]);
                exit;
            }
            ${'$'}res = @${'$'}mysqli->query(${'$'}q);
            if (${'$'}res === false) {
                echo json_encode(['ok' => false, 'msg' => ${'$'}mysqli->error]);
            } elseif (${'$'}res === true) {
                echo json_encode(['ok' => true, 'msg' => 'Query berhasil. Affected rows: ' . ${'$'}mysqli->affected_rows]);
            } else {
                ${'$'}cols = [];
                while (${'$'}f = ${'$'}res->fetch_field()) { ${'$'}cols[] = ${'$'}f->name; }
                ${'$'}rows = [];
                while (${'$'}r = ${'$'}res->fetch_row()) {
                    ${'$'}rows[] = array_map(fn(${'$'}v) => ${'$'}v === null ? 'NULL' : (string)${'$'}v, ${'$'}r);
                }
                echo json_encode(['ok' => true, 'cols' => ${'$'}cols, 'rows' => ${'$'}rows, 'msg' => count(${'$'}rows) . ' baris ditemukan.']);
            }
        """.trimIndent()

        try {
            val encodedQuery = android.util.Base64.encodeToString(
                query.toByteArray(Charsets.UTF_8),
                android.util.Base64.NO_WRAP
            )
            val phpIni = getConfigFile(context, "php.ini")
            val pb = ProcessBuilder(phpBin.absolutePath, "-c", phpIni.absolutePath, "-r", runnerScript, encodedQuery)
            pb.environment()["LD_LIBRARY_PATH"] = nativeDir
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            val proc = pb.start()
            val rawOutput = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()

            val elapsed = System.currentTimeMillis() - startTime
            val json = JSONObject(rawOutput)
            val ok = json.optBoolean("ok", false)
            val msg = json.optString("msg", "")

            val cols = mutableListOf<String>()
            val rows = mutableListOf<List<String>>()
            if (json.has("cols")) {
                val colArr = json.getJSONArray("cols")
                for (i in 0 until colArr.length()) cols.add(colArr.getString(i))
            }
            if (json.has("rows")) {
                val rowArr = json.getJSONArray("rows")
                for (i in 0 until rowArr.length()) {
                    val r = rowArr.getJSONArray(i)
                    val rowList = mutableListOf<String>()
                    for (j in 0 until r.length()) rowList.add(r.getString(j))
                    rows.add(rowList)
                }
            }
            SqlResult(ok, cols, rows, msg, elapsed)
        } catch (e: Exception) {
            SqlResult(false, message = "Gagal mengeksekusi query: ${e.message}")
        }
    }

    private fun streamOutput(process: Process, source: String, onExit: () -> Unit) {
        scope.launch {
            val outJob = launch {
                BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                    lines.forEach { addLog(source, it, isError = false) }
                }
            }
            val errJob = launch {
                BufferedReader(InputStreamReader(process.errorStream)).useLines { lines ->
                    lines.forEach { addLog(source, it, isError = true) }
                }
            }
            process.waitFor()
            outJob.cancel()
            errJob.cancel()
            onExit()
        }
    }

    fun addLog(source: String, message: String, isError: Boolean = false) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val updated = (_logs.value + LogEntry(time, source, message, isError)).takeLast(500)
        _logs.value = updated
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun getLocalIpAddress(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }
}
