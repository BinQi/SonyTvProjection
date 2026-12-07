package io.github.jqssun.airplay.dlna

import kotlin.math.roundToInt

/** UPnP SOAP 动作分发：AVTransport / RenderingControl / ConnectionManager */
internal class SoapHandler(private val server: DlnaServer) {

    fun dispatch(request: DlnaXml.SoapRequest, clientIp: String): DlnaHttpReply = when (request.service) {
        DlnaXml.SERVICE_AVT -> avTransport(request)
        DlnaXml.SERVICE_RCS -> renderingControl(request)
        DlnaXml.SERVICE_CMS -> connectionManager(request)
        else -> fault(401, "Invalid Action")
    }

    private fun avTransport(request: DlnaXml.SoapRequest): DlnaHttpReply {
        val args = request.args
        val session = server.currentSession()
        return when (request.action) {
            "SetAVTransportURI" -> {
                val uri = args["CurrentURI"].orEmpty()
                val meta = args["CurrentURIMetaData"].orEmpty()
                server.requestSetUri(uri, meta, DlnaXml.didlTitle(meta))
                ok(request, request.action)
            }

            "SetNextAVTransportURI" -> {
                server.requestSetNextUri(args["NextURI"].orEmpty())
                ok(request, request.action)
            }

            "Play" -> {
                if (!session.hasMedia && server.currentNextUri().isBlank()) {
                    fault(701, "Transition not available")
                } else {
                    server.requestPlay()
                    ok(request, request.action)
                }
            }

            "Pause" -> {
                if (!session.hasMedia) fault(701, "Transition not available")
                else {
                    server.requestPause()
                    ok(request, request.action)
                }
            }

            "Stop" -> {
                server.requestStop()
                ok(request, request.action)
            }

            "Seek" -> {
                val unit = args["Unit"].orEmpty()
                val target = args["Target"]
                if (unit != "REL_TIME" && unit != "ABS_TIME") {
                    fault(710, "Seek mode not supported")
                } else {
                    val ms = parseDlnaTime(target)
                    if (ms == null) fault(711, "Illegal seek target") else {
                        server.requestSeek(ms)
                        ok(request, request.action)
                    }
                }
            }

            "Next", "Previous" -> fault(701, "Transition not available")

            "GetTransportInfo" -> ok(
                request,
                request.action,
                linkedMapOf(
                    "CurrentTransportState" to session.state.upnp,
                    "CurrentTransportStatus" to "OK",
                    "CurrentSpeed" to "1",
                ),
            )

            "GetPositionInfo" -> ok(
                request,
                request.action,
                linkedMapOf(
                    "Track" to if (session.hasMedia) "1" else "0",
                    "TrackDuration" to formatDlnaTime(session.durationMs),
                    "TrackMetaData" to session.metadata,
                    "TrackURI" to session.uri,
                    "RelTime" to formatDlnaTime(session.positionMs),
                    "AbsTime" to formatDlnaTime(session.positionMs),
                    "RelCount" to "2147483647",
                    "AbsCount" to "2147483647",
                ),
            )

            "GetMediaInfo" -> ok(
                request,
                request.action,
                linkedMapOf(
                    "NrTracks" to if (session.hasMedia) "1" else "0",
                    "MediaDuration" to formatDlnaTime(session.durationMs),
                    "CurrentURI" to session.uri,
                    "CurrentURIMetaData" to session.metadata,
                    "NextURI" to "",
                    "NextURIMetaData" to "",
                    "PlayMedium" to "NETWORK",
                    "RecordMedium" to "NOT_IMPLEMENTED",
                    "WriteStatus" to "NOT_IMPLEMENTED",
                ),
            )

            "GetDeviceCapabilities" -> ok(
                request,
                request.action,
                linkedMapOf(
                    "PlayMedia" to "NETWORK",
                    "RecMedia" to "NOT_IMPLEMENTED",
                    "RecQualityModes" to "NOT_IMPLEMENTED",
                ),
            )

            "GetTransportSettings" -> ok(
                request,
                request.action,
                linkedMapOf(
                    "PlayMode" to "NORMAL",
                    "RecQualityMode" to "NOT_IMPLEMENTED",
                ),
            )

            "GetCurrentTransportActions" -> ok(
                request,
                request.action,
                mapOf("Actions" to "Play,Pause,Stop,Seek"),
            )

            else -> fault(401, "Invalid Action")
        }
    }

    private fun renderingControl(request: DlnaXml.SoapRequest): DlnaHttpReply {
        val args = request.args
        val session = server.currentSession()
        return when (request.action) {
            "GetVolume" -> ok(request, request.action, mapOf("CurrentVolume" to session.volume.toString()))
            "SetVolume" -> {
                val volume = args["DesiredVolume"]?.toIntOrNull()
                if (volume == null) fault(402, "Invalid Args") else {
                    server.requestVolume(volume)
                    ok(request, request.action)
                }
            }

            "GetMute" -> ok(request, request.action, mapOf("CurrentMute" to if (session.mute) "1" else "0"))
            "SetMute" -> {
                val mute = args["DesiredMute"]?.let { it == "1" || it.equals("true", true) || it.equals("yes", true) }
                if (mute == null) fault(402, "Invalid Args") else {
                    server.requestMute(mute)
                    ok(request, request.action)
                }
            }

            "GetVolumeDB" -> ok(request, request.action, mapOf("CurrentVolume" to volumeDb(session.volume).toString()))
            "SetVolumeDB" -> {
                val db = args["DesiredVolume"]?.toIntOrNull()
                if (db == null) fault(402, "Invalid Args") else {
                    server.requestVolume(((db + 80) / 80.0 * 100).roundToInt().coerceIn(0, 100))
                    ok(request, request.action)
                }
            }

            "GetVolumeDBRange" -> ok(
                request,
                request.action,
                linkedMapOf("MinValue" to "-80", "MaxValue" to "0"),
            )

            "ListPresets" -> ok(request, request.action, mapOf("CurrentPresetNameList" to "FactoryDefaults"))
            "SelectPreset" -> ok(request, request.action)

            else -> fault(401, "Invalid Action")
        }
    }

    private fun connectionManager(request: DlnaXml.SoapRequest): DlnaHttpReply = when (request.action) {
        "GetProtocolInfo" -> ok(
            request,
            request.action,
            linkedMapOf("Source" to "", "Sink" to DlnaXml.SINK_PROTOCOL_INFO),
        )

        "GetCurrentConnectionIDs" -> ok(request, request.action, mapOf("ConnectionIDs" to "0"))
        "GetCurrentConnectionInfo" -> ok(
            request,
            request.action,
            linkedMapOf(
                "RcsID" to "0",
                "AVTransportID" to "0",
                "ProtocolInfo" to "",
                "PeerConnectionManager" to "",
                "PeerConnectionID" to "-1",
                "Direction" to "Input",
                "Status" to "OK",
            ),
        )

        "PrepareForConnection" -> ok(
            request,
            request.action,
            linkedMapOf("ConnectionID" to "0", "AVTransportID" to "0", "RcsID" to "0"),
        )

        "ConnectionComplete" -> ok(request, request.action)
        else -> fault(401, "Invalid Action")
    }

    private fun volumeDb(volume: Int): Int = ((volume / 100.0 * 80) - 80).roundToInt().coerceIn(-80, 0)

    private fun ok(request: DlnaXml.SoapRequest, action: String, args: Map<String, String> = emptyMap()): DlnaHttpReply =
        DlnaHttpReply.xml(200, DlnaXml.soapResponse(request.serviceType, action, args))

    private fun fault(code: Int, description: String): DlnaHttpReply =
        DlnaHttpReply.xml(500, DlnaXml.soapFault(code, description))
}
