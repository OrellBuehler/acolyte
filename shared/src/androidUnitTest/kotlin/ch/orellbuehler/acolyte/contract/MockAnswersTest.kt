package ch.orellbuehler.acolyte.contract

import ch.orellbuehler.acolyte.api.ApiJson
import ch.orellbuehler.acolyte.api.NoContent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MockAnswersTest {
    private val path = System.getenv("ACOLYTE_MOCK_ANSWERS").orEmpty()

    @Test
    fun everyAnswerOfTheMockServerDecodes() {
        assumeTrue("ACOLYTE_MOCK_ANSWERS is not set", path.isNotBlank())
        val answers = ApiJson.strict.parseToJsonElement(File(path).readText()).jsonObject
        val endpoints = SpecChecker(File(System.getProperty("acolyte.spec") ?: "../api/openapi.json")).endpoints
        val problems =
            endpoints.filter { it.response !== NoContent }.flatMap { endpoint ->
                val given = (answers[endpoint.key] as? JsonArray).orEmpty().filter { it != JsonNull }
                given.mapNotNull { answer ->
                    runCatching { ApiJson.strict.decodeFromJsonElement(endpoint.response, answer) }
                        .exceptionOrNull()
                        ?.let { "${endpoint.key}: ${it.message.orEmpty().take(300)}" }
                }
            }
        assertTrue(answers.size >= endpoints.map { it.key }.distinct().size, "the mock answered only ${answers.size} endpoints")
        assertEquals(emptyList(), problems.distinct(), problems.distinct().joinToString("\n"))
    }
}
