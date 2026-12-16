package com.nova.downloader.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.LibraryItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The player chrome is the part people actually touch, so it is tested without
 * a MediaController or a service: every button reports through a callback and
 * the overlay owns no playback state of its own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerControlsOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var toggles = 0
    private var lastSeek: Long? = null
    private var rotates = 0
    private var audioToggles = 0
    private var shares = 0
    private var renames = 0
    private var deletes = 0
    private var backs = 0
    private var lastSpeed: Float? = null
    private var previous = 0
    private var next = 0
    private var aspectCycles = 0
    private var picturesInPicture = 0
    private var locks = 0
    private var optionsOpens = 0
    private var interactions = 0
    private var lastBrightness: Float? = null
    private var lastVolume: Float? = null

    private fun showOverlay(
        visible: Boolean = true,
        isPlaying: Boolean = false,
        isPrivate: Boolean = false,
        isVideo: Boolean = true,
        audioOnly: Boolean = false,
        canShare: Boolean = true,
        canRename: Boolean = true,
        canDelete: Boolean = true,
        showTransport: Boolean = true,
        speed: Float = 1f,
        advanced: Boolean = false,
        canPictureInPicture: Boolean = true
    ) {
        composeRule.setContent {
            NovaTheme {
                PlayerControlsOverlay(
                    title = "Sample clip",
                    subtitle = "Video · 2.7 MB",
                    isPlaying = isPlaying,
                    isBuffering = false,
                    positionMs = 5_000L,
                    durationMs = 20_000L,
                    speed = speed,
                    isVideo = isVideo,
                    audioOnly = audioOnly,
                    isPrivate = isPrivate,
                    showTransport = showTransport,
                    canShare = canShare,
                    canRename = canRename,
                    canDelete = canDelete,
                    visible = visible,
                    interactionTick = 0,
                    onInteraction = { interactions++ },
                    onHide = {},
                    onBack = { backs++ },
                    onTogglePlay = { toggles++ },
                    onSeekBy = { lastSeek = it },
                    onSeekTo = { lastSeek = it },
                    onSpeedSelected = { lastSpeed = it },
                    onToggleAudioOnly = { audioToggles++ },
                    onRotate = { rotates++ },
                    onShare = { shares++ },
                    onRename = { renames++ },
                    onDelete = { deletes++ },
                    showAdvancedActions = advanced,
                    hasPrevious = advanced,
                    hasNext = advanced,
                    canPictureInPicture = canPictureInPicture,
                    onPrevious = { previous++ },
                    onNext = { next++ },
                    onOpenOptions = { optionsOpens++ },
                    onCycleAspect = { aspectCycles++ },
                    onPictureInPicture = { picturesInPicture++ },
                    onToggleLock = { locks++ },
                    onBrightnessChange = { lastBrightness = it },
                    onVolumeChange = { lastVolume = it }
                )
            }
        }
    }

    @Test
    fun transport_buttons_report_play_seek_and_rotate() {
        showOverlay()

        composeRule.onNodeWithTag("player-play-pause").assertIsDisplayed().performClick()
        assertEquals(1, toggles)

        composeRule.onNodeWithTag("player-rewind").performClick()
        assertEquals(-10_000L, lastSeek)

        composeRule.onNodeWithTag("player-forward").performClick()
        assertEquals(10_000L, lastSeek)

        composeRule.onNodeWithTag("player-rotate").performClick()
        assertEquals(1, rotates)

        composeRule.onNodeWithTag("player-back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun seek_bar_and_speed_pill_are_part_of_the_visible_chrome() {
        showOverlay()

        composeRule.onNodeWithTag("player-seek").assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("player-speed").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("player-speed-1.5").performClick()
        assertEquals(1.5f, lastSpeed ?: 0f, 0.001f)
    }

    @Test
    fun private_items_have_no_share_rename_or_delete_menu() {
        showOverlay(
            isPrivate = true,
            canShare = false,
            canRename = false,
            canDelete = false
        )

        composeRule.onNodeWithTag("player-back").assertIsDisplayed()
        composeRule.onNodeWithTag("player-overflow").assertDoesNotExist()
    }

    @Test
    fun public_items_expose_the_overflow_actions() {
        showOverlay()
        composeRule.onNodeWithTag("player-overflow").performClick()

        composeRule.onNodeWithTag("player-share").assertIsDisplayed().performClick()
        assertEquals(1, shares)

        composeRule.onNodeWithTag("player-overflow").performClick()
        composeRule.onNodeWithTag("player-rename").assertIsDisplayed().performClick()
        assertEquals(1, renames)

        composeRule.onNodeWithTag("player-overflow").performClick()
        composeRule.onNodeWithTag("player-delete").assertIsDisplayed().performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun audio_items_do_not_offer_the_audio_only_toggle() {
        showOverlay(isVideo = false)
        composeRule.onNodeWithTag("player-audio-mode").assertDoesNotExist()
    }

    @Test
    fun video_items_toggle_audio_only_mode() {
        showOverlay(isVideo = true)
        composeRule.onNodeWithTag("player-audio-mode").assertIsDisplayed().performClick()
        assertEquals(1, audioToggles)
    }

    @Test
    fun hidden_chrome_removes_the_transport() {
        showOverlay(visible = false)
        composeRule.onNodeWithTag("player-play-pause").assertDoesNotExist()
    }

    @Test
    fun advanced_controls_report_previous_next_aspect_pip_and_lock() {
        showOverlay(advanced = true, canPictureInPicture = true)

        composeRule.onNodeWithTag("player-prev").assertIsDisplayed().performClick()
        assertEquals(1, previous)

        composeRule.onNodeWithTag("player-next").assertIsDisplayed().performClick()
        assertEquals(1, next)

        composeRule.onNodeWithTag("player-aspect").assertIsDisplayed().performClick()
        assertEquals(1, aspectCycles)

        composeRule.onNodeWithTag("player-pip").assertIsDisplayed().performClick()
        assertEquals(1, picturesInPicture)

        composeRule.onNodeWithTag("player-lock").assertIsDisplayed().performClick()
        assertEquals(1, locks)
    }

    @Test
    fun subtitle_and_audio_shortcuts_open_playback_options() {
        showOverlay(advanced = true)

        composeRule.onNodeWithTag("player-subtitles").performClick()
        composeRule.onNodeWithTag("player-audio-tracks").performClick()

        assertEquals(2, optionsOpens)
    }

    @Test
    fun audio_items_hide_video_only_advanced_controls() {
        showOverlay(isVideo = false, advanced = true)

        composeRule.onNodeWithTag("player-aspect").assertDoesNotExist()
        composeRule.onNodeWithTag("player-pip").assertDoesNotExist()
        composeRule.onNodeWithTag("player-lock").assertIsDisplayed()
    }

    @Test
    fun audio_only_mode_hides_pip_control() {
        showOverlay(isVideo = true, audioOnly = true, advanced = true, canPictureInPicture = true)

        composeRule.onNodeWithTag("player-pip").assertDoesNotExist()
        composeRule.onNodeWithTag("player-audio-mode").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w800dp-h400dp")
    fun wide_landscape_side_rails_expose_progress_semantics_and_reset_autohide() {
        composeRule.setContent {
            NovaTheme {
                Box(Modifier.width(800.dp).height(360.dp)) {
                    PlayerControlsOverlay(
                        title = "Sample clip",
                        subtitle = "Video · 2.7 MB",
                        isPlaying = true,
                        isBuffering = false,
                        positionMs = 5_000L,
                        durationMs = 20_000L,
                        speed = 1f,
                        isVideo = true,
                        audioOnly = false,
                        isPrivate = false,
                        showTransport = true,
                        canShare = true,
                        canRename = true,
                        canDelete = true,
                        visible = true,
                        interactionTick = 0,
                        onInteraction = { interactions++ },
                        onHide = {},
                        onBack = {},
                        onTogglePlay = {},
                        onSeekBy = {},
                        onSeekTo = {},
                        onSpeedSelected = {},
                        onToggleAudioOnly = {},
                        onRotate = {},
                        onShare = {},
                        onRename = {},
                        onDelete = {},
                        showAdvancedActions = true,
                        onBrightnessChange = { lastBrightness = it },
                        onVolumeChange = { lastVolume = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("player-brightness")
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(0.5f, 0f..1f)
                )
            )
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.8f) }
        composeRule.onNodeWithTag("player-volume")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }

        assertEquals(0.8f, lastBrightness ?: 0f, 0.001f)
        assertEquals(0.25f, lastVolume ?: 0f, 0.001f)
        assertEquals(2, interactions)
    }

    @Test
    fun portrait_video_chrome_exposes_48dp_seek_and_rotate_control() {
        composeRule.setContent {
            NovaTheme {
                Box(Modifier.width(360.dp).height(202.dp)) {
                    PlayerPortraitVideoChrome(
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = 2_000L,
                        durationMs = 5_000L,
                        isPrivate = false,
                        canShare = true,
                        canRename = true,
                        canDelete = true,
                        visible = true,
                        interactionTick = 0,
                        onInteraction = {},
                        onHide = {},
                        onBack = { backs++ },
                        onTogglePlay = { toggles++ },
                        onSeekBy = { lastSeek = it },
                        onSeekTo = { lastSeek = it },
                        onShare = {},
                        onRename = {},
                        onDelete = {},
                        onRotate = { rotates++ }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("portrait-back").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("portrait-play-pause").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("portrait-seek").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("portrait-rotate").assertIsDisplayed().performClick()

        assertEquals(1, backs)
        assertEquals(1, toggles)
        assertEquals(1, rotates)
    }

    @Test
    fun audio_stage_header_does_not_repeat_the_track_title() {
        showOverlay(isVideo = false)
        composeRule.onNodeWithText("Sample clip").assertDoesNotExist()
        composeRule.onNodeWithTag("player-play-pause").assertIsDisplayed()
    }

    @Test
    fun portrait_video_header_says_now_playing_instead_of_repeating_the_title() {
        composeRule.setContent {
            NovaTheme {
                Box(Modifier.width(360.dp).height(202.dp)) {
                    PlayerPortraitVideoChrome(
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = 2_000L,
                        durationMs = 5_000L,
                        isPrivate = false,
                        canShare = true,
                        canRename = true,
                        canDelete = true,
                        visible = true,
                        interactionTick = 0,
                        onInteraction = {},
                        onHide = {},
                        onBack = {},
                        onTogglePlay = {},
                        onSeekBy = {},
                        onSeekTo = {},
                        onShare = {},
                        onRename = {},
                        onDelete = {},
                        onRotate = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Now playing").assertIsDisplayed()
    }

    @Test
    fun narrow_portrait_audio_only_keeps_bottom_controls_reachable_without_side_rails() {
        composeRule.setContent {
            NovaTheme {
                Box(Modifier.width(360.dp).height(640.dp)) {
                    PlayerControlsOverlay(
                        title = "Sample audio",
                        subtitle = "Audio · 2.7 MB",
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = 2_000L,
                        durationMs = 20_000L,
                        speed = 1f,
                        isVideo = true,
                        audioOnly = true,
                        isPrivate = false,
                        showTransport = true,
                        canShare = true,
                        canRename = true,
                        canDelete = true,
                        visible = true,
                        interactionTick = 0,
                        onInteraction = {},
                        onHide = {},
                        onBack = {},
                        onTogglePlay = {},
                        onSeekBy = {},
                        onSeekTo = {},
                        onSpeedSelected = {},
                        onToggleAudioOnly = {},
                        onRotate = {},
                        onShare = {},
                        onRename = {},
                        onDelete = {},
                        hasPrevious = true,
                        hasNext = true,
                        showAdvancedActions = true,
                        onToggleLock = { locks++ }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("player-brightness").assertDoesNotExist()
        composeRule.onNodeWithTag("player-volume").assertDoesNotExist()
        composeRule.onNodeWithTag("player-prev").assertIsDisplayed()
        composeRule.onNodeWithTag("player-next").assertIsDisplayed()
        composeRule.onNodeWithTag("player-lock").performScrollTo().performClick()
        assertEquals(1, locks)
    }
}
