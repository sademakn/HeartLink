package com.example

import com.example.core.model.AppLanguage
import com.example.core.model.BandwidthMode
import com.example.core.model.CallState
import com.example.core.model.PeerDevice
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.nearestCallPipCorner
import com.example.webrtc.LanScreenCapturer
import com.example.webrtc.LanWebRtcManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallUiAndScreenShareTest {

    @Test
    fun alignScreenShareDimensions_alignsTo16pxMacroblocksAndRespectsMaxSide() {
        val (w, h) = LanWebRtcManager.alignScreenShareDimensions(1080, 2400)
        assertTrue(w >= 320 && h >= 320)
        assertTrue(w <= 960 && h <= 960)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
    }

    @Test
    fun lanScreenCapturerAlignDimensions_handlesPortraitLandscapeAndTinySizes() {
        val (pw, ph) = LanScreenCapturer.alignDimensions(1440, 3120, maxSide = 960f)
        assertTrue(pw in 320..960 && ph in 320..960)
        assertTrue(ph > pw)
        assertEquals(0, pw % 16)
        assertEquals(0, ph % 16)

        val (lw, lh) = LanScreenCapturer.alignDimensions(2560, 1440, maxSide = 960f)
        assertTrue(lw in 320..960 && lh in 320..960)
        assertTrue(lw > lh)
        assertEquals(0, lw % 16)
        assertEquals(0, lh % 16)

        val (mw, mh) = LanScreenCapturer.alignDimensions(120, 200, maxSide = 960f)
        assertTrue(mw >= 320 && mh >= 320)
        assertEquals(0, mw % 16)
        assertEquals(0, mh % 16)
    }

    @Test
    fun callStateActive_tracksRemoteHandRaiseAndMicMuteDefaults() {
        val peer = PeerDevice(
            deviceId = "p1",
            nickname = "Kitchen",
            ipAddress = "192.168.1.25",
            port = 8991
        )
        val initial = CallState.Active(
            callId = "c1",
            peer = peer,
            isVideo = true,
            isBabyFeed = false,
            startedAt = 1000L,
            isMicMuted = false,
            isCameraEnabled = true,
            isSpeakerOn = true,
            isUsingFrontCamera = true,
            bandwidthMode = BandwidthMode.BALANCED_480P
        )
        assertFalse(initial.isRemoteHandRaised)
        assertFalse(initial.isRemoteMicMuted)
        assertFalse(initial.isHandRaised)

        val updated = initial.copy(isRemoteHandRaised = true, isRemoteMicMuted = true)
        assertTrue(updated.isRemoteHandRaised)
        assertTrue(updated.isRemoteMicMuted)
    }

    @Test
    fun nearestCallPipCorner_snapsToClosestQuadrant() {
        val minX = 16f
        val maxX = 900f
        val minY = 120f
        val maxY = 1600f

        assertEquals(0, nearestCallPipCorner(100f, 200f, minX, maxX, minY, maxY))
        assertEquals(1, nearestCallPipCorner(800f, 200f, minX, maxX, minY, maxY))
        assertEquals(2, nearestCallPipCorner(100f, 1400f, minX, maxX, minY, maxY))
        assertEquals(3, nearestCallPipCorner(800f, 1400f, minX, maxX, minY, maxY))
    }

    @Test
    fun appStrings_loadsEnglishAndPersianWithoutConstructorOverflow() {
        val en = stringsFor(AppLanguage.EN)
        val fa = stringsFor(AppLanguage.FA)
        assertFalse(en.isRtl)
        assertTrue(fa.isRtl)
        assertTrue(en.sectionQuickActions.isNotBlank())
        assertTrue(fa.sectionNurseryOverview.isNotBlank())
        assertTrue(en.copyBtn.isNotBlank() && en.shareBtn.isNotBlank())
        assertTrue(fa.copyBtn.isNotBlank() && fa.shareBtn.isNotBlank())
        assertTrue(en.callReliabilityTitle.isNotBlank() && fa.callReliabilityTitle.isNotBlank())
        assertTrue(en.testCameraBtn.isNotBlank() && fa.testCameraBtn.isNotBlank())
        assertTrue(en.switchCameraBtn.isNotBlank() && fa.switchCameraBtn.isNotBlank())
    }

    @Test
    fun resolveVideoSenderFallbackAction_handlesRejectedAndMissingSenders() {
        assertEquals(
            LanWebRtcManager.VideoSenderFallbackAction.REUSE_EXISTING_SENDER,
            LanWebRtcManager.resolveVideoSenderFallbackAction(
                hasExistingSender = true,
                existingSenderValid = true,
                existingSenderSetOk = true,
                hasReusableVideoTransceiver = false,
                transceiverSetOk = false
            )
        )
        assertEquals(
            LanWebRtcManager.VideoSenderFallbackAction.REACTIVATE_VIDEO_TRANSCEIVER,
            LanWebRtcManager.resolveVideoSenderFallbackAction(
                hasExistingSender = true,
                existingSenderValid = true,
                existingSenderSetOk = false,
                hasReusableVideoTransceiver = true,
                transceiverSetOk = true
            )
        )
        assertEquals(
            LanWebRtcManager.VideoSenderFallbackAction.ADD_TRACK_AND_RENEGOTIATE,
            LanWebRtcManager.resolveVideoSenderFallbackAction(
                hasExistingSender = true,
                existingSenderValid = false,
                existingSenderSetOk = false,
                hasReusableVideoTransceiver = true,
                transceiverSetOk = false
            )
        )
    }
}
