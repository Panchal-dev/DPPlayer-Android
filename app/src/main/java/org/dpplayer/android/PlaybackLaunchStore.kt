package org.dpplayer.android

import android.net.Uri
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import java.util.concurrent.atomic.AtomicReference

/**
 * In-process handoff store between MainActivity and PlayerHostActivity.
 * Avoids Android's 1 MB Intent Binder TransactionTooLargeException on large folder queues.
 */
sealed interface PendingPlaybackRequest {
    data class LocalQueue(
        val items: List<MediaItemModel>,
        val startIndex: Int,
        val folderId: String? = null,
        val explicitResume: Boolean = false,
    ) : PendingPlaybackRequest

    data class DirectStream(
        val uri: Uri,
        val title: String,
        val isAudio: Boolean = false,
        val isNetwork: Boolean = true,
    ) : PendingPlaybackRequest

    data class YouTubeStream(
        val info: YouTubeVideoInfo,
        val option: YouTubeStreamOption,
    ) : PendingPlaybackRequest
}

object PlaybackLaunchStore {
    private val pending = AtomicReference<PendingPlaybackRequest?>(null)

    fun put(request: PendingPlaybackRequest) {
        pending.set(request)
    }

    fun consume(): PendingPlaybackRequest? = pending.getAndSet(null)
}
