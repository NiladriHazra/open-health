package dev.watchtracker.data

import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.FoodSource
import dev.watchtracker.data.food.IncompletePhotoReview
import dev.watchtracker.data.food.MEAL_DESCRIPTION_LIMIT
import java.net.ServerSocket
import java.net.InetAddress
import java.net.SocketException
import kotlin.concurrent.thread
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiGatewayClientTest {
    private val requests = LinkedBlockingQueue<JSONObject>()
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val client = AiGatewayClient({ "fixture" }, "http://127.0.0.1:${server.localPort}")
    @Volatile private var status = 200
    @Volatile private var content = "ok"

    @Before fun start() {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: SocketException) { return@thread }
                socket.use {
                    val reader = it.getInputStream().bufferedReader()
                    val headers = generateSequence { reader.readLine() }.takeWhile { line -> line.isNotBlank() }.toList()
                    val length = headers.first { h -> h.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val request = JSONObject(buildString { repeat(length) { append(reader.read().toChar()) } })
                    requests.add(request)
                    val response = when {
                        status != 200 -> """{"error":{"message":"unavailable"}}"""
                        request.optBoolean("stream") -> "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"
                        else -> """{"choices":[{"message":{"content":${JSONObject.quote(content)}}}]}"""
                    }.toByteArray()
                    val output = it.getOutputStream()
                    output.write("HTTP/1.1 $status Test\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(response)
                }
            }
        }
    }

    @After fun stop() = server.close()

    @Test fun allRequestsUseFlash() = runBlocking {
        val page = byteArrayOf(1, 2, 3)
        assertEquals(listOf("ok"), client.stream("system", emptyList()).toList())
        assertEquals("ok", client.generateJson("system", "prompt", "test", JSONObject()))
        assertEquals("ok", client.generateJsonWithImage("system", "prompt", page, "test", JSONObject()))
        assertEquals("ok", client.reviewAttachment("prompt", CoachAttachment("test.pdf", listOf(page, page), true)))
        assertEquals("ok", client.agentStep("system", JSONArray(), JSONArray()).content)
        assertEquals(5, requests.size)
        assertTrue(requests.all { it.getString("model") == "deepseek/deepseek-v4.1-flash-1214" })
        val pdf = requests.elementAt(3).getJSONArray("messages").getJSONObject(1).getJSONArray("content")
        assertEquals(3, pdf.length())
        assertEquals("image_url", pdf.getJSONObject(2).getString("type"))
    }

    @Test fun recipeTextAndPhotoUseOneStructuredCallEachWithoutHealthContext() = runBlocking {
        content = """{"title":"Carrots","servings":2,"ingredients":[{"name":"Carrots","amount":"2 large","grams":200,
            "kcal":82,"protein_g":2,"carbs_g":20,"fat_g":0,"fiber_g":6,"sugar_g":9,"sodium_mg":138}]}"""
        val food = FoodAi(client)
        assertTrue(runCatching { food.importRecipe("  ", null) }.isFailure)
        val text = food.importRecipe("2 carrots", null)
        assertEquals(text, food.importRecipe("", byteArrayOf(1, 2, 3)))
        assertEquals(2, requests.size)
        requests.forEachIndexed { index, request ->
            assertEquals("deepseek/deepseek-v4.1-flash-1214", request.getString("model"))
            val format = request.getJSONObject("response_format").getJSONObject("json_schema")
            assertEquals("recipe", format.getString("name"))
            assertTrue(format.getBoolean("strict"))
            val messages = request.getJSONArray("messages")
            assertEquals(2, messages.length())
            val input = messages.getJSONObject(1).getJSONArray("content")
            assertEquals(index + 1, input.length())
            if (index == 0) assertEquals("2 carrots", input.getJSONObject(0).getString("text"))
            else assertEquals("data:image/jpeg;base64,AQID", input.getJSONObject(1).getJSONObject("image_url").getString("url"))
        }
    }

    @Test fun mealPhotosAndDescriptionShareOneRequestInSelectionOrder() = runBlocking {
        content = """{"photo_count":3,"summary":"Toast","items":[{"name":"toast","kcal":123}]}"""
        val pages = listOf(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3))
        val meal = FoodAi(client).estimatePhotos(pages, "one plate", Meal.LUNCH)
        assertEquals(FoodSource.PHOTO, meal.items.single().entry.source)
        val request = requests.single()
        val messages = request.getJSONArray("messages")
        assertEquals(2, messages.length())
        val parts = messages.getJSONObject(1).getJSONArray("content")
        assertEquals(4, parts.length())
        assertTrue(parts.getJSONObject(0).getString("text").contains("one plate"))
        listOf("AQ==", "Ag==", "Aw==").forEachIndexed { i, encoded ->
            assertEquals("data:image/jpeg;base64,$encoded",
                parts.getJSONObject(i + 1).getJSONObject("image_url").getString("url"))
        }
        val format = request.getJSONObject("response_format").getJSONObject("json_schema")
        assertTrue(format.getBoolean("strict"))
        assertTrue(format.getJSONObject("schema").getJSONObject("properties").has("photo_count"))
    }

    @Test fun incompleteImageReviewDoesNotFallBackToTextOrASubset() = runBlocking {
        content = """{"photo_count":1,"summary":"Toast","items":[{"name":"toast","kcal":123}]}"""
        val failure = runCatching {
            FoodAi(client).estimatePhotos(listOf(byteArrayOf(1), byteArrayOf(2)), "toast", Meal.LUNCH)
        }.exceptionOrNull()
        assertTrue(failure is IncompletePhotoReview)
        assertEquals(1, requests.size)
    }

    @Test fun invalidMealPhotoBatchesNeverReachGateway() = runBlocking {
        val food = FoodAi(client)
        val page = byteArrayOf(1)
        listOf(emptyList(), listOf(page, byteArrayOf()), List(11) { page }, listOf(ByteArray(8 * 1024 * 1024), page))
            .forEach { pages ->
                assertTrue(runCatching { food.estimatePhotos(pages, "meal", Meal.LUNCH) }.isFailure)
            }
        assertTrue(runCatching {
            food.estimatePhotos(listOf(page), "x".repeat(MEAL_DESCRIPTION_LIMIT + 1), Meal.LUNCH)
        }.isFailure)
        assertTrue(requests.isEmpty())
    }

    @Test fun gatewayFailureDoesNotSwitchModels() = runBlocking {
        status = 429
        val error = runCatching { client.stream("system", emptyList()).toList() }.exceptionOrNull()
        assertTrue(error is AiException)
        assertEquals(1, requests.size)
    }
}
