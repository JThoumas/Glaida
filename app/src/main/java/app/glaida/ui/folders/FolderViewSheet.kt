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
                Text("View options", style = MaterialTheme.typography.titleLarge)
                Text(
                    "For all folders. Songs play in the order shown.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                ChipSection("Sort by", SongSort.entries.map { it to it.label }, order.sort, onSort)
                if (custom) Text(
                    "Only for this folder. Hold a song, then drag it by its handle.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchLine("Reverse", order.reverse, enabled = !custom) { st.set(P.songSortReverse, it) }
            }
            Column {
                Text("Layout", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                SwitchLine("Compact header", st[P.compactHeader]) { st.set(P.compactHeader, it) }
                SwitchLine("Show titles only", st[P.titlesOnly]) { st.set(P.titlesOnly, it) }
            }
            ChipSection("View as", SongView.entries.map { it to it.label }, SongView.of(st[P.songView])) { st.set(P.songView, it.id) }
        }
    }
}
