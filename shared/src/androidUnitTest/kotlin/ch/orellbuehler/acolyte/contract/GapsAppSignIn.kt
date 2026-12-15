package ch.orellbuehler.acolyte.contract

internal object GapsAppSignIn {
    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/auth/app-tokens: sends a body but the spec takes none" to
                "internal/accounts/app_tokens.go reads {\"device\": \"...\"} (the device name shown in My account)",
        )
}
