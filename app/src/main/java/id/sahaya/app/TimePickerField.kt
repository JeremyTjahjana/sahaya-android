package id.sahaya.app

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.util.Locale

@Composable
internal fun TimePickerField(
    label: String,
    value: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    separator: Char = ':',
    tag: String? = null,
    isError: Boolean = false,
) {
    val context = LocalContext.current
    val parsed = runCatching {
        val parts = value.trim().replace('.', ':').split(':')
        if (parts.size == 2) LocalTime.of(parts[0].toInt(), parts[1].toInt()) else null
    }.getOrNull() ?: LocalTime.of(7, 0)
    Column(modifier) {
        if (label.isNotBlank()) {
            Txt(label, 12, color = Color(0xFF4F6255))
            Gap(4)
        }
        Surface(
            onClick = {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        onSelect(String.format(Locale.ROOT, "%02d%c%02d", hour, separator, minute))
                    },
                    parsed.hour,
                    parsed.minute,
                    true,
                ).show()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).let { if (tag != null) it.testTag(tag) else it },
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(1.dp, if (isError) Color(0xFF9A2D22) else Color(0xFFB7C7BC)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Txt(value.ifBlank { "Pilih jam" }, 15, true, color = if (value.isBlank()) Color(0xFF7B8E81) else Color(0xFF1A2E22))
                NavGlyph(7, Color(0xFF11663B))
            }
        }
    }
}
