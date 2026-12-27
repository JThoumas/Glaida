package app.glaida.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.glaida.data.db.Destination
import app.glaida.ui.common.ChipSection
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.SwitchLine

/** Everything History can be narrowed down or sorted by. A choice shows in the list right away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryFilterSheet(filter: HistoryFilter, folders: List<Destination>, onChange: (HistoryFilter) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Dimens.Gutter).padding(bottom = Dimens.Gutter),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Filter and sort", style = MaterialTheme.typography.titleLarge)
                TextButton({ onChange(HistoryFilter()) }, enabled = filter.on) { Text("Reset") }
            }
            ChipSection("Type", listOf(null to "Any", false to "Audio", true to "Video"), filter.video) { onChange(filter.copy(video = it)) }
            Column {
                ChipSection("Sort by", listOf(Sort.Date to "Date", Sort.Title to "Title"), filter.sort) { onChange(filter.copy(sort = it)) }
                SwitchLine("Reverse order", filter.reverse) { onChange(filter.copy(reverse = it)) }
            }
            ChipSection(
                "Time", listOf(Time.Any to "Any time", Time.Today to "Today", Time.Week to "Last 7 days", Time.Month to "Last 30 days"), filter.time,
            ) { onChange(filter.copy(time = it)) }
            if (folders.isNotEmpty()) ChipSection("Folder", listOf(null to "Any") + folders.map { it.id to it.name }, filter.folder) {
                onChange(filter.copy(folder = it))
            }
        }
    }
}
