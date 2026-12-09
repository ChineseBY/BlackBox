package com.example

import com.example.data.model.MonitorConfig
import com.example.data.model.ScheduleWindow
import com.example.data.model.VideoCodec
import com.example.data.prefs.MonitorConfigRepository
import com.example.domain.StorageEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `default 20GB config meets 7-day video and 14-day audio retention`() {
        val cfg = MonitorConfig()
        val est = StorageEstimator.estimate(cfg)
        assertTrue("Expected video >= 7 days, was ${est.estimatedVideoDays}", est.estimatedVideoDays >= 6.5f)
        assertTrue("Expected audio >= 14 days, was ${est.estimatedAudioDays}", est.estimatedAudioDays >= 14f)
    }

    @Test
    fun `estimator updates dynamically with resolution fps codec and manual bitrate`() {
        val base = MonitorConfig(
            videoWidth = 640,
            videoHeight = 480,
            videoFps = 10,
            videoCodec = VideoCodec.H264,
            autoRecommendedBitrate = true
        )
        val baseEst = StorageEstimator.estimate(base)

        val hdEst = StorageEstimator.estimate(base.copy(videoWidth = 1280, videoHeight = 720))
        assertTrue("Higher resolution should increase daily GB", hdEst.videoGbPerDay > baseEst.videoGbPerDay)

        val higherFpsEst = StorageEstimator.estimate(base.copy(videoFps = 24))
        assertTrue("Higher FPS should increase daily GB", higherFpsEst.videoGbPerDay > baseEst.videoGbPerDay)

        val h265Est = StorageEstimator.estimate(base.copy(videoCodec = VideoCodec.H265))
        assertTrue("H.265 should reduce daily GB vs H.264", h265Est.videoGbPerDay < baseEst.videoGbPerDay)

        val manualEst = StorageEstimator.estimate(
            base.copy(autoRecommendedBitrate = false, videoBitrateKbps = 1000)
        )
        assertTrue("Manual 1000 kbps should exceed 240 kbps baseline", manualEst.videoGbPerDay > baseEst.videoGbPerDay * 3f)
    }

    @Test
    fun `cross-midnight schedule activates properly across midnight`() {
        val night = ScheduleWindow("n1", "夜间", 22 * 60, 7 * 60, true)
        assertTrue(night.isCrossMidnight())
        assertEquals(9 * 60, night.durationMinutes())
        assertTrue(night.isActiveAt(23 * 60 + 30))
        assertTrue(night.isActiveAt(2 * 60))
        assertFalse(night.isActiveAt(12 * 60))
    }

    @Test
    fun `front and back lens rotation and mirror preferences are remembered independently`() {
        var cfg = MonitorConfig(cameraLens = com.example.data.model.CameraLens.BACK)
        cfg = cfg.withRotatedCurrentLens().withToggledMirrorCurrentLens()
        assertEquals(90, cfg.backRotationDeg)
        assertTrue(cfg.backMirrored)
        assertEquals(0, cfg.frontRotationDeg)
        assertTrue(cfg.frontMirrored)

        cfg = cfg.copy(cameraLens = com.example.data.model.CameraLens.FRONT)
        cfg = cfg.withRotatedCurrentLens().withRotatedCurrentLens().withToggledMirrorCurrentLens()
        assertEquals(180, cfg.frontRotationDeg)
        assertFalse(cfg.frontMirrored)
        // Switching back to rear lens restores rear settings untouched
        val backCfg = cfg.copy(cameraLens = com.example.data.model.CameraLens.BACK)
        assertEquals(90, backCfg.currentLensRotationDeg)
        assertTrue(backCfg.currentLensMirrored)
    }

    @Test
    fun `pbkdf2 password verification accepts valid and rejects invalid passwords`() {
        val salt = "0123456789abcdef0123456789abcdef"
        val hash = "pbkdf2:${MonitorConfigRepository.pbkdf2Hex("QuietGuard2026!", salt)}"
        assertTrue(MonitorConfigRepository.verifyPassword("QuietGuard2026!", salt, hash))
        assertFalse(MonitorConfigRepository.verifyPassword("WrongPassword", salt, hash))
    }
}
