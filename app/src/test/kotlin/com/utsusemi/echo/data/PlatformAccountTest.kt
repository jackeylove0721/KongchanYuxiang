package com.utsusemi.echo.data

import com.utsusemi.echo.data.remote.PlatformAccountHelper
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatform.KUGOU
import com.utsusemi.echo.model.MusicPlatform.KUGOU_CONCEPT
import com.utsusemi.echo.model.MusicPlatform.KUWO
import com.utsusemi.echo.model.MusicPlatform.NETEASE
import com.utsusemi.echo.model.MusicPlatform.QISHUI
import com.utsusemi.echo.model.MusicPlatform.QQ
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.MusicPlatformCatalog.hasValidAuthCookie
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.PlatformAccount
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformAccountTest {
  private val helper = mockHelper { throw AssertionError("Unexpected network request") }

  private fun mockHelper(respond: (Request) -> String): PlatformAccountHelper {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(respond(chain.request()).toResponseBody())
        .build()
    }.build()
    return PlatformAccountHelper(client)
  }

  @Test fun catalogContainsExactlySixPlatformsInDisplayOrder() {
    val expected = listOf(NETEASE, QQ, KUWO, KUGOU, KUGOU_CONCEPT, QISHUI)
    val specs = MusicPlatformCatalog.allSpecs
    assertEquals(expected, MusicPlatform.entries.toList())
    assertEquals(expected, specs.map { it.platform })
    assertEquals(listOf("网易云", "QQ", "酷我", "酷狗", "酷狗概念", "汽水"), specs.map { it.shortTag })
    assertEquals(listOf(NETEASE), specs.filter { it.supportsNativeQr }.map { it.platform })
    specs.forEach { spec ->
      assertEquals(spec, MusicPlatformCatalog.specOf(spec.platform))
      assertTrue(hasValidAuthCookie(spec.platform, spec.cookieHint))
    }
  }

  @Test fun authRequiresAnExactNonEmptyKeyForEveryPlatform() {
    val validKeys = mapOf(
      NETEASE to listOf("MUSIC_U"),
      QQ to listOf("qm_keyst", "qqmusic_key", "p_skey"),
      KUWO to listOf("userid", "websid", "sid", "token"),
      KUGOU to listOf("userid", "token", "t"),
      KUGOU_CONCEPT to listOf("userid", "token", "t"),
      QISHUI to listOf("sessionid", "sessionid_ss", "sid_tt", "passport_auth_status"),
    )
    for ((platform, keys) in validKeys) {
      assertFalse(hasValidAuthCookie(platform, ""))
      for (key in keys) {
        assertTrue(hasValidAuthCookie(platform, " cOoKiE: extra=1;\r\n ${key.uppercase()} = x== ; "))
        for (bad in listOf(key, "$key= ", "$key=\"\"", "bad_$key=value", "other=$key=value")) {
          assertFalse("$platform accepted $bad", hasValidAuthCookie(platform, bad))
        }
      }
    }
    assertFalse(hasValidAuthCookie(NETEASE, "MUSIC_A=anonymous; __csrf=abc"))
    assertFalse(hasValidAuthCookie(QQ, "uin=123; qm_keyst=  ; qqmusic_key="))
    assertFalse(hasValidAuthCookie(KUWO, "kw_token=anonymous"))
    assertTrue(hasValidAuthCookie(KUWO, "userid=123; websid=abc"))
    assertFalse(hasValidAuthCookie(QISHUI, "ttwid=anonymous; uid_tt=123"))
    assertTrue(hasValidAuthCookie(QISHUI, "sessionid=xyz"))
  }

  @Test fun bothKugouEditionsRequireNestedCredentialsOrAValidFlatKey() {
    for (platform in listOf(KUGOU, KUGOU_CONCEPT)) {
      for (stub in listOf("", "bad", "KugooID=&t=", "NickName=Test", "KugooID=%20&t= ", "not=abc")) {
        assertFalse(hasValidAuthCookie(platform, "KuGoo=$stub; dfid=device"))
      }
      assertTrue(hasValidAuthCookie(platform, "KuGoo=KugooID=10086&t=abcdef"))
      assertTrue(hasValidAuthCookie(platform, "KuGoo=KugooID=10086"))
      assertTrue(hasValidAuthCookie(platform, "kugoo=t=abc"))
      assertTrue(hasValidAuthCookie(platform, "KuGoo=KugooID=&t=; token=abc"))
    }
  }

  @Test fun invalidLoginErrorsNameThePlatformAndKeysWithoutEchoingCookies() = runTest {
    for (spec in MusicPlatformCatalog.allSpecs) {
      for (cookie in listOf(" ", "other=private-value")) {
        val error = helper.verifyAndBuildAccount(spec.platform, cookie).exceptionOrNull()?.message.orEmpty()
        assertTrue(error.contains(spec.displayName))
        assertTrue(spec.requiredCookieKeys.all { error.contains(it) })
        assertFalse(error.contains("private-value"))
      }
    }
  }

  @Test fun qqUsesSanitizedHeaderNormalizedUinAndProfile() = runTest {
    val cookie = "uin=o012345678; qm_keyst=abc=="
    val profile = mockHelper { request ->
      assertEquals(
        "https://c.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg?cid=205360838&userid=12345678&reqfrom=1&format=json",
        request.url.toString(),
      )
      assertEquals("https://y.qq.com/", request.header("Referer"))
      assertEquals(cookie, request.header("Cookie"))
      """{"data":{"creator":{"nick":"小雨","headpic":"http://example.org/me.png"}}}"""
    }
    val account = profile.verifyAndBuildAccount(QQ, " Cookie: uin=o012345678\r\n qm_keyst=abc==; ").getOrThrow()
    assertEquals(cookie, account.cookie)
    assertEquals("12345678", account.accountId)
    assertEquals("小雨", account.nickname)
    assertEquals("https://example.org/me.png", account.avatarUrl)
    assertTrue(account.updatedAtMs > 0L)
    assertTrue(account.isLoggedIn)
    assertEquals("自定义", profile.verifyAndBuildAccount(QQ, cookie, " 自定义 ").getOrThrow().nickname)
  }

  @Test fun qqFallsBackForMissingProfileOrNetworkFailure() = runTest {
    val offline = mockHelper { throw IOException("offline") }
    val cookie = "o_cookie=O00042; qqmusic_key=abc"
    assertEquals("QQ 音乐用户 (42)", offline.verifyAndBuildAccount(QQ, cookie).getOrThrow().nickname)
    assertEquals("本地昵称", offline.verifyAndBuildAccount(QQ, cookie, "本地昵称").getOrThrow().nickname)
    val missingNick = mockHelper { """{"data":{"creator":{"nick":" "}}}""" }
    val fallback = missingNick.verifyAndBuildAccount(QQ, "wxuin=007; p_skey=xyz").getOrThrow()
    assertEquals("QQ 音乐用户 (7)", fallback.nickname)
    val noId = helper.verifyAndBuildAccount(QQ, "uin=o000; qm_keyst=abc").getOrThrow()
    assertEquals("", noId.accountId)
    assertEquals("QQ 音乐用户", noId.nickname)
  }

  @Test fun kuwoDecodesUserNamesAndPreservesMalformedEscapes() {
    val profile = helper.extractAccountIdentity(KUWO, "userid=123; uname3=%E5%B0%8F+K; username=other")
    assertEquals("123", profile.accountId)
    assertEquals("小 K", profile.nickname)
    assertEquals("bad%ZZ", helper.extractAccountIdentity(KUWO, "username=bad%ZZ; sid=1").nickname)
    assertEquals("酷我音乐用户 (123)", helper.extractAccountIdentity(KUWO, "userid=123").nickname)
    assertEquals("酷我音乐用户", helper.extractAccountIdentity(KUWO, "websid=abc").nickname)
  }

  @Test fun kugouDecodesNestedFieldsWithoutSplittingEscapedAmpersands() {
    val cookie = "KuGoo=KugooID=10086&t=abc&NickName=%E5%B0%8F%26K&Pic=http%3A%2F%2Fexample.org%2Fa.jpg"
    val profile = helper.extractAccountIdentity(KUGOU, cookie)
    assertEquals("10086", profile.accountId)
    assertEquals("小&K", profile.nickname)
    assertEquals("https://example.org/a.jpg", profile.avatarUrl)
    assertEquals("自定义", helper.extractAccountIdentity(KUGOU, cookie, "自定义").nickname)
    val other = helper.extractAccountIdentity(KUGOU, "KuGoo=KugooID=7&UserName=Name&Pic=file:///private")
    assertEquals("Name", other.nickname)
    assertEquals("", other.avatarUrl)
  }

  @Test fun conceptEditionKeepsItsOwnIdentityAndFallbackLabel() = runTest {
    val cookie = "userid=456; token=abc; dfid=device"
    val concept = helper.verifyAndBuildAccount(KUGOU_CONCEPT, cookie).getOrThrow()
    assertEquals(KUGOU_CONCEPT, concept.platform)
    assertEquals("456", concept.accountId)
    assertEquals("酷狗概念版用户 (456)", concept.nickname)
    assertEquals("酷狗音乐用户 (456)", helper.extractAccountIdentity(KUGOU, cookie).nickname)
    assertEquals("My Name", helper.extractAccountIdentity(KUGOU_CONCEPT, "$cookie; nickname=My%20Name").nickname)
  }

  @Test fun qishuiPrefersUidAndNeverUsesTheFullSessionAsAnId() {
    for (key in listOf("uid_tt", "passport_uid", "uid")) {
      val profile = helper.extractAccountIdentity(QISHUI, "sessionid=secret; $key=123")
      assertEquals("123", profile.accountId)
      assertEquals("汽水音乐用户", profile.nickname)
    }
    assertEquals("abcd***", helper.extractAccountIdentity(QISHUI, "sessionid=abcdefghi").accountId)
    assertEquals("***", helper.extractAccountIdentity(QISHUI, "sessionid=xyz").accountId)
    assertEquals("自定义", helper.extractAccountIdentity(QISHUI, "sid_tt=123", "自定义").nickname)
  }

  @Test fun legacyNetEaseAccountIsTheOnlySourceOfNetEaseLoginState() {
    val other = PlatformAccount(KUWO, cookie = "websid=abc")
    val saved = mapOf(NETEASE to PlatformAccount(NETEASE, cookie = "MUSIC_U=stale"), KUWO to other)
    val legacy = NetEaseAccount(42L, "用户", "https://example.org/me", "MUSIC_U=active", 1)
    val projected = mergePlatformAccounts(legacy, saved)
    assertEquals(other, projected[KUWO])
    assertEquals(
      PlatformAccount(NETEASE, "42", legacy.nickname, legacy.avatarUrl, legacy.cookie, statusNote = "已登录 · 会员账号"),
      projected[NETEASE],
    )
    assertEquals("已登录", legacy.copy(vipType = 0).toPlatformAccount().statusNote)
    assertEquals(mapOf(KUWO to other), mergePlatformAccounts(NetEaseAccount(), saved))
  }

  @Test fun accountAndStoredListRoundTripThroughJson() {
    val account = PlatformAccount(KUGOU, "123", "测试", "https://example.org/me", "token=a==", 1234L, "已保存")
    assertEquals(account, Json.decodeFromString<PlatformAccount>(Json.encodeToString(account)))
    val accounts = listOf(account, account.copy(platform = KUGOU_CONCEPT, cookie = "token=b"))
    assertEquals(accounts, Json.decodeFromString<List<PlatformAccount>>(Json.encodeToString(accounts)))
    assertFalse(PlatformAccount(QQ).isLoggedIn)
  }
}
