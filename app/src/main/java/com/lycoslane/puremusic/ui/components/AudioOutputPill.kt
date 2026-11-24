package com.lycoslane.puremusic.ui.components

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class AudioRouteDisplay(
    val label: String,
    val icon: ImageVector
)

private fun detectActiveAudioRoute(context: Context): AudioRouteDisplay {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ?: return AudioRouteDisplay("Phone Speaker", Icons.Rounded.Speaker)
    val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

    val btDevice = outputs.firstOrNull { dev ->
        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= 31 &&
                (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET || dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
    if (btDevice != null) {
        val name = btDevice.productName?.toString()?.trim().orEmpty().ifBlank { "Bluetooth" }
        return AudioRouteDisplay(name, Icons.Rounded.BluetoothAudio)
    }

    val wired = outputs.firstOrNull { dev ->
        dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }
    if (wired != null) {
        val name = wired.productName?.toString()?.trim().orEmpty().ifBlank { "Headphones" }
        return AudioRouteDisplay(name, Icons.Rounded.Headphones)
    }

    return AudioRouteDisplay("Phone Speaker", Icons.Rounded.Speaker)
}

@Composable
fun AudioOutputPill(
    trackKey: Long?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var route by androidx.compose.runtime.remember(trackKey) {
        androidx.compose.runtime.mutableStateOf(detectActiveAudioRoute(context))
    }

    androidx.compose.runtime.DisposableEffect(context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val callback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                route = detectActiveAudioRoute(context)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                route = detectActiveAudioRoute(context)
            }
        }
        am?.registerAudioDeviceCallback(callback, null)
        onDispose {
            am?.unregisterAudioDeviceCallback(callback)
        }
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_SAME,
                AudioManager.FLAG_SHOW_UI
            )
        },
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = route.icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = route.label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
