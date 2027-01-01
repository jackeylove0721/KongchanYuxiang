package com.utsusemi.echo.data.lx

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.Song
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

class LxScriptEngine(context: Context) {
  private val appContext = context.applicationContext
  private val mainHandler = Handler(Looper.getMainLooper())
  private val mutex = Mutex()
  private val client = OkHttpClient()

  // WebView and page state are confined to Main. The mutex keeps the same
  // script loaded for the entire invocation, including the quality retry.
  private var webView: WebView? = null
  private var page: ScriptPage? = null
  private var nextId = 0L

  suspend fun resolveMusicUrl(
    source: CustomAudioSource,
    song: Song,
    quality: String = "320k",
  ): Result<String> = mutex.withLock {
    withContext(Dispatchers.Main.immediate) {
      try {
        val script = loadScript(source)
        val initialized = withTimeoutOrNull(INIT_TIMEOUT_MS) { script.initialized.await() }
        initialized?.getOrThrow()
        check(initialized != null || script.handlerRegistered) { "LX 脚本初始化超时" }

        val platform = when (song.source.lowercase()) {
          "netease" -> "wy"
          "qq" -> "tx"
          "kugou" -> "kg"
          "kuwo" -> "kw"
          "migu" -> "mg"
          "qishui" -> "qs"
          else -> "wy"
        }
        val musicInfo = JSONObject()
          .put("id", song.id)
          .put("songmid", song.id)
          .put("name", song.title)
          .put("singer", song.artist)
          .put("albumName", song.album)
          .put("album", song.album)
          .put("interval", formatMmSs(song.durationMs))
        if (song.albumId.isNotBlank()) musicInfo.put("albumId", song.albumId)
        if (platform == "kg") musicInfo.put("hash", song.id)
        val normalizedQuality = when (val value = quality.trim().lowercase()) {
          "", "320" -> "320k"
          "128" -> "128k"
          else -> value
        }
        val result = invokeMusicUrl(script, platform, normalizedQuality, musicInfo)
        if (result.isFailure && normalizedQuality == "320k" && page === script) {
          invokeMusicUrl(script, platform, "128k", musicInfo)
        } else {
          result
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        Result.failure(error)
      }
    }
  }

  fun release() {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      destroyWebView()
    } else {
      mainHandler.post { destroyWebView() }
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createWebView(): WebView = WebView(appContext).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.blockNetworkLoads = true
    webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

      override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        if (webView === view) {
          webView = null
          closePage("LX 脚本运行进程已退出")
        }
        view.destroy()
        return true
      }
    }
    addJavascriptInterface(LxNativeBridge(), BRIDGE_NAME)
  }

  private fun loadScript(source: CustomAudioSource): ScriptPage {
    require(source.scriptContent.isNotBlank()) { "LX 脚本内容为空" }
    val hash = source.scriptContent.hashCode()
    page?.let { if (it.sourceId == source.id && it.sourceHash == hash) return it }

    val view = webView ?: createWebView().also { webView = it }
    closePage("LX 脚本已切换")
    val script = ScriptPage(source.id, hash, (++nextId).toString())
    val scriptInfo = JSONObject()
      .put("name", source.name)
      .put("version", source.version)
      .put("author", source.author)
      .put("description", source.description)
    // Embed JSON values so script text cannot end the HTML script tag.
    val html = """
      <!doctype html>
      <meta charset="UTF-8">
      <meta http-equiv="Content-Security-Policy"
        content="default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'; base-uri 'none'; form-action 'none'">
      <script>
        $BOOTSTRAP("${script.id}", ${scriptInfo.toString().escapeForScript()}, ${JSONObject.quote(source.scriptContent).escapeForScript()})
      </script>
    """.trimIndent()
    view.loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null)
    page = script
    return script
  }

  private suspend fun invokeMusicUrl(
    script: ScriptPage,
    platform: String,
    quality: String,
    musicInfo: JSONObject,
  ): Result<String> {
    val view = webView ?: return Result.failure(IllegalStateException("LX 脚本引擎已释放"))
    val taskId = (++nextId).toString()
    val result = CompletableDeferred<Result<String>>()
    script.tasks[taskId] = result
    return try {
      val args = listOf(JSONObject.quote(taskId), JSONObject.quote(platform), JSONObject.quote(quality), musicInfo.toString())
        .joinToString(",").escapeForScript()
      view.evaluateJavascript(
        """window.__lxPageId === "${script.id}" && window.__lxInvokeMusicUrl($args)""",
        null,
      )
      withTimeoutOrNull(MUSIC_URL_TIMEOUT_MS) { result.await() }
        ?: Result.failure(IOException("LX 脚本解析 $quality 音质超时"))
    } finally {
      script.tasks.remove(taskId)
    }
  }

  private fun closePage(message: String) {
    val script = page ?: return
    page = null
    val error = IllegalStateException(message)
    script.scope.cancel()
    script.initialized.complete(Result.failure(error))
    script.tasks.values.toList().forEach { it.complete(Result.failure(error)) }
  }

  private fun destroyWebView() {
    val view = webView
    webView = null
    closePage("LX 脚本引擎已释放")
    view?.apply {
      stopLoading()
      removeJavascriptInterface(BRIDGE_NAME)
      destroy()
    }
  }

  internal inner class LxNativeBridge {
    @JavascriptInterface
    fun handlerRegistered(pageId: String) {
      mainHandler.post { page?.takeIf { it.id == pageId }?.handlerRegistered = true }
    }

    @JavascriptInterface
    fun inited(pageId: String, error: String) {
      mainHandler.post {
        val result = if (error.isEmpty()) Result.success(Unit) else Result.failure(IllegalStateException(error))
        page?.takeIf { it.id == pageId }?.initialized?.complete(result)
      }
    }

    @JavascriptInterface
    fun musicUrlResult(pageId: String, taskId: String, error: String, url: String) {
      mainHandler.post {
        val task = page?.takeIf { it.id == pageId }?.tasks?.get(taskId) ?: return@post
        val trimmed = url.trim()
        val result = if (error.isEmpty() && trimmed.toHttpUrlOrNull() != null) {
          Result.success(trimmed)
        } else {
          Result.failure(IllegalStateException(error.ifEmpty { "LX 脚本未返回有效的播放地址" }))
        }
        task.complete(result)
      }
    }

    @JavascriptInterface
    fun httpRequest(reqId: String, url: String, method: String, headersJson: String, bodyStr: String, timeoutMs: Int) {
      mainHandler.post {
        val script = page?.takeIf { it.id == reqId.substringBefore(':') } ?: return@post
        if (reqId in script.requests) return@post
        script.requests[reqId] = script.scope.launch {
          try {
            val payload = executeRequest(url, method, headersJson, bodyStr, timeoutMs)
            deliverHttpResult(script, reqId, "", payload)
          } catch (error: CancellationException) {
            throw error
          } catch (error: Exception) {
            deliverHttpResult(script, reqId, error.message ?: "LX HTTP 请求失败", "null")
          } finally {
            script.requests.remove(reqId)
          }
        }
      }
    }

    @JavascriptInterface
    fun cancelHttpRequest(reqId: String) {
      mainHandler.post {
        page?.takeIf { it.id == reqId.substringBefore(':') }?.requests?.remove(reqId)?.cancel()
      }
    }

    @JavascriptInterface
    fun md5(value: String): String = MessageDigest.getInstance("MD5")
      .digest(value.toByteArray(Charsets.UTF_8))
      .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
  }

  private fun deliverHttpResult(script: ScriptPage, reqId: String, error: String, payload: String) {
    if (page !== script) return
    val args = listOf(JSONObject.quote(reqId), JSONObject.quote(error), payload).joinToString(",").escapeForScript()
    webView?.evaluateJavascript(
      """window.__lxPageId === "${script.id}" && window.__lxHttpResult($args)""",
      null,
    )
  }

  private suspend fun executeRequest(
    url: String,
    method: String,
    headersJson: String,
    bodyStr: String,
    timeoutMs: Int,
  ): String = withContext(Dispatchers.IO) {
    val headers = JSONObject(headersJson)
    val request = Request.Builder().url(url)
    headers.keys().forEach { name -> request.header(name, headers.getString(name)) }
    val requiresBody = method in setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")
    val body = when {
      method == "GET" || method == "HEAD" -> null
      bodyStr.isNotEmpty() || requiresBody -> bodyStr.toRequestBody()
      else -> null
    }
    val call = client.newCall(request.method(method, body).build())
    call.timeout().timeout(timeoutMs.takeIf { it > 0 }?.toLong() ?: MUSIC_URL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    suspendCancellableCoroutine { continuation ->
      continuation.invokeOnCancellation { call.cancel() }
      call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
          val payload = try {
            response.use {
              val responseHeaders = JSONObject()
              it.headers.names().forEach { name ->
                responseHeaders.put(name.lowercase(), it.headers.values(name).joinToString(", "))
              }
              JSONObject()
                .put("statusCode", it.code)
                .put("headers", responseHeaders)
                .put("body", it.body?.string().orEmpty())
                .toString()
            }
          } catch (error: Exception) {
            continuation.resumeWithException(error)
            return
          }
          continuation.resume(payload)
        }
      })
    }
  }

  private class ScriptPage(val sourceId: String, val sourceHash: Int, val id: String) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val initialized = CompletableDeferred<Result<Unit>>()
    var handlerRegistered = false
    val tasks = mutableMapOf<String, CompletableDeferred<Result<String>>>()
    val requests = mutableMapOf<String, Job>()
  }

  private companion object {
    const val BRIDGE_NAME = "LxNativeBridge"
    const val INIT_TIMEOUT_MS = 4_000L
    const val MUSIC_URL_TIMEOUT_MS = 15_000L

    fun formatMmSs(durationMs: Long): String {
      val seconds = durationMs.coerceAtLeast(0) / 1_000
      return (seconds / 60).toString().padStart(2, '0') + ":" + (seconds % 60).toString().padStart(2, '0')
    }

    fun String.escapeForScript(): String =
      replace("<", "\\u003c").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

    val BOOTSTRAP = """
      ((pageId, currentScriptInfo, script) => {
        if (typeof globalThis === 'undefined') window.globalThis = window;
        const native = window.LxNativeBridge;
        const EVENT_NAMES = { request: 'request', inited: 'inited', updateAlert: 'updateAlert' };
        const handlers = new Map();
        const callbacks = new Map();
        let requestId = 0;

        const buffer = {
          from(input, encoding = 'utf8') {
            if (typeof input !== 'string') return new Uint8Array(input);
            switch (encoding.toLowerCase()) {
              case 'utf8':
              case 'utf-8':
                return new TextEncoder().encode(input);
              case 'base64':
                return Uint8Array.from(atob(input.replace(/-/g, '+').replace(/_/g, '/')), ch => ch.charCodeAt(0));
              case 'hex':
                return Uint8Array.from(input.match(/^(?:[0-9a-f]{2})*/i)[0].match(/../g) || [], pair => parseInt(pair, 16));
              default:
                throw new TypeError('Unsupported encoding: ' + encoding);
            }
          },
          bufToString(buf, encoding = 'utf8') {
            const bytes = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
            switch (encoding.toLowerCase()) {
              case 'utf8':
              case 'utf-8':
                return new TextDecoder('utf-8', { ignoreBOM: true }).decode(bytes);
              case 'base64':
                return btoa(Array.from(bytes, byte => String.fromCharCode(byte)).join(''));
              case 'hex':
                return Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
              default:
                throw new TypeError('Unsupported encoding: ' + encoding);
            }
          }
        };

        globalThis.lx = {
          EVENT_NAMES,
          currentScriptInfo,
          env: { platform: 'android' },
          utils: { buffer, crypto: { md5: value => native.md5(String(value)) } },
          on(event, handler) {
            if (typeof handler !== 'function') throw new TypeError('Expected an LX event handler');
            handlers.set(event, handler);
            if (event === EVENT_NAMES.request) native.handlerRegistered(pageId);
          },
          send(event, data) {
            if (event === EVENT_NAMES.inited) {
              const error = data === false || (data && data.status === false)
                ? String((data && (data.message || data.error)) || 'LX 脚本初始化失败') : '';
              native.inited(pageId, error);
            }
          },
          request(url, options, callback) {
            if (typeof options === 'function') { callback = options; options = {}; }
            options = options || {};
            if (typeof callback !== 'function') throw new TypeError('Expected an LX request callback');
            const headers = Object.assign({}, options.headers);
            const hasContentType = Object.keys(headers).some(name => name.toLowerCase() === 'content-type');
            let body = options.body;
            if (options.form != null) {
              body = new URLSearchParams(options.form).toString();
              if (!hasContentType) headers['Content-Type'] = 'application/x-www-form-urlencoded';
            } else if (body != null && typeof body !== 'string') {
              body = JSON.stringify(body);
              if (!hasContentType) headers['Content-Type'] = 'application/json';
            }
            const reqId = pageId + ':' + (++requestId);
            const timeout = Math.min(2147483647, Math.max(0, Math.floor(Number(options.timeout) || 0)));
            callbacks.set(reqId, callback);
            native.httpRequest(reqId, String(url), String(options.method || 'GET').toUpperCase(),
              JSON.stringify(headers), body == null ? '' : body, timeout);
            return () => {
              callbacks.delete(reqId);
              native.cancelHttpRequest(reqId);
            };
          }
        };

        window.__lxPageId = pageId;
        window.__lxHttpResult = (reqId, error, response) => {
          const callback = callbacks.get(reqId);
          if (!callback) return;
          callbacks.delete(reqId);
          if (error) {
            callback(new Error(error));
            return;
          }
          const trimmed = response.body.trim();
          if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
            try { response.body = JSON.parse(trimmed); } catch (_) {}
          }
          callback(null, response, response.body);
        };
        window.__lxInvokeMusicUrl = async (taskId, source, type, musicInfo) => {
          try {
            const handler = handlers.get(EVENT_NAMES.request);
            if (!handler) throw new Error('LX 脚本未注册请求处理函数');
            const result = await handler({ source, action: 'musicUrl', info: { type, musicInfo } });
            const url = typeof result === 'string' ? result : result && result.url;
            native.musicUrlResult(pageId, taskId, '', typeof url === 'string' ? url : '');
          } catch (error) {
            native.musicUrlResult(pageId, taskId, String((error && error.message) || error || 'LX 脚本解析失败'), '');
          }
        };

        try {
          (0, eval)(script);
        } catch (error) {
          native.inited(pageId, String((error && error.message) || error || 'LX 脚本初始化失败'));
        }
      })
    """.trimIndent()
  }
}
