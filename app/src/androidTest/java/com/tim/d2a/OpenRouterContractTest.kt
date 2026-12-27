package com.tim.d2a

import com.tim.d2a.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OpenRouterContractTest {
    @Test fun catalogRequiresStructuredOutputsAndMissingPriceIsNotFree() = runBlocking {
        val client = OpenRouterClient(requestOverride = { path, _, _ ->
            assertTrue(path.contains("supported_parameters=structured_outputs"))
            JSONObject().put("data", JSONArray()
                .put(model("json-only", "response_format"))
                .put(model("schema", "structured_outputs")))
        })
        val models = client.listJsonCapableModels("fixture")
        assertEquals(listOf("schema"), models.map { it.id })
        assertTrue(models.single().completionPricePerMillion.isNaN())
    }

    @Test fun selectedPriceExcludesFlexPriorityUnavailableAndJsonOnlyEndpoints() = runBlocking {
        val client = OpenRouterClient(requestOverride = { path, _, _ ->
            assertEquals("/models/google/gemini-3.8-flash/endpoints", path)
            JSONObject().put("data", JSONObject().put("endpoints", JSONArray()
                .put(endpoint("flex", "0.000001875"))
                .put(endpoint("priority", "0.00000675"))
                .put(endpoint(null, "0.00000375"))
                .put(endpoint(null, "0.000001").put("status", -2))
                .put(endpoint(null, "0.000001").put("supported_parameters", JSONArray().put("response_format")))
                .put(endpoint(null, "NaN"))))
        })
        val prices = client.standardTierPrices("fixture", "google/gemini-3.8-flash")
        assertEquals(1, prices.size)
        assertEquals(3.75, prices.single().completionPricePerMillion, 0.000001)
    }

    @Test fun generationExplicitlyPinsStandardTierAndRequiresSchemaSupport() = runBlocking {
        var captured: JSONObject? = null
        val stop = IllegalStateException("captured")
        val client = OpenRouterClient(requestOverride = { path, _, body ->
            assertEquals("/chat/completions", path)
            captured = body
            throw stop
        })
        try {
            client.generateCard("fixture", "google/gemini-3.8-flash", "English", "tarde", "", null,
                emptyList(), LookupDirection.SPANISH_TO_ENGLISH)
            fail("Expected fixture to stop generation")
        } catch (failure: IllegalStateException) { assertSame(stop, failure) }
        val body = requireNotNull(captured)
        assertEquals("default", body.getString("service_tier"))
        assertTrue(body.getJSONObject("provider").getBoolean("require_parameters"))
        assertEquals("json_schema", body.getJSONObject("response_format").getString("type"))
    }

    @Test fun choiceErrorsAndContentFilteringAreReportedBeforeParsingPartialContent() {
        val failed = JSONObject().put("finish_reason", "error")
            .put("error", JSONObject().put("code", 503).put("message", "provider unavailable"))
        val response = JSONObject().put("choices", JSONArray().put(failed))
        val error = assertThrows(OpenRouterHttpException::class.java) {
            OpenRouterClient().parseResponse(response.toString())
        }
        assertEquals(503, error.status)
        assertEquals("provider unavailable", error.message)
        val filtered = JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "content_filter")))
        assertThrows(IllegalStateException::class.java) { OpenRouterClient().parseResponse(filtered.toString()) }
    }

    private fun model(id: String, parameter: String) = JSONObject().put("id", id)
        .put("supported_parameters", JSONArray().put(parameter)).put("pricing", JSONObject())

    private fun endpoint(tier: String?, output: String) = JSONObject()
        .put("service_tier", tier ?: JSONObject.NULL).put("status", 0)
        .put("supported_parameters", JSONArray().put("structured_outputs"))
        .put("pricing", JSONObject().put("prompt", "0.00000075").put("completion", output))
}
