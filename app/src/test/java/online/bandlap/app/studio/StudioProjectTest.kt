package online.bandlap.app.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioProjectTest {
    @Test fun addTrackAndClip() {
        val project = StudioProject().addTrack("Voice")
        val track = project.tracks.single()
        val updated = project.addClip(track.id, StudioClip(sourcePath = "/take.wav", startMs = 0, sourceOffsetMs = 0, durationMs = 5_000))
        assertEquals(1, updated.tracks.single().clips.size)
    }

    @Test fun splitPreservesTimelineAndSourceOffsets() {
        val project = StudioProject().addTrack("Voice")
        val track = project.tracks.single()
        val withClip = project.addClip(track.id, StudioClip(sourcePath = "/take.wav", startMs = 1_000, sourceOffsetMs = 0, durationMs = 8_000))
        val split = withClip.splitClip(track.id, withClip.tracks.single().clips.single().id, 4_000)
        val clips = split.tracks.single().clips
        assertEquals(2, clips.size)
        assertEquals(3_000L, clips[0].durationMs)
        assertEquals(4_000L, clips[1].startMs)
        assertEquals(3_000L, clips[1].sourceOffsetMs)
        assertEquals(5_000L, clips[1].durationMs)
    }

    @Test fun duplicateAndMoveClip() {
        val project = StudioProject().addTrack("Music")
        val track = project.tracks.single()
        val withClip = project.addClip(track.id, StudioClip(sourcePath = "/music.wav", startMs = 0, sourceOffsetMs = 0, durationMs = 2_000))
        val original = withClip.tracks.single().clips.single()
        val duplicated = withClip.duplicateClip(track.id, original.id, 3_000)
        assertEquals(2, duplicated.tracks.single().clips.size)
        val moved = duplicated.moveClip(track.id, original.id, 500)
        assertEquals(500L, moved.tracks.single().clips.first().startMs)
    }

    @Test fun trackMuteAndVolumeAreStored() {
        val project = StudioProject().addTrack("Voice")
        val track = project.tracks.single()
        val muted = project.setTrackMuted(track.id, true).setTrackVolume(track.id, 0.5f)
        assertTrue(muted.tracks.single().muted)
        assertEquals(0.5f, muted.tracks.single().volume, 0.001f)
        assertFalse(project.tracks.single().muted)
    }
}
