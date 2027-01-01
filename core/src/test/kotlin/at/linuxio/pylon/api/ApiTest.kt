package at.linuxio.pylon.api

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.Deflater
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ApiTest {
    private val certificate = HeldCertificate.Builder().commonName("pve.lab").build()
    private val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        start()
    }
    private val pins = mutableSetOf(fingerprint(certificate.certificate))
    private var time = 1_000_000L

    @After fun stop() = server.close()

    private fun api(credentials: Credentials = Credentials.Password("root@pam", "secret")) =
        Api(Product.VE, listOf(Address(server.hostName, server.port)), credentials, pins = { pins }, clock = { time })

    private fun answer(data: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).body("""{"data":$data}""").build())
    private fun ticket(value: String = "PVE:root@pam:1::sig") = answer("""{"username":"root@pam","ticket":"$value","CSRFPreventionToken":"csrf"}""")

    @Test fun anUnknownCertificateIsNotTalkedTo() {
        pins.clear()
        val refused = assertThrows(UnknownCertificate::class.java) { api().get("version") }
        assertEquals(fingerprint(certificate.certificate), refused.fingerprint)
        assertEquals(0, server.requestCount)
    }

    @Test fun ticketCookieAndTokenForWrites() {
        ticket()
        answer("null")
        api().post("nodes/a/qemu/100/status/start", "skiplock" to false, "none" to null)
        assertEquals("/api2/json/access/ticket", server.takeRequest().url.encodedPath)
        val write = server.takeRequest()
        assertEquals("PVEAuthCookie=PVE%3Aroot%40pam%3A1%3A%3Asig", write.headers["Cookie"])
        assertEquals("csrf", write.headers["CSRFPreventionToken"])
        assertEquals("skiplock=0", write.body!!.utf8())
    }

    @Test fun anApiTokenIsSentAsItIs() {
        answer("[]")
        api(Credentials.Token("root@pam!phone", "uuid")).get("nodes")
        assertEquals("PVEAPIToken=root@pam!phone=uuid", server.takeRequest().headers["Authorization"])
    }

    @Test fun theSecondFactorIsAskedForAndAnswered() {
        ticket("PVE:!tfa!%7B%22totp%22%3Atrue%2C%22recovery%22%3A%22unavailable%22%7D:1::sig")
        val api = api()
        val needed = assertThrows(CodeNeeded::class.java) { api.login() }
        assertEquals(setOf("totp"), needed.kinds)
        assertNull(api.ticket)
        ticket()
        api.answer(needed, "totp", "123 456")
        server.takeRequest()
        val body = server.takeRequest().body!!.utf8()
        assert("password=totp%3A123456" in body) { body }
        assert("tfa-challenge=PVE%3A%21tfa%21" in body) { body }
    }

    @Test fun anOldTicketBuysTheNext() {
        ticket("first")
        answer("1")
        val api = api()
        api.get("a")
        time += Api.RENEW + 1
        ticket("second")
        answer("2")
        api.get("b")
        server.takeRequest()
        server.takeRequest()
        assert("password=first" in server.takeRequest().body!!.utf8())
        assertEquals("PVEAuthCookie=second", server.takeRequest().headers["Cookie"])
    }

    @Test fun whatTheServerSaysIsPassedOn() {
        server.enqueue(MockResponse.Builder().code(400).body("""{"data":null,"errors":{"vmid":"already exists\n"},"message":"Parameter verification failed.\n"}""").build())
        val error = assertThrows(ApiError::class.java) { api(Credentials.Token("a@pve!b", "c")).post("x") }
        assertEquals("Parameter verification failed.\nvmid: already exists", error.message)
    }

    @Test fun addresses() {
        assertEquals(Address("pve.lan", 8006), Address.parse(" pve.lan ", 8006))
        assertEquals(Address("pve.lan", 443), Address.parse("https://pve.lan:443/#v1", 8006))
        assertEquals("https://[fd00::2]:8006", Address.parse("fd00::2", 8006)!!.url)
        assertNull(Address.parse("two words", 8006))
    }

    /** A screen of 70 by 66 pixels, sent in ZRLE with a tile of each kind, then as Hextile and a copy. */
    @Test fun theScreenIsPutTogether() {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.writeBytes("RFB 003.008\n")
        out.write(byteArrayOf(1, 2))
        out.write(ByteArray(16) { it.toByte() })
        out.writeInt(0)
        out.writeShort(70); out.writeShort(66); out.write(ByteArray(16)); out.writeInt(2); out.writeBytes("vm")
        fun rect(x: Int, y: Int, w: Int, h: Int, encoding: Int) {
            out.write(byteArrayOf(0, 0)); out.writeShort(1)
            out.writeShort(x); out.writeShort(y); out.writeShort(w); out.writeShort(h); out.writeInt(encoding)
        }
        val red = byteArrayOf(0, 0, -1)
        val blue = byteArrayOf(-1, 0, 0)
        val tiles = ByteArrayOutputStream().apply {
            write(1); write(red) // solid 64x64
            write(2); write(red); write(blue); repeat(64) { write(0x55); } // 6 wide, two colours by turns
            write(128); write(blue); write(127) // 128 of one colour: 64x2
            write(130); write(red); write(blue); write(0x81); write(11) // 6x2 of the second
        }.toByteArray()
        val packed = ByteArray(1000)
        val length = Deflater().run { setInput(tiles); deflate(packed, 0, packed.size, Deflater.SYNC_FLUSH) }
        rect(0, 0, 70, 66, 16); out.writeInt(length); out.write(packed, 0, length)
        rect(0, 0, 16, 16, 5); out.write(2 or 8 or 16); out.write(byteArrayOf(0, -1, 0, 0)); out.write(1); out.write(byteArrayOf(-1, -1, -1, 0)); out.write(0x11); out.write(0x10)
        rect(68, 60, 2, 2, 1); out.writeShort(1); out.writeShort(1)

        val sent = ByteArrayOutputStream()
        var screen: Screen? = null
        Rfb(bytes.toByteArray().inputStream(), sent::write, "password", changed = { screen = it }).run()
        val s = screen!!
        fun at(x: Int, y: Int) = s.pixels[y * s.width + x].toLong() and 0xffffff
        assertEquals(0xff0000, at(40, 40))
        assertEquals(0xff0000, at(64, 0))
        assertEquals(0x0000ff, at(65, 0))
        assertEquals(0x0000ff, at(3, 65))
        assertEquals(0x0000ff, at(66, 65))
        assertEquals(0x00ff00, at(0, 0))
        assertEquals(0xffffff, at(2, 1))
        assertEquals(0x00ff00, at(3, 1))
        assertEquals(0xffffff, at(68, 60))
        assertArrayEquals("RFB 003.008\n".toByteArray() + byteArrayOf(2), sent.toByteArray().copyOf(13))
    }

    /** From the protocol's usual test: what "password" answers to the bytes 0 to 15. */
    @Test fun theScreensPassword() {
        assertEquals(16, Rfb.answer("password", ByteArray(16)).size)
    }
}
