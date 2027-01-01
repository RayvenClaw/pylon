package at.linuxio.pylon.api

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UnraidTest {
    private val certificate = HeldCertificate.Builder().commonName("tower.local").build()
    private val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        start()
    }
    private val api = Api(Product.UNRAID, listOf(Address(server.hostName, server.port)), Credentials.Token("", "key"), pins = { setOf(fingerprint(certificate.certificate)) })

    @After fun stop() = server.close()

    private fun says(body: String, code: Int = 200, vararg headers: Pair<String, String>) =
        server.enqueue(MockResponse.Builder().code(code).body(body).apply { headers.forEach { addHeader(it.first, it.second) } }.build())
    private fun refused(block: () -> Unit) = assertThrows(ApiError::class.java) { block() }

    @Test fun theKeyIsSentAndTheQueryWithItsValues() {
        says("""{"data":{"vm":{"start":true}}}""")
        api.does("vm", "start", "s:1")
        val asked = server.takeRequest()
        assertEquals("/graphql", asked.url.encodedPath)
        assertEquals("key", asked.headers["x-api-key"])
        assertNull(asked.headers["Authorization"])
        assertEquals("""{"query":"mutation (${'$'}id: PrefixedID!) { vm { start(id: ${'$'}id) } }","variables":{"id":"s:1"}}""", asked.body!!.utf8())
    }

    @Test fun whatAVersionMayLackIsCutOut() {
        val query = "{ a { id b? c?(x: {y: 1}) { d { e } f? } g } }"
        assertEquals("{ a { id b c(x: {y: 1}) { d { e } f } g } }", plain(query, emptySet()))
        assertEquals("{ a { id b  g } }", plain(query, setOf("c")))
        assertEquals("{ a { id  c(x: {y: 1}) { d { e }  } g } }", plain(query, setOf("b", "f")))
    }

    @Test fun anOlderVersionIsAskedForLessAndThatIsRemembered() {
        says("""{"errors":[{"message":"Cannot query field \"network\" on type \"Metrics\"."}]}""", 400)
        says("""{"data":{"metrics":{"cpu":{"percentTotal":5}}}}""")
        assertEquals(5.0, api.metrics().child("cpu").num("percentTotal")!!, 0.0)
        assertTrue("network" in server.takeRequest().body!!.utf8())
        assertTrue("network" !in server.takeRequest().body!!.utf8())
        says("""{"data":{"metrics":{}}}""")
        api.metrics()
        assertTrue("network" !in server.takeRequest().body!!.utf8())
    }

    @Test fun whatCannotBeDoneWithoutIsAnError() {
        says("""{"errors":[{"message":"Cannot query field \"pause\" on type \"DockerMutations\"."}]}""", 400)
        assertEquals(UNKNOWN, refused { api.does("docker", "pause", "1") }.status)
        assertEquals(1, server.requestCount)
    }

    @Test fun restartingWithoutAWordForIt() {
        says("""{"errors":[{"message":"Cannot query field \"restart\" on type \"DockerMutations\"."}]}""", 400)
        repeat(2) { says("""{"data":{"docker":{}}}""") }
        api.restart("1")
        server.takeRequest()
        assertTrue("stop(" in server.takeRequest().body!!.utf8())
        assertTrue("start(" in server.takeRequest().body!!.utf8())
    }

    @Test fun aPartThatMayFailDoesNotHideTheRest() {
        says("""{"data":{"docker":{"containers":[{"id":"1","names":["/web"],"state":"RUNNING","status":"Up","webUiUrl":null}]}},"errors":[{"message":"x","path":["docker","containers",0,"webUiUrl"]}]}""")
        assertEquals("web", api.containers().single().str("name"))
        // one that must not be empty takes all with it, and is then left out, but only this time
        says("""{"data":null,"errors":[{"message":"x","path":["metrics","network"]}]}""")
        says("""{"data":{"metrics":{}}}""")
        api.metrics()
        assertTrue("network" !in api.lacks)
    }

    @Test fun errorsAreTold() {
        says("""{"data":null,"errors":[{"message":"API key validation failed","extensions":{"code":"UNAUTHENTICATED"}}]}""")
        assertEquals(401, refused { api.array() }.status)
        says("""{"data":null,"errors":[{"message":"Forbidden resource","extensions":{"code":"FORBIDDEN"}}]}""")
        assertEquals(FORBIDDEN, refused { api.array() }.status)
        says("""{"data":{"vms":{"domains":null}},"errors":[{"message":"VMs are not available","path":["vms","domains"]}]}""")
        assertEquals("VMs are not available", refused { api.machines() }.message)
        says("<html>", 502)
        assertTrue("not running" in refused { api.array() }.message!!)
        says("", 302, "Location" to "https://1-2-3-4.hash.myunraid.net/graphql")
        assertTrue("https://1-2-3-4.hash.myunraid.net." in refused { api.array() }.message!!)
    }

    @Test fun statesAreNamedAsElsewhere() {
        says("""{"data":{"docker":{"containers":[{"id":"1","names":["/b"],"state":"EXITED","status":"Up 2 hours (Paused)"},{"id":"2","names":["/a"],"state":"EXITED","status":"Exited (0)"}]}}}""")
        assertEquals(listOf("a" to "stopped", "b" to "paused"), api.containers().map { it.str("name") to it.str("status") })
    }

    @Test fun onlyPlugsAreCounted() {
        fun names(vararg n: String) = plugged(n.map { kotlinx.serialization.json.JsonObject(mapOf("name" to kotlinx.serialization.json.JsonPrimitive(it))) }).map { it.str("name") }
        assertEquals(listOf("eth0", "eth1"), names("lo", "eth0", "eth1", "br0", "bond0", "veth1a", "docker0", "eth0.5"))
        assertEquals(listOf("br0"), names("lo", "br0", "docker0"))
    }

    @Test fun itListens() {
        val got = LinkedBlockingQueue<String>()
        server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                got.add(text)
                if ("connection_init" in text) webSocket.send("""{"type":"connection_ack"}""")
                if ("\"subscribe\"" in text) {
                    webSocket.send("""{"type":"ping"}""")
                    webSocket.send("""{"id":"1","type":"next","payload":{"data":{"n":7}}}""")
                    webSocket.send("""{"id":"1","type":"error","payload":[{"message":"Cannot query field \"n\" on type"}]}""")
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            override fun onOpen(webSocket: WebSocket, response: Response) {}
        }).build())
        val told = LinkedBlockingQueue<Any>()
        api.listen("subscription { n }", { told.add(it.long("n")) }, { told.add(it ?: "over") })
        assertEquals(7L, told.poll(10, TimeUnit.SECONDS))
        assertEquals(UNKNOWN, (told.poll(10, TimeUnit.SECONDS) as ApiError).status)
        assertTrue("\"x-api-key\":\"key\"" in got.poll(10, TimeUnit.SECONDS)!!)
        assertEquals("graphql-transport-ws", server.takeRequest().headers["Sec-WebSocket-Protocol"])
    }
}
