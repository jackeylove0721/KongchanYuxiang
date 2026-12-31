package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.AppReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

  @Test
  fun isRemoteVersionNewerComparesNumericSegmentsIgnoringPrefixAndSuffix() {
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0", "v1.0.1"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0", "v1.0"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.2.0", "v1.1.9"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0", "V2.0.0-beta"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.9", "1.0.10"))
  }

  @Test
  fun newerCoreWinsAndStableBeatsItsOwnBeta() {
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.5-beta", "v1.0.6-beta"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta", "v1.0.6"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0.6", "v1.0.6-beta"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta", "v1.0.5"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0.6+build-1", "v1.0.6"))
  }

  @Test
  fun comparesPrereleaseIdentifiersNumericallyAndLexically() {
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta.1", "v1.0.6-beta.2"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta.2", "v1.0.6-beta.10"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta.10", "v1.0.6-beta.2"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta", "v1.0.6-beta.1"))
    assertTrue(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta.2", "v1.0.6-rc.1"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0.6-beta.2", "v1.0.6-beta.2+build.4"))
  }

  @Test
  fun isRemoteVersionNewerReturnsFalseForInvalidOrBlankTags() {
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0", ""))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0", "   "))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("1.0", "not-a-version"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("", "v1.0.1"))
    assertFalse(AppUpdateChecker.isRemoteVersionNewer("abc", "v1.0.1"))
  }

  @Test
  fun normalizeRepoSlugKeepsPlainOwnerRepo() {
    assertEquals(
      "jackeylove0721/KongchanYuxiang",
      AppUpdateChecker.normalizeRepoSlug("jackeylove0721/KongchanYuxiang"),
    )
  }

  @Test
  fun normalizeRepoSlugStripsGithubUrlAndGitSuffix() {
    assertEquals(
      "jackeylove0721/KongchanYuxiang",
      AppUpdateChecker.normalizeRepoSlug("https://github.com/jackeylove0721/KongchanYuxiang.git"),
    )
  }

  @Test
  fun normalizeRepoSlugTrimsSurroundingSlashes() {
    assertEquals("a/b", AppUpdateChecker.normalizeRepoSlug("  /a/b/  "))
  }

  @Test
  fun normalizeRepoSlugRejectsInvalidStrings() {
    assertEquals("", AppUpdateChecker.normalizeRepoSlug("onlyone"))
    assertEquals("", AppUpdateChecker.normalizeRepoSlug(""))
    assertEquals("", AppUpdateChecker.normalizeRepoSlug("a/b/c"))
  }

  @Test
  fun applyMirrorPrefixReturnsOriginalUrlForBlankMirror() {
    val url = "https://github.com/owner/repo/releases/download/v1.0/app.apk"

    assertEquals(url, AppUpdateChecker.applyMirrorPrefix(url, ""))
    assertEquals(url, AppUpdateChecker.applyMirrorPrefix(url, "   "))
  }

  @Test
  fun applyMirrorPrefixAddsSingleSlashWithOrWithoutTrailingSlash() {
    val path = "releases/download/v1.0/app.apk"
    val expected = "https://mirror.example.com/$path"

    assertEquals(expected, AppUpdateChecker.applyMirrorPrefix(path, "https://mirror.example.com"))
    assertEquals(expected, AppUpdateChecker.applyMirrorPrefix(path, "https://mirror.example.com/"))
    assertEquals(expected, AppUpdateChecker.applyMirrorPrefix(path, "  https://mirror.example.com/  "))
  }

  @Test
  fun applyMirrorPrefixDoesNotDoublePrefixAlreadyPrefixedUrl() {
    val prefixed = "https://mirror.example.com/releases/download/v1.0/app.apk"

    assertEquals(
      prefixed,
      AppUpdateChecker.applyMirrorPrefix(prefixed, "https://mirror.example.com"),
    )
    assertEquals(
      prefixed,
      AppUpdateChecker.applyMirrorPrefix(prefixed, "https://mirror.example.com/"),
    )
  }

  @Test
  fun readsPrereleaseFlagFromGithubInsteadOfInferringItFromTag() {
    val info = AppUpdateChecker.parseGithubReleaseJson("""{"tag_name":"v1.0.6","prerelease":true}""")
    assertTrue(requireNotNull(info).isPrerelease)
    assertFalse(requireNotNull(AppUpdateChecker.parseGithubReleaseJson("""{"tag_name":"beta"}""")).isPrerelease)
  }

  @Test
  fun releaseListSkipsDraftsAndRespectsChannelInApiOrder() {
    val releases = """
      [
        {"tag_name":"draft","draft":true,"assets":[{"name":"draft.apk","browser_download_url":"draft"}]},
        {"tag_name":"v1.0.6-beta","prerelease":true,"assets":[{"name":"beta.apk","browser_download_url":"beta"}]},
        {"tag_name":"v1.0.5","prerelease":false,"assets":[{"name":"app.apk","browser_download_url":"stable"}]}
      ]
    """.trimIndent()
    val beta = requireNotNull(AppUpdateChecker.parseLatestReleaseFromListJson(releases, includePrerelease = true))
    val stable = requireNotNull(AppUpdateChecker.parseLatestReleaseFromListJson(releases, includePrerelease = false))
    assertEquals("v1.0.6-beta", beta.tagName)
    assertTrue(beta.isPrerelease)
    assertEquals("v1.0.5", stable.tagName)
    assertFalse(stable.isPrerelease)
  }

  @Test
  fun releaseListPrefersFirstDownloadableApkOverMissingOrBlankUrls() {
    val releases = """
      [
        {"tag_name":"v4","assets":[{"name":"app.apk.sha256","browser_download_url":"checksum"}]},
        {"tag_name":"v3","assets":[{"name":"app.apk","browser_download_url":" "}]},
        {"tag_name":"v2","assets":[{"name":"missing.apk"},{"name":"app.APK","browser_download_url":"url2"}]},
        {"tag_name":"v1","assets":[{"name":"app.apk","browser_download_url":"url1"}]}
      ]
    """.trimIndent()
    val info = requireNotNull(AppUpdateChecker.parseLatestReleaseFromListJson(releases, includePrerelease = true))
    assertEquals("v2", info.tagName)
    assertEquals("url2", info.apkDownloadUrl)
  }

  @Test
  fun releaseListFallsBackToFirstValidEntryOrNull() {
    val releases = """[null,{},{"tag_name":" "},{"tag_name":"v2"},{"tag_name":"v1"}]"""
    assertEquals("v2", AppUpdateChecker.parseLatestReleaseFromListJson(releases, false)?.tagName)
    assertNull(AppUpdateChecker.parseLatestReleaseFromListJson("""[{"tag_name":"v2","prerelease":true}]""", false))
    assertNull(AppUpdateChecker.parseLatestReleaseFromListJson("""[{"tag_name":"v2","draft":true}]""", true))
    assertNull(AppUpdateChecker.parseLatestReleaseFromListJson("{}", true))
    assertNull(AppUpdateChecker.parseLatestReleaseFromListJson("[", true))
  }

  @Test
  fun parseGithubReleaseJsonSelectsApkAssetFromRealisticPayload() {
    val rawJson =
      """
      {
        "url": "https://api.github.com/repos/jackeylove0721/KongchanYuxiang/releases/1",
        "tag_name": "v1.2.3",
        "name": "版本 1.2.3",
        "body": "修复已知问题，提升稳定性",
        "html_url": "https://github.com/jackeylove0721/KongchanYuxiang/releases/tag/v1.2.3",
        "published_at": "2026-01-02T03:04:05Z",
        "assets": [
          {
            "name": "app-release.apk.sha256",
            "size": 64,
            "browser_download_url": "https://github.com/jackeylove0721/KongchanYuxiang/releases/download/v1.2.3/app-release.apk.sha256"
          },
          {
            "name": "app-release.apk",
            "size": 23456789,
            "browser_download_url": "https://github.com/jackeylove0721/KongchanYuxiang/releases/download/v1.2.3/app-release.apk"
          }
        ]
      }
      """.trimIndent()

    assertEquals(
      AppReleaseInfo(
        tagName = "v1.2.3",
        title = "版本 1.2.3",
        releaseNotes = "修复已知问题，提升稳定性",
        htmlUrl = "https://github.com/jackeylove0721/KongchanYuxiang/releases/tag/v1.2.3",
        apkDownloadUrl = "https://github.com/jackeylove0721/KongchanYuxiang/releases/download/v1.2.3/app-release.apk",
        apkName = "app-release.apk",
        apkSizeBytes = 23_456_789L,
        publishedAt = "2026-01-02T03:04:05Z",
      ),
      AppUpdateChecker.parseGithubReleaseJson(rawJson),
    )
  }

  @Test
  fun parseGithubReleaseJsonParsesReleaseWithoutAssets() {
    val rawJson =
      """
      {"tag_name":"v1.0.0","name":"First release","body":"初次发布","html_url":"https://github.com/owner/repo/releases/tag/v1.0.0"}
      """.trimIndent()

    val info = requireNotNull(AppUpdateChecker.parseGithubReleaseJson(rawJson))

    assertEquals("v1.0.0", info.tagName)
    assertEquals("初次发布", info.releaseNotes)
    assertEquals("https://github.com/owner/repo/releases/tag/v1.0.0", info.htmlUrl)
    assertEquals("", info.apkDownloadUrl)
    assertEquals("", info.apkName)
    assertEquals(0L, info.apkSizeBytes)
  }

  @Test
  fun parseGithubReleaseJsonReturnsNullForInvalidJsonOrBlankTag() {
    assertNull(AppUpdateChecker.parseGithubReleaseJson("{\"tag_name\": \"v1.0.0\""))
    assertNull(AppUpdateChecker.parseGithubReleaseJson("[]"))
    assertNull(AppUpdateChecker.parseGithubReleaseJson("{}"))
    assertNull(AppUpdateChecker.parseGithubReleaseJson("""{"tag_name":"   ","body":"no tag"}"""))
  }
}
