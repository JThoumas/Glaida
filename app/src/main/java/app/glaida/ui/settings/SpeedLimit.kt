package app.glaida.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.data.string
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.RowScaffold

/** Shows [P.rateLimit] and [P.maxRate] as one setting. */
internal object SpeedLimit {
    /** What [P.maxRate] holds, and its name. */
    val presets = listOf("500" to kb("500"), "1000" to mb(1), "2000" to mb(2), "5000" to mb(5), "10000" to mb(10))

    fun preset(rate: String) = presets.firstOrNull { it.first == rate.trim() }

    fun label(on: Boolean, rate: String): UiText =
        if (!on || rate.isBlank()) UiText(R.string.no_limit) else preset(rate)?.second ?: kb(rate.trim())

    private fun kb(n: String) = UiText(R.string.progress_speed, UiText(R.string.size_kb, n))
    private fun mb(n: Int) = UiText(R.string.progress_speed, UiText(R.string.size_mb, n))

    /** The number to save for what was typed, or null if it can't be a limit. */
    fun parse(text: String): String? = text.trim().toIntOrNull()?.takeIf { it > 0 }?.toString()
}

@Composable
internal fun SpeedLimitRow() {
    val st = LocalSettingsState.current
    val rate = st[P.maxRate]
    val limited = st[P.rateLimit] && rate.isNotBlank()
    val preset = if (limited) SpeedLimit.preset(rate) else null
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    fun limit(to: String) { st.set(P.maxRate, to); st.set(P.rateLimit, true) }

    RowScaffold(stringResource(R.string.speed_limit), SpeedLimit.label(st[P.rateLimit], rate).string(), onClick = { open = true }) {
        Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.no_limit)) },
                    trailingIcon = { if (!limited) Icon(Icons.Rounded.Check, null) },
                    onClick = { st.set(P.rateLimit, false); open = false },
                )
                SpeedLimit.presets.forEach { (value, label) ->
                    DropdownMenuItem(
                        text = { Text(label.string()) },
                        trailingIcon = { if (preset?.first == value) Icon(Icons.Rounded.Check, null) },
                        onClick = { limit(value); open = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.speed_limit_custom)) },
                    trailingIcon = { if (limited && preset == null) Icon(Icons.Rounded.Check, null) },
                    onClick = { open = false; editing = true },
                )
            }
        }
    }
    if (editing) {
        var text by remember { mutableStateOf(rate) }
        val value = SpeedLimit.parse(text)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.custom_speed_limit)) },
            text = {
                OutlinedTextField(
                    text, { text = it }, singleLine = true, suffix = { Text(stringResource(R.string.kb_per_second)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = { TextButton({ value?.let(::limit); editing = false }, enabled = value != null) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
