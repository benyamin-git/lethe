package dev.benyamin.lethe.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.backup.ArchiveManifest
import dev.benyamin.lethe.data.backup.RestorePreview
import dev.benyamin.lethe.data.library.RescanResult
import dev.benyamin.lethe.data.settings.NetworkPolicy
import dev.benyamin.lethe.ui.settings.BackupJobState
import dev.benyamin.lethe.ui.settings.DataActions
import dev.benyamin.lethe.ui.settings.DataScreen
import dev.benyamin.lethe.ui.settings.DataUiState
import dev.benyamin.lethe.ui.settings.SettingsActions
import dev.benyamin.lethe.ui.settings.SettingsScreen
import dev.benyamin.lethe.ui.settings.SettingsSyncState
import dev.benyamin.lethe.ui.settings.SettingsUiState
import dev.benyamin.lethe.ui.settings.StatsDataScreen
import dev.benyamin.lethe.ui.settings.StatsDataUiState
import dev.benyamin.lethe.ui.settings.StatsExportJobState
import dev.benyamin.lethe.ui.sync.NetworkSettingsActions
import dev.benyamin.lethe.ui.sync.NetworkSettingsScreen
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun themeChoiceUpdatesSelectionAndShowsLibrarySize() {
        var state by mutableStateOf(
            SettingsUiState(
                theme = ThemeMode.Light,
                librarySize = 1_048_576L,
                version = "0.1.0",
            ),
        )

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = state,
                    actions = actions(
                        setTheme = { mode -> state = state.copy(theme = mode) },
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-theme-light"))
        compose.onNodeWithTag("settings-theme-light").assertIsSelected()
        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-theme-dark"))
        compose.onNodeWithTag("settings-theme-dark").performClick()

        compose.onNodeWithTag("settings-theme-dark").assertIsSelected()
        compose.onNodeWithTag("settings-theme-light").assertIsNotSelected()
        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-library-size"))
        compose.onNodeWithText("1.0 MB").assertExists()
    }

    @Test
    fun accentChoiceUpdatesSelection() {
        var state by mutableStateOf(SettingsUiState(accent = Accent.Blue))

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = state,
                    actions = actions(
                        setAccent = { accent -> state = state.copy(accent = accent) },
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-accent-teal"))
        compose.onNodeWithTag("settings-accent-blue").assertIsSelected()
        compose.onNodeWithTag("settings-accent-teal").performClick()

        compose.onNodeWithTag("settings-accent-teal").assertIsSelected()
        compose.onNodeWithTag("settings-accent-blue").assertIsNotSelected()
    }

    @Test
    fun fontAndGlassChoicesUpdateSelection() {
        var state by mutableStateOf(SettingsUiState())

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = state,
                    actions = actions(
                        setFont = { mode -> state = state.copy(font = mode) },
                        setGlass = { enabled -> state = state.copy(glass = enabled) },
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-font-system"))
        compose.onNodeWithTag("settings-font-app").assertIsSelected()
        compose.onNodeWithTag("settings-font-system").performClick()

        compose.onNodeWithTag("settings-font-system").assertIsSelected()
        compose.onNodeWithTag("settings-font-app").assertIsNotSelected()

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-glass"))
        compose.onNodeWithTag("settings-glass").assertIsOn()
        compose.onNodeWithTag("settings-glass").performClick()
        compose.onNodeWithTag("settings-glass").assertIsOff()
    }

    @Test
    fun aboutRowOpensTheAboutScreen() {
        var opened = false

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    actions = actions(openAbout = { opened = true }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-about"))
        compose.onNodeWithTag("settings-about").performClick()

        assertEquals(true, opened)
    }

    @Test
    fun playbackSwitchesForwardNewValues() {
        var state by mutableStateOf(SettingsUiState())

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = state,
                    actions = actions(
                        setPause = { enabled ->
                            state = state.copy(
                                playback = state.playback.copy(
                                    pauseOnHeadphoneDisconnect = enabled,
                                ),
                            )
                        },
                        setKeepScreenOn = { enabled ->
                            state = state.copy(
                                playback = state.playback.copy(
                                    keepScreenOnInNowPlaying = enabled,
                                ),
                            )
                        },
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-pause-headphones"))
        compose.onNodeWithTag("settings-pause-headphones").assertIsOn()
        compose.onNodeWithTag("settings-pause-headphones").performClick()
        compose.onNodeWithTag("settings-pause-headphones").assertIsOff()

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-keep-screen-on"))
        compose.onNodeWithTag("settings-keep-screen-on").assertIsOff()
        compose.onNodeWithTag("settings-keep-screen-on").performClick()
        compose.onNodeWithTag("settings-keep-screen-on").assertIsOn()
    }

    @Test
    fun rescanRunsAndShowsCounts() {
        var state by mutableStateOf(SettingsUiState())
        var rescans = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = state,
                    actions = actions(
                        rescanLibrary = {
                            rescans++
                            state = state.copy(
                                rescanResult = RescanResult(
                                    added = 2,
                                    updated = 1,
                                    missing = 3,
                                ),
                            )
                        },
                        openLibraryData = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-rescan-library"))
        compose.onNodeWithTag("settings-rescan-library").performClick()

        assertEquals(1, rescans)
        compose.onNodeWithText("Added 2 · Updated 1 · Missing 3").assertExists()
    }

    @Test
    fun exportRowOpensLibraryData() {
        var opened = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    actions = actions(openLibraryData = { opened++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-export-library"))
        compose.onNodeWithTag("settings-export-library").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun statsDataRowOpensExportScreen() {
        var opened = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    actions = actions(openStatsData = { opened++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-stats-data"))
        compose.onNodeWithTag("settings-stats-data").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun backupRowOpensDataScreen() {
        var opened = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    actions = actions(openData = { opened++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-backup"))
        compose.onNodeWithTag("settings-backup").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun dataScreenShowsTheWarningAndConfirmsARestore() {
        var confirmed = 0
        var cancelled = 0
        val state = DataUiState(
            trackCount = 3,
            playlistCount = 2,
            playEventCount = 10,
            backup = BackupJobState(done = true, fileName = "lethe-backup-20261207.zip"),
            preview = RestorePreview(
                manifest = ArchiveManifest(
                    exportedAt = "2026-12-07T10:00:00Z",
                    appVersion = "0.1.0",
                    deviceName = "Pixel 9",
                ),
                tracks = 3,
                playlists = 2,
                playEvents = 10,
                artwork = 1,
            ),
        )

        compose.setContent {
            LetheTheme {
                DataScreen(
                    state = state,
                    actions = DataActions(
                        back = {},
                        export = {},
                        inspect = {},
                        confirmRestore = { confirmed++ },
                        cancelRestore = { cancelled++ },
                    ),
                )
            }
        }

        compose.onNodeWithTag("data-warning").assertExists()
        compose.onNodeWithTag("data-restore-preview").assertExists()
        compose.onNodeWithText("Restore this backup?").assertExists()
        compose.onNodeWithTag("data-backup-result").assertExists()

        compose.onNodeWithTag("data-restore-confirm").performClick()
        assertEquals(1, confirmed)

        compose.onNodeWithTag("data-restore-cancel").performClick()
        assertEquals(1, cancelled)
    }

    @Test
    fun statsDataScreenShowsBothExportFormats() {
        compose.setContent {
            LetheTheme {
                StatsDataScreen(
                    state = StatsDataUiState(
                        eventCount = 4,
                        json = StatsExportJobState(exported = 4, finished = true),
                        csv = StatsExportJobState(),
                    ),
                    onBack = {},
                    onFolderPicked = { _, _ -> },
                )
            }
        }

        compose.onNodeWithTag("stats-data-screen").assertExists()
        compose.onNodeWithText("Raw events (JSON)").assertExists()
        compose.onNodeWithText("Daily totals (CSV)").assertExists()
        compose.onNodeWithText("Exported 4 events.").assertExists()
        compose.onNodeWithTag("stats-export-json-choose").assertExists()
        compose.onNodeWithTag("stats-export-csv-choose").assertExists()
    }

    @Test
    fun syncRowOpensSyncSetup() {
        var opened = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        sync = SettingsSyncState(
                            connected = true,
                            serverName = "Home",
                        ),
                    ),
                    actions = actions(openSync = { opened++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-sync"))
        compose.onNodeWithTag("settings-sync").performClick()

        assertEquals(1, opened)
        compose.onNodeWithText("Connected to Home").assertExists()
    }

    @Test
    fun networkRowOpensTransferPolicy() {
        var opened = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(
                        sync = SettingsSyncState(connected = true, serverName = "Home"),
                    ),
                    actions = actions(openNetwork = { opened++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-network"))
        compose.onNodeWithTag("settings-network").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun networkScreenTogglesMeteredAndRoamingTransfers() {
        var policy by mutableStateOf(NetworkPolicy())

        compose.setContent {
            LetheTheme {
                NetworkSettingsScreen(
                    policy = policy,
                    actions = NetworkSettingsActions(
                        back = {},
                        setAllowMetered = { enabled ->
                            policy = policy.copy(allowMetered = enabled)
                        },
                        setAllowRoaming = { enabled ->
                            policy = policy.copy(allowRoaming = enabled)
                        },
                    ),
                )
            }
        }

        compose.onNodeWithTag("network-allow-metered").assertIsOff()
        compose.onNodeWithTag("network-allow-roaming").assertIsOff()

        compose.onNodeWithTag("network-allow-metered").performClick()
        compose.onNodeWithTag("network-allow-metered").assertIsOn()

        compose.onNodeWithTag("network-allow-roaming").performClick()
        compose.onNodeWithTag("network-allow-roaming").assertIsOn()
        compose.onNodeWithTag("network-note").assertExists()
    }

    @Test
    fun exportingDebugLogsRequiresConfirmation() {
        var exports = 0

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(),
                    actions = actions(exportDebugLogs = { exports++ }),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-export-logs"))
        compose.onNodeWithTag("settings-export-logs").performClick()

        compose.onNodeWithText("Export debug logs?").assertExists()
        assertEquals(0, exports)

        compose.onNodeWithTag("settings-export-confirm").performClick()

        assertEquals(1, exports)
    }

    private fun actions(
        setTheme: (dev.benyamin.lethe.ui.theme.ThemeMode) -> Unit = {},
        setAccent: (dev.benyamin.lethe.ui.theme.Accent) -> Unit = {},
        setFont: (dev.benyamin.lethe.ui.theme.FontMode) -> Unit = {},
        setGlass: (Boolean) -> Unit = {},
        setPause: (Boolean) -> Unit = {},
        setKeepScreenOn: (Boolean) -> Unit = {},
        exportDebugLogs: () -> Unit = {},
        rescanLibrary: () -> Unit = {},
        openLibraryData: () -> Unit = {},
        openStatsData: () -> Unit = {},
        openSync: () -> Unit = {},
        openNetwork: () -> Unit = {},
        openData: () -> Unit = {},
        openAbout: () -> Unit = {},
    ) = SettingsActions(
        setTheme = setTheme,
        setAccent = setAccent,
        setFont = setFont,
        setGlass = setGlass,
        setPauseOnHeadphoneDisconnect = setPause,
        setKeepScreenOnInNowPlaying = setKeepScreenOn,
        exportDebugLogs = exportDebugLogs,
        rescanLibrary = rescanLibrary,
        openLibraryData = openLibraryData,
        openStatsData = openStatsData,
        openSync = openSync,
        openConflicts = {},
        openNetwork = openNetwork,
        openData = openData,
        openAbout = openAbout,
    )
}
