/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.TextNode
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.AuthType
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.BodyType
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.Mode
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.OnFailure
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.Target
import io.airbyte.integrations.destination.outboundapi.template.Template
import io.github.oshai.kotlinlogging.KotlinLogging
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

private val logger = KotlinLogging.logger {}

enum class Outcome { SUCCESS, RETRY, REJECTED }

/** What happened to one HTTP request (all its items share it). */
data class RequestResult(
    val target: String,
    val items: List<Item>,
    val outcome: Outcome,
    val httpStatus: Int?,
    val error: String?,
    val receipt: String?,
    val rejectedCount: Int?,
    val requestBody: String,
    val responseBody: String?,
    val durationMs: Long,
)

/**
 * Sends items to one [Target]: cuts them into requests ([Mode]), renders each body ([Template]), authenticates
 * (static token, or a login token cached per target and renewed once on 401/403), runs up to max_in_flight
 * requests at once and classifies each answer as SUCCESS / RETRY / REJECTED. Never throws for transport or
 * source errors - those are results; a broken template throws (configuration error, nothing sent).
 */
class TargetClient(private val mapper: ObjectMapper) {

    private val template = Template(mapper)
    private val clients = ConcurrentHashMap<String, HttpClient>()
    private val tokens = ConcurrentHashMap<String, Pair<String, Long>>()

    internal class Compiled(val body: JsonNode?, val bodyText: String, val item: JsonNode?, val success: JsonNode?, val failed: JsonNode?)

    private fun compile(t: Target): Compiled {
        fun opt(text: String?, what: String) = text?.let { template.parseJson(it, "${t.name}.$what") }
        return Compiled(
            body = if (t.bodyType == BodyType.JSON) template.parseJson(t.body, "${t.name}.body") else null,
            bodyText = t.body,
            item = opt(t.item, "item"),
            success = opt(t.itemSuccess, "item_success"),
            failed = opt(t.itemFailed, "item_failed"),
        )
    }

    internal data class Chunk(val status: String?, val items: List<Item>)

    internal fun chunks(t: Target, items: List<Item>): List<Chunk> =
        when (t.mode) {
            Mode.SINGLE -> items.map { Chunk(it.status, listOf(it)) }
            Mode.GROUP_BY_STATUS -> items.groupBy { it.status }.flatMap { (status, group) ->
                group.chunked(t.maxItems).map { Chunk(status, it) }
            }
            Mode.BATCH -> items.chunked(t.maxItems).map { Chunk(null, it) }
        }

    fun send(t: Target, items: List<Item>): List<RequestResult> {
        if (items.isEmpty()) return emptyList()
        val compiled = compile(t)
        val requests = chunks(t, items).map { chunk -> Triple(chunk, url(t, chunk), render(t, compiled, chunk)) }
        if (requests.size == 1 || t.maxInFlight == 1) {
            return requests.map { (chunk, url, body) -> execute(t, chunk.items, url, body) }
        }
        val pool = Executors.newFixedThreadPool(minOf(t.maxInFlight, requests.size))
        try {
            val futures: List<Future<RequestResult>> =
                requests.map { (chunk, url, body) -> pool.submit<RequestResult> { execute(t, chunk.items, url, body) } }
            return futures.map { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    private fun mapped(t: Target, status: String?) =
        when (status) {
            Item.SUCCESS -> t.statusSuccessValue
            Item.FAILED -> t.statusFailedValue
            else -> status
        }

    private fun itemValue(t: Target, item: Item, name: String): Any? =
        when (name) {
            "id" -> item.id
            "message" -> item.message
            "payload" -> item.payload
            "status" -> mapped(t, item.status)
            "stream" -> item.stream
            else -> item.attrs.get(name.removePrefix("record."))?.takeUnless { it.isNull }
        }

    /** The URL may carry placeholders of a single item ({{id}}, {{record.x}}), URL-encoded. */
    internal fun url(t: Target, chunk: Chunk): String {
        if (!t.url.contains("{{")) return t.url
        val single = chunk.items.singleOrNull()
        return template.renderText(t.url) { name ->
            val v = when {
                name == "target" -> t.name
                name == "status" && chunk.status != null -> mapped(t, chunk.status)
                single != null -> itemValue(t, single, name)
                else -> null
            }
            v?.let { URLEncoder.encode(if (it is JsonNode) it.asText() else it.toString(), Charsets.UTF_8).replace("+", "%20") }
        }
    }

    internal fun render(t: Target, c: Compiled, chunk: Chunk): String {
        val single = chunk.items.singleOrNull()
        val lookup: (String) -> Any? = { name ->
            when {
                name == "items" -> itemsArray(t, c, chunk.items, null)
                name.startsWith("items.") -> itemsArray(t, c, chunk.items, name.removePrefix("items.").uppercase())
                name == "ids" -> JsonNodeFactory.instance.arrayNode().also { a -> chunk.items.forEach { a.add(it.id) } }
                name == "count" -> chunk.items.size
                name == "target" -> t.name
                name == "status" && chunk.status != null -> mapped(t, chunk.status)
                single != null -> itemValue(t, single, name)
                else -> null
            }
        }
        return if (c.body != null) mapper.writeValueAsString(template.renderJson(c.body, lookup))
        else template.renderText(c.bodyText, lookup)
    }

    private fun itemsArray(t: Target, c: Compiled, items: List<Item>, only: String?): JsonNode {
        val array = JsonNodeFactory.instance.arrayNode()
        items.filter { only == null || it.status == only }.forEach { item ->
            val tpl = (if (item.success) c.success else c.failed) ?: c.item
            array.add(if (tpl == null) TextNode.valueOf(item.id) else template.renderJson(tpl, { itemValue(t, item, it) }))
        }
        return array
    }

    private fun execute(t: Target, items: List<Item>, url: String, body: String): RequestResult {
        val start = System.currentTimeMillis()
        var status: Int? = null
        var response: String? = null
        val (outcome, error) =
            try {
                var r = call(t, url, body, fresh = false)
                if ((r.statusCode() == 401 || r.statusCode() == 403) && t.auth.type == AuthType.LOGIN) {
                    tokens.remove(t.name)
                    r = call(t, url, body, fresh = true)
                }
                status = r.statusCode()
                response = r.body()
                judge(t, r.statusCode(), r.body())
            } catch (e: Exception) {
                Outcome.RETRY to "${e.javaClass.simpleName}: ${e.message}"
            }
        val json = response?.let { runCatching { mapper.readTree(it) }.getOrNull() }
        val receipt = t.receiptPath?.let { Template.at(json, it)?.takeUnless { n -> n.isNull }?.asText() }
        val rejected = t.rejectedCountPath?.let { Template.at(json, it)?.takeIf { n -> n.canConvertToInt() }?.asInt() }
        val duration = System.currentTimeMillis() - start
        if (outcome == Outcome.SUCCESS) {
            logger.info { "[${t.name}] ${items.size} item(s) -> HTTP $status in ${duration}ms" + (if ((rejected ?: 0) > 0) ", source did not update $rejected" else "") }
        } else {
            logger.warn { "[${t.name}] ${items.size} item(s) -> $outcome in ${duration}ms: $error" }
        }
        return RequestResult(t.name, items, outcome, status, error, receipt, rejected, body, response, duration)
    }

    fun judge(t: Target, status: Int, body: String?): Pair<Outcome, String?> {
        if (status !in 200..299) {
            val outcome = if (status in t.retryOnHttp || status == 401 || status == 403) Outcome.RETRY else Outcome.REJECTED
            return outcome to "HTTP $status: ${abbreviate(body)}"
        }
        val path = t.successPath ?: return Outcome.SUCCESS to null
        val value =
            try {
                Template.at(body?.takeIf { it.isNotBlank() }?.let { mapper.readTree(it) }, path)
            } catch (e: Exception) {
                return (if (t.onBusinessFailure == OnFailure.RETRY) Outcome.RETRY else Outcome.REJECTED) to
                    "HTTP $status but the answer is not JSON: ${abbreviate(body)}"
            }
        val text = value?.takeUnless { it.isNull }?.asText()
        if (text != null && t.successValues.any { it.equals(text, ignoreCase = true) }) return Outcome.SUCCESS to null
        val outcome = if (t.onBusinessFailure == OnFailure.RETRY) Outcome.RETRY else Outcome.REJECTED
        return outcome to "HTTP $status but $path=$text: ${abbreviate(body)}"
    }

    private fun call(t: Target, url: String, body: String, fresh: Boolean): HttpResponse<String> {
        val builder =
            HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(t.timeoutSeconds))
                .header("Content-Type", t.contentType)
                .header("Accept", "application/json, */*")
                .method(t.method, HttpRequest.BodyPublishers.ofString(body))
        t.headers.forEach { (k, v) -> builder.setHeader(k, v) }
        val token =
            when (t.auth.type) {
                AuthType.NONE -> null
                AuthType.BEARER -> t.auth.token
                AuthType.LOGIN -> loginToken(t, fresh)
            }
        if (token != null) builder.setHeader(t.auth.header, t.auth.prefix + token)
        return client(t).send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    /** Logs in (once per target until the token expires) - also used by `check`. */
    fun loginToken(t: Target, fresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        tokens[t.name]?.takeIf { !fresh && it.second > now }?.let { return it.first }
        synchronized(tokens) {
            tokens[t.name]?.takeIf { !fresh && it.second > System.currentTimeMillis() }?.let { return it.first }
            val request =
                HttpRequest.newBuilder(URI.create(t.auth.loginUrl!!))
                    .timeout(Duration.ofSeconds(t.timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(t.auth.loginBody ?: "{}"))
                    .build()
            val r = client(t).send(request, HttpResponse.BodyHandlers.ofString())
            check(r.statusCode() in 200..299) { "login to ${t.name} failed: HTTP ${r.statusCode()} ${abbreviate(r.body())}" }
            val root = mapper.readTree(r.body())
            val token =
                Template.at(root, t.auth.tokenPath)?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("login answer of ${t.name} has no ${t.auth.tokenPath}")
            val ttl =
                t.auth.expiresInPath?.let { Template.at(root, it) }?.takeIf { it.canConvertToLong() && it.asLong() > 0 }?.asLong()
                    ?: t.auth.tokenTtlSeconds
            tokens[t.name] = token to System.currentTimeMillis() + maxOf(30, ttl - 60) * 1000
            return token
        }
    }

    private fun client(t: Target): HttpClient =
        clients.computeIfAbsent(t.name) {
            val b = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(minOf(10, t.timeoutSeconds))).followRedirects(HttpClient.Redirect.NORMAL)
            if (t.insecureTls) {
                val ctx = SSLContext.getInstance("TLS")
                ctx.init(null, arrayOf<TrustManager>(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                }), SecureRandom())
                b.sslContext(ctx)
            }
            b.build()
        }

    companion object {
        fun abbreviate(text: String?, max: Int = 300): String {
            if (text == null) return ""
            val flat = text.replace(Regex("\\s+"), " ")
            return if (flat.length <= max) flat else flat.substring(0, max) + "..."
        }
    }
}
