package io.github.gerhartdergeile.blazeui

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.NumberFormat

@Volatile
private var lastPhoneStatus = PhoneStatus()

internal data class PhoneStatus(val airplane: Boolean = false, val carrier: String? = null, val signal: Float? = null, val wifi: Float? = null,
    val quiet: Boolean = false, val alarm: Boolean = false, val battery: Float? = null, val charging: Boolean = false, val saving: Boolean = false)

/**
 * The phone's own state as the line above the controls shows it, the default of a [BlazeControlCenter]: at the left signal,
 * carrier and Wi-Fi, at the right do not disturb, alarm, charge and battery. Android tells an app the Wi-Fi only with the
 * permission `ACCESS_NETWORK_STATE` in its manifest (granted without asking); without it that symbol is missing.
 */
@Composable
fun BlazeControlCenterStatus() {
    val context = LocalContext.current
    val active = LocalControlCenterVisible.current
    var status by remember { mutableStateOf(lastPhoneStatus) }
    LaunchedEffect(context, active) {
        if (!active) return@LaunchedEffect
        while (true) {
            val read = withContext(Dispatchers.IO) { readPhoneStatus(context) }
            lastPhoneStatus = read
            status = read
            delay(2000)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (status.airplane) ControlSymbol(BlazeSymbol.Airplane, 0.75f)
        else status.signal?.let { ControlSymbol(BlazeSymbol.Cellularbars.withVariableValue(it), 0.72f) }
        status.carrier?.takeIf { !status.airplane }?.let { BlazeText(it, style = BlazeTextStyle.Subheadline) }
        status.wifi?.let { ControlSymbol(BlazeSymbol.Wifi.withVariableValue(it), 0.8f) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (status.quiet) ControlSymbol(BlazeSymbol.MoonFill, 0.72f)
        if (status.alarm) ControlSymbol(BlazeSymbol.Alarm, 0.75f)
        status.battery?.let { charge ->
            val percent = NumberFormat.getPercentInstance(LocalConfiguration.current.locales[0]).format(charge)
            BlazeText(percent, style = BlazeTextStyle.Subheadline)
            StatusBattery(charge, status.charging, status.saving, percent)
        }
    }
}

@Composable
private fun StatusBattery(charge: Float, charging: Boolean, saving: Boolean, title: String) {
    val ink = when { charging -> Color(0xFF30D158); saving -> Color(0xFFFFD60A); charge <= 0.2f -> Color(0xFFFF453A); else -> Color.White }
    Canvas(Modifier.size(30.dp, 14.dp).semantics { contentDescription = title }) {
        val k = density; val body = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, 27f * k, 14f * k), CornerRadius(4.6f * k))) }
        drawPath(body, Color.White.copy(alpha = 0.4f))
        clipPath(body) { drawRect(ink, size = Size(27f * k * charge.coerceIn(0f, 1f), 14f * k)) }
        drawArc(Color.White.copy(alpha = if (charge >= 0.995f) 1f else 0.4f), -90f, 180f, true, Offset(26.4f * k, 4.7f * k), Size(3.6f * k, 4.6f * k))
        if (charging) {
            val bolt = Path().apply {
                moveTo(15.6f * k, 1.6f * k); lineTo(9.4f * k, 8f * k); lineTo(13f * k, 8f * k); lineTo(11.6f * k, 12.6f * k); lineTo(17.8f * k, 6.2f * k); lineTo(14.2f * k, 6.2f * k); close()
            }
            drawPath(bolt, Color.Black.copy(alpha = 0.35f), style = Stroke(1.6f * k, join = StrokeJoin.Round)); drawPath(bolt, Color.White)
        }
    }
}

@SuppressLint("MissingPermission")
internal fun readPhoneStatus(context: Context): PhoneStatus {
    fun <T> ask(read: () -> T?): T? = try { read() } catch (_: SecurityException) { null } catch (_: UnsupportedOperationException) { null }
    val battery = ask { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val level = battery?.let { val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val m = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1); if (l >= 0 && m > 0) l / m.toFloat() else null }
    val phone = context.getSystemService(TelephonyManager::class.java)
    val sim = ask { phone?.simState } == TelephonyManager.SIM_STATE_READY
    val wifi = if (context.checkSelfPermission(Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) null else ask {
        val net = context.getSystemService(ConnectivityManager::class.java)
        net?.getNetworkCapabilities(net.activeNetwork)?.takeIf { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }?.let { wifiShare(it.signalStrength) }
    }
    return PhoneStatus(
        airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0,
        carrier = if (sim) ask { phone?.networkOperatorName }?.takeIf { it.isNotBlank() } else null,
        signal = if (sim) ask { phone?.signalStrength?.level }?.let { (it / 4f).coerceIn(0f, 1f) } else null,
        wifi = wifi,
        quiet = (ask { context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter } ?: 0) > NotificationManager.INTERRUPTION_FILTER_ALL,
        alarm = ask { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock } != null,
        battery = level,
        charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
        saving = ask { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode } == true,
    )
}

@Suppress("DEPRECATION")
private fun wifiShare(dbm: Int): Float = if (dbm == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) 1f else (WifiManager.calculateSignalLevel(dbm, 3) + 1) / 3f
