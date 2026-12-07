package com.utsusemi.echo.data

import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.CustomSourceType
import com.utsusemi.echo.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSourceParserTest {

  private val song = Song(
    id = "1973665667",
    title = "海屿你",
    artist = "马也_Crabbit",
    album = "海屿你",
    coverUrl = "",
    durationMs = 295_940L,
  )

  private fun source(
    urlTemplate: String,
    urlJsonPath: String = "",
    quality: String = "320",
  ) = CustomAudioSource(
    id = "custom_test",
    name = "Test",
    urlTemplate = urlTemplate,
    urlJsonPath = urlJsonPath,
    quality = quality,
  )

  @Test
  fun buildRequestUrlEncodesTextPlaceholders() {
    val url = CustomSourceParser.buildRequestUrl(
      source("https://api.example.com/get?id={id}&t={title}&a={artist}&al={album}&s={source}&q={quality}"),
      song,
    )

    assertEquals(
      "https://api.example.com/get?id=1973665667&t=%E6%B5%B7%E5%B1%BF%E4%BD%A0" +
        "&a=%E9%A9%AC%E4%B9%9F_Crabbit&al=%E6%B5%B7%E5%B1%BF%E4%BD%A0&s=netease&q=320",
      url,
    )
  }

  @Test
  fun buildRequestUrlFallsBackToDefaultQualityWhenBlank() {
    val url = CustomSourceParser.buildRequestUrl(
      source("https://api.example.com/get?id={id}&q={quality}", quality = "   "),
      song,
    )

    assertTrue(url.endsWith("&q=320"))
  }

  @Test
  fun extractAudioUrlFollowsExplicitDotPath() {
    val body = """{"code":200,"data":{"url":"https://cdn.example.com/a.mp3"}}"""

    assertEquals(
      "https://cdn.example.com/a.mp3",
      CustomSourceParser.extractAudioUrlFromJson(body, "data.url"),
    )
  }

  @Test
  fun extractAudioUrlFollowsBracketAndIndexPaths() {
    val body = """{"data":[{"url":"https://cdn.example.com/first.mp3"}]}"""

    assertEquals(
      "https://cdn.example.com/first.mp3",
      CustomSourceParser.extractAudioUrlFromJson(body, "data[0].url"),
    )
    assertEquals(
      "https://cdn.example.com/first.mp3",
      CustomSourceParser.extractAudioUrlFromJson(body, "data.0.url"),
    )
  }

  @Test
  fun extractAudioUrlAutoProbesCommonKeys() {
    assertEquals(
      "https://cdn.example.com/url.mp3",
      CustomSourceParser.extractAudioUrlFromJson("""{"url":"https://cdn.example.com/url.mp3"}"""),
    )
    assertEquals(
      "https://cdn.example.com/music.mp3",
      CustomSourceParser.extractAudioUrlFromJson("""{"code":1,"music_url":"https://cdn.example.com/music.mp3"}"""),
    )
    assertEquals(
      "https://cdn.example.com/play.mp3",
      CustomSourceParser.extractAudioUrlFromJson("""{"result":{"url":"https://cdn.example.com/play.mp3"}}"""),
    )
    assertEquals(
      "https://cdn.example.com/array.mp3",
      CustomSourceParser.extractAudioUrlFromJson("""{"data":[{"playUrl":"https://cdn.example.com/array.mp3"}]}"""),
    )
  }

  @Test
  fun extractAudioUrlRejectsNonHttpValuesAndBrokenJson() {
    assertNull(CustomSourceParser.extractAudioUrlFromJson("""{"url":"ftp://example.com/a.mp3"}"""))
    assertNull(CustomSourceParser.extractAudioUrlFromJson("""{"code":404,"data":{"url":""}}"""))
    assertNull(CustomSourceParser.extractAudioUrlFromJson("""{"data":{"url":"https://x.dev/a.mp3"}}""", "data.missing.url"))
    assertNull(CustomSourceParser.extractAudioUrlFromJson("<html>error</html>"))
    assertNull(CustomSourceParser.extractAudioUrlFromJson(""))
  }

  @Test
  fun extractAudioUrlAcceptsPlainTextBody() {
    assertEquals(
      "https://cdn.example.com/plain.mp3",
      CustomSourceParser.extractAudioUrlFromJson("https://cdn.example.com/plain.mp3"),
    )
  }

  @Test
  fun parseSourcesJsonReadsArrayOfObjects() {
    val sources = CustomSourceParser.parseSourcesJson(
      """[
        {"id":"a","name":"Alpha","urlTemplate":"https://a.dev/{id}","urlJsonPath":"data.url","quality":"128"},
        {"name":"Beta","urlTemplate":"https://b.dev/{id}","headers":{"X-Key":"k"},"enabled":false}
      ]""",
    )

    assertEquals(2, sources.size)
    assertEquals("a", sources[0].id)
    assertEquals("data.url", sources[0].urlJsonPath)
    assertEquals("128", sources[0].quality)
    assertTrue(sources[0].enabled)
    assertEquals("Beta", sources[1].name)
    assertEquals(mapOf("X-Key" to "k"), sources[1].headers)
    assertEquals(false, sources[1].enabled)
    assertTrue(sources[1].id.isNotBlank())
  }

  @Test
  fun parseSourcesJsonReadsWrapperAndSingleObject() {
    val wrapped = CustomSourceParser.parseSourcesJson(
      """{"sources":[{"name":"Wrapped","urlTemplate":"https://w.dev/{id}"}]}""",
    )
    assertEquals(1, wrapped.size)
    assertEquals("Wrapped", wrapped[0].name)
    assertEquals("320", wrapped[0].quality)

    val single = CustomSourceParser.parseSourcesJson(
      """{"title":"Solo","api":"https://s.dev/{id}","jsonPath":"data[0].url","br":"999"}""",
    )
    assertEquals(1, single.size)
    assertEquals("Solo", single[0].name)
    assertEquals("data[0].url", single[0].urlJsonPath)
    assertEquals("999", single[0].quality)
  }

  @Test
  fun parseSourcesJsonSkipsEntriesWithoutUrlTemplate() {
    val sources = CustomSourceParser.parseSourcesJson(
      """[{"name":"NoUrl"},{"name":"Empty","urlTemplate":"   "},{"name":"Ok","urlTemplate":"https://ok.dev/{id}"}]""",
    )

    assertEquals(1, sources.size)
    assertEquals("Ok", sources[0].name)
  }

  @Test
  fun parseSourcesJsonHandlesInvalidPayloads() {
    assertTrue(CustomSourceParser.parseSourcesJson("").isEmpty())
    assertTrue(CustomSourceParser.parseSourcesJson("not json").isEmpty())
    assertTrue(CustomSourceParser.parseSourcesJson("42").isEmpty())
  }

  @Test
  fun sampleImportJsonIsValidAndParses() {
    val sources = CustomSourceParser.parseSourcesJson(CustomSourceParser.SAMPLE_IMPORT_JSON)

    assertEquals(2, sources.size)
    assertTrue(sources.all { it.urlTemplate.startsWith("https://") })
    assertEquals("data.url", sources[0].urlJsonPath)
    assertTrue(sources[0].headers.isNotEmpty())
  }

  private val lxScript = """
    /**
     * @name         星海音乐源
     * @description  支持网易云与 QQ 音乐
     * @version      1.2.0
     * @author       echo
     */
    const EVENT_NAMES = ['request']
    globalThis.lx.on('request', async ({ source, action, info }) => {
      return { code: 200, data: {} }
    })
  """.trimIndent()

  @Test
  fun isLxJsScriptDetectsScriptMarkers() {
    assertTrue(CustomSourceParser.isLxJsScript(lxScript))
    assertTrue(CustomSourceParser.isLxJsScript("globalThis.lx = {}"))
    assertTrue(CustomSourceParser.isLxJsScript("lx.on('request', () => {})"))
    assertTrue(CustomSourceParser.isLxJsScript("// @name x\nfunction request() {}"))
  }

  @Test
  fun isLxJsScriptRejectsJsonAndBlankInput() {
    assertEquals(false, CustomSourceParser.isLxJsScript(CustomSourceParser.SAMPLE_IMPORT_JSON))
    assertEquals(false, CustomSourceParser.isLxJsScript(""))
    assertEquals(false, CustomSourceParser.isLxJsScript("   "))
  }

  @Test
  fun parseLxScriptReadsJSDocMetadata() {
    val source = CustomSourceParser.parseLxScript(lxScript)!!

    assertEquals("星海音乐源", source.name)
    assertEquals("1.2.0", source.version)
    assertEquals("echo", source.author)
    assertEquals("支持网易云与 QQ 音乐", source.description)
    assertEquals(CustomSourceType.LX_JS_SCRIPT, source.sourceType)
    assertEquals("lx://script", source.urlTemplate)
    assertEquals("320k", source.quality)
    assertTrue(source.scriptContent.contains("globalThis.lx"))
    assertTrue(source.id.startsWith("lx_"))
  }

  @Test
  fun parseLxScriptIsDeterministicAndFallsBackToName() {
    val first = CustomSourceParser.parseLxScript(lxScript)!!
    val second = CustomSourceParser.parseLxScript(lxScript)!!
    assertEquals(first.id, second.id)

    val bare = CustomSourceParser.parseLxScript("globalThis.lx.on('request', () => {})")!!
    assertEquals("洛雪脚本音源", bare.name)
    assertEquals("", bare.version)
    assertTrue(bare.id.startsWith("lx_"))
    assertTrue(bare.id != first.id)

    val custom = CustomSourceParser.parseLxScript("globalThis.lx", fallbackName = "自定义脚本")
    assertEquals("自定义脚本", custom!!.name)

    assertNull(CustomSourceParser.parseLxScript(""))
    assertNull(CustomSourceParser.parseLxScript("   \n  "))
  }

  @Test
  fun parseImportContentRoutesScriptsAndJson() {
    val fromScript = CustomSourceParser.parseImportContent(lxScript)
    assertEquals(1, fromScript.size)
    assertEquals(CustomSourceType.LX_JS_SCRIPT, fromScript[0].sourceType)
    assertEquals("星海音乐源", fromScript[0].name)

    val fromJson = CustomSourceParser.parseImportContent(CustomSourceParser.SAMPLE_IMPORT_JSON)
    assertEquals(2, fromJson.size)
    assertTrue(fromJson.all { it.sourceType == CustomSourceType.HTTP_TEMPLATE })
  }

  @Test
  fun parseImportContentUsesFileNameForScriptFallback() {
    val minimal = CustomSourceParser.parseImportContent("const x = 1", "星海.js")
    assertEquals(1, minimal.size)
    assertEquals("星海", minimal[0].name)
    assertEquals(CustomSourceType.LX_JS_SCRIPT, minimal[0].sourceType)

    val fromUrlName = CustomSourceParser.parseImportContent("const x = 1", "StarSea.JS")
    assertEquals("StarSea", fromUrlName[0].name)

    val unnamed = CustomSourceParser.parseImportContent("const x = 1", ".js")
    assertEquals("洛雪脚本音源", unnamed[0].name)

    assertTrue(CustomSourceParser.parseImportContent("   ").isEmpty())
  }

  @Test
  fun parseImportContentReadsRealisticXinghaiLxScriptHeader() {
    val script = """
      /**
       * @name         星海音乐源
       * @version      v3.2.18
       * @author       万去了了 / 科学大魔王
       * @description  聚合网易云、QQ 音乐等平台的搜索与解析
       */
      const { EVENT_NAMES, request, on, send, env } = globalThis.lx;
      on('request', async () => ({ code: 200, data: {} }));
    """.trimIndent()

    val sources = CustomSourceParser.parseImportContent(script, "星海音乐源.js")

    assertEquals(1, sources.size)
    val source = sources[0]
    assertEquals(CustomSourceType.LX_JS_SCRIPT, source.sourceType)
    assertEquals("星海音乐源", source.name)
    assertEquals("v3.2.18", source.version)
    assertEquals("万去了了 / 科学大魔王", source.author)
    assertEquals("聚合网易云、QQ 音乐等平台的搜索与解析", source.description)
    assertEquals("lx://script", source.urlTemplate)
    assertEquals("320k", source.quality)
    assertTrue(source.id.startsWith("lx_"))
    assertTrue(source.scriptContent.contains("globalThis.lx"))
    assertTrue(source.scriptContent.contains("EVENT_NAMES"))
  }
}
