package io.github.jqssun.airplay.dlna

/** DLNA 设备描述 / SCPD / SOAP / GENA 报文构造与解析（纯 Kotlin，便于单元测试） */
object DlnaXml {

    const val NS_DEVICE = "urn:schemas-upnp-org:device-1-0"
    const val NS_DLNA = "urn:schemas-dlna-org:device-1-0"
    const val NS_SERVICE = "urn:schemas-upnp-org:service-1-0"
    const val NS_SOAP_ENV = "http://schemas.xmlsoap.org/soap/envelope/"
    const val NS_CONTROL = "urn:schemas-upnp-org:control-1-0"

    const val SERVICE_AVT = "AVTransport"
    const val SERVICE_RCS = "RenderingControl"
    const val SERVICE_CMS = "ConnectionManager"

    const val TYPE_AVT = "urn:schemas-upnp-org:service:AVTransport:1"
    const val TYPE_RCS = "urn:schemas-upnp-org:service:RenderingControl:1"
    const val TYPE_CMS = "urn:schemas-upnp-org:service:ConnectionManager:1"

    val SINK_PROTOCOL_INFO: String = listOf(
        "http-get:*:video/mp4:*",
        "http-get:*:video/x-matroska:*",
        "http-get:*:video/webm:*",
        "http-get:*:video/mpeg:*",
        "http-get:*:video/quicktime:*",
        "http-get:*:video/x-msvideo:*",
        "http-get:*:video/MP2T:*",
        "http-get:*:application/vnd.apple.mpegurl:*",
        "http-get:*:application/x-mpegURL:*",
        "http-get:*:audio/mpeg:*",
        "http-get:*:audio/mp4:*",
        "http-get:*:audio/aac:*",
        "http-get:*:audio/flac:*",
        "http-get:*:audio/wav:*",
        "http-get:*:*:*",
    ).joinToString(",")

    fun deviceDescription(udn: String, name: String, ip: String, port: Int): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<root xmlns=\"").append(NS_DEVICE).append("\" xmlns:dlna=\"").append(NS_DLNA).append("\">\n")
        append("<specVersion><major>1</major><minor>0</minor></specVersion>\n")
        append("<URLBase>http://").append(ip).append(':').append(port).append("/</URLBase>\n")
        append("<device>\n")
        append("<deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>\n")
        append("<friendlyName>").append(xmlEscape(name)).append("</friendlyName>\n")
        append("<manufacturer>TV Cast</manufacturer>\n")
        append("<modelDescription>电视投屏接收端</modelDescription>\n")
        append("<modelName>TV Cast Receiver</modelName>\n")
        append("<modelNumber>1.0.0</modelNumber>\n")
        append("<UDN>").append(udn).append("</UDN>\n")
        append("<dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC>\n")
        append("<serviceList>\n")
        appendService(TYPE_AVT, "urn:upnp-org:serviceId:AVTransport", SERVICE_AVT)
        appendService(TYPE_RCS, "urn:upnp-org:serviceId:RenderingControl", SERVICE_RCS)
        appendService(TYPE_CMS, "urn:upnp-org:serviceId:ConnectionManager", SERVICE_CMS)
        append("</serviceList>\n</device>\n</root>")
    }

    private fun StringBuilder.appendService(type: String, id: String, path: String) {
        append("<service>")
        append("<serviceType>").append(type).append("</serviceType>")
        append("<serviceId>").append(id).append("</serviceId>")
        append("<SCPDURL>/scpd/").append(path).append(".xml</SCPDURL>")
        append("<controlURL>/control/").append(path).append("</controlURL>")
        append("<eventSubURL>/event/").append(path).append("</eventSubURL>")
        append("</service>\n")
    }

    /** 精简但合法的 SCPD：动作名齐全，参数统一声明为 string */
    fun scpd(service: String): String {
        val (type, actions, states) = when (service) {
            SERVICE_AVT -> Triple(
                TYPE_AVT,
                listOf(
                    "SetAVTransportURI:InstanceID,CurrentURI,CurrentURIMetaData",
                    "SetNextAVTransportURI:InstanceID,NextURI,NextURIMetaData",
                    "GetMediaInfo:InstanceID,NrTracks,MediaDuration,CurrentURI,CurrentURIMetaData,NextURI,NextURIMetaData,PlayMedium,RecordMedium,WriteStatus",
                    "GetTransportInfo:InstanceID,CurrentTransportState,CurrentTransportStatus,CurrentSpeed",
                    "GetPositionInfo:InstanceID,Track,TrackDuration,TrackMetaData,TrackURI,RelTime,AbsTime,RelCount,AbsCount",
                    "GetDeviceCapabilities:InstanceID,PlayMedia,RecMedia,RecQualityModes",
                    "GetTransportSettings:InstanceID,PlayMode,RecQualityMode",
                    "GetCurrentTransportActions:InstanceID,Actions",
                    "Stop:InstanceID",
                    "Play:InstanceID,Speed",
                    "Pause:InstanceID",
                    "Seek:InstanceID,Unit,Target",
                    "Next:InstanceID",
                    "Previous:InstanceID",
                ),
                listOf(
                    "InstanceID", "CurrentURI", "CurrentURIMetaData", "NextURI", "NextURIMetaData",
                    "NrTracks", "MediaDuration", "PlayMedium", "RecordMedium", "WriteStatus",
                    "CurrentTransportState", "CurrentTransportStatus", "CurrentSpeed",
                    "Track", "TrackDuration", "TrackMetaData", "TrackURI", "RelTime", "AbsTime",
                    "RelCount", "AbsCount", "PlayMedia", "RecMedia", "RecQualityModes",
                    "PlayMode", "RecQualityMode", "Actions", "Speed", "Unit", "Target",
                ),
            )

            SERVICE_RCS -> Triple(
                TYPE_RCS,
                listOf(
                    "ListPresets:InstanceID,CurrentPresetNameList",
                    "SelectPreset:InstanceID,PresetName",
                    "GetMute:InstanceID,Channel,CurrentMute",
                    "SetMute:InstanceID,Channel,DesiredMute",
                    "GetVolume:InstanceID,Channel,CurrentVolume",
                    "SetVolume:InstanceID,Channel,DesiredVolume",
                    "GetVolumeDB:InstanceID,Channel,CurrentVolume",
                    "SetVolumeDB:InstanceID,Channel,DesiredVolume",
                    "GetVolumeDBRange:InstanceID,Channel,MinValue,MaxValue",
                ),
                listOf(
                    "InstanceID", "Channel", "PresetName", "CurrentPresetNameList",
                    "CurrentMute", "DesiredMute", "CurrentVolume", "DesiredVolume", "MinValue", "MaxValue",
                ),
            )

            else -> Triple(
                TYPE_CMS,
                listOf(
                    "GetProtocolInfo:Source,Sink",
                    "GetCurrentConnectionIDs:ConnectionIDs",
                    "GetCurrentConnectionInfo:ConnectionID,RcsID,AVTransportID,ProtocolInfo,PeerConnectionManager,PeerConnectionID,Direction,Status",
                    "PrepareForConnection:RemoteProtocolInfo,PeerConnectionManager,PeerConnectionID,Direction,ConnectionID,AVTransportID,RcsID",
                    "ConnectionComplete:ConnectionID",
                ),
                listOf(
                    "Source", "Sink", "ConnectionIDs", "ConnectionID", "RcsID", "AVTransportID",
                    "ProtocolInfo", "PeerConnectionManager", "PeerConnectionID", "Direction", "Status",
                    "RemoteProtocolInfo",
                ),
            )
        }
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            append("<scpd xmlns=\"").append(NS_SERVICE).append("\">\n")
            append("<specVersion><major>1</major><minor>0</minor></specVersion>\n<actionList>\n")
            actions.forEach { spec ->
                val name = spec.substringBefore(':')
                val args = spec.substringAfter(':', "").split(',').filter { it.isNotBlank() }
                append("<action><name>").append(name).append("</name><argumentList>")
                args.forEach { arg ->
                    append("<argument><name>").append(arg).append("</name>")
                    append("<direction>").append(if (name.startsWith("Get") || name.startsWith("List")) "out" else "in")
                    append("</direction><relatedStateVariable>").append(arg)
                    append("</relatedStateVariable></argument>")
                }
                append("</argumentList></action>\n")
            }
            append("</actionList>\n<serviceStateTable>\n")
            states.forEach { state ->
                append("<stateVariable sendEvents=\"no\"><name>").append(state)
                append("</name><dataType>string</dataType></stateVariable>\n")
            }
            append("</serviceStateTable>\n</scpd>")
        }
    }

    data class SoapRequest(val serviceType: String, val service: String, val action: String, val args: Map<String, String>)

    private val ACTION_NAME = Regex("^\"?([^\"]*)#([^\"]+)\"?$")
    private val FLAT_ARG = Regex("<([A-Za-z0-9_]+)(?:\\s[^>]*)?>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL)

    fun parseSoapRequest(soapActionHeader: String?, body: String): SoapRequest? {
        val header = soapActionHeader?.trim()?.removeSurrounding("\"") ?: ""
        val match = ACTION_NAME.find(header) ?: return null
        val serviceType = match.groupValues[1]
        val action = match.groupValues[2]
        val service = when {
            serviceType.contains("AVTransport") -> SERVICE_AVT
            serviceType.contains("RenderingControl") -> SERVICE_RCS
            serviceType.contains("ConnectionManager") -> SERVICE_CMS
            else -> return null
        }
        val bodyPart = body.substringAfter("<s:Body>", body).substringBefore("</s:Body>")
        val args = LinkedHashMap<String, String>()
        FLAT_ARG.findAll(bodyPart).forEach { m ->
            val name = m.groupValues[1]
            if (name != action && name != "Envelope" && name != "Body") {
                args[name] = xmlUnescape(m.groupValues[2].trim())
            }
        }
        return SoapRequest(serviceType, service, action, args)
    }

    fun soapResponse(serviceType: String, action: String, args: Map<String, String> = emptyMap()): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<s:Envelope xmlns:s=\"").append(NS_SOAP_ENV)
        append("\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">\n<s:Body>\n")
        append("<u:").append(action).append("Response xmlns:u=\"").append(serviceType).append("\">")
        args.forEach { (k, v) -> append('<').append(k).append('>').append(xmlEscape(v)).append("</").append(k).append('>') }
        append("</u:").append(action).append("Response>\n</s:Body>\n</s:Envelope>")
    }

    fun soapFault(code: Int, description: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<s:Envelope xmlns:s=\"").append(NS_SOAP_ENV)
        append("\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">\n<s:Body>\n")
        append("<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail>")
        append("<UPnPError xmlns=\"").append(NS_CONTROL).append("\">")
        append("<errorCode>").append(code).append("</errorCode>")
        append("<errorDescription>").append(xmlEscape(description)).append("</errorDescription>")
        append("</UPnPError></detail></s:Fault>\n</s:Body>\n</s:Envelope>")
    }

    fun didlTitle(metadata: String?): String {
        if (metadata.isNullOrBlank()) return ""
        val match = Regex("<dc:title>(.*?)</dc:title>", RegexOption.DOT_MATCHES_ALL).find(metadata)
            ?: Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(metadata)
        return match?.groupValues?.get(1)?.let(::xmlUnescape)?.trim().orEmpty()
    }

    fun avtLastChange(session: DlnaSession): String {
        val event = buildString {
            append("<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/AVT/\"><InstanceID val=\"0\">")
            append("<TransportState val=\"").append(session.state.upnp).append("\"/>")
            append("<TransportStatus val=\"OK\"/>")
            append("<PlaybackStorageMedium val=\"NETWORK\"/>")
            append("<CurrentPlayMode val=\"NORMAL\"/>")
            append("<CurrentTrackURI val=\"").append(xmlEscape(session.uri)).append("\"/>")
            append("<CurrentTrackDuration val=\"").append(formatDlnaTime(session.durationMs)).append("\"/>")
            append("<RelativeTimePosition val=\"").append(formatDlnaTime(session.positionMs)).append("\"/>")
            append("<CurrentTransportActions val=\"Play,Pause,Stop,Seek\"/>")
            append("</InstanceID></Event>")
        }
        return eventPropertySet(xmlEscape(event))
    }

    fun rcsLastChange(session: DlnaSession): String {
        val event = buildString {
            append("<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/RCS/\"><InstanceID val=\"0\">")
            append("<Volume channel=\"Master\" val=\"").append(session.volume).append("\"/>")
            append("<Mute channel=\"Master\" val=\"").append(if (session.mute) 1 else 0).append("\"/>")
            append("<PresetNameList val=\"FactoryDefaults\"/>")
            append("</InstanceID></Event>")
        }
        return eventPropertySet(xmlEscape(event))
    }

    private fun eventPropertySet(escapedLastChange: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<e:propertyset xmlns:e=\"urn:schemas-upnp-org:event-1-0\">")
        append("<e:property><LastChange>").append(escapedLastChange).append("</LastChange></e:property>")
        append("</e:propertyset>")
    }
}
