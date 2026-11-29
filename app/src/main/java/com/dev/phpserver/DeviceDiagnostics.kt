package com.dev.phpserver

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.*
import java.io.File

data class ThermalZoneInfo(val name: String, val tempCelsius: Float)

data class DeviceDiagnosticsData(
    val deviceName: String,
    val manufacturerModel: String,
    val codename: String,
    val socHardware: String,
    val androidVersion: String,
    val kernelVersion: String,
    val cpuAbi: String,
    val cpuCores: Int,
    val cpuFrequenciesMhz: List<String>,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val ramPercent: Float,
    val storageUsedGb: Float,
    val storageTotalGb: Float,
    val storagePercent: Float,
    val batteryPercent: Int,
    val batteryStatus: String,
    val batteryHealth: String,
    val batteryTempCelsius: Float,
    val batteryVoltageMv: Int,
    val thermalStatusLabel: String,
    val thermalZones: List<ThermalZoneInfo>
)

object DeviceDiagnostics {
    fun collect(context: Context): DeviceDiagnosticsData {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val deviceName = "$manufacturer $model"
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MODEL} (${Build.HARDWARE})"
        } else {
            Build.HARDWARE
        }
        val androidVer = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val kernel = System.getProperty("os.version") ?: "Unknown"

        val cores = Runtime.getRuntime().availableProcessors()
        val abi = Build.SUPPORTED_ABIS.joinToString(", ")
        val coreFreqs = (0 until cores).map { idx ->
            val cur = readFirstLine("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")?.toLongOrNull()
            val max = readFirstLine("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")?.toLongOrNull()
            when {
                cur != null && max != null -> "Core $idx: ${cur / 1000} / ${max / 1000} MHz"
                cur != null -> "Core $idx: ${cur / 1000} MHz"
                else -> "Core $idx: Online"
            }
        }

        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024 * 1024)
        val availRamMb = memInfo.availMem / (1024 * 1024)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0)
        val ramPct = if (totalRamMb > 0) usedRamMb.toFloat() / totalRamMb else 0f

        val statFs = StatFs(Environment.getExternalStorageDirectory().path)
        val totalBytes = statFs.totalBytes
        val availBytes = statFs.availableBytes
        val usedBytes = (totalBytes - availBytes).coerceAtLeast(0)
        val totalStorageGb = totalBytes / (1024f * 1024f * 1024f)
        val usedStorageGb = usedBytes / (1024f * 1024f * 1024f)
        val storagePct = if (totalBytes > 0) usedBytes.toFloat() / totalBytes else 0f

        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: 0
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (scale > 0) (level * 100) / scale else 0
        val batTemp = (batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val batVolt = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0

        val batStatus = when (batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            else -> "Not Charging"
        }
        val batHealth = when (batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Baik (Good)"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat!"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Rusak"
            else -> "Normal"
        }

        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal (Optimal)"
                PowerManager.THERMAL_STATUS_LIGHT -> "Hangat Ringan (Light)"
                PowerManager.THERMAL_STATUS_MODERATE -> "Sedang (Moderate)"
                PowerManager.THERMAL_STATUS_SEVERE -> "Panas Tinggi (Severe)"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Kritis (Critical)"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Darurat (Emergency)"
                else -> "Normal"
            }
        } else "Android < 10"

        val zones = mutableListOf<ThermalZoneInfo>()
        File("/sys/class/thermal").listFiles()?.filter { it.name.startsWith("thermal_zone") }
            ?.sortedBy { it.name }
            ?.forEach { zone ->
                val type = readFirstLine("${zone.absolutePath}/type") ?: zone.name
                val rawTemp = readFirstLine("${zone.absolutePath}/temp")?.toFloatOrNull()
                if (rawTemp != null && rawTemp > 0) {
                    val celsius = if (rawTemp > 1000) rawTemp / 1000f else rawTemp
                    if (celsius in 15f..120f) {
                        zones.add(ThermalZoneInfo(type, celsius))
                    }
                }
            }

        return DeviceDiagnosticsData(
            deviceName = deviceName,
            manufacturerModel = "$manufacturer / $model",
            codename = Build.DEVICE,
            socHardware = soc,
            androidVersion = androidVer,
            kernelVersion = kernel,
            cpuAbi = abi,
            cpuCores = cores,
            cpuFrequenciesMhz = coreFreqs,
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            ramPercent = ramPct,
            storageUsedGb = usedStorageGb,
            storageTotalGb = totalStorageGb,
            storagePercent = storagePct,
            batteryPercent = batPct,
            batteryStatus = batStatus,
            batteryHealth = batHealth,
            batteryTempCelsius = batTemp,
            batteryVoltageMv = batVolt,
            thermalStatusLabel = thermalLabel,
            thermalZones = zones.take(8)
        )
    }

    private fun readFirstLine(path: String): String? = try {
        File(path).takeIf { it.canRead() }?.bufferedReader()?.use { it.readLine()?.trim() }
    } catch (_: Exception) {
        null
    }
}
