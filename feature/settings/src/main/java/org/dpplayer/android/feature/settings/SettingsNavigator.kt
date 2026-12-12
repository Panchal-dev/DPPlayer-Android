package org.dpplayer.android.feature.settings

import org.dpplayer.android.core.model.MediaItemModel

/** Clean callback contract implemented by :app so :feature:settings stays decoupled from Activities. */
interface SettingsNavigator {
    fun onOpenPlaylists(openFavourites: Boolean = false)
    fun onOpenPrivacyVault()
    fun onOpenRecycleBin()
    fun onOpenSystemNotificationSettings()
    fun onExportSettingsJson(jsonContent: String)
    fun onRequestImportSettingsJson(onLoaded: (String) -> Unit)
    fun onExportErrorLogs(reportText: String)
    fun onOpenAllFilesAccessSettings()
    fun hasAllFilesAccess(): Boolean
    fun onPlayPrivateItems(items: List<MediaItemModel>, startIndex: Int)
}
