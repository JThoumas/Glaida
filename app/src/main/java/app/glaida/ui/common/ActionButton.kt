package app.glaida.ui.common

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** An icon with its name below, for a row of equal buttons. One that's off says [whyOff] when it's tapped, if there's a reason to give. */
@Composable
fun ActionButton(
    label: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, whyOff: String? = null, onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val color = LocalContentColor.current.enabledIf(enabled)
    val explain = whyOff?.takeIf { !enabled }
    Column(
        modifier.clip(MaterialTheme.shapes.medium)
            .clickable(enabled || explain != null, role = Role.Button) {
                if (explain == null) onClick() else Toast.makeText(ctx, explain, Toast.LENGTH_LONG).show()
            }
            .heightIn(min = 60.dp).padding(vertical = Dimens.Inner, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = color)
        // Some languages need two lines. A single word gets smaller instead, or it would be split anywhere.
        Text(
            label, style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
            maxLines = if (' ' in label) 2 else 1, autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelMedium.fontSize),
        )
    }
}
