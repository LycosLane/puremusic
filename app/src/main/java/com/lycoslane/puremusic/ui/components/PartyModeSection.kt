package com.lycoslane.puremusic.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lycoslane.puremusic.R
import kotlin.math.roundToInt

@Composable
fun PartyModeControlsSection(
    enabled: Boolean,
    crossfadeSeconds: Int,
    bpmMatchEnabled: Boolean,
    onUpdate: (enabled: Boolean, crossfadeSeconds: Int, bpmMatchEnabled: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.party_mode_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.party_mode_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { onUpdate(it, crossfadeSeconds, bpmMatchEnabled) }
            )
        }

        if (enabled) {
            Text(
                text = stringResource(R.string.party_mode_crossfade_label, crossfadeSeconds),
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = crossfadeSeconds.toFloat(),
                onValueChange = { v -> onUpdate(true, v.roundToInt().coerceIn(2, 15), bpmMatchEnabled) },
                valueRange = 2f..15f,
                steps = 12
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.party_mode_bpm_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.party_mode_bpm_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = bpmMatchEnabled,
                    onCheckedChange = { onUpdate(true, crossfadeSeconds, it) }
                )
            }
        }
    }
}
