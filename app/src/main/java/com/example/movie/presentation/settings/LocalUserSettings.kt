package com.example.movie.presentation.settings

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.movie.domain.model.UserSettings
import com.example.movie.domain.model.UserSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

val LocalUserSettings = staticCompositionLocalOf<UserSettingsRepository> {
    DefaultUserSettings
}

private object DefaultUserSettings : UserSettingsRepository {
    override val settings: StateFlow<UserSettings> = MutableStateFlow(UserSettings())

    override fun setExtractPlex(enabled: Boolean) = Unit

    override fun setPlexBackdrop(enabled: Boolean) = Unit

    override fun setTvAllUltraBlur(enabled: Boolean) = Unit

    override fun setTvAutoFrames(enabled: Boolean) = Unit

    override fun setTvOriginalFrames(enabled: Boolean) = Unit

    override fun setPlexEdit(enabled: Boolean) = Unit

    override fun setHeroPosterColors(enabled: Boolean) = Unit

    override fun setHeroPosterPage(enabled: Boolean) = Unit

    override fun setPlexIntensity(value: Float) = Unit

    override fun setPlexLight(value: Float) = Unit

    override fun setPlexCorner(value: Float) = Unit

    override fun setPlexWhite(value: Float) = Unit

    override fun setPlexPunch(index: Int, value: Float) = Unit

    override fun setPlexPick(index: Int, color: Int) = Unit

    override fun resetPlexTone() = Unit

    override fun setShowLogos(enabled: Boolean) = Unit

    override fun setAutoBackdrop(enabled: Boolean) = Unit

    override fun setWatchGlow(enabled: Boolean) = Unit

    override fun setHaptic(enabled: Boolean) = Unit

    override fun setGyro(enabled: Boolean) = Unit

    override fun setDetailParallax(enabled: Boolean) = Unit

    override fun setShowPosterTitles(enabled: Boolean) = Unit

    override fun setShowReleaseDate(enabled: Boolean) = Unit

    override fun setLargePosters(enabled: Boolean) = Unit

    override fun setPosterQuality(quality: String) = Unit

    override fun setImageParallel(count: Int) = Unit

    override fun setPosterMotion(mode: String) = Unit

    override fun setPlayerLogo(enabled: Boolean) = Unit

    override fun setPlayerSpeed(speed: Float) = Unit

    override fun setPlayerPicture(mode: String) = Unit

    override fun setPlayerDelayUs(delayUs: Long) = Unit

    override fun setPlayerBrightness(brightness: Float?) = Unit

    override fun setPlayerUnderCamera(enabled: Boolean) = Unit

    override fun setPlayerAutoNext(enabled: Boolean) = Unit

    override fun setPlayerHdr(enabled: Boolean) = Unit

    override fun setPlayerCodec(codec: String) = Unit

    override fun setWatchedBadge(enabled: Boolean) = Unit

    override fun setWhiteTitles(enabled: Boolean) = Unit

    override fun setBarScroll(mode: String) = Unit

    override fun setNavLabels(enabled: Boolean) = Unit

    override fun setSliderShade(enabled: Boolean) = Unit

    override fun setDetailIris(enabled: Boolean) = Unit

    override fun setDetailShutter(enabled: Boolean) = Unit

    override fun setBackdropDissolve(enabled: Boolean) = Unit

    override fun setHomeRailVisible(id: String, visible: Boolean) = Unit

    override fun setHomeRailsVisible(ids: Collection<String>, visible: Boolean) = Unit

    override fun setHomeRailOrder(order: List<String>) = Unit

    override fun setLibraryOrder(order: List<String>) = Unit

    override fun setShelfFill(id: String, color: Int) = Unit

    override fun setHideRailsLookHint(hidden: Boolean) = Unit

    override fun setAppTheme(theme: String) = Unit

    override fun setWatchedPercent(percent: Int) = Unit

    override fun setCountFromStart(enabled: Boolean) = Unit

    override fun setQualityHintSeen(seen: Boolean) = Unit

    override fun setNetworkTimeoutSec(seconds: Int) = Unit

    override fun setHapticFeel(slot: String, feel: String) = Unit

    override fun setHeaderFill(enabled: Boolean) = Unit

    override fun setHints(enabled: Boolean) = Unit

    override fun setHomeHintSeen(seen: Boolean) = Unit

    override fun setHomeHintShown(shown: Boolean) = Unit

    override fun setCatalogHintSeen(seen: Boolean) = Unit

    override fun replace(settings: UserSettings) = Unit
}
