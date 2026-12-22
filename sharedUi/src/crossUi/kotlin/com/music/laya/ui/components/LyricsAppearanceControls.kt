package com.music.laya.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.laya.data.settings.AppSettings
import kotlin.math.roundToInt

/** The same controls and preview on mobile and desktop, with each host's localized labels. */
@Composable
internal fun LyricsAppearanceControls(
    sizeLabel: String,
    weightLabel: String,
    providerLabel: String,
    preview: String,
    modifier: Modifier = Modifier,
) {
    val tuning = AppSettings.lyricsTuning
    val appearance by tuning.appearance.collectAsState()
    Column(modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            preview,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 34.sp * appearance.scale,
                lineHeight = 41.sp * appearance.scale,
                fontWeight = FontWeight(appearance.weight),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Text("$sizeLabel · ${appearance.sizePercent}%")
        Slider(
            value = appearance.sizePercent.toFloat(),
            onValueChange = { tuning.setAppearance(appearance.copy(sizePercent = it.roundToInt())) },
            valueRange = 75f..150f,
            steps = 14,
            modifier = Modifier.semantics { contentDescription = sizeLabel },
        )
        Text("$weightLabel · ${appearance.weight}")
        Slider(
            value = appearance.weight.toFloat(),
            onValueChange = { tuning.setAppearance(appearance.copy(weight = it.roundToInt())) },
            valueRange = 400f..900f,
            steps = 4,
            modifier = Modifier.semantics { contentDescription = weightLabel },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(providerLabel, modifier = Modifier.weight(1f))
            Switch(
                checked = appearance.showProvider,
                onCheckedChange = { tuning.setAppearance(appearance.copy(showProvider = it)) },
                modifier = Modifier.semantics { contentDescription = providerLabel },
            )
        }
    }
}
