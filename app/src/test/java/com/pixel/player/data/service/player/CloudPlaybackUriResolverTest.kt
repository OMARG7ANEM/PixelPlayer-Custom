package com.pixel.player.data.service.player

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CloudPlaybackUriResolverTest {
    @Test
    fun `canonical jellyfin extra replaces a stale offline file uri`() {
        assertThat(
            selectCanonicalCloudPlaybackUri(
                playerUri = "file:///deleted/offline.flac",
                originalContentUri = "jellyfin://song-42",
            )
        ).isEqualTo("jellyfin://song-42")
    }

    @Test
    fun `canonical navidrome extra replaces an ephemeral proxy uri`() {
        assertThat(
            selectCanonicalCloudPlaybackUri(
                playerUri = "http://127.0.0.1:54321/stream",
                originalContentUri = "navidrome://song-42",
            )
        ).isEqualTo("navidrome://song-42")
    }

    @Test
    fun `canonical telegram and gdrive extras are recognized as cloud uris`() {
        assertThat(
            selectCanonicalCloudPlaybackUri(
                playerUri = "http://127.0.0.1:54321/telegram/99",
                originalContentUri = "telegram://-1001234567890/42",
            )
        ).isEqualTo("telegram://-1001234567890/42")
        assertThat(
            selectCanonicalCloudPlaybackUri(
                playerUri = "http://127.0.0.1:54321/gdrive/1AbCdEfGhIjKlMnOpQr",
                originalContentUri = "gdrive://1AbCdEfGhIjKlMnOpQr",
            )
        ).isEqualTo("gdrive://1AbCdEfGhIjKlMnOpQr")
    }

    @Test
    fun `local files remain local without a supported cloud extra`() {
        assertThat(
            selectCanonicalCloudPlaybackUri(
                playerUri = "file:///music/local.flac",
                originalContentUri = "https://example.test/not-a-provider-id",
            )
        ).isEqualTo("file:///music/local.flac")
    }
}
