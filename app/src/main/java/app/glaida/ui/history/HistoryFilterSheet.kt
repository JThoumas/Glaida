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
import androidx.compose.ui.res.stringResource
import app.glaida.R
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
                Text(stringResource(R.string.filter_and_sort), style = MaterialTheme.typography.titleLarge)
                TextButton({ onChange(HistoryFilter()) }, enabled = filter.on) { Text(stringResource(R.string.reset)) }
            }
            ChipSection(stringResource(R.string.filter_type), listOf(null to stringResource(R.string.filter_any_type), false to stringResource(R.string.audio), true to stringResource(R.string.video)), filter.video) { onChange(filter.copy(video = it)) }
            Column {
                ChipSection(stringResource(R.string.sort_by), listOf(Sort.Date to stringResource(R.string.sort_date), Sort.Title to stringResource(R.string.sort_title)), filter.sort) { onChange(filter.copy(sort = it)) }
                SwitchLine(stringResource(R.string.reverse_order), filter.reverse) { onChange(filter.copy(reverse = it)) }
            }
            ChipSection(
                stringResource(R.string.filter_time), listOf(Time.Any to stringResource(R.string.filter_any_time), Time.Today to stringResource(R.string.filter_today), Time.Week to stringResource(R.string.filter_week), Time.Month to stringResource(R.string.filter_month)), filter.time,
            ) { onChange(filter.copy(time = it)) }
            if (folders.isNotEmpty()) ChipSection(stringResource(R.string.filter_folder), listOf(null to stringResource(R.string.filter_any_folder)) + folders.map { it.id to it.name }, filter.folder) {
                onChange(filter.copy(folder = it))
            }
        }
    }
}
