package ch.orellbuehler.acolyte.ui.title

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.api.ApiError
import ch.orellbuehler.acolyte.api.model.OwnedFile
import ch.orellbuehler.acolyte.feature.title.SaveRequest
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.components.ErrorBanner
import ch.orellbuehler.acolyte.ui.components.errorText
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch

internal fun needsStoragePermission(context: Context): Boolean =
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

internal fun enqueueSave(
    context: Context,
    request: SaveRequest,
) {
    val download =
        DownloadManager
            .Request(Uri.parse(request.url))
            .setTitle(request.fileName)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, request.fileName)
    request.headers.forEach { (name, value) -> download.addRequestHeader(name, value) }
    context.getSystemService(DownloadManager::class.java).enqueue(download)
}

class SaveAction internal constructor(
    val busy: Boolean,
    val note: String?,
    val error: ApiError?,
    val begin: () -> Unit,
)

@Composable
fun rememberSaveAction(
    titleId: Long,
    fileId: Long,
    fileName: String,
): SaveAction {
    val sdk = LocalSdk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf<String?>(null) }
    var denied by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ApiError?>(null) }

    fun start() {
        scope.launch {
            started = null
            denied = false
            error = null
            pinned = sdk.session.trustedCertificate.value != null
            if (pinned) return@launch
            busy = true
            val result = sdk.fileSaver().prepare(titleId, fileId, fileName)
            val request = result.request
            if (request != null) {
                enqueueSave(context, request)
                started = request.fileName
            } else {
                error = result.error
            }
            busy = false
        }
    }

    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) start() else denied = true
        }
    val note =
        started?.let { stringResource(R.string.title_save_started, it) }
            ?: if (denied) {
                stringResource(R.string.title_save_needs_storage)
            } else if (pinned) {
                stringResource(R.string.title_save_pinned)
            } else {
                null
            }
    return SaveAction(busy, note, error) {
        if (needsStoragePermission(context)) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else start()
    }
}

@Composable
fun SaveToDevice(
    titleId: Long,
    file: OwnedFile,
    modifier: Modifier = Modifier,
) {
    val save = rememberSaveAction(titleId, file.id, file.fileName)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.XSmall)) {
        OutlinedButton(onClick = save.begin, enabled = !save.busy) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.title_save_to_device), modifier = Modifier.padding(start = Spacing.Small))
        }
        save.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        save.error?.let { ErrorBanner(it) }
    }
}

@Composable
fun SaveIconButton(
    titleId: Long,
    fileId: Long,
    fileName: String,
) {
    val context = LocalContext.current
    val save = rememberSaveAction(titleId, fileId, fileName)
    val message = save.note ?: save.error?.let { errorText(it) }
    LaunchedEffect(message) {
        if (message != null) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
    IconButton(onClick = save.begin, enabled = !save.busy) {
        Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.title_save_to_device))
    }
}
