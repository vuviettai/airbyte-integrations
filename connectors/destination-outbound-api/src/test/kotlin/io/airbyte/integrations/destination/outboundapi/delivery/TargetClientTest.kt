/*
 * Copyright (c) 2026 Airbyte, Inc., all rights reserved.
 */

package io.airbyte.integrations.destination.outboundapi.delivery

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpServer
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.RecordConfig
import io.airbyte.integrations.destination.outboundapi.OutboundApiConfig.Target
import io.airbyte.cdk.util.Jsons
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TargetClientTest {
    private val mapper = ObjectMapper()
    private lateinit var server: HttpServer
    private val requests = Collections.synchronizedList(ArrayList<Triple<String, String?, String>>()) // path, auth, body
    private val logins = AtomicInteger()
    @Volatile private var answer: (String, String) -> Pair<Int, String> = { _, _ -> 200 to "{}" }
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val path = ex.requestURI.rawPath
            val (code, out) =
                if (path == "/login") {
                    logins.incrementAndGet()
                    200 to """{"accessToken": "tok${logins.get()}", "expiresIn": 3600}"""
                } else {
                    requests.add(Triple(path, ex.requestHeaders.getFirst("Authorization"), body))
                    answer(path, ex.requestHeaders.getFirst("Authorization") ?: "")
                }
            val bytes = out.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @AfterEach fun stop() = server.stop(0)

    private fun target(json: String): Target =
        OutboundApiConfig.from(
            Jsons.readTree("""{"targets": [$json], "tracking_database": {"host": "h", "database": "d", "username": "u", "password": "p"}}""")
        ).targets.single()

    private val rm = RecordMapper(RecordConfig(statusField = "st", messageField = "msg", payloadField = "payload"), mapper)
    private fun item(id: String, ok: Boolean = true, extra: String = "") =
        rm.toItem("s", mapper.readTree("""{"id": "$id", "st": "${if (ok) "SUCCESS" else "FAILED"}", "msg": "err $id"$extra}"""))

    @Test
    fun `ATTP shape - batch split by success and failed items, login once`() {
        val t =
            target(
                """{"name": "attp", "url": "$base/update", "max_items": 2,
                   "auth": {"type": "LOGIN", "login_url": "$base/login", "login_body": "{}"},
                   "body": "{\"successItems\": \"{{items.SUCCESS}}\", \"failedItems\": \"{{items.FAILED}}\"}",
                   "item_success": "{\"id\": \"{{id}}\"}", "item_failed": "{\"id\": \"{{id}}\", \"errorMessage\": \"{{message}}\"}",
                   "rejected_count_path": "failedCount", "max_in_flight": 1}"""
            )
        answer = { _, _ -> 200 to """{"successCount": 1, "failedCount": 1}""" }
        val results = TargetClient(mapper).send(t, listOf(item("1"), item("2", ok = false), item("3")))
        assertEquals(2, results.size)
        assertTrue(results.all { it.outcome == Outcome.SUCCESS && it.rejectedCount == 1 })
        assertEquals("""{"successItems":[{"id":"1"}],"failedItems":[{"id":"2","errorMessage":"err 2"}]}""", requests[0].third)
        assertEquals("""{"successItems":[{"id":"3"}],"failedItems":[]}""", requests[1].third)
        assertEquals("Bearer tok1", requests[0].second)
        assertEquals(1, logins.get())
    }

    @Test
    fun `CBCCVC shape - one request per status, envelope judged on Succeeded`() {
        val t =
            target(
                """{"name": "cb", "url": "$base/cb", "mode": "GROUP_BY_STATUS", "status_success_value": "C12_SUCCESS",
                   "status_failed_value": "C12_FAILED", "body": "{\"ids\": \"{{ids}}\", \"trangthaiDongbo\": \"{{status}}\"}",
                   "success_path": "Succeeded", "max_in_flight": 1}"""
            )
        answer = { _, _ -> 200 to """{"Succeeded": true}""" }
        val results = TargetClient(mapper).send(t, listOf(item("1"), item("2", ok = false), item("3")))
        assertEquals(listOf(Outcome.SUCCESS, Outcome.SUCCESS), results.map { it.outcome })
        assertEquals("""{"ids":["1","3"],"trangthaiDongbo":"C12_SUCCESS"}""", requests[0].third)
        assertEquals("""{"ids":["2"],"trangthaiDongbo":"C12_FAILED"}""", requests[1].third)

        answer = { _, _ -> 200 to """{"Succeeded": false, "Errors": ["x"]}""" }
        val failed = TargetClient(mapper).send(t, listOf(item("4")))
        assertEquals(Outcome.RETRY, failed.single().outcome)
        assertTrue(failed.single().error!!.contains("Succeeded=false"))
    }

    @Test
    fun `NKT shape - single item, number typing, url placeholder, receipt`() {
        val t =
            target(
                """{"name": "nkt", "url": "$base/mark/{{id}}", "mode": "SINGLE", "status_success_value": "1", "status_failed_value": "0",
                   "body": "{\"Id\": \"{{id}}\", \"TrangThai\": \"{{status|number}}\"}", "receipt_path": "Data.MaTiepNhan"}"""
            )
        answer = { path, _ -> 200 to """{"Data": {"MaTiepNhan": "R-${path.substringAfterLast('/')}"}}""" }
        val results = TargetClient(mapper).send(t, listOf(item("a b"), item("c", ok = false)))
        assertEquals(setOf("R-a%20b", "R-c"), results.map { it.receipt }.toSet())
        val bodies = requests.map { it.third }.toSet()
        assertEquals(setOf("""{"Id":"a b","TrangThai":1}""", """{"Id":"c","TrangThai":0}"""), bodies)
        assertEquals(setOf("/mark/a%20b", "/mark/c"), requests.map { it.first }.toSet())
    }

    @Test
    fun `TEXT body passes the payload through`() {
        val t = target("""{"name": "xml", "url": "$base/x", "mode": "SINGLE", "body_type": "TEXT", "content_type": "application/xml", "body": "{{payload}}"}""")
        TargetClient(mapper).send(t, listOf(item("1", extra = """, "payload": "<HoSo><Id>1</Id></HoSo>"""")))
        assertEquals("<HoSo><Id>1</Id></HoSo>", requests.single().third)
    }

    @Test
    fun `http statuses map to retry or rejected, expired token renewed once`() {
        val t = target("""{"name": "t", "url": "$base/t", "auth": {"type": "LOGIN", "login_url": "$base/login"}, "body": "{}"}""")
        val client = TargetClient(mapper)
        answer = { _, _ -> 503 to "busy" }
        assertEquals(Outcome.RETRY, client.send(t, listOf(item("1"))).single().outcome)
        answer = { _, _ -> 400 to "bad" }
        assertEquals(Outcome.REJECTED, client.send(t, listOf(item("1"))).single().outcome)
        answer = { _, auth -> if (auth == "Bearer tok1") 401 to "expired" else 200 to "{}" }
        val r = client.send(t, listOf(item("1"))).single()
        assertEquals(Outcome.SUCCESS, r.outcome)
        assertEquals(2, logins.get())
        server.stop(0)
        assertEquals(Outcome.RETRY, client.send(t, listOf(item("1"))).single().outcome)
    }

    @Test
    fun `business failure can reject at once`() {
        val t = target("""{"name": "t", "url": "http://x", "body": "{}", "success_path": "status", "success_values": ["succeeded"], "on_business_failure": "REJECTED"}""")
        val c = TargetClient(mapper)
        assertEquals(Outcome.SUCCESS, c.judge(t, 200, """{"Status": "Succeeded"}""").first)
        assertEquals(Outcome.REJECTED, c.judge(t, 200, """{"status": "failed"}""").first)
        assertEquals(Outcome.REJECTED, c.judge(t, 200, "<html>").first)
        assertEquals(Outcome.RETRY, c.judge(t, 429, "").first)
    }
}
