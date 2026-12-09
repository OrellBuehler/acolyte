package ch.orellbuehler.acolyte.ui.settings.storage

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageLimit
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageNotice
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageNoticeKind
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePart
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePartRow
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePlaceKind
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStoragePlaceLine
import ch.orellbuehler.acolyte.feature.settings.storage.SettingsStorageStrategy
import ch.orellbuehler.acolyte.ui.settings.controls.settingsControlsKeep
import ch.orellbuehler.acolyte.ui.settings.server.noticeWithError
import ch.orellbuehler.acolyte.ui.theme.acolyte

private const val MB_PER_GB = 1024

@Composable
fun storagePartLabel(row: SettingsStoragePartRow): String =
    when (row.part) {
        SettingsStoragePart.METADATA -> stringResource(R.string.settings_storage_part_metadata)
        SettingsStoragePart.EXPLORE -> stringResource(R.string.settings_storage_part_explore)
        SettingsStoragePart.ARTWORK -> stringResource(R.string.settings_storage_part_artwork)
        SettingsStoragePart.HISTORY -> stringResource(R.string.settings_storage_part_history)
        SettingsStoragePart.BACKUPS -> stringResource(R.string.settings_storage_part_backups)
        SettingsStoragePart.LIBRARY -> stringResource(R.string.settings_storage_part_library)
        SettingsStoragePart.OTHER -> row.wire
    }

@Composable
fun storagePartAbout(part: SettingsStoragePart): String? =
    when (part) {
        SettingsStoragePart.METADATA -> stringResource(R.string.settings_storage_about_metadata)
        SettingsStoragePart.EXPLORE -> stringResource(R.string.settings_storage_about_explore)
        SettingsStoragePart.ARTWORK -> stringResource(R.string.settings_storage_about_artwork)
        SettingsStoragePart.HISTORY -> stringResource(R.string.settings_storage_about_history)
        SettingsStoragePart.BACKUPS -> stringResource(R.string.settings_storage_about_backups)
        SettingsStoragePart.LIBRARY -> stringResource(R.string.settings_storage_about_library)
        SettingsStoragePart.OTHER -> null
    }

@Composable
fun storagePartColor(part: SettingsStoragePart): Color {
    val hues = MaterialTheme.acolyte.tileHues
    return when (part) {
        SettingsStoragePart.METADATA -> hues[6]
        SettingsStoragePart.EXPLORE -> hues[3]
        SettingsStoragePart.ARTWORK -> hues[9]
        SettingsStoragePart.HISTORY -> hues[4]
        SettingsStoragePart.BACKUPS -> hues[2]
        SettingsStoragePart.LIBRARY -> hues[0]
        SettingsStoragePart.OTHER -> MaterialTheme.acolyte.idle
    }
}

@Composable
fun storageLimitText(
    limit: SettingsStorageLimit,
    value: Int,
): String =
    when (limit) {
        SettingsStorageLimit.METADATA_MB ->
            when {
                value == 0 -> stringResource(R.string.settings_storage_no_limit)
                value >= MB_PER_GB && value % MB_PER_GB == 0 -> stringResource(R.string.settings_controls_gb, value / MB_PER_GB)
                else -> stringResource(R.string.settings_storage_mb, value)
            }
        SettingsStorageLimit.ARTWORK_GB -> stringResource(R.string.settings_controls_gb, value)
        SettingsStorageLimit.HISTORY_ROUTINE_DAYS -> settingsControlsKeep(value)
    }

@Composable
fun storageLimitLabel(limit: SettingsStorageLimit): String =
    stringResource(
        when (limit) {
            SettingsStorageLimit.HISTORY_ROUTINE_DAYS -> R.string.settings_storage_keep_routine
            else -> R.string.settings_storage_limit
        },
    )

@Composable
fun storageRangeText(days: Int): String =
    when (days) {
        0 -> stringResource(R.string.settings_storage_everything)
        1 -> stringResource(R.string.settings_storage_last_day)
        else -> stringResource(R.string.settings_storage_last_days, days)
    }

@Composable
fun storageNoticeText(notice: SettingsStorageNotice): String =
    when (notice.kind) {
        SettingsStorageNoticeKind.LIMIT_SAVED -> stringResource(R.string.settings_storage_limit_saved)
        SettingsStorageNoticeKind.LIMIT_FAILED -> noticeWithError(stringResource(R.string.settings_storage_couldnt_save), notice.error)
        SettingsStorageNoticeKind.CLEARED ->
            pluralStringResource(R.plurals.settings_storage_cleared, notice.count.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), notice.count)
        SettingsStorageNoticeKind.CLEAR_FAILED -> noticeWithError(stringResource(R.string.settings_storage_couldnt_clear), notice.error)
        SettingsStorageNoticeKind.SHRUNK -> stringResource(R.string.settings_storage_shrunk)
        SettingsStorageNoticeKind.SHRINK_FAILED -> noticeWithError(stringResource(R.string.settings_storage_couldnt_shrink), notice.error)
        SettingsStorageNoticeKind.NO_ROOM ->
            stringResource(R.string.settings_storage_couldnt_shrink) + ": " + stringResource(R.string.settings_storage_no_room)
    }

@Composable
fun storageStrategyText(strategy: SettingsStorageStrategy): String =
    stringResource(
        when (strategy) {
            SettingsStorageStrategy.MOST_FREE -> R.string.settings_storage_strategy_most_free
            SettingsStorageStrategy.MOST_FREE_PERCENT -> R.string.settings_storage_strategy_most_free_percent
            SettingsStorageStrategy.ROUND_ROBIN -> R.string.settings_storage_strategy_round_robin
            SettingsStorageStrategy.MANUAL -> R.string.settings_storage_strategy_manual
        },
    )

@Composable
fun storageStrategyHint(strategy: SettingsStorageStrategy): String =
    stringResource(
        when (strategy) {
            SettingsStorageStrategy.MOST_FREE -> R.string.settings_storage_strategy_hint_most_free
            SettingsStorageStrategy.MOST_FREE_PERCENT -> R.string.settings_storage_strategy_hint_most_free_percent
            SettingsStorageStrategy.ROUND_ROBIN -> R.string.settings_storage_strategy_hint_round_robin
            SettingsStorageStrategy.MANUAL -> R.string.settings_storage_strategy_hint_manual
        },
    )

@Composable
fun storageKindText(kind: String): String =
    stringResource(
        when (kind) {
            "show" -> R.string.library_folders_kind_show
            "music" -> R.string.library_folders_kind_music
            else -> R.string.library_folders_kind_movie
        },
    )

@Composable
fun storagePlaceText(line: SettingsStoragePlaceLine): String =
    when (line.place) {
        SettingsStoragePlaceKind.FIRST -> stringResource(R.string.settings_storage_groups_place_first)
        SettingsStoragePlaceKind.FOLDER -> stringResource(R.string.settings_storage_groups_place_folder, line.folder, line.group)
        SettingsStoragePlaceKind.PICK -> stringResource(R.string.settings_storage_groups_place_pick, line.group)
        SettingsStoragePlaceKind.NONE -> stringResource(R.string.settings_storage_groups_place_none)
    }
