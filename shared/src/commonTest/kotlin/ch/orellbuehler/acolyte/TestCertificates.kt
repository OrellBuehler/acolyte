package ch.orellbuehler.acolyte

import kotlin.io.encoding.Base64

internal object TestCertificates {
    const val SELF_SIGNED_SHA256 = "88:35:27:BD:7A:40:96:1B:08:89:D3:77:9B:69:4F:3F:EE:0C:11:B9:B3:E6:2D:5E:DA:2C:9B:03:84:0D:7E:A6"
    const val SELF_SIGNED_NOT_BEFORE = 1796579899000L
    const val SELF_SIGNED_NOT_AFTER = 4950179899000L

    const val CA_LEAF_SHA256 = "B7:E7:10:C8:30:B4:9A:8E:8F:F0:C4:35:80:A3:15:4F:F6:35:4F:6C:F8:A6:9B:C5:B6:83:2B:5C:68:A0:EA:5A"
    const val CA_LEAF_NOT_BEFORE = 1796579911000L
    const val CA_LEAF_NOT_AFTER = 1859651911000L

    // v3, self-signed, CN=nas.local, SAN dns:nas.local dns:*.lab.example ip:192.168.1.20, GeneralizedTime notAfter
    val selfSigned: ByteArray =
        der(
            "MIIB6zCCAZCgAwIBAgIUXlhY8NQsSJikkmj5/ePKz88NmcswCgYIKoZIzj0EAwIwNDESMBAGA1UEAwwJbmFzLmxvY2FsMREwDwYDVQQKDAhIb2" +
                "1lIExhYjELMAkGA1UEBhMCQ0gwIBcNMjYxMjA2MTc1ODE5WhgPMjEyNjExMTIxNzU4MTlaMDQxEjAQBgNVBAMMCW5hcy5sb2NhbDERMA8GA1UE" +
                "CgwISG9tZSBMYWIxCzAJBgNVBAYTAkNIMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE2mGfi/DwdamJnP+I3oTrKjK61JddjBXq5uQ2JAvW5X" +
                "IJfvg1nJih/Z/VLzF8bBA5Gpbvg5sauV1GUQm3eTw8zaN+MHwwHQYDVR0OBBYEFFRlafyizOsDNgdGlwWepW0g4dTXMB8GA1UdIwQYMBaAFFRl" +
                "afyizOsDNgdGlwWepW0g4dTXMA8GA1UdEwEB/wQFMAMBAf8wKQYDVR0RBCIwIIIJbmFzLmxvY2Fsgg0qLmxhYi5leGFtcGxlhwTAqAEUMAoGCC" +
                "qGSM49BAMCA0kAMEYCIQCCHXoK8vU+AOx5yI023oba9xqy+KJUHFYoogxZN5ObiAIhANrR4qVVlhK5CWBScY7KByjPgOqlPm72BMQTVFjAD3WT",
        )

    // v1 (no version, no extensions), issued by "CN=Test CA, O=Acolyte Tests", CN=media.example.org
    val caLeaf: ByteArray =
        der(
            "MIIBUjCB+QIUJlbAJKK+QWau3b61tRH7T+zxSAUwCgYIKoZIzj0EAwIwKjEQMA4GA1UEAwwHVGVzdCBDQTEWMBQGA1UECgwNQWNvbHl0ZSBUZX" +
                "N0czAeFw0yNjEyMDYxNzU4MzFaFw0yODEyMDUxNzU4MzFaMC4xGjAYBgNVBAMMEW1lZGlhLmV4YW1wbGUub3JnMRAwDgYDVQQKDAdFeGFtcGxl" +
                "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEXP9AD6QVOx/U4qCzgXUm9wKpKQxO5bC5SHRn+fl/w9wGM+B2FhH6bVRC8NBeyUivGaSyLki0z6" +
                "ieObN6+UUg0TAKBggqhkjOPQQDAgNIADBFAiB2SDmmnZc+GCsZQ5VNphdhj9QbGDE15btxCvoAAUBo/wIhAPjPLq9Vckz4aIDxc0SEXL/OUTHt" +
                "lgGZnRAkqcEMXrGl",
        )

    private fun der(base64: String): ByteArray = Base64.decode(base64)
}
