package ch.orellbuehler.acolyte.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.model.TitleUser
import ch.orellbuehler.acolyte.feature.account.PeoplePreset
import ch.orellbuehler.acolyte.feature.account.permNeeds
import ch.orellbuehler.acolyte.ui.theme.Spacing

@Composable
fun permLabel(perm: String): String =
    stringResource(
        when (perm) {
            "ask" -> R.string.people_perm_ask
            "ask_four_k" -> R.string.people_perm_ask_4k
            "auto_approve" -> R.string.people_perm_auto
            "auto_approve_shows" -> R.string.people_perm_auto_shows
            "auto_approve_four_k" -> R.string.people_perm_auto_4k
            "approve" -> R.string.people_perm_approve
            "manage_library" -> R.string.people_perm_library
            "save_files" -> R.string.people_perm_save_files
            else -> R.string.people_perm_settings
        },
    )

@Composable
fun PermRow(
    perm: String,
    perms: List<String>,
    enabled: Boolean = true,
    onToggle: (Boolean) -> Unit,
) {
    val on = perm in perms
    val needs = if (on) emptyList() else permNeeds(perms, perm)
    val usable = enabled && needs.isEmpty()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = usable) { onToggle(!on) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = on, onCheckedChange = null, enabled = usable)
        Column(Modifier.padding(start = Spacing.Small)) {
            Text(permLabel(perm))
            if (needs.isNotEmpty()) {
                Text(
                    stringResource(R.string.people_perm_needs, needs.map { permLabel(it) }.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun presetLabel(preset: PeoplePreset): String =
    stringResource(
        when (preset) {
            PeoplePreset.ADMIN -> R.string.people_preset_admin
            PeoplePreset.MANAGER -> R.string.people_preset_manager
            PeoplePreset.MEMBER -> R.string.people_preset_member
            PeoplePreset.KID -> R.string.people_preset_kid
            PeoplePreset.CUSTOM -> R.string.people_preset_custom
        },
    )

@Composable
fun roleLabel(user: TitleUser): String =
    stringResource(
        when (user.role) {
            "owner" -> R.string.role_owner
            "admin" -> R.string.role_admin
            else -> R.string.role_member
        },
    )

@Composable
fun permissionsSummary(user: TitleUser): String =
    when {
        user.role == "owner" -> stringResource(R.string.people_can_everything)
        user.perms.isEmpty() -> stringResource(R.string.people_can_nothing)
        else -> user.perms.map { permLabel(it) }.joinToString(", ")
    }
