package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.model.PlatformCookieParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class PlatformAccountHelper(private val client: OkHttpClient = OkHttpClient()) {
  // Never forward the manually supplied Cookie header to a redirect target.
  private val profileClient by lazy {
    client.newBuilder()
      .callTimeout(5, TimeUnit.SECONDS)
      .followRedirects(false)
      .build()
  }

  data class AccountIdentity(
    val accountId: String,
    val nickname: String,
    val avatarUrl: String = "",
  )

  fun sanitizeCookie(rawCookie: String): String =
    PlatformCookieParser.pairs(rawCookie).joinToString("; ") { (key, value) -> "$key=$value" }

  fun parseCookieMap(sanitizedCookie: String): Map<String, String> =
    PlatformCookieParser.cookieMap(sanitizedCookie)

  fun parseKugouSubParams(value: String): Map<String, String> = PlatformCookieParser.kugouParams(value)

  fun extractAccountIdentity(
    platform: MusicPlatform,
    sanitizedCookie: String,
    customNickname: String = "",
  ): AccountIdentity {
    val cookies = parseCookieMap(sanitizedCookie)
    val custom = customNickname.trim()
    val label = if (platform == MusicPlatform.KUGOU_CONCEPT) "酷狗概念版" else MusicPlatformCatalog.specOf(platform).displayName

    fun identity(id: String, name: String = "", avatar: String = ""): AccountIdentity {
      val nickname = custom.ifBlank { name }.ifBlank {
        if (id.isBlank() || platform == MusicPlatform.QISHUI) "${label}用户" else "${label}用户 ($id)"
      }
      return AccountIdentity(id, nickname, avatar)
    }

    return when (platform) {
      MusicPlatform.NETEASE -> identity("")
      MusicPlatform.QQ -> {
        val uin = sequenceOf("uin", "o_cookie", "wxuin")
          .map { cookies[it].orEmpty().removePrefix("o").removePrefix("O").trimStart('0') }
          .firstOrNull { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }.orEmpty()
        identity(uin)
      }
      MusicPlatform.KUWO -> identity(cookies["userid"].orEmpty(), cookies.decodedName("uname3", "username"))
      MusicPlatform.KUGOU, MusicPlatform.KUGOU_CONCEPT -> {
        val nested = parseKugouSubParams(cookies["KuGoo"].orEmpty())
        val id = nested["KugooID"].orEmpty().ifBlank { cookies["userid"].orEmpty() }
        val name = nested["NickName"].orEmpty()
          .ifBlank { nested["UserName"].orEmpty() }
          .ifBlank { cookies.decodedName("nickname", "username") }
        identity(id, name, httpsAvatar(nested["Pic"].orEmpty()))
      }
      MusicPlatform.QISHUI -> {
        val id = sequenceOf("uid_tt", "passport_uid", "uid")
          .mapNotNull { cookies[it] }.firstOrNull { it.isNotBlank() }
          ?: cookies["sessionid"]?.takeIf { it.isNotBlank() }?.let {
            if (it.length > 4) it.take(4) + "***" else "***"
          }.orEmpty()
        identity(id)
      }
    }
  }

  suspend fun verifyAndBuildAccount(
    platform: MusicPlatform,
    rawCookie: String,
    customNickname: String = "",
  ): Result<PlatformAccount> {
    val cookie = sanitizeCookie(rawCookie)
    if (cookie.isBlank() || !MusicPlatformCatalog.hasValidAuthCookie(platform, cookie)) {
      val spec = MusicPlatformCatalog.specOf(platform)
      val keys = spec.requiredCookieKeys.joinToString("、") { if (it == "KuGoo") "KuGoo（含 KugooID 或 t）" else it }
      return Result.failure(IllegalArgumentException("${spec.displayName} Cookie 无效，请提供非空的 $keys 中的任一项"))
    }

    val local = extractAccountIdentity(platform, cookie, customNickname)
    val identity = if (platform == MusicPlatform.QQ && local.accountId.isNotEmpty()) {
      fetchQqProfile(local.accountId, cookie) ?: local
    } else {
      local
    }
    return Result.success(
      PlatformAccount(
        platform = platform,
        accountId = identity.accountId,
        nickname = customNickname.trim().ifBlank { identity.nickname },
        avatarUrl = identity.avatarUrl,
        cookie = cookie,
        updatedAtMs = System.currentTimeMillis(),
        statusNote = "已保存登录凭据",
      ),
    )
  }

  private suspend fun fetchQqProfile(uin: String, cookie: String): AccountIdentity? = withContext(Dispatchers.IO) {
    withNetworkFallback(null) {
      val request = Request.Builder()
        .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg?cid=205360838&userid=$uin&reqfrom=1&format=json")
        .header("Referer", "https://y.qq.com/")
        .header("Cookie", cookie)
        .build()
      profileClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val root = Json.parseToJsonElement(response.peekBody(512L * 1024L).string()) as? JsonObject
        val data = root?.get("data") as? JsonObject
        val creator = data?.get("creator") as? JsonObject ?: return@use null
        val nick = creator.profileText("nick").ifBlank { return@use null }
        AccountIdentity(uin, nick, httpsAvatar(creator.profileText("headpic")))
      }
    }
  }

  private fun JsonObject.profileText(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

  private fun Map<String, String>.decodedName(vararg keys: String): String =
    keys.asSequence().mapNotNull { this[it] }.map { PlatformCookieParser.decode(it).trim() }
      .firstOrNull { it.isNotBlank() }.orEmpty()

  private fun httpsAvatar(value: String): String =
    value.toHttpUrlOrNull()?.newBuilder()?.scheme("https")?.build()?.toString().orEmpty()
}
