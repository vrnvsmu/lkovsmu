package ru.vrngmu.lko.ui.screens

import android.net.Uri
import android.webkit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import ru.vrngmu.lko.data.api.*
import kotlin.coroutines.resume

internal fun serviceUrlAllowed(url: String, http: Boolean) =
    url.toHttpUrlOrNull()?.isPortal(http) == true

// Keep Livewire, draft creation and final submission under the portal's control.
@Composable
internal fun ServicePortal(session: LkoNetworkClient, title: String, close: () -> Unit) {
    val context = LocalContext.current
    val origin = if (session.http) "http://lko.vrngmu.ru" else PORTAL
    val url = "$origin/services/my/requests"
    val cookies = remember { CookieManager.getInstance() }
    var upload by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        upload?.onReceiveValue(uri?.takeIf { it.scheme == "content" }?.let { arrayOf(it) })
        upload = null
    }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableStateOf(0) }
    val web = remember(session) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cookies.setAcceptThirdPartyCookies(this, false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    !serviceUrlAllowed(request.url.toString(), session.http)

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (serviceUrlAllowed(request.url.toString(), session.http)) return null
                    return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), null)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) failed = true
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                    if (request.isForMainFrame) failed = true
                }

                override fun onPageFinished(view: WebView, page: String) {
                    loading = false
                    if (!serviceUrlAllowed(page, session.http) || Uri.parse(page).path == "/login") failed = true
                    else if (page == url && title.isNotBlank()) view.findAllAsync(title)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>,
                                               params: FileChooserParams): Boolean {
                    if (upload != null || !serviceUrlAllowed(view.url.orEmpty(), session.http)) return false
                    upload = callback
                    picker.launch(arrayOf("*/*"))
                    return true
                }
            }
        }
    }
    DisposableEffect(web) {
        onDispose {
            upload?.onReceiveValue(null)
            upload = null
            web.stopLoading()
            web.destroy()
            cookies.removeAllCookies(null)
        }
    }
    LaunchedEffect(web, attempt) {
        failed = false
        loading = true
        suspendCancellableCoroutine<Boolean> { c -> cookies.removeAllCookies { c.resume(it) } }
        for (line in session.cookies.snapshot()) {
            val temporary = line.replace(Regex("(?i); ?(expires|max-age)=[^;]*"), "")
            suspendCancellableCoroutine<Boolean> { c -> cookies.setCookie(origin, temporary) { c.resume(it) } }
        }
        web.loadUrl(url)
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Услуги ВГМУ", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close) { Text("Закрыть") }
                }
                if (failed) {
                    Text("Не удалось открыть услуги. Проверьте подключение и вход в кабинет.", Modifier.padding(16.dp))
                    TextButton(onClick = { attempt++ }) { Text("Повторить") }
                } else {
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    AndroidView(factory = { web }, modifier = Modifier.fillMaxSize().imePadding())
                }
            }
        }
    }
}
