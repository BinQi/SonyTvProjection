package io.github.jqssun.airplay.dlna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DlnaProtocolTest {

    @Test
    fun timeFormatRoundTrip() {
        assertEquals("00:00:00", formatDlnaTime(0))
        assertEquals("00:01:05", formatDlnaTime(65_000))
        assertEquals("01:02:03", formatDlnaTime(3_723_000))
        assertEquals(65_000L, parseDlnaTime("00:01:05"))
        assertEquals(90_000L, parseDlnaTime("01:30"))
        assertEquals(42_000L, parseDlnaTime("42"))
        assertNull(parseDlnaTime("abc"))
    }

    @Test
    fun didlTitleExtraction() {
        val didl = """
            <DIDL-Lite xmlns:dc="http://purl.org/dc/elements/1.1/">
              <item><dc:title>测试 &amp; 视频</dc:title></item>
            </DIDL-Lite>
        """.trimIndent()
        assertEquals("测试 & 视频", DlnaXml.didlTitle(didl))
        assertEquals("", DlnaXml.didlTitle(null))
    }

    @Test
    fun parseSetAvTransportUri() {
        val soap = """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <CurrentURI>http://192.168.1.2/video.mp4</CurrentURI>
                  <CurrentURIMetaData></CurrentURIMetaData>
                </u:SetAVTransportURI>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val request = DlnaXml.parseSoapRequest(
            "\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"",
            soap,
        )
        assertNotNull(request)
        assertEquals(DlnaXml.SERVICE_AVT, request!!.service)
        assertEquals("SetAVTransportURI", request.action)
        assertEquals("http://192.168.1.2/video.mp4", request.args["CurrentURI"])
        assertEquals("0", request.args["InstanceID"])
    }

    @Test
    fun parseSeekAndVolume() {
        val seek = DlnaXml.parseSoapRequest(
            "\"urn:schemas-upnp-org:service:AVTransport:1#Seek\"",
            "<s:Body><u:Seek><InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>00:00:30</Target></u:Seek></s:Body>",
        )
        assertEquals("REL_TIME", seek?.args?.get("Unit"))
        assertEquals(30_000L, parseDlnaTime(seek?.args?.get("Target")))

        val volume = DlnaXml.parseSoapRequest(
            "\"urn:schemas-upnp-org:service:RenderingControl:1#SetVolume\"",
            "<s:Body><u:SetVolume><InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>35</DesiredVolume></u:SetVolume></s:Body>",
        )
        assertEquals(DlnaXml.SERVICE_RCS, volume?.service)
        assertEquals("35", volume?.args?.get("DesiredVolume"))
    }

    @Test
    fun rejectUnknownSoapAction() {
        assertNull(DlnaXml.parseSoapRequest("\"urn:foo:bar#Baz\"", ""))
        assertNull(DlnaXml.parseSoapRequest(null, ""))
    }

    @Test
    fun responseAndFaultContainExpectedTags() {
        val response = DlnaXml.soapResponse(
            DlnaXml.TYPE_AVT,
            "GetTransportInfo",
            mapOf("CurrentTransportState" to "PLAYING"),
        )
        assertTrue(response.contains("<u:GetTransportInfoResponse"))
        assertTrue(response.contains("<CurrentTransportState>PLAYING</CurrentTransportState>"))

        val fault = DlnaXml.soapFault(701, "Transition not available")
        assertTrue(fault.contains("<errorCode>701</errorCode>"))
        assertTrue(fault.contains("Transition not available"))
    }

    @Test
    fun deviceDescriptionHasRendererAndServices() {
        val xml = DlnaXml.deviceDescription("uuid:test-udn", "客厅电视", "192.168.1.10", 38080)
        assertTrue(xml.contains("MediaRenderer:1"))
        assertTrue(xml.contains("DMR-1.50"))
        assertTrue(xml.contains("<friendlyName>客厅电视</friendlyName>"))
        assertTrue(xml.contains("/control/AVTransport"))
        assertTrue(xml.contains("/control/RenderingControl"))
        assertTrue(xml.contains("/control/ConnectionManager"))
        assertTrue(xml.contains("http://192.168.1.10:38080/"))
    }

    @Test
    fun scpdIsWellFormedEnough() {
        val avt = DlnaXml.scpd(DlnaXml.SERVICE_AVT)
        assertTrue(avt.contains("<name>SetAVTransportURI</name>"))
        assertTrue(avt.contains("<name>Play</name>"))
        assertTrue(avt.contains("<name>Seek</name>"))
        val rcs = DlnaXml.scpd(DlnaXml.SERVICE_RCS)
        assertTrue(rcs.contains("<name>SetVolume</name>"))
        assertTrue(rcs.contains("<name>GetVolume</name>"))
    }

    @Test
    fun lastChangeEventsAreEscaped() {
        val session = DlnaSession(
            uri = "http://host/a.mp4?x=1&y=2",
            state = TransportState.PLAYING,
            durationMs = 60_000,
            volume = 55,
        )
        val avt = DlnaXml.avtLastChange(session)
        assertTrue(avt.contains("&amp;"))
        assertTrue(avt.contains("PLAYING"))
        val rcs = DlnaXml.rcsLastChange(session)
        assertTrue(rcs.contains("55"))
    }
}
