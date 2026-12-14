package com.codexironman.aiplus

import com.codexironman.aiplus.ai.Auth
import com.codexironman.aiplus.ai.CapDetect
import com.codexironman.aiplus.ai.ChatClient
import com.codexironman.aiplus.ai.ChatEvent
import com.codexironman.aiplus.ai.ChatOptions
import com.codexironman.aiplus.ai.Friendly
import com.codexironman.aiplus.ai.ImageClient
import com.codexironman.aiplus.ai.ImageParams
import com.codexironman.aiplus.ai.ModelDefaults
import com.codexironman.aiplus.ai.Turn
import com.codexironman.aiplus.ai.mergeTurns
import com.codexironman.aiplus.core.CallRef
import com.codexironman.aiplus.data.Caps
import com.codexironman.aiplus.data.ModelInfo
import com.codexironman.aiplus.data.Provider
import com.codexironman.aiplus.data.ProviderType
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Talks to fake Gemini / OpenAI / Claude servers to check request format and stream parsing. */
class ApiClientsTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sse(body: String) = MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body)

    private fun provider(type: ProviderType, path: String) = Provider("p", "Test", type, server.url(path).toString(), "KEY")

    private fun chat(p: Provider, modelId: String, text: String = "hello"): String = runBlocking {
        val sb = StringBuilder()
        ChatClient.stream(p, ModelInfo("p", modelId), "", listOf(Turn("user", text)), ChatOptions(), CallRef()) { ev ->
            if (ev is ChatEvent.Text) sb.append(ev.t)
        }
        sb.toString()
    }

    @Test
    fun geminiStreamsText() {
        server.enqueue(
            sse(
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Namas\"}],\"role\":\"model\"}}]}\r\n\r\n" +
                    "data: {\"candidates\":[{\"content\":{\"parts\":[{\"thoughtSignature\":\"abc\"},{\"text\":\"te!\"}],\"role\":\"model\"},\"finishReason\":\"STOP\"}]}\r\n\r\n"
            )
        )
        assertEquals("Namaste!", chat(provider(ProviderType.GEMINI, "/v1beta"), "gemini-flash-latest"))
        val req = server.takeRequest()
        assertEquals("/v1beta/models/gemini-flash-latest:streamGenerateContent?alt=sse", req.path)
        assertEquals("KEY", req.getHeader("x-goog-api-key"))
        val content = JSONObject(req.body.readUtf8()).getJSONArray("contents").getJSONObject(0)
        assertEquals("user", content.getString("role"))
        assertEquals("hello", content.getJSONArray("parts").getJSONObject(0).getString("text"))
    }

    @Test
    fun geminiFreeTierErrorIsExplained() {
        server.enqueue(
            MockResponse().setResponseCode(429).setBody(
                "{\"error\":{\"code\":429,\"message\":\"Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 0, model: gemini-3.1-pro\",\"status\":\"RESOURCE_EXHAUSTED\"}}"
            )
        )
        val e = try {
            chat(provider(ProviderType.GEMINI, "/v1beta"), "gemini-3.1-pro")
            null
        } catch (x: Exception) {
            x
        }
        assertNotNull(e)
        val (friendly, raw) = Friendly.explain(e!!)
        assertTrue(friendly, friendly.contains("free key"))
        assertTrue(raw, raw.contains("limit: 0"))
        assertTrue(Friendly.isModelProblem(raw))
    }

    @Test
    fun badKeyIsExplained() {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}"
            )
        )
        val e = try {
            chat(provider(ProviderType.GEMINI, "/v1beta"), "gemini-flash-latest")
            null
        } catch (x: Exception) {
            x
        }
        assertTrue(Friendly.explain(e!!).first.contains("API key galat"))
    }

    @Test
    fun openAiCompatibleStreams() {
        server.enqueue(
            sse(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\" there\"}}]}\n\n" +
                    "data: [DONE]\n\n"
            )
        )
        assertEquals("Hi there", chat(provider(ProviderType.OPENAI_COMPAT, "/v1"), "some-model"))
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer KEY", req.getHeader("Authorization"))
        val body = JSONObject(req.body.readUtf8())
        assertTrue(body.getBoolean("stream"))
        assertEquals("hello", body.getJSONArray("messages").getJSONObject(0).getString("content"))
    }

    @Test
    fun streamWithoutBlankLinesAndWrongContentType() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                "data: {\"choices\":[{\"delta\":{\"content\":\"A\"}}]}\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"B\"}}]}\n" +
                    "data: [DONE]\n"
            )
        )
        assertEquals("AB", chat(provider(ProviderType.OPENAI_COMPAT, "/v1"), "m"))
    }

    @Test
    fun nonStreamingJsonAnswer() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Hello!\"}}]}")
        )
        assertEquals("Hello!", chat(provider(ProviderType.OPENAI_COMPAT, "/v1"), "m"))
    }

    @Test
    fun anthropicStreams() {
        server.enqueue(
            sse(
                "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"id\":\"x\"}}\n\n" +
                    "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"Hi\"}}\n\n" +
                    "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\" Claude\"}}\n\n" +
                    "event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n"
            )
        )
        assertEquals("Hi Claude", chat(provider(ProviderType.ANTHROPIC, "/v1"), "claude-sonnet-5"))
        val req = server.takeRequest()
        assertEquals("/v1/messages", req.path)
        assertEquals("KEY", req.getHeader("x-api-key"))
        assertNotNull(req.getHeader("anthropic-version"))
    }

    @Test
    fun geminiImageIsParsed() {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Ye lo\"},{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\"iVBORw0KGgoAAAANSUhEUgAAAAE=\"}}]}}]}"
            )
        )
        val m = ModelInfo("p", "gemini-3.1-flash-image", caps = Caps(chat = true, vision = true, imageOut = true))
        val res = runBlocking { ImageClient.generate(provider(ProviderType.GEMINI, "/v1beta"), m, ImageParams("a cat"), CallRef()) }
        assertEquals(1, res.images.size)
        assertEquals("image/png", res.images[0].first)
        val req = server.takeRequest()
        assertEquals("/v1beta/models/gemini-3.1-flash-image:generateContent", req.path)
        val gen = JSONObject(req.body.readUtf8()).getJSONObject("generationConfig")
        assertEquals("IMAGE", gen.getJSONArray("responseModalities").getString(1))
    }

    @Test
    fun defaultsPickFreeFlashModel() {
        val ids = listOf(
            "gemini-3.1-pro-preview", "gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-image",
            "gemini-2.0-flash-001", "veo-3.1-generate-preview",
        )
        val list = ids.map { ModelInfo("g", it, caps = CapDetect.detect(ProviderType.GEMINI, it)) }
        assertEquals("gemini-3.8-flash", ModelDefaults.chat(list)?.id)
        assertEquals("gemini-3.1-flash-image", ModelDefaults.image(list)?.id)
        assertEquals("veo-3.1-generate-preview", ModelDefaults.video(list)?.id)
        val withAlias = list + ModelInfo("g", "gemini-flash-latest", caps = Caps(chat = true, vision = true))
        assertEquals("gemini-flash-latest", ModelDefaults.chat(withAlias)?.id)
    }

    @Test
    fun baseUrlIsCleaned() {
        assertEquals("https://api.x.com/v1", Auth.normalizeBase(ProviderType.OPENAI_COMPAT, "api.x.com/"))
        assertEquals("https://api.x.com/v1", Auth.normalizeBase(ProviderType.OPENAI_COMPAT, "https://api.x.com/v1/chat/completions"))
        assertEquals("https://openrouter.ai/api/v1", Auth.normalizeBase(ProviderType.OPENROUTER, "https://openrouter.ai/api/v1/"))
    }

    @Test
    fun sameRoleTurnsAreMerged() {
        val merged = mergeTurns(listOf(Turn("user", "a"), Turn("user", "b"), Turn("assistant", ""), Turn("assistant", "c")))
        assertEquals(2, merged.size)
        assertEquals("a\n\nb", merged[0].text)
        assertEquals("c", merged[1].text)
    }
}
