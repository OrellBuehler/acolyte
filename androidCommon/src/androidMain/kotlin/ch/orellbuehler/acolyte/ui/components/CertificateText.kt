package ch.orellbuehler.acolyte.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import ch.orellbuehler.acolyte.common.R
import ch.orellbuehler.acolyte.tls.CertificateInfo
import java.text.DateFormat
import java.util.Date

class CertificateRow(
    val key: String,
    val label: String,
    val value: String,
    val monospace: Boolean = false,
)

class CertificateText(
    val title: String,
    val message: String,
    val warnings: List<String>,
    val rows: List<CertificateRow>,
    val trust: String?,
    val decline: String,
    val forget: String? = null,
    val declineFirst: Boolean = false,
    val confirmForget: ForgetPrompt? = null,
)

class ForgetPrompt(
    val title: String,
    val message: String,
    val confirm: String,
    val cancel: String,
)

private const val PAIRS_PER_LINE = 8

fun fingerprintLines(sha256: String): String =
    sha256
        .split(':')
        .chunked(PAIRS_PER_LINE)
        .joinToString("\n") { it.joinToString(":") }

@Composable
fun certificateText(info: CertificateInfo): CertificateText {
    val locale = LocalConfiguration.current.locales[0]
    val format = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
    val unknown = stringResource(R.string.cert_unknown)
    val origin = info.origin
    val warnings =
        buildList {
            if (info.expired) add(stringResource(R.string.cert_warning_expired, format.format(Date(info.notAfterMillis))))
            if (info.notYetValid) add(stringResource(R.string.cert_warning_not_yet_valid, format.format(Date(info.notBeforeMillis))))
            if (info.nameMismatch) add(stringResource(R.string.cert_warning_name, info.host))
            if (info.selfSigned) add(stringResource(R.string.cert_warning_self_signed))
        }
    val rows =
        buildList {
            add(CertificateRow("server", stringResource(R.string.cert_label_server), origin))
            add(CertificateRow("subject", stringResource(R.string.cert_label_subject), info.subject.ifBlank { unknown }))
            add(CertificateRow("issuer", stringResource(R.string.cert_label_issuer), info.issuer.ifBlank { unknown }))
            if (info.notBeforeMillis != 0L) {
                add(CertificateRow("from", stringResource(R.string.cert_label_valid_from), format.format(Date(info.notBeforeMillis))))
            }
            if (info.notAfterMillis != 0L) {
                add(CertificateRow("until", stringResource(R.string.cert_label_valid_until), format.format(Date(info.notAfterMillis))))
            }
            add(
                CertificateRow(
                    "fingerprint",
                    stringResource(R.string.cert_label_fingerprint),
                    fingerprintLines(info.sha256),
                    monospace = true,
                ),
            )
            if (info.changed && info.previousSha256.isNotEmpty()) {
                add(
                    CertificateRow(
                        "previous",
                        stringResource(R.string.cert_label_previous),
                        fingerprintLines(info.previousSha256),
                        monospace = true,
                    ),
                )
            }
        }
    return when {
        info.previouslyValid ->
            CertificateText(
                stringResource(R.string.cert_title_blocked),
                stringResource(R.string.cert_message_blocked, origin),
                warnings,
                rows,
                null,
                stringResource(R.string.cert_action_close),
                stringResource(R.string.cert_action_forget),
                declineFirst = true,
                confirmForget =
                    ForgetPrompt(
                        stringResource(R.string.cert_forget_title),
                        stringResource(R.string.cert_forget_message, origin),
                        stringResource(R.string.cert_forget_confirm),
                        stringResource(R.string.cert_action_cancel),
                    ),
            )
        info.changed && info.deviceTrusted ->
            CertificateText(
                stringResource(R.string.cert_title_changed),
                stringResource(R.string.cert_message_changed_trusted, origin),
                warnings,
                rows,
                stringResource(R.string.cert_action_use),
                stringResource(R.string.cert_action_keep_blocked),
                declineFirst = true,
            )
        info.changed ->
            CertificateText(
                stringResource(R.string.cert_title_changed),
                stringResource(R.string.cert_message_changed, origin),
                warnings,
                rows,
                stringResource(R.string.cert_action_replace),
                stringResource(R.string.cert_action_keep_blocked),
                declineFirst = true,
            )
        else ->
            CertificateText(
                stringResource(R.string.cert_title_new),
                stringResource(R.string.cert_message_new, origin),
                warnings,
                rows,
                stringResource(R.string.cert_action_trust),
                stringResource(R.string.cert_action_cancel),
            )
    }
}
