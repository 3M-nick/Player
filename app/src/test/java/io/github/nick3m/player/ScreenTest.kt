package io.github.nick3m.player

import android.Manifest
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore.Audio.Media
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.nick3m.player.playback.PlaybackService
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val rows = listOf(
    listOf("Bílé noci", "Severní vítr", "Ledovce", 1), listOf("Čekání na déšť", "Severní vítr", "Ledovce", 1),
    listOf("Daleko", "Petra Zimová", "Domů", 2), listOf("Ulice", "Petra Zimová", "Domů", 2),
    listOf("Žár", "Kapela Uhlí", "Žár", 3),
)

/** Zastupuje systémovou databázi hudby. */
class FakeMediaStore : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor =
        MatrixCursor(projection!!).apply {
            rows.forEachIndexed { i, (title, artist, album, albumId) ->
                val values = mapOf(
                    Media._ID to i + 1L, Media.TITLE to title, Media.ARTIST to artist, Media.ALBUM to album, Media.ALBUM_ID to albumId,
                    Media.RELATIVE_PATH to "Music/", Media.DISPLAY_NAME to "$title.mp3", Media.VOLUME_NAME to "external_primary",
                    Media.DURATION to 200_000L + i * 7_000, Media.TRACK to i, Media.DATE_ADDED to i,
                )
                addRow(projection.map { values[it] })
            }
        }
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w384dp-h832dp-night-420dpi")
class ScreenTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val setup = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<PlayerApp>()
            shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
            // Robolectric službu nespustí; samotné přehrávání se ověřuje na emulátoru.
            shadowOf(app).declareComponentUnbindable(ComponentName(app, PlaybackService::class.java))
            Robolectric.setupContentProvider(FakeMediaStore::class.java, "media")
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(setup).around(compose)

    private fun shot(name: String) {
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun `seznam hledani a nastaveni`() {
        compose.waitUntil(10_000) { compose.activity.app.library.state.value.loaded }
        compose.onNodeWithText("Bílé noci").assertExists()
        shot("skladby")
        compose.onNodeWithContentDescription("Hledat").performClick()
        compose.onNodeWithText("Skladba, interpret nebo album").performTextInput("zar")
        compose.onNodeWithText("Žár").assertExists()
        compose.onNodeWithContentDescription("Zpět").performClick()
        compose.onNodeWithContentDescription("Nastavení").performClick()
        shot("nastaveni")
    }

    @Test fun `skladbu jde pridat do playlistu`() {
        compose.waitUntil(10_000) { compose.activity.app.library.state.value.loaded }
        // Textové pole v dialogu se v Robolectricu nikdy neustálí, proto playlist zakládá úložiště.
        compose.runOnUiThread { compose.activity.app.userData.createPlaylist("Na cesty") }
        compose.onNodeWithText("Playlisty").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Na cesty").assertExists()
        shot("playlisty")
        compose.onNodeWithText("Skladby").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Další možnosti").onFirst().performClick()
        compose.onNodeWithText("Přidat do playlistu").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Na cesty").performClick()
        compose.waitForIdle()
        assertEquals(1, compose.activity.app.userData.state.value.playlists.single().keys.size)
    }
}
