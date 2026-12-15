package app.momentmal.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.momentmal.ui.theme.MM

// Small building blocks shared by the "My cards" screens (same look as the settings screens).

@Composable
internal fun cardFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MM.Sage.copy(alpha = 0.5f), unfocusedBorderColor = MM.Border, cursorColor = MM.Sage,
)

@Composable
internal fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
internal fun LinkText(text: String, color: Color = MM.Sage, enabled: Boolean = true, onClick: () -> Unit) = Text(
    text, style = MaterialTheme.typography.labelLarge, color = if (enabled) color else MM.Muted.copy(alpha = 0.5f),
    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick)
        .padding(vertical = 6.dp, horizontal = 4.dp),
)

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
}
