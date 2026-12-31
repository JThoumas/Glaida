package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.SongOrder
import app.glaida.data.SongSort
import app.glaida.data.SongView
import app.glaida.ui.common.ChipSection
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.SwitchLine

/** How every folder sorts and shows its songs, and the [order] of this one. A choice shows in the list right away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderViewSheet(order: SongOrder, onSort: (SongSort) -> Unit, onDismiss: () -> Unit) {
    val st = LocalSettingsState.current
    val custom = order.sort == SongSort.Custom
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.Gutter).padding(bottom = Dimens.Gutter),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            Column {
                Text(stringResource(R.string.view_options), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.view_options_text),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                ChipSection(stringResource(R.string.sort_by), SongSort.entries.map { it to stringResource(it.label) }, order.sort, onSort)
                if (custom) Text(
                    stringResource(R.string.custom_order_text),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchLine(stringResource(R.string.reverse_order), order.reverse, enabled = !custom) { st.set(P.songSortReverse, it) }
            }
            Column {
                Text(stringResource(R.string.layout), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                SwitchLine(stringResource(R.string.small_title_bar), st[P.compactHeader]) { st.set(P.compactHeader, it) }
                SwitchLine(stringResource(R.string.hide_artist_and_length), st[P.titlesOnly]) { st.set(P.titlesOnly, it) }
            }
            ChipSection(stringResource(R.string.view), SongView.entries.map { it to stringResource(it.label) }, SongView.of(st[P.songView])) { st.set(P.songView, it.id) }
        }
    }
}
