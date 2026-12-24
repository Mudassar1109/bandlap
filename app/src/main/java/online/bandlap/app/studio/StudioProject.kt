package online.bandlap.app.studio

import java.util.UUID

data class StudioClip(
    val id: String = UUID.randomUUID().toString(),
    val sourcePath: String,
    val startMs: Long,
    val sourceOffsetMs: Long,
    val durationMs: Long
) {
    init {
        require(sourcePath.isNotBlank()) { "Clip source path cannot be blank." }
        require(startMs >= 0) { "Clip start cannot be negative." }
        require(sourceOffsetMs >= 0) { "Source offset cannot be negative." }
        require(durationMs > 0) { "Clip duration must be positive." }
    }

    val endMs: Long get() = startMs + durationMs
}

data class StudioTrack(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val muted: Boolean = false,
    val volume: Float = 1f,
    val clips: List<StudioClip> = emptyList()
) {
    init {
        require(name.isNotBlank()) { "Track name cannot be blank." }
        require(volume in 0f..1f) { "Track volume must be between 0 and 1." }
    }
}

data class StudioProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled project",
    val tracks: List<StudioTrack> = emptyList()
) {
    fun addTrack(name: String): StudioProject =
        copy(tracks = tracks + StudioTrack(name = name))

    fun addClip(trackId: String, clip: StudioClip): StudioProject =
        updateTrack(trackId) { it.copy(clips = (it.clips + clip).sortedBy(StudioClip::startMs)) }

    fun setTrackMuted(trackId: String, muted: Boolean): StudioProject =
        updateTrack(trackId) { it.copy(muted = muted) }

    fun setTrackVolume(trackId: String, volume: Float): StudioProject {
        require(volume in 0f..1f) { "Track volume must be between 0 and 1." }
        return updateTrack(trackId) { it.copy(volume = volume) }
    }

    fun moveClip(trackId: String, clipId: String, newStartMs: Long): StudioProject {
        require(newStartMs >= 0) { "Clip start cannot be negative." }
        return updateClip(trackId, clipId) { it.copy(startMs = newStartMs) }
    }

    fun duplicateClip(trackId: String, clipId: String, newStartMs: Long): StudioProject {
        require(newStartMs >= 0) { "Clip start cannot be negative." }
        val track = track(trackId)
        val original = track.clips.firstOrNull { it.id == clipId }
            ?: error("Clip not found: $clipId")
        val duplicate = original.copy(id = UUID.randomUUID().toString(), startMs = newStartMs)
        return addClip(trackId, duplicate)
    }

    /** Splits timeline metadata while preserving the correct source offsets. */
    fun splitClip(trackId: String, clipId: String, atTimelineMs: Long): StudioProject {
        val track = track(trackId)
        val clip = track.clips.firstOrNull { it.id == clipId }
            ?: error("Clip not found: $clipId")
        require(atTimelineMs > clip.startMs && atTimelineMs < clip.endMs) {
            "Split point must be inside the clip."
        }
        val leftDuration = atTimelineMs - clip.startMs
        val rightDuration = clip.durationMs - leftDuration
        val left = clip.copy(durationMs = leftDuration)
        val right = clip.copy(
            id = UUID.randomUUID().toString(),
            startMs = atTimelineMs,
            sourceOffsetMs = clip.sourceOffsetMs + leftDuration,
            durationMs = rightDuration
        )
        return updateTrack(trackId) { current ->
            current.copy(clips = current.clips.flatMap { if (it.id == clipId) listOf(left, right) else listOf(it) }
                .sortedBy(StudioClip::startMs))
        }
    }

    fun removeClip(trackId: String, clipId: String): StudioProject =
        updateTrack(trackId) { it.copy(clips = it.clips.filterNot { clip -> clip.id == clipId }) }

    private fun track(trackId: String): StudioTrack =
        tracks.firstOrNull { it.id == trackId } ?: error("Track not found: $trackId")

    private fun updateClip(trackId: String, clipId: String, transform: (StudioClip) -> StudioClip): StudioProject =
        updateTrack(trackId) { track ->
            require(track.clips.any { it.id == clipId }) { "Clip not found: $clipId" }
            track.copy(clips = track.clips.map { if (it.id == clipId) transform(it) else it }
                .sortedBy(StudioClip::startMs))
        }

    private fun updateTrack(trackId: String, transform: (StudioTrack) -> StudioTrack): StudioProject {
        require(tracks.any { it.id == trackId }) { "Track not found: $trackId" }
        return copy(tracks = tracks.map { if (it.id == trackId) transform(it) else it })
    }
}
