package ch.orellbuehler.acolyte.contract

internal object GapsCleanup {
    val problems: Map<String, String> =
        mapOf(
            "POST /api/v1/library/cleanup-rules: sends a body but the spec takes none" to
                "mediaservers/routes_cleanup.go readRule decodes the rule; the spec has no request body",
            "PUT /api/v1/library/cleanup-rules/{id}: sends a body but the spec takes none" to
                "mediaservers/routes_cleanup.go readRule decodes the rule; the spec has no request body",
            "POST /api/v1/library/cleanup-rules/preview: sends a body but the spec takes none" to
                "mediaservers/routes_cleanup.go readRule decodes the rule; the spec has no request body",
            "PUT /api/v1/titles/{id}/keep: sends a body but the spec takes none" to
                "mediaservers/routes_cleanup.go putKeep decodes {keep}; the spec has no request body",
            "PUT /api/v1/settings/files body.delete_at_once: sent by the model but not in the spec" to
                "importer/rules.go FileRules has delete_at_once; the spec's FileRules lags",
        )
}
