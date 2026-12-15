package app.shasha.tv.ui.screens.vodplayer

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.Text
import app.shasha.tv.BuildConfig
import app.shasha.tv.R
import app.shasha.tv.ui.components.ButtonKind
import app.shasha.tv.ui.components.ShashaButton
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import kotlinx.coroutines.delay

private enum class TrailerState { Loading, Playing, Refused, Ended }

/**
 * A title's trailer, played in the app from YouTube's embedded player (the owner's choice).
 * The remote drives it: OK play/pause, ◀ ▶ 10 s, Back closes. When the video owner turns embedding off
 * (player errors 101/150/153) the screen says it can't play here.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerScreen(youTubeId: String, title: String, onBack: () -> Unit) {
    var state by remember { mutableStateOf(TrailerState.Loading) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val root = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    BackHandler(onBack = onBack)
    LaunchedEffect(state) {
        delay(16)
        runCatching { if (state == TrailerState.Refused || state == TrailerState.Ended) back.requestFocus() else root.requestFocus() }
    }
    LaunchedEffect(Unit) {
        // No answer from the player at all (offline, YouTube blocked): say so rather than show black.
        delay(20_000)
        if (state == TrailerState.Loading) state = TrailerState.Refused
    }
    DisposableEffect(Unit) { onDispose { web?.apply { stopLoading(); loadUrl("about:blank"); destroy() } } }

    fun js(code: String) = web?.evaluateJavascript(code, null)
    Box(
        Modifier.fillMaxSize().background(ShashaColors.VideoBg)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || state != TrailerState.Playing) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> { js("toggle()"); true }
                    Key.MediaPlay -> { js("p.playVideo()"); true }
                    Key.MediaPause -> { js("p.pauseVideo()"); true }
                    Key.DirectionLeft -> { js("seek(${if (ltr) -10 else 10})"); true }
                    Key.DirectionRight -> { js("seek(${if (ltr) 10 else -10})"); true }
                    Key.MediaRewind -> { js("seek(-30)"); true }
                    Key.MediaFastForward -> { js("seek(30)"); true }
                    else -> false
                }
            },
    ) {
        Box(Modifier.fillMaxSize().focusRequester(root).focusable().semantics { contentDescription = title })
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    // WRAP_CONTENT (AndroidView's default) makes WebView size the page to its content, so the
                    // full-height player collapsed to 0 px and the trailer played with no picture.
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.domStorageEnabled = true
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface fun ready() = post { if (state == TrailerState.Loading) state = TrailerState.Playing }
                            @JavascriptInterface fun refused() = post { state = TrailerState.Refused }
                            @JavascriptInterface fun ended() = post { state = TrailerState.Ended }
                        },
                        "Shasha",
                    )
                    loadDataWithBaseURL(TRAILER_ORIGIN, trailerPage(youTubeId), "text/html", "utf-8", null)
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (state == TrailerState.Loading) {
            Text(
                stringResource(R.string.vod_trailer_loading), color = ShashaColors.TextRail,
                style = TextStyle(fontFamily = BodyFamily, fontSize = 9.sp),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 27.dp)
                    .background(ShashaColors.VideoChip, RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (state == TrailerState.Refused || state == TrailerState.Ended) {
            Box(Modifier.fillMaxSize().background(ShashaColors.PinBg), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.width(420.dp).background(ShashaColors.ErrorDialog, RoundedCornerShape(14.dp)).padding(horizontal = 24.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val refused = state == TrailerState.Refused
                    Text(
                        stringResource(if (refused) R.string.vod_trailer_refused else R.string.vod_trailer_ended),
                        color = ShashaColors.TextRail, style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                    )
                    if (refused) Text(stringResource(R.string.vod_trailer_refused_body), color = ShashaColors.TextOnVideo, style = TextStyle(fontFamily = BodyFamily, fontSize = 9.5.sp, lineHeight = 14.sp))
                    ShashaButton(
                        stringResource(R.string.vod_trailer_back), onBack, Modifier.focusRequester(back), kind = ButtonKind.Primary,
                        padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), fontSize = 9f, radius = 6.dp,
                    )
                }
            }
        }
    }
}

/** The embedded player needs a real https origin; the app's own id keeps it in one place. */
private val TRAILER_ORIGIN = "https://${BuildConfig.APPLICATION_ID}"

private fun trailerPage(id: String): String {
    val safe = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(20)
    return """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;min-height:100vh;background:#000;overflow:hidden}#p{position:fixed;inset:0;width:100vw;height:100vh}</style></head>
<body><div id="p"></div>
<script>
var p;
function onYouTubeIframeAPIReady(){
  p=new YT.Player('p',{videoId:'$safe',width:'100%',height:'100%',
    playerVars:{autoplay:1,controls:0,rel:0,playsinline:1,fs:0,iv_load_policy:3,origin:'$TRAILER_ORIGIN'},
    events:{
      onReady:function(e){e.target.playVideo();Shasha.ready();},
      onStateChange:function(e){if(e.data===0)Shasha.ended();},
      onError:function(e){Shasha.refused();}
    }});
}
function toggle(){if(!p)return;if(p.getPlayerState()===1)p.pauseVideo();else p.playVideo();}
function seek(d){if(!p)return;p.seekTo(Math.max(0,p.getCurrentTime()+d),true);}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="Shasha.refused()"></script>
</body></html>
""".trimIndent()
}
