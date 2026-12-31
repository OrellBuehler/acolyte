package ch.orellbuehler.acolyte.ui.settingsb

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import ch.orellbuehler.acolyte.R
import ch.orellbuehler.acolyte.feature.sources.SettingsSourceSignInPrompt
import ch.orellbuehler.acolyte.ui.requests.FailText
import ch.orellbuehler.acolyte.ui.theme.Spacing

private const val ANSWER_MAX = 100
private const val CODE_MAX = 20

@Composable
fun SourceSignInDialog(
    prompt: SettingsSourceSignInPrompt,
    onAnswer: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    var answer by remember(prompt.step) { mutableStateOf("") }
    var code by remember(prompt.step) { mutableStateOf("") }
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.acq_src_sign_in_title, prompt.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
                prompt.error?.let { FailText(sourceErrorText(it)) }
                if (prompt.failed.isNotEmpty()) FailText(prompt.failed)
                if (prompt.asksPicture) {
                    SignInPicture(prompt.pictureBase64)
                    OutlinedTextField(
                        value = answer,
                        onValueChange = { answer = it.take(ANSWER_MAX) },
                        label = { Text(stringResource(R.string.acq_src_sign_in_answer)) },
                        keyboardOptions = plain,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (prompt.asksCode) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.take(CODE_MAX) },
                        label = { Text(stringResource(R.string.acq_src_sign_in_code)) },
                        supportingText = { Text(stringResource(R.string.acq_src_sign_in_code_hint)) },
                        keyboardOptions = plain,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAnswer(answer, code) },
                enabled = !prompt.busy && (!prompt.asksPicture || answer.isNotBlank()),
            ) {
                Text(stringResource(if (prompt.isOver) R.string.acq_src_retry else R.string.acq_src_sign_in_go))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.acq_src_cancel)) } },
    )
}

@Composable
private fun SignInPicture(base64: String) {
    val bitmap =
        remember(base64) {
            runCatching { Base64.decode(base64, Base64.DEFAULT) }
                .getOrNull()
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?.asImageBitmap()
        } ?: return
    Image(
        bitmap,
        contentDescription = stringResource(R.string.acq_src_sign_in_picture),
        contentScale = ContentScale.Fit,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp, max = 200.dp)
                .background(Color.White)
                .padding(Spacing.Small),
    )
}
