package app.dayiplayer.ui

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.ai.AiService

/**
 * Which sections a menu offers. The TV's side menu (beside the guide and beside Movies & Series) and the phone's and
 * tablet's bottom menu all ask here, so a section cannot be in one and missing from another. [hasGuide]: the playlist in
 * use has a TV guide. [library]: it has films or series. A kids profile gets live TV, Home, Sports and Search.
 */
class MenuShown(settings: AppSettings, hasGuide: Boolean, library: Boolean, kids: Boolean) {
    val home = settings.showHome
    val sports = settings.showSports && (hasGuide || settings.sportsScores)
    val radar = settings.showRadar && hasGuide && !kids
    val radio = settings.showRadio && !kids
    val library = settings.showLibrary && library && !kids
    val recordings = settings.showRecordings && !kids
    val assistant = settings.aiService != AiService.OFF && settings.menu.assistant && !kids
}
