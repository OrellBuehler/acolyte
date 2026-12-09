package ch.orellbuehler.acolyte.ui.title

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ch.orellbuehler.acolyte.ui.LocalSdk
import ch.orellbuehler.acolyte.ui.theme.Spacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddShowRefSheet(
    ref: String,
    source: String,
    name: String,
    onClose: () -> Unit,
) {
    val sdk = LocalSdk.current
    val presenter = remember(ref, source) { sdk.addShowRef(ref, source, name) }
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalTitleSnackbar provides host) {
            Box {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = Spacing.XLarge)
                        .navigationBarsPadding(),
                ) {
                    AddTitleBody(presenter, onClose = onClose, onOpenPick = {}, launch = { scope.launch { it() } })
                }
                SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
