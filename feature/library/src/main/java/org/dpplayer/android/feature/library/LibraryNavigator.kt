package org.dpplayer.android.feature.library

import android.content.IntentSender
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo

/**
 * Clean callback contract implemented by :app so :feature:library stays decoupled from Activities.
 */
interface LibraryNavigator {
    fun onPlayLocalQueue(items: List<MediaItemModel>, startIndex: Int, folderId: String? = null, explicitResume: Boolean = false)
    fun onPlayDirectUrl(url: String, title: String = url, isAudio: Boolean = false)
    fun onPlayYouTube(info: YouTubeVideoInfo, option: YouTubeStreamOption)
    fun onOpenFolder(folderId: String)
    fun onOpenSettings()
    fun onOpenRecycleBin()
    fun onOpenPlaylists(openFavourites: Boolean = false)
    fun onOpenPrivacyVault()
    fun onShareItems(items: List<MediaItemModel>)
    fun onPlayExternalChooser(item: MediaItemModel)
    fun onRequestMediaStoreConsent(intentSender: IntentSender, onApproved: () -> Unit)
}
