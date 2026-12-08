package com.example.webrtc

/**
 * Optimizes WebRTC SDP offers and answers for ultra-low-latency local Wi-Fi (LAN) calls:
 * 1. Reorders m=video payload types to prioritize Hardware H.264 (Constrained Baseline first) -> VP8 -> VP9,
 *    preserving associated RTX retransmission payloads and keeping all codecs as fallback.
 * 2. Sets LAN bandwidth budget (`b=AS`) and `x-google-min/start/max-bitrate` on video fmtp lines so
 *    WebRTC starts at high LAN bitrate immediately instead of ramping slowly from 300 kbps.
 * 3. Tunes Opus audio (`minptime=10`) to minimize audio packetization delay and improve A/V sync.
 */
object SdpLatencyTuner {

    private val RTPMAP_REGEX = Regex("^a=rtpmap:(\\d+)\\s+([A-Za-z0-9_-]+)/\\d+.*$")
    private val FMTP_REGEX = Regex("^a=fmtp:(\\d+)\\s+(.*)$")
    private val APT_REGEX = Regex("apt=(\\d+)")

    fun optimizeForLanLowLatency(
        sdp: String,
        targetVideoMaxBitrateBps: Int,
        preferHardwareH264: Boolean = true
    ): String {
        if (sdp.isBlank()) return sdp
        val lineSep = if (sdp.contains("\r\n")) "\r\n" else "\n"
        val endsWithSep = sdp.endsWith("\n")
        val rawLines = sdp.split(Regex("\r?\n")).toMutableList()
        if (endsWithSep && rawLines.lastOrNull() == "") {
            rawLines.removeAt(rawLines.lastIndex)
        }

        val maxKbps = (targetVideoMaxBitrateBps / 1000).coerceIn(300, 8000)
        val minKbps = (maxKbps * 0.35).toInt().coerceIn(150, maxKbps)
        val startKbps = (maxKbps * 0.80).toInt().coerceIn(minKbps, maxKbps)

        // Split SDP into session header + per-m= sections
        val sections = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        for (line in rawLines) {
            if (line.startsWith("m=") && current.isNotEmpty()) {
                sections.add(current)
                current = mutableListOf()
            }
            current.add(line)
        }
        if (current.isNotEmpty()) {
            sections.add(current)
        }

        val tunedLines = ArrayList<String>(rawLines.size + 12)
        for (section in sections) {
            val header = section.firstOrNull().orEmpty()
            when {
                header.startsWith("m=video ") -> tunedLines.addAll(
                    tuneVideoSection(section, maxKbps, minKbps, startKbps, preferHardwareH264)
                )
                header.startsWith("m=audio ") -> tunedLines.addAll(
                    tuneAudioSection(section)
                )
                else -> tunedLines.addAll(section)
            }
        }

        val joined = tunedLines.joinToString(lineSep)
        return if (endsWithSep) "$joined$lineSep" else joined
    }

    private fun tuneAudioSection(lines: List<String>): List<String> {
        var opusPt: String? = null
        for (line in lines) {
            val m = RTPMAP_REGEX.matchEntire(line) ?: continue
            if (m.groupValues[2].equals("opus", ignoreCase = true)) {
                opusPt = m.groupValues[1]
                break
            }
        }
        if (opusPt == null) return lines

        var updatedFmtp = false
        val out = ArrayList<String>(lines.size + 1)
        for (line in lines) {
            val fm = FMTP_REGEX.matchEntire(line)
            if (fm != null && fm.groupValues[1] == opusPt) {
                var params = fm.groupValues[2]
                if (!params.contains("minptime=")) {
                    params = "$params;minptime=10"
                } else {
                    params = params.replace(Regex("minptime=\\d+"), "minptime=10")
                }
                if (!params.contains("useinbandfec=")) {
                    params = "$params;useinbandfec=1"
                }
                out.add("a=fmtp:$opusPt $params")
                updatedFmtp = true
            } else {
                out.add(line)
                if (!updatedFmtp && line.startsWith("a=rtpmap:$opusPt ")) {
                    out.add("a=fmtp:$opusPt minptime=10;useinbandfec=1")
                    updatedFmtp = true
                }
            }
        }
        return out
    }

    private fun tuneVideoSection(
        lines: List<String>,
        maxKbps: Int,
        minKbps: Int,
        startKbps: Int,
        preferHardwareH264: Boolean
    ): List<String> {
        val codecByPt = linkedMapOf<String, String>()
        val fmtpByPt = linkedMapOf<String, String>()
        val rtxToApt = linkedMapOf<String, String>()
        val aptToRtx = linkedMapOf<String, MutableList<String>>()

        for (line in lines) {
            RTPMAP_REGEX.matchEntire(line)?.let { m ->
                codecByPt[m.groupValues[1]] = m.groupValues[2].uppercase()
            }
            FMTP_REGEX.matchEntire(line)?.let { fm ->
                val pt = fm.groupValues[1]
                val params = fm.groupValues[2]
                fmtpByPt[pt] = params
                if (codecByPt[pt] == "RTX") {
                    APT_REGEX.find(params)?.groupValues?.get(1)?.let { apt ->
                        rtxToApt[pt] = apt
                        aptToRtx.getOrPut(apt) { mutableListOf() }.add(pt)
                    }
                }
            }
        }

        // 1. Reorder m=video payload types while keeping RTX grouped with primary codec
        val headerParts = lines.first().split(" ").filter { it.isNotEmpty() }
        val reorderedHeader = if (preferHardwareH264 && headerParts.size > 3) {
            val prefix = headerParts.take(3)
            val pts = headerParts.drop(3)
            val rtxPts = rtxToApt.keys
            val primaryPts = pts.filter { it !in rtxPts }

            val h264Constrained = mutableListOf<String>()
            val h264Other = mutableListOf<String>()
            val vp8Pts = mutableListOf<String>()
            val vp9Pts = mutableListOf<String>()
            val otherPts = mutableListOf<String>()

            for (pt in primaryPts) {
                when (codecByPt[pt]) {
                    "H264" -> {
                        val fmtp = fmtpByPt[pt].orEmpty().lowercase()
                        if (fmtp.contains("profile-level-id=42e0") || fmtp.contains("profile-level-id=4200")) {
                            h264Constrained.add(pt)
                        } else {
                            h264Other.add(pt)
                        }
                    }
                    "VP8" -> vp8Pts.add(pt)
                    "VP9" -> vp9Pts.add(pt)
                    else -> otherPts.add(pt)
                }
            }

            val orderedPrimary = h264Constrained + h264Other + vp8Pts + vp9Pts + otherPts
            val finalPts = mutableListOf<String>()
            val emitted = hashSetOf<String>()
            for (pt in orderedPrimary) {
                if (emitted.add(pt)) finalPts.add(pt)
                aptToRtx[pt]?.forEach { rtx ->
                    if (emitted.add(rtx)) finalPts.add(rtx)
                }
            }
            for (pt in pts) {
                if (emitted.add(pt)) finalPts.add(pt)
            }
            (prefix + finalPts).joinToString(" ")
        } else {
            lines.first()
        }

        // 2. Apply b=AS and x-google-*-bitrate params on primary video codecs (H264, VP8, VP9)
        val primaryVideoCodecPts = codecByPt.filterValues { it == "H264" || it == "VP8" || it == "VP9" }.keys
        val bitrateExtra = "x-google-min-bitrate=$minKbps;x-google-start-bitrate=$startKbps;x-google-max-bitrate=$maxKbps"

        val out = ArrayList<String>(lines.size + 6)
        out.add(reorderedHeader)

        var wroteBandwidth = false
        val fmtpUpdated = hashSetOf<String>()
        val hasExistingFmtp = fmtpByPt.keys.toSet()

        for (idx in 1 until lines.size) {
            val line = lines[idx]
            if (line.startsWith("b=AS:") || line.startsWith("b=TIAS:")) {
                if (!wroteBandwidth) {
                    out.add("b=AS:$maxKbps")
                    wroteBandwidth = true
                }
                continue
            }

            val fm = FMTP_REGEX.matchEntire(line)
            if (fm != null && fm.groupValues[1] in primaryVideoCodecPts) {
                val pt = fm.groupValues[1]
                val cleaned = fm.groupValues[2]
                    .replace(Regex(";?x-google-(min|start|max)-bitrate=\\d+"), "")
                    .trimStart(';')
                val updated = if (cleaned.isNotEmpty()) "$cleaned;$bitrateExtra" else bitrateExtra
                out.add("a=fmtp:$pt $updated")
                fmtpUpdated.add(pt)
                continue
            }

            out.add(line)

            if (!wroteBandwidth && line.startsWith("c=IN ")) {
                out.add("b=AS:$maxKbps")
                wroteBandwidth = true
            }

            val rm = RTPMAP_REGEX.matchEntire(line)
            if (rm != null) {
                val pt = rm.groupValues[1]
                if (pt in primaryVideoCodecPts && pt !in hasExistingFmtp && pt !in fmtpUpdated) {
                    out.add("a=fmtp:$pt $bitrateExtra")
                    fmtpUpdated.add(pt)
                }
            }
        }

        if (!wroteBandwidth && out.isNotEmpty()) {
            out.add(1, "b=AS:$maxKbps")
        }
        return out
    }
}
