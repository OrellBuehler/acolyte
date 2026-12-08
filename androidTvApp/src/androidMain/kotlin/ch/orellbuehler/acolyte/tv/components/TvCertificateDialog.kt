package ch.orellbuehler.acolyte.tv.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import ch.orellbuehler.acolyte.tls.CertificateInfo
import ch.orellbuehler.acolyte.tv.theme.TvColors
import ch.orellbuehler.acolyte.tv.theme.TvType
import ch.orellbuehler.acolyte.ui.components.certificateText

@Composable
fun TvCertificateDialog(
    info: CertificateInfo,
    onTrust: () -> Unit,
    onDecline: () -> Unit,
    onForget: () -> Unit,
) {
    val text = certificateText(info)
    val forget = text.forget
    val trust = text.trust
    val prompt = text.confirmForget
    val focus = remember { FocusRequester() }
    var confirming by remember(info.sha256) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { if (confirming) confirming = false else onDecline() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LaunchedEffect(confirming) { focus.requestFocusSafely() }
        if (confirming && prompt != null) {
            Column(
                Modifier
                    .width(840.dp)
                    .heightIn(max = MAX_HEIGHT)
                    .background(TvColors.surfaceRaised, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(prompt.title, style = TvType.title3, color = TvColors.text)
                Text(
                    prompt.message,
                    style = TvType.footnote,
                    color = TvColors.textMuted,
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvActionButton(prompt.cancel, { confirming = false }, Modifier.focusRequester(focus), prominent = true)
                    TvActionButton(
                        prompt.confirm,
                        {
                            confirming = false
                            onForget()
                        },
                    )
                }
            }
            return@Dialog
        }
        Column(
            Modifier
                .width(840.dp)
                .heightIn(max = MAX_HEIGHT)
                .background(TvColors.surfaceRaised, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text.title, style = TvType.title3, color = TvColors.text)
            Row(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text.message, style = TvType.footnote, color = TvColors.textMuted)
                    text.warnings.forEach { Text(it, style = TvType.footnote, color = TvColors.status.failText) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    text.rows.filter { it.key != "server" }.forEach { row ->
                        Column {
                            Text(row.label, style = TvType.caption, color = TvColors.textMuted)
                            Text(
                                row.value,
                                style = TvType.caption,
                                color = TvColors.text,
                                fontFamily = if (row.monospace) FontFamily.Monospace else null,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvActionButton(text.decline, onDecline, Modifier.focusRequester(focus), prominent = text.declineFirst)
                forget?.let { TvActionButton(it, { if (prompt != null) confirming = true else onForget() }) }
                trust?.let { TvActionButton(it, onTrust, prominent = !text.declineFirst) }
            }
        }
    }
}

private val MAX_HEIGHT = 480.dp
