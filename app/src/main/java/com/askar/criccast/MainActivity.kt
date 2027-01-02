package com.askar.criccast

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.util.Rational
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.content.ContentValues
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.media.AudioDeviceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Environment
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.PopupWindow
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.encoder.input.video.CameraHelper
import com.pedro.library.rtmp.RtmpCamera2
import com.pedro.encoder.input.audio.AmplitudeEffect
import com.pedro.library.view.OpenGlView
import com.pedro.encoder.utils.gl.AspectRatioMode
import com.pedro.encoder.input.gl.render.filters.ChromaFilterRender
import com.pedro.encoder.input.gl.render.filters.TemperatureFilterRender
import com.pedro.encoder.input.gl.render.filters.BrightnessFilterRender
import com.pedro.encoder.input.gl.render.filters.ContrastFilterRender
import com.pedro.encoder.input.gl.render.filters.ExposureFilterRender
import com.pedro.encoder.input.gl.render.filters.SharpnessFilterRender
import com.pedro.encoder.utils.gl.TranslateTo
import android.net.TrafficStats
import com.pedro.library.base.recording.RecordController
import com.pedro.encoder.input.gl.render.filters.`object`.SurfaceFilterRender
import android.media.MediaPlayer
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaCodec
import java.nio.ByteBuffer
import android.media.PlaybackParams
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), ConnectChecker {

    private val navy = Color.rgb(4, 24, 48) // Clean navy
    private val panel = Color.rgb(10, 42, 77) // Navy card
    private val yellow = Color.rgb(255, 198, 25) // #FFC619
    private val muted = Color.rgb(176, 190, 197)
    // Professional type hierarchy (v1.9): clean system families, used
    // consistently for titles / body / buttons across the whole app.
    private val fontRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val fontMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val fontBold: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)

    private lateinit var openGlView: OpenGlView
    private lateinit var camera: RtmpCamera2
    private val overlayFilter by lazy { ImageObjectFilterRender() }
    private var filterAdded = false
    // v6.98: overlay bitmap ka aakhri content — wahi content
    // dobara render/setImage karne se strip blink karti thi.
    private var lastOverlayKey = ""

    private var state = ScoreState()
    private val undoStack = ArrayDeque<ScoreState>()
    private var themeIndex = 0
    private val theme: StripTheme get() = Themes.all[themeIndex]

    private var streamWidth = 1280
    private var streamHeight = 720
    private var fps = 30
    private var bitrateKbps = 4000
    private var showBowlerCard = false
    private val career = CareerStats()
    // Player cards (v2.2): manual toggles + auto-show on new batter/bowler/wicket.
    private var showNewBatsmanCard = false
    private var showOutCard = false
    private var showBowlerReturnCard = false
    private val batterCareer = BatterCareer()
    private val outBatter = OutBatter()
    private var bowlerMaidens = "" // manual; not in CricHeroes parse
    private var lastNewBatterName = ""
    private var prevBatterFigures = mapOf<String, Pair<Int, Int>>()
    private var prevBowlerName = ""
    private var prevCardWickets = -1
    private val seenBowlers = mutableSetOf<String>()
    private val autoCardUntil = mutableMapOf<String, Long>()
    // Full scorecard overlay (v2.3)
    private var showScorecard = false
    private var scorecardToken = 0
    private val manualScorecard = ScorecardData()
    // v6.30 (Askar): CricHeroes se aayi full list — sab batsman
    // (out wale bhi) + sab bowler, har scoreboard design me.
    private var liveScorecardBatters: List<ScorecardBatter> = emptyList()
    private var liveScorecardBowlers: List<ScorecardBowler> = emptyList()
    private var liveScorecardTeam = ""
    private var liveYetToBat: List<String> = emptyList() // v6.53
    private val trackedFall = mutableListOf<FallWicket>()

    private lateinit var statusText: TextView
    // Home scoreboard card (below CricHeroes card)
    private var chScoreTitle: TextView? = null
    private var chScoreLine: TextView? = null
    // v7.5 home file: live score card ke hisse
    private var homeLiveBadge: TextView? = null
    private var homeScoreTeam: TextView? = null
    private var homeScoreBig: TextView? = null
    private var homeScoreOvers: TextView? = null
    private var homeBatter1: TextView? = null
    private var homeBatter1Fig: TextView? = null
    private var homeBatter2: TextView? = null
    private var homeBatter2Fig: TextView? = null
    private var homeBowler: TextView? = null
    private var homeBowlerFig: TextView? = null
    private var homeScoreBlock: View? = null
    private var homeMatchBtn: Button? = null
    private var chRetryBtn: Button? = null
    private var liveMode = false
    private var highlightsOpen = false // v5.4 Gallery/Highlights page
    private var profileOpen = false // v6.29 professional Profile page
    private var privacyOpen = false // v9.8 full Privacy Policy page
    private var pendingStart = false
    private var pendingLiveEntry = false
    private var pendingEntryStartStream = true // false = PREVIEW ONLY entry
    private var previewStartedAt = 0L // PREVIEW ONLY timer (no RTMP)
    // Input values kept across home/live rebuilds (stream key never persisted)
    private var savedStreamKey = ""
    private var savedRtmpBase = "rtmp://a.rtmp.youtube.com/live2"
    private lateinit var goLiveButton: Button
    private lateinit var streamKeyInput: EditText
    private lateinit var rtmpUrlInput: EditText
    private var updatingFields = false
    // v3.5 live setup / thumbnail; v5.6: 3 naye thumbnail design
    private var thumbnailMode = "auto" // auto | custom | none
    private var thumbnailDesign = 0 // 0 Helmet VS | 1 Batsman VS | 2 Trophy VS (v9.7)
    private var selectedThumbnail: Bitmap? = null
    // v5.6 live setup: title / tournament / description / privacy / monetization
    private var liveTitle = ""
    private var titleMatchLink = "" // v7.4: title kis match ka hai
    private var tournamentName = ""
    private var liveDescription = ""
    private var livePrivacy = "public" // public | unlisted
    private var animationMode = 0 // 0 event+cards | 1 event only | 2 off
    // v5.7: FOUR/SIX/WICKET bada design add karne ka function —
    // GO LIVE sheet me neeche on/off, default ON.
    private var eventDesignOn = true
    // v6.50 (Askar): Navy-Gold Premium remove; CricCast Default
    // (PNG strip) number 1 aur app khulte hi yahi lagi hoti hai,
    // baad me Design se badal sakte hain.
    private var stripDesign = StripRenderer.DEFAULT_STRIP_DESIGN
    // v9.4: Askar ki nayi strip 2 file criccast-strip_18_81jf (1920x130) assets me
    // byte-to-byte waisi hi WebView me render hoti hai; sirf
    // asal score data updateStrip() se jodte hain.
    private var blueStripWebView: WebView? = null
    private var blueStripReady = false
    private var blueStripSignature = ""
    private var blueStripCaptureSeq = 0L
    private var setupThumbnailPreview: ImageView? = null
    private var setupThumbnailStatus: TextView? = null
    // v6.24 (Askar): Title sheet seedha phone (portrait) par khulti
    // hai; START LIVE / CANCEL par camera wapas landscape live.
    private var setupSheetOpen = false

    // CricHeroes auto-score (v1.1)
    private var chWebView: WebView? = null
    private var chMatch: CricHeroes.ResolvedMatch? = null
    private var chConnected = false
    private var chPollCount = 0
    // v10.0 (Askar): ek match, ek team naam stable. Pakki
    // pehchan wala batting team lock; guess wala route naam
    // nahi badlega. Nayi pari par hi lock khulega.
    private var lockedTeamName = ""
    private var lockedOpponentName = ""
    private var lockedTeamInnings = 0
    private var chDetailTabIdx = 0
    private var chOnDetailTab = false
    private var lastChScoreAt = 0L // last time the SCORE VALUE changed
    private var lastChCheckAt = 0L // last successful fresh check
    private var chFailStreak = 0
    private var chPollRunning = false
    private var lastChPollAt = 0L // v6.73 watchdog: poll ruke to phir chalu
    private var lastChSignature = ""
    private var chConnecting = false
    private var chNoScoreToastShown = false // v10.4: ek baar notice
    private var chDebug = "" // v3.8: last fetch/page result, shown on screen
    private var chPageLoadedAt = 0L // v4.6: last WebView page load time
    private var chConnectAt = 0L
    private var chDirectBlocked = 0 // v4.6: direct fetch CF-block count
    private var chDirectBlockedAt = 0L
    private var chBlockedAt = 0L // v10.6: score page block kab mila
    private var chVerifyOverlay: FrameLayout? = null
    private var chVerifyShownAt = 0L
    private var chVerifyDismissedAt = 0L
    private var chLastDirectAt = 0L
    // v6.12: score badla kab — purana score chipke to page fresh load
    private var lastChChangeAt = 0L
    private var lastChReloadAt = 0L
    private var chTabFlip = false
    private var chDirectFlip = false // v4.7 summary/commentary alternate
    private var chDirectCount = 0
    private var chDirectDebug = ""
    // v6.51 ball-to-ball: WebView extract ke jawab ulta-pulta
    // kram me aayein to purana jawab naye score ko na dhake.
    private var chExtractSeq = 0
    private var chExtractAppliedSeq = 0
    private val chFetchRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    private lateinit var chStatus: TextView
    private lateinit var chInput: EditText
    private val chHandler = Handler(Looper.getMainLooper())
    /**
     * v1.9 root-cause fix: previously the WebView page was only reload()ed
     * every 6th poll (~60 s) and with LOAD_DEFAULT cache, so it served the
     * cached page; the site's own JS polling is throttled in an off-screen
     * WebView, so extraction kept parsing the same stale DOM and the score
     * froze after CONNECT. Now EVERY cycle (8 s) loads a fresh cache-busted
     * URL in the WebView AND does a cache-busted direct fetch, so the score
     * keeps moving on home, preview and live. Failures back off to 30 s.
     */
    private val chPoll = object : Runnable {
        override fun run() {
            if (!chConnected) { chPollRunning = false; return }
            // v6.73 (Askar): link ek baar copy, fir score update
            // chalu rahe, ruke nahi. Koi galti aa jaye tab bhi
            // agla check hamesha lagega — pehle galti par poll
            // hamesha ke liye band ho sakta tha.
            try {
                chPollCount++
                lastChPollAt = System.currentTimeMillis()
                refreshChFresh()
            } catch (_: Throwable) {
            } finally {
                if (chConnected) {
                    val delay = if (chFailStreak >= 3) 2_000L else 1_000L
                    chHandler.postDelayed(this, delay)
                } else chPollRunning = false
            }
        }
    }

    private fun startChPolling() {
        if (!chConnected || chPollRunning) return
        chPollRunning = true
        chHandler.removeCallbacks(chPoll)
        chHandler.postDelayed(chPoll, 500)
    }

    // v6.75 (Askar): back hoke wapas aaye to purana score wahi
    // na ruka rahe — 1 second ke andar fresh update. Poll ki
    // ghadi aur direct-fetch ki rukawat dono reset karke turant
    // check chalao; page bhi cache-bust fresh load karo taaki
    // peeche ruki WebView ka purana DOM na padha jaye.
    private fun forceChRefreshNow() {
        if (!chConnected) return
        val match = chMatch ?: return
        chLastDirectAt = 0L
        lastChChangeAt = System.currentTimeMillis() - 15_000
        chHandler.removeCallbacks(chPoll)
        chPollRunning = true
        chHandler.post(chPoll)
        try {
            val wv = ensureChWebView()
            attachChWebView(wv)
            val now = System.currentTimeMillis()
            lastChReloadAt = now
            chPageLoadedAt = now
            wv.loadUrl(match.liveUrl)
        } catch (_: Throwable) {}
        chHandler.postDelayed({ extractChScore() }, 400)
        chHandler.postDelayed({ extractChScore() }, 1200)
    }

    /** v4.6: page ko settle hone do. Pehle har 2s me 8 direct URL +
     *  page ke andar 14 fetch + har 10s tab badal-badal kar reload hota
     *  tha — Cloudflare ko ye bot jaisa lagta hai aur challenge kabhi
     *  poora nahi hota, score 0/0 par atka rehta tha. Ab: ek hi live
     *  page load, har 2s sirf DOM padho, reload sirf tab jab 45s tak
     *  score na aaye (live/summary badal kar), direct fetch 15s me ek. */
    private fun refreshChFresh() {
        val match = chMatch ?: return
        if (!chConnected) return
        try {
            val wv = ensureChWebView()
            attachChWebView(wv)
            extractChScore()
            val now = System.currentTimeMillis()
            // v10.0: score aa gaya par batsman/bowler/this-over
            // khali hain to page ko scorecard/commentary/summary
            // ghumao — live page par detail na mile to wahi atka
            // rehta tha. Detail milte hi live page par wapas.
            val detailMissing = state.scoreStarted &&
                (state.batter1.name.isBlank() ||
                    state.batter2.name.isBlank() ||
                    state.bowler.name.isBlank() ||
                    state.thisOver.isEmpty())
            if (detailMissing && now - chPageLoadedAt > 7_000 &&
                now - lastChReloadAt > 15_000 &&
                now - chConnectAt > 15_000) {
                val tabs = listOf(match.scorecardTabUrl,
                    match.commentaryUrl, match.summaryUrl,
                    match.liveUrl)
                lastChReloadAt = now; chPageLoadedAt = now
                chOnDetailTab = true
                wv.loadUrl(tabs[chDetailTabIdx % tabs.size])
                chDetailTabIdx++
            } else if (!detailMissing && chOnDetailTab &&
                now - lastChReloadAt > 9_000) {
                chOnDetailTab = false
                lastChReloadAt = now; chPageLoadedAt = now
                wv.loadUrl(match.liveUrl)
            }
            // v10.7 (Askar screenshot): Cloudflare page
            // baar-baar saamne aa raha tha. Ab page saamne
            // bilkul nahi aayega — peeche wali WebView me
            // hi check poora hoga. Block ke samay reload/
            // fetch ki bheed band, warna check har baar
            // naye sire se shuru ho jata tha.
            val chVerifying = lastChScoreAt == 0L &&
                chBlockedAt > 0 && now - chBlockedAt < 60_000
            if (chVerifying) {
                chDebug = "score page verifying"
                // v10.8 (Askar): tick wala option wapas — page
                // saamne aayega taaki woh box tick kar sake.
                // Auto-check ko 3s mauka, fir ek hi baar saamne.
                if (now - chBlockedAt > 3_000) showChVerifyPage()
                updateChStatusLine()
                return
            }
            if (lastChScoreAt == 0L &&
                now - chPageLoadedAt > 45_000 &&
                now - chConnectAt > 45_000 && now - lastChReloadAt > 45_000) {
                // v10.6: tab har 20s ghumega — har 10s reload
                // Cloudflare check ko baar-baar shuru karke
                // score kabhi aane hi nahi deta tha.
                val tabs = listOf(match.summaryUrl,
                    match.scorecardTabUrl, match.commentaryUrl,
                    match.liveUrl)
                chPageLoadedAt = now
                lastChReloadAt = now
                wv.loadUrl(tabs[chDetailTabIdx % tabs.size])
                chDetailTabIdx++
                if (!chNoScoreToastShown &&
                    now - chConnectAt > 15_000) {
                    chNoScoreToastShown = true
                    toast("Score not found yet — retrying")
                }
            } else if (lastChScoreAt > 0 && lastChChangeAt > 0 &&
                now - lastChChangeAt > 20_000 && now - lastChReloadAt > 20_000 &&
                now - chPageLoadedAt > 20_000) {
                // v6.12 ROOT CAUSE: score ek baar aa jane ke baad page
                // kabhi reload nahi hota tha aur peeche chhupi WebView
                // ka DOM purana hi rehta tha — strip par wahi purana
                // score chipka rehta tha. 40s tak score na badle to
                // live page cache-bust karke fresh load karo.
                lastChReloadAt = now
                chPageLoadedAt = now
                wv.loadUrl(match.liveUrl)
            }
        } catch (_: Exception) { /* fetch path below still runs */ }
        fetchChDirect(match)
        updateChStatusLine()
    }

    /** Live dot + chhota debug code (B2/BW/OV) — lamba text nahi. */
    private fun updateChStatusLine(extra: String = "") {
        if (!::chStatus.isInitialized || !chConnected) return
        chStatus.visibility = View.VISIBLE
        chStatus.text = when {
            lastChScoreAt > 0 && state.scoreStarted &&
                (state.batter2.name.isBlank() ||
                    state.bowler.name.isBlank() || state.bowler.balls < 0 ||
                    state.thisOver.isEmpty()) ->
                "🔴 LIVE · fetching " + listOfNotNull(
                    if (state.batter2.name.isBlank()) "B2" else null,
                    if (state.bowler.name.isBlank() ||
                        state.bowler.balls < 0) "BW" else null,
                    if (state.thisOver.isEmpty()) "OV" else null
                ).joinToString("/")
            lastChScoreAt > 0 -> "🔴 LIVE"
            chBlockedAt > 0 &&
                System.currentTimeMillis() - chBlockedAt < 60_000 ->
                "⏳ Score page verifying — please wait"
            System.currentTimeMillis() - chConnectAt > 8_000 && chDebug.isNotBlank() ->
                "⏳ Fetching match… · $chDebug"
            else -> "⏳ Fetching match…"
        }
    }

    private var liveStartedAt = 0L
    private var streamStarting = false
    // v6.10: galti se back/home aa jayein to live band nahi — home par
    // Resume Live button, wapas live screen par timer wahin se.
    private var liveInBackground = false
    // v6.22 (Askar): choti live window (PiP) — dusra app khule,
    // live kate nahi; window par tap = wapas full live.
    private var pipMode = false
    private var cameraAttached = false
    // v6.12: GL surface taiyaar hai ya nahi — surface se pehle
    // startPreview karne se camera black reh jata tha (flip/zoom
    // dabane par hi khulta tha), strip filter bhi gayab ho jata tha.
    private var glSurfaceReady = false
    private var previewNeedsRestart = false
    // v6.13: asal black-camera galti — OpenGlView.surfaceDestroyed()
    // GL thread band karke surface managers release kar deta hai, aur
    // surfaceCreated() kuch nahi karta. Upar se replay recording
    // chalte time library stopPreview/startPreview dono ignore kar
    // deti hai (onPreview true rehta hai), isliye purana restart
    // wala fix kaam hi nahi karta tha: strip dikhti thi, camera
    // black, flip dabane par hi camera dobara khulta tha.
    private var glWasDestroyed = false
    // v6.52 (Askar: camera chal nahi raha, strip lag nahi rahi):
    // lagatar watchdog + fix throttle, taaki camera/strip beech
    // me band ho to apne aap wapas aaye, loop bhi na bane.
    private var cameraWatchdogRunning = false
    private var lastCameraFixAt = 0L
    private var lastStreamUrl = "" // sirf memory me, kabhi log/save nahi
    private var userEndingLive = false
    // v6.16: END par THANKS FOR WATCHING animation — stream me bhi
    // dikhti hai, phir live band hota hai (Askar)
    private var endAnimationRunning = false
    private val endAnimHandler = Handler(Looper.getMainLooper())
    private var endAnimPlayer: MediaPlayer? = null
    private var endAnimWebView: WebView? = null
    // v6.10 approved flow: Live -> camera preview -> GO LIVE -> title
    // sheet -> START LIVE. Sheet confirm par YouTube broadcast bane ya
    // manual key chale, ye entry point se yaad rehta hai.
    private var pendingGoLiveUseYouTube = false
    private var pendingGoLiveUseFacebook = false
    private var resumeLiveButtonRef: Button? = null
    // YouTube account live (optional; manual key remains fallback)
    private var ytAccessToken = ""
    private var ytBroadcastId = ""
    private var ytIngestionUrl = "" // in-memory only, never saved/logged
    private lateinit var ytStatus: TextView
    private var fbStatus: TextView? = null
    private var fbLiveVideoId = ""
    private var fbIngestionUrl = "" // in-memory only, never saved/logged
    private var stripOn = true
    // Camera/live settings panel (v1.6), persisted in prefs
    private var setLiveIndicator = true
    private var setSaveVideo = false
    private var setFlipFront = false
    private var setStabilization = false
    private var setFocusMF = false
    private var setFocusDistance = 2f
    private var setChroma = false
    private var setChromaSensitivity = 0.4f
    private var setChromaBg = 0 // 0 Royal purple, 1 navy, 2 black
    private var cameraVideoOn = true // runtime: muteVideo toggle
    // v6.53 (Askar): Camera Off dabaye to camera sach me band
    // rahe — watchdog/ensure use apne aap on na kare.
    private var cameraUserOff = false
    // v6.54: Camera Off par GL ke upar kaala parda — stopPreview
    // ke baad purana frame dikhta rehta tha (Askar screenshot:
    // button Off, toast ON, peeche video chal raha tha).
    private var cameraBlackView: View? = null
    private var fullscreenControls = false
    private val liveControlViews = mutableListOf<View>()
    // v6.19 (Askar): left slide par Replay/Ball ke siva sab button
    // hide, dobara slide par wapas.
    private var swipeHidden = false
    private var rightColRef: LinearLayout? = null
    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private var swipeDownAt = 0L
    // v8.8 (Askar): live/preview me video par double tap =
    // saare button hide, sirf video + strip; chhupe hon to
    // ek touch (ya slide) par wapas.
    private var lastTapUpAt = 0L
    private var lastTapUpX = 0f
    private var lastTapUpY = 0f
    private fun tapOnControls(ev: MotionEvent): Boolean {
        val views = listOfNotNull(topBarRef) + liveControlViews
        val loc = IntArray(2)
        for (v in views) {
            if (v.visibility != View.VISIBLE) continue
            v.getLocationOnScreen(loc)
            if (ev.rawX >= loc[0] && ev.rawX < loc[0] + v.width &&
                ev.rawY >= loc[1] && ev.rawY < loc[1] + v.height) return true
        }
        return false
    }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (liveMode) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipeDownX = ev.x; swipeDownY = ev.y
                    swipeDownAt = System.currentTimeMillis()
                }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - swipeDownX
                    val dy = ev.y - swipeDownY
                    val quick = System.currentTimeMillis() - swipeDownAt < 900
                    if (quick && kotlin.math.abs(dx) > dp(90) &&
                        kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f) {
                        // v6.41 (Askar): left ya right, dono side
                        // slide par sirf video — saare button gayab,
                        // dobara slide par wapas.
                        lastTapUpAt = 0L
                        setSwipeHidden(!swipeHidden)
                    } else if (System.currentTimeMillis() - swipeDownAt < 350 &&
                        kotlin.math.abs(dx) < dp(24) &&
                        kotlin.math.abs(dy) < dp(24)) {
                        // v8.8: chhota tap. Button chhupe hon to
                        // ek touch par wapas; dikh rahe hon to
                        // video par double tap par hide (button
                        // par tap gina nahi jayega, warna GO
                        // LIVE/REPLAY dab jata).
                        val now = System.currentTimeMillis()
                        if (swipeHidden) {
                            lastTapUpAt = 0L
                            setSwipeHidden(false)
                        } else if (!tapOnControls(ev)) {
                            if (now - lastTapUpAt < 400 &&
                                kotlin.math.abs(ev.x - lastTapUpX) < dp(60) &&
                                kotlin.math.abs(ev.y - lastTapUpY) < dp(60)) {
                                lastTapUpAt = 0L
                                setSwipeHidden(true)
                            } else {
                                lastTapUpAt = now
                                lastTapUpX = ev.x; lastTapUpY = ev.y
                            }
                        } else lastTapUpAt = 0L
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
    // v8.8: Comments button/feature hata diya (v8.5 button gaya tha).



    private fun setSwipeHidden(hidden: Boolean, announce: Boolean = true) {
        swipeHidden = hidden
        if (hidden) {
            // v6.41/v8.8: REPLAY/BALL samet saare button gayab,
            // sirf video + strip (strip GL overlay hai, button
            // nahi, isliye woh rehti hai — preview aur live dono).
            topBarRef?.visibility = View.GONE
            liveControlViews.forEach { it.visibility = View.GONE }
        } else if (fullscreenControls) {
            // View=Full wali halat wapas: sirf Quick dikhe.
            topBarRef?.visibility = View.VISIBLE
            topBarRef?.let { bar ->
                for (i in 0 until bar.childCount)
                    bar.getChildAt(i).visibility = View.INVISIBLE
            }
            liveControlViews.forEach { it.visibility = View.GONE }
            leftPanelRef?.let { col ->
                col.visibility = View.VISIBLE
                for (i in 1 until col.childCount)
                    col.getChildAt(i).visibility = View.GONE
            }
            if (::statusText.isInitialized)
                statusText.visibility = View.GONE
        } else {
            topBarRef?.visibility = View.VISIBLE
            liveControlViews.forEach { it.visibility = View.VISIBLE }
        }
        if (announce) toast(if (hidden)
            "Buttons hidden — tap to show" else "Buttons back")
    }
    private val chromaFilter = ChromaFilterRender()
    private var chromaAdded = false
    // v6.5: camera filters (Quick menu neeche) — 0 Original,
    // 1 Natural HD, 2 Pro Sports HD, 3 Bright Sun, 4 Night Pro, 5 Cloudy.
    // Asal GL filter camera par, strip overlay se pehle (rang nahi badlega).
    private val temperatureFilter = TemperatureFilterRender()
    private val brightnessFilter = BrightnessFilterRender()
    private val contrastFilter = ContrastFilterRender()
    private val exposureFilter = ExposureFilterRender()
    private val sharpnessFilter = SharpnessFilterRender()
    private val camFiltersAdded = mutableSetOf<Any>()
    private var cameraFilterMode = 0
    // v6.5: live detail line (quality/FPS/bitrate/net asal number)
    private var detailPillRef: TextView? = null
    private var liveIndicatorBoxRef: View? = null
    private var actualBitrateKbps = 0
    private var lastTxBytes = -1L
    private var lastTxAt = 0L
    private var netMbps = 0.0
    // v6.5: Web overlay — URL wala page chhoti window me camera ke
    // upar, stream me bhi jata hai (bitmap GL filter se)
    private val webFilter by lazy { ImageObjectFilterRender() }
    private var webFilterAdded = false
    private var webOverlayOn = false
    private var webOverlayBig = false
    private var webOverlayView: WebView? = null
    // v10.9 (Askar): web window haath se ghaseet kar kahin bhi
    // rakho, kone se size bada-chhota karo; jagah/size save rahe.
    private var webOverlayBox: FrameLayout? = null
    private var webBoxXF = -1f; private var webBoxYF = -1f
    private var webBoxWF = -1f; private var webBoxHF = -1f
    private val webHandler = Handler(Looper.getMainLooper())
    private val webCapture = object : Runnable {
        override fun run() {
            if (!webOverlayOn) return
            captureWebOverlay()
            webHandler.postDelayed(this, 800)
        }
    }
    private var recordingFile: File? = null
    private var liveGoButton: Button? = null
    private var shareLiveButton: Button? = null // v6.11: live chalte share
    private var countdownText: TextView? = null // v6.11: 3-2-1
    private var countdownRunning = false
    private val countdownHandler = Handler(Looper.getMainLooper())
    // Zoom pill bar (v1.5); team-initial circles removed in v1.7
    private var selectedZoom = 1f
    private var lastScoreSnapshot = ""
    private var lastScoreWickets = -1
    // Event animation (FOUR!/SIX!/WICKET!/FIFTY!/CENTURY!) from score change
    private var eventText = ""; private var eventSub = ""; private var eventColor = 0
    private var eventStartAt = 0L; private var eventAnimating = false
    private var prevEventRuns = -1; private var prevEventWickets = -1; private var prevEventBalls = -1
    // v6.51 (Askar photo): WICKET animation bar-bar aa rahi thi.
    // Score data kabhi ek kadam peeche-aage ho jata hai (wickets
    // 6 -> 5 -> 6), to wahi wicket phir naya lagta tha. Har event
    // ek baar hi chalega: wicket = team+target+wickets number,
    // FOUR/SIX = team+ball number, milestone = batter+milestone.
    private val shownEventKeys = mutableSetOf<String>()
    private val shownOutCardKeys = mutableSetOf<String>()
    private val shownNewBatterKeys = mutableSetOf<String>()
    // REPLAY rolling buffer: two alternating ~15 s segments in cache
    private var replaySegIndex = 0
    private var replayCurrentFile: File? = null
    private var replayPrevFile: File? = null
    private var replayRecordStartAt = 0L
    private var replayPrevStartAt = 0L
    private var replayPrevEndAt = 0L
    // v6.7: BALL dabane par pehle 3 sec + baad 3 sec save, REPLAY wahi dikhaye
    private var ballClipFile: File? = null
    private var ballClipReady = false
    private var ballClipSaving = false
    private var ballClipStartOffsetMs = 0L
    private var pendingBallPressAt = 0L
    private var replayBufferOn = false
    private var replayPlaying = false
    // v6.53 (Askar): replay dikhane se pehle REPLAY likha hua
    // blast card aayega, fir replay video chalega.
    private var replayCardStartAt = 0L
    private var replayCardUntil = 0L
    private var replayGen = 0
    // v6.29: replay ke samay wahi REPLAY button laal LIVE banega,
    // BALL save hone par hara hoga (Askar approved design)
    private var replayBtnRef: LinearLayout? = null
    private var replayBtnTextRef: TextView? = null
    private var replayBtnIconRef: ImageView? = null
    private var ballBtnRef: LinearLayout? = null
    private var ballBtnTextRef: TextView? = null
    private fun sideBtnBg(fill: Int) = GradientDrawable().apply {
        // v7.0 Live Screen file: radius 12, halki safed kinari
        setColor(fill); cornerRadius = dp(12).toFloat()
        setStroke(dp(1), Color.argb(36, 255, 255, 255))
    }
    private fun updateReplayBallButtons() {
        replayBtnRef?.let { btn ->
            if (replayPlaying) {
                btn.background = sideBtnBg(Color.rgb(225, 29, 72))
                replayBtnTextRef?.text = "LIVE"
                replayBtnIconRef?.visibility = View.GONE
            } else {
                btn.background = sideBtnBg(Color.argb(209, 8, 24, 45))
                replayBtnTextRef?.text = "REPLAY"
                replayBtnIconRef?.visibility = View.VISIBLE
            }
        }
        ballBtnRef?.let { btn ->
            when {
                ballClipReady -> {
                    btn.background = sideBtnBg(Color.rgb(22, 163, 74))
                    ballBtnTextRef?.text = "BALL \u2713"
                }
                pendingBallPressAt != 0L || ballClipSaving -> {
                    btn.background = sideBtnBg(yellow)
                    ballBtnTextRef?.text = "BALL"
                }
                else -> {
                    btn.background = sideBtnBg(Color.rgb(37, 99, 235))
                    ballBtnTextRef?.text = "BALL"
                }
            }
        }
    }
    // v4.9 photo-layout: pause / BALL nishan / baaya panel
    private var previewPaused = false
    private var previewPausedAt = 0L
    private var ballMarkCount = 0
    private var leftPanelRef: LinearLayout? = null
    private var replayPlayer: MediaPlayer? = null
    private var replayFilter: SurfaceFilterRender? = null
    private val replayHandler = Handler(Looper.getMainLooper())
    private val stripHandler = Handler(Looper.getMainLooper())
    private val stripRunnable = object : Runnable {
        override fun run() {
            // v6.12: strip har second refresh — live screen par bhi
            // aur home par Resume wali halat me stream ke andar bhi
            if ((liveMode || liveInBackground) && stripOn) {
                // v6.98 (Askar: strip "blik kar rhi hai"): har
                // 5 sec filter hata-kar dobara lagane se strip
                // jhapakti thi. Ab filter sirf tab lagega jab
                // asal me gira ho (filterAdded false) — watchdog
                // bhi wahi check karta hai, bina blink ke.
                if (!filterAdded) ensureFilter()
                refreshOverlay()
            }
            stripHandler.postDelayed(this, 1000)
        }
    }
    private var liveStatusBar: TextView? = null
    // v6.4: naye live design ke upar wale pill / bar refs
    private var topBarRef: LinearLayout? = null
    private var micPillRef: LinearLayout? = null
    private var micTrackRef: FrameLayout? = null
    private var micFillRef: View? = null
    private var micOffRef: TextView? = null
    // v6.19 (Askar): Mic bars asal awaaz ke hisab se upar-neeche —
    // RootEncoder AmplitudeEffect stream/preview-recording ke PCM
    // se peak amplitude (0-100) deta hai, wahi bars ki unchai hai.
    // Awaaz nahi to bars neeche, tez awaaz par bars upar. Koi
    // nakli animation nahi.
    @Volatile private var micLevelTarget = 0f
    @Volatile private var micLevelAt = 0L
    private var micLevelShown = 0f
    private val micAmplitudeEffect = AmplitudeEffect(
        object : AmplitudeEffect.Listener {
            override fun onAmplitude(amplitude: Float) {
        // amplitude 0-100 peak; log scale taaki halki awaaz bhi dikhe
        val level = if (amplitude < 0.8f) 0f else
            ((kotlin.math.log10(amplitude.toDouble()) + 0.097) / 2.0)
                .toFloat().coerceIn(0f, 1f)
        if (level > micLevelTarget) micLevelTarget = level
        micLevelAt = System.currentTimeMillis()
            }
        })
    private val micBarHandler = Handler(Looper.getMainLooper())
    private val micBarRunnable = object : Runnable {
        override fun run() {
            if (!liveMode) return
            // Nayi awaaz na aaye to level dheere-dheere neeche gire
            if (System.currentTimeMillis() - micLevelAt > 250)
                micLevelTarget *= 0.55f
            micLevelShown = if (micLevelTarget > micLevelShown)
                micLevelTarget
            else micLevelShown * 0.62f + micLevelTarget * 0.38f
            if (micLevelShown < 0.015f) micLevelShown = 0f
            updateMicPill()
            micBarHandler.postDelayed(this, 90)
        }
    }
    private fun updateMicPill() {
        val pill = micPillRef ?: return
        val micOn = !::camera.isInitialized || !camera.isAudioMuted
        // v6.21 (Askar photo): Mic icon ke saath lambi green bar —
        // awaaz jitni tez, hari bar utni aage (asal level se).
        pill.background = GradientDrawable().apply {
            // v7.0 file: navy .82, radius 12, halki safed kinari;
            // Mic Off par laal kinari + X (asal halat saaf dikhe)
            setColor(Color.argb(209, 8, 24, 45)); cornerRadius = dp(12).toFloat()
            setStroke(dp(1), if (micOn) Color.argb(36, 255, 255, 255)
                else Color.argb(200, 248, 80, 80))
        }
        val trackW = micTrackRef?.width ?: 0
        micFillRef?.let { fill ->
            val w = if (micOn && trackW > 0)
                (trackW * micLevelShown.coerceIn(0f, 1f)).toInt() else 0
            val lp = fill.layoutParams
            if (lp.width != w) { lp.width = w; fill.layoutParams = lp }
            fill.visibility = if (w > 0) View.VISIBLE else View.INVISIBLE
        }
        micOffRef?.visibility = if (micOn) View.GONE else View.VISIBLE
    }
    // In-app update (v1.2)
    private lateinit var updateStatus: TextView
    private var pendingInstallFile: File? = null
    private var updateCheckRunning = false
    private var updateDialogShowing = false
    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            // v6.10: home top Resume button par bhi live timer chale
            if (liveInBackground && isLiveSessionActive()) {
                val sec = if (liveStartedAt > 0)
                    (System.currentTimeMillis() - liveStartedAt) / 1000 else 0
                resumeLiveButtonRef?.text = "▶ Resume Stream  " +
                    String.format(Locale.US, "%02d:%02d:%02d",
                        sec / 3600, (sec % 3600) / 60, sec % 60)
            }
            if (liveMode && ::statusText.isInitialized) {
                when {
                    liveStartedAt > 0 -> {
                        // v6.10: live timer hamesha saaf dikhe
                        if (!fullscreenControls) statusText.visibility = View.VISIBLE
                        setLivePill("LIVE",
                            (System.currentTimeMillis() - liveStartedAt) / 1000,
                            Color.rgb(255, 70, 70))
                    }
                    previewStartedAt > 0 && !previewPaused -> setLivePill("PREVIEW",
                        (System.currentTimeMillis() - previewStartedAt) / 1000, yellow)
                }
            }
            // v6.73 watchdog: score poll kisi wajah se ruk jaye
            // to apne aap phir chalu — link dobara copy nahi
            // karna padega.
            try {
                if (chConnected && (!chPollRunning ||
                        System.currentTimeMillis() - lastChPollAt > 5_000)) {
                    chPollRunning = false
                    chHandler.removeCallbacks(chPoll)
                    startChPolling()
                }
            } catch (_: Throwable) {}
            updateLiveStatusBar()
            timerHandler.postDelayed(this,
                if (liveStartedAt > 0 || previewStartedAt > 0) 1000 else 2000)
        }
    }

    /** v4.9 photo jaisa pill: peela/laal ● + shabd, safed timer. */
    private fun setLivePill(word: String, sec: Long, wordColor: Int) {
        // v6.17 (Askar): preview me timer nahi chalega — sirf
        // PREVIEW likha rahega, timer sirf live me chalega.
        if (word == "PREVIEW") {
            statusText.text = SpannableStringBuilder("● PREVIEW").apply {
                setSpan(ForegroundColorSpan(wordColor), 0, length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return
        }
        val time = String.format(Locale.US, "%02d:%02d:%02d",
            sec / 3600, (sec % 3600) / 60, sec % 60)
        val head = "● $word  "
        statusText.text = SpannableStringBuilder(head + time).apply {
            setSpan(ForegroundColorSpan(wordColor), 0, head.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Color.WHITE), head.length, length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /** v6.14: END aur GO LIVE ka ek hi button (Askar) — preview me
     *  laal ● GO LIVE, live shuru hote hi wahi button END ban jata
     *  hai. Jagah aur size wahi rehte hain, sirf naam/rang badalta
     *  hai, isliye upar wali bar hilti nahi. */
    private fun updateLiveTopButtons() {
        val live = streamStarting || liveStartedAt > 0 ||
            (::camera.isInitialized && camera.isStreaming)
        liveGoButton?.apply {
            visibility = View.VISIBLE
            text = if (live) "■ END" else "● GO LIVE"
            background = GradientDrawable().apply {
                // v7.0 file: #dc2626, radius 12, kinari nahi
                setColor(Color.rgb(220, 38, 38))
                cornerRadius = dp(12).toFloat()
            }
        }
        // v8.5 (Askar): SHARE sirf live start ke baad dikhega,
        // preview me nahi.
        shareLiveButton?.visibility =
            if (live && !fullscreenControls) View.VISIBLE else View.GONE
    }

    /** v6.11: chalti live ka link share karo (WhatsApp wagera). */
    private fun shareLiveLink() {
        val link = prefs().getString("yt_prev_link", "") ?: ""
        if (link.isBlank()) {
            toast("No live link yet")
            return
        }
        val title = liveTitle.ifBlank { "Live Cricket Match" }
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, "$title\n$link")
            }, "Share live link"))
        } catch (_: Exception) { toast("Share failed") }
    }

    private fun glRunning(): Boolean =
        ::camera.isInitialized &&
            try { camera.glInterface.isRunning } catch (_: Exception) { false }

    /** v6.13: GL surface dobara bane (rotation/home se Resume) aur
     *  camera purane SurfaceTexture par atka ho to library ka
     *  replaceView wahi kaam karta hai jo flip dabane se hota tha:
     *  camera band karke naye GL texture ke saath dobara kholta hai,
     *  encoder/record surface bhi dobara jodta hai. Recording ya
     *  streaming chalte hue bhi chalta hai, live band nahi hoti. */
    private fun rebindCameraGl() {
        if (!::camera.isInitialized || !::openGlView.isInitialized) return
        if (!glSurfaceReady || !openGlView.holder.surface.isValid) {
            previewNeedsRestart = true
            schedulePreviewWatchdog()
            return
        }
        filterAdded = false
        chromaAdded = false
        camFiltersAdded.clear()
        webFilterAdded = false
        try { camera.replaceView(openGlView) } catch (_: Exception) {}
        glWasDestroyed = false
        previewNeedsRestart = false
        ensureFilter(); refreshOverlay(); applyCameraSettings()
        if (webOverlayOn) captureWebOverlay()
    }

    /** v6.11: camera band bata raha tha — purani mute halat saaf karke
     *  har live/preview shuru par camera ON pakka karo. */
    private fun ensureCameraOn() {
        if (cameraUserOff) {
            cameraVideoOn = false
            cameraBlackView?.visibility = View.VISIBLE
            if (::camera.isInitialized) {
                try { camera.glInterface.muteVideo() } catch (_: Exception) {}
                if (!camera.isStreaming && !camera.isRecording)
                    try { camera.stopPreview() } catch (_: Exception) {}
            }
            return
        }
        cameraBlackView?.visibility = View.GONE
        cameraVideoOn = true
        stripOn = true // v6.12: strip har live/preview par wapas ON
        if (::camera.isInitialized) {
            try { camera.glInterface.unMuteVideo() } catch (_: Exception) {}
            if (hasPermissions() && !previewPaused) {
                when {
                    // v6.13: GL band hai par camera onPreview bata raha
                    // hai — startPreview ignore hoga, rebind hi ilaaj hai
                    (camera.isOnPreview || camera.isStreaming ||
                        camera.isRecording) && !glRunning() &&
                        glSurfaceReady -> rebindCameraGl()
                    !camera.isStreaming && !camera.isOnPreview ->
                        startPreview()
                }
            }
        }
        schedulePreviewWatchdog()
    }

    /** v6.13: camera black reh jaye to apne aap theek karo — Askar ko
     *  flip/zoom dabana na pade. GL band ho to rebind, preview band
     *  ho to start. Recording/streaming me bhi GL check hota hai. */
    private fun schedulePreviewWatchdog() {
        if (cameraWatchdogRunning) return
        cameraWatchdogRunning = true
        val tick = object : Runnable {
            override fun run() {
                if ((!liveMode && !liveInBackground) ||
                    !::camera.isInitialized) {
                    cameraWatchdogRunning = false; return
                }
                timerHandler.postDelayed(this, 2000)
                if (!hasPermissions() || streamStarting ||
                    countdownRunning || previewPaused ||
                    cameraUserOff) return
                if (!::openGlView.isInitialized || !glSurfaceReady ||
                    !openGlView.holder.surface.isValid) return
                val now = System.currentTimeMillis()
                if (now - lastCameraFixAt < 2500) return
                when {
                    (camera.isOnPreview || camera.isStreaming ||
                        camera.isRecording) && !glRunning() -> {
                        lastCameraFixAt = now
                        rebindCameraGl()
                    }
                    !camera.isStreaming && !camera.isRecording &&
                        !camera.isOnPreview -> {
                        lastCameraFixAt = now
                        previewNeedsRestart = false
                        try { camera.stopPreview() } catch (_: Exception) {}
                        startPreview()
                        forceEnsureFilter(); refreshOverlay()
                        applyCameraSettings()
                    }
                    // v6.52: camera chal raha hai par strip filter
                    // GL se gir gaya ho to strip wapas lagao.
                    stripOn && !filterAdded -> {
                        lastCameraFixAt = now
                        forceEnsureFilter(); refreshOverlay()
                    }
                }
            }
        }
        timerHandler.postDelayed(tick, 600)
    }

    private fun isLiveSessionActive(): Boolean =
        streamStarting || liveStartedAt > 0 ||
            (::camera.isInitialized && camera.isStreaming)

    /** v6.10: YouTube connected + toggle ON ho to sheet ke START LIVE
     *  par YouTube broadcast banta hai, warna manual stream key. */
    private fun shouldUseYouTubeLive(): Boolean =
        prefs().getBoolean("stream_to_youtube", true) &&
            (prefs().getString("yt_channel", "") ?: "").isNotBlank() &&
            (prefs().getString("yt_refresh", "") ?: "").isNotBlank()

    /** v6.32: Facebook Page connected + toggle ON ho to START LIVE
     *  par Facebook live banta hai. Ek phone se ek hi destination
     *  ek time par chalega (YouTube ya Facebook), dono ek saath
     *  nahi — toggle ek ON karne par dusra OFF ho jata hai. */
    private fun shouldUseFacebookLive(): Boolean =
        prefs().getBoolean("stream_to_facebook", false) &&
            (prefs().getString("fb_page_id", "") ?: "").isNotBlank() &&
            (prefs().getString("fb_page_token", "") ?: "").isNotBlank()

    /** v8.5 (Askar): GO LIVE tabhi kaam karega jab YouTube
     *  connect + ON ho. Na ho to title page nahi khulega,
     *  pehle saaf batao aur home par Connect dikhao. */
    private fun requireYouTubeForGoLive(fromLive: Boolean): Boolean {
        if (shouldUseYouTubeLive()) return true
        val connected = (prefs().getString("yt_channel", "") ?: "").isNotBlank() &&
            (prefs().getString("yt_refresh", "") ?: "").isNotBlank()
        AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setTitle("Connect YouTube")
            .setMessage(if (connected)
                "Turn on YouTube, then GO LIVE will work."
                else "Connect YouTube first, then GO LIVE will work.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (connected) "Home" else "Connect") { _, _ ->
                if (fromLive) exitLiveToHome() else buildHomeUi()
                if (!connected) startYouTubeSignIn()
            }.show()
        return false
    }

    /** v6.10 approved flow: pehle camera preview, title sheet baad me. */
    private fun openCameraPreviewFirst(useYouTube: Boolean) {
        if (liveInBackground && isLiveSessionActive()) {
            resumeLiveScreen(); return
        }
        pendingGoLiveUseYouTube = useYouTube
        pendingGoLiveUseFacebook = !useYouTube && shouldUseFacebookLive()
        enterLive(startStream = false)
    }

    /** v6.10: back/home aa jane par live band nahi hota. */
    private fun goHomeWhileLive() {
        if (!isLiveSessionActive()) { exitLiveToHome(); return }
        liveInBackground = true
        liveMode = false
        updatePipParams()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        applyImmersive(false)
        buildHomeUi()
        updateScoreboardCard()
        toast("Live is on — tap Resume Stream")
    }

    /** v6.10: home se wapas usi live screen par, timer wahin se. */
    private fun resumeLiveScreen() {
        liveInBackground = false
        liveMode = true
        pendingStart = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        applyImmersive(true)
        buildLiveUi()
        attachCamera()
        ensureCameraOn() // v6.11
        ensureFilter(); refreshOverlay(); applyCameraSettings()
        updateLiveTopButtons()
        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.post(timerRunnable)
        if (chConnected) forceChRefreshNow()
        updatePipParams()
    }


    // ---------- v6.23: Resume Stream — channel live list ----------
    // Sach baat: ek phone par ek hi camera live chal sakti hai.
    // List me channel ki asal lives aati hain (YouTube API se).
    // Is phone ki chalti live par CONNECT = wahi live wapas full.
    // Dusri channel live par CONNECT (jab is phone par live na ho)
    // = camera usi purani live se jud jata hai, nayi live nahi banti.
    private fun showResumeStreamList() {
        val cardBg = Color.rgb(8, 24, 48)
        val insetBg = Color.rgb(10, 28, 49)
        val border = Color.rgb(39, 67, 95)
        fun rounded(fill: Int, stroke: Int? = null, radius: Int = 14) =
            GradientDrawable().apply {
                setColor(fill); cornerRadius = dp(radius).toFloat()
                if (stroke != null) setStroke(dp(1), stroke)
            }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardBg, yellow, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        box.addView(label("▶  Resume Stream", 22f, Color.WHITE)
            .apply { setPadding(0, 0, 0, dp(2)) })
        box.addView(label("Choose a live to connect", 14f,
            Color.rgb(180, 198, 214), bold = false)
            .apply { setPadding(0, 0, 0, dp(12)) })
        val listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        box.addView(listBox)
        val note = label(
            "One phone, one camera live. CONNECT joins the same " +
                "live. END ends that live on YouTube.",
            13f, Color.rgb(52, 211, 153), bold = false)
            .apply { setPadding(0, dp(10), 0, 0) }
        box.addView(note)
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(ScrollView(this).apply { addView(box) }).create()

        fun fmtTimer(sec: Long): String = String.format(Locale.US,
            "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
        fun liveCard(index: Int, title: String, sub: String,
                     timer: String, isThisPhone: Boolean,
                     onConnect: () -> Unit,
                     onEnd: (LinearLayout, Button, Button) -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(insetBg,
                    if (isThisPhone) yellow else border, 16)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(label("● LIVE", 13f, Color.WHITE).apply {
                background = rounded(Color.rgb(225, 29, 72), null, 20)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            })
            top.addView(label("  Live ${index + 1}", 18f,
                if (isThisPhone) yellow else Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (timer.isNotBlank())
                top.addView(label(timer, 17f, Color.WHITE))
            card.addView(top)
            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(label(title, 16f, Color.WHITE)
                .apply { maxLines = 2 })
            texts.addView(label(sub, 13f, Color.rgb(180, 198, 214),
                bold = false).apply { setPadding(0, dp(2), 0, 0) })
            mid.addView(texts)
            // v9.5 (Askar): CONNECT ke sath END bhi — END upar
            // CONNECT, neeche laal END, dono ek hi chaudi ke.
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    dp(118), LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginStart = dp(10) }
            }
            val connectBtn = Button(this).apply {
                text = "CONNECT ›"; textSize = 14f; typeface = fontBold
                isAllCaps = false
                if (isThisPhone) {
                    setTextColor(Color.BLACK)
                    background = rounded(yellow, null, 12)
                } else {
                    setTextColor(yellow)
                    background = rounded(Color.TRANSPARENT, yellow, 12)
                }
                setPadding(dp(6), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
                setOnClickListener { onConnect() }
            }
            val endBtn = Button(this).apply {
                text = "END"; textSize = 14f; typeface = fontBold
                isAllCaps = false
                setTextColor(Color.rgb(248, 80, 80))
                background = rounded(Color.TRANSPARENT,
                    Color.rgb(225, 29, 72), 12)
                setPadding(dp(6), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
                    .apply { topMargin = dp(8) }
            }
            endBtn.setOnClickListener { onEnd(card, connectBtn, endBtn) }
            actions.addView(connectBtn)
            actions.addView(endBtn)
            mid.addView(actions)
            card.addView(mid)
            listBox.addView(card)
        }
        fun emptyLine(msg: String) {
            listBox.addView(label(msg, 15f,
                Color.rgb(180, 198, 214), bold = false)
                .apply { setPadding(0, dp(6), 0, dp(6)) })
        }
        // v9.5: END par pehle English confirm — galti se dabne
        // par live band nahi hogi. Confirm ke baad hi asal kaam.
        fun confirmEnd(title: String, message: String,
                       action: () -> Unit) {
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle("End this live?")
                .setMessage(title + "\n\n" + message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("End live") { _, _ -> action() }
                .show()
        }
        // Is phone ki chalti live END: pehle YouTube token taza
        // (taaki band hone par complete asal me jaye), phir wahi
        // THANKS FOR WATCHING wala end flow jo live screen ke
        // END se chalta hai — camera stream band, YouTube live
        // complete, home. Manual-key live par bhi yahi.
        fun endThisPhoneLive() {
            dialog.dismiss()
            toast("Ending live…")
            thread {
                if (ytBroadcastId.isNotBlank()) {
                    try {
                        ytAccessToken =
                            YouTubeLive.refreshAccessTokenAuto(
                                prefs().getString("yt_client_id", "") ?: "",
                                prefs().getString("yt_client_secret", "")
                                    ?: "",
                                prefs().getBoolean(
                                    "yt_auth_via_server", false),
                                prefs().getString("yt_refresh", "") ?: "")
                    } catch (_: Exception) {
                        // Token taza na ho to bhi stream band hoga;
                        // YouTube auto-stop se live band ho jayegi.
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if ((::camera.isInitialized && camera.isStreaming) ||
                        streamStarting) showEndAnimationThenStop()
                    else onStreamStopped("")
                }
            }
        }
        // Dusri channel live END: YouTube API se asal band/remove,
        // safal ho tabhi card list se hate. Na ho to card wapas
        // chalu aur saaf English message — jhootha ended nahi.
        fun endChannelLive(live: YouTubeLive.ChannelLive,
                           card: LinearLayout,
                           connectBtn: Button, endBtn: Button) {
            connectBtn.isEnabled = false
            endBtn.isEnabled = false
            endBtn.text = "ENDING…"
            thread {
                var ok = false
                try {
                    val access = YouTubeLive.refreshAccessTokenAuto(
                        prefs().getString("yt_client_id", "") ?: "",
                        prefs().getString("yt_client_secret", "") ?: "",
                        prefs().getBoolean("yt_auth_via_server", false),
                        prefs().getString("yt_refresh", "") ?: "")
                    ytAccessToken = access
                    YouTubeLive.endBroadcast(access, live.broadcastId,
                        live.lifeCycleStatus)
                    ok = true
                } catch (_: Exception) { ok = false }
                runOnUiThread {
                    if (ok) {
                        listBox.removeView(card)
                        toast("Live ended")
                        if (listBox.childCount == 0)
                            emptyLine("No live on your channel " +
                                "right now. Start GO LIVE — " +
                                "it will show here.")
                    } else {
                        connectBtn.isEnabled = true
                        endBtn.isEnabled = true
                        endBtn.text = "END"
                        toast("Could not end live. " +
                            "Check net and retry.")
                    }
                }
            }
        }

        val thisPhoneLive = liveInBackground && isLiveSessionActive()
        val channelName = prefs().getString("yt_channel", "") ?: ""
        val connected = channelName.isNotBlank() &&
            (prefs().getString("yt_refresh", "") ?: "").isNotBlank()
        if (!connected && !thisPhoneLive) {
            emptyLine("No live running. Connect YouTube first — " +
                "channel lives will show here.")
        } else {
            emptyLine("Fetching channel lives…")
            thread {
                var lives: List<YouTubeLive.ChannelLive> = emptyList()
                var error = ""
                if (connected) {
                    try {
                        val access = YouTubeLive.refreshAccessTokenAuto(
                            prefs().getString("yt_client_id", "") ?: "",
                            prefs().getString("yt_client_secret", "") ?: "",
                            prefs().getBoolean("yt_auth_via_server", false),
                            prefs().getString("yt_refresh", "") ?: "")
                        ytAccessToken = access
                        lives = YouTubeLive.listChannelLives(access)
                    } catch (e: Exception) {
                        error = e.message ?: "YouTube list failed"
                    }
                }
                runOnUiThread {
                    if (dialog.isShowing.not()) return@runOnUiThread
                    listBox.removeAllViews()
                    var index = 0
                    // Is phone ki manual-key live list me alag se,
                    // YouTube wali channel list me hi aa jayegi.
                    if (thisPhoneLive && ytBroadcastId.isBlank()) {
                        val sec = if (liveStartedAt > 0)
                            (System.currentTimeMillis() - liveStartedAt) / 1000
                            else 0
                        liveCard(index++,
                            liveTitle.ifBlank { "This phone live" },
                            "This phone · Manual stream key",
                            fmtTimer(sec), true,
                            onConnect = {
                                dialog.dismiss(); resumeLiveScreen()
                            },
                            onEnd = { _, _, _ ->
                                confirmEnd(
                                    liveTitle.ifBlank {
                                        "This phone live" },
                                    "This phone live will end now."
                                ) { endThisPhoneLive() }
                            })
                    }
                    for (live in lives) {
                        val isThis = thisPhoneLive &&
                            live.broadcastId == ytBroadcastId
                        val started = parseIsoMillis(live.actualStartTime)
                        val timer = if (isThis && liveStartedAt > 0)
                            fmtTimer((System.currentTimeMillis() -
                                liveStartedAt) / 1000)
                        else if (started > 0)
                            fmtTimer((System.currentTimeMillis() -
                                started) / 1000)
                        else ""
                        val stateWord = when (live.lifeCycleStatus) {
                            "live", "liveStarting" -> "LIVE"
                            "ready", "created", "testStarting" -> "Ready"
                            else -> live.lifeCycleStatus
                        }
                        liveCard(index++, live.title,
                            "YouTube · $channelName" +
                                (if (isThis) " · This phone"
                                 else if (stateWord.isNotBlank())
                                     " · $stateWord" else ""),
                            timer, isThis,
                            onConnect = {
                                connectToChannelLive(live, dialog)
                            },
                            onEnd = { card, connectBtn, endBtn ->
                                if (isThis) {
                                    confirmEnd(live.title,
                                        "This phone live will " +
                                            "end on YouTube now."
                                    ) { endThisPhoneLive() }
                                } else {
                                    val started = live.lifeCycleStatus in
                                        setOf("live", "liveStarting",
                                            "testing", "testStarting")
                                    confirmEnd(live.title,
                                        if (started)
                                            "This live will end " +
                                                "on YouTube now."
                                        else
                                            "This live has not " +
                                                "started. It will be " +
                                                "removed from YouTube."
                                    ) {
                                        endChannelLive(live, card,
                                            connectBtn, endBtn)
                                    }
                                }
                            })
                    }
                    if (index == 0) {
                        emptyLine(
                            if (error.isNotBlank())
                                "Could not load lives. Check net and retry."
                            else "No live on your channel right now. " +
                                "Start GO LIVE — it will show here.")
                    } else if (error.isNotBlank()) {
                        emptyLine("Could not load lives. Check net and retry.")
                    }
                }
            }
        }
        val closeBtn = Button(this).apply {
            text = "CLOSE"; textSize = 15f; typeface = fontBold
            setTextColor(Color.WHITE)
            background = rounded(insetBg, border, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply { topMargin = dp(12) }
            setOnClickListener { dialog.dismiss() }
        }
        box.addView(closeBtn)
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.94).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun parseIsoMillis(iso: String): Long {
        if (iso.isBlank()) return 0
        return try {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",
                Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.parse(iso)?.time ?: 0
        } catch (_: Exception) { 0 }
    }

    /** v6.23: list se chuni live se connect. Is phone par pehle se
     *  live chal rahi ho to dusri live nahi khulegi — ek phone,
     *  ek camera. Warna camera usi channel live se jud jayega. */
    private fun connectToChannelLive(live: YouTubeLive.ChannelLive,
                                     dialog: AlertDialog) {
        if (liveInBackground && isLiveSessionActive()) {
            if (live.broadcastId == ytBroadcastId) {
                dialog.dismiss(); resumeLiveScreen()
            } else {
                toast("One phone, one camera live — end current first")
            }
            return
        }
        dialog.dismiss()
        toast("Connecting to live…")
        thread {
            try {
                val access = YouTubeLive.refreshAccessTokenAuto(
                    prefs().getString("yt_client_id", "") ?: "",
                    prefs().getString("yt_client_secret", "") ?: "",
                    prefs().getBoolean("yt_auth_via_server", false),
                    prefs().getString("yt_refresh", "") ?: "")
                ytAccessToken = access
                val broadcast = YouTubeLive.connectExistingBroadcast(
                    access, live.broadcastId)
                ytBroadcastId = broadcast.broadcastId
                ytIngestionUrl = broadcast.ingestionUrl
                liveTitle = live.title
                recordBroadcastHistory(live.title, broadcast.watchUrl)
                prefs().edit().putBoolean("stream_to_youtube", true).apply()
                runOnUiThread {
                    pendingGoLiveUseYouTube = true
                    enterLive(startStream = true)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    toast("Connect failed: ${e.message}")
                }
            }
        }
    }

    // ---------- v6.22: choti live window (Picture-in-Picture) ----------
    // Live chalte upar sarkao / Home dabao to live choti window me
    // chalti rahegi, dusra app khulega, live kategi nahi. Choti
    // window par tap = wahi live wapas full screen.
    private fun pipSupported(): Boolean =
        Build.VERSION.SDK_INT >= 26 &&
            packageManager.hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun updatePipParams() {
        if (!pipSupported()) return
        try {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setAutoEnterEnabled(
                    liveMode && isLiveSessionActive())
                builder.setSeamlessResizeEnabled(true)
            }
            setPictureInPictureParams(builder.build())
        } catch (_: Exception) {}
    }

    private fun enterPipIfLive() {
        if (!pipSupported() || pipMode) return
        if (!liveMode || !isLiveSessionActive()) return
        try {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setAutoEnterEnabled(true)
                builder.setSeamlessResizeEnabled(true)
            }
            enterPictureInPictureMode(builder.build())
        } catch (_: Exception) {}
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        enterPipIfLive()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean, newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(
            isInPictureInPictureMode, newConfig)
        pipMode = isInPictureInPictureMode
        if (pipMode) {
            topBarRef?.visibility = View.GONE
            liveControlViews.forEach { it.visibility = View.GONE }
            rightColRef?.visibility = View.GONE
        } else if (liveMode) {
            if (!swipeHidden && !fullscreenControls) {
                topBarRef?.visibility = View.VISIBLE
                liveControlViews.forEach { it.visibility = View.VISIBLE }
                rightColRef?.visibility = View.VISIBLE
            } else if (swipeHidden) {
                setSwipeHidden(true, announce = false)
            } else if (fullscreenControls) {
                setSwipeHidden(false, announce = false)
            }
            ensureCameraOn()
            ensureFilter(); refreshOverlay(); applyCameraSettings()
            updateLiveTopButtons()
            updatePipParams()
        }
    }

    // v2.4 user tracking heartbeat (every 60s while app open)
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            UserTracking.heartbeat(this@MainActivity, currentVersionName())
            timerHandler.postDelayed(this, 60_000)
        }
    }

    private fun updateLiveStatusBar() {
        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        updateMicPill()
        // v6.5: net speed asal — phone se bahar ja raha data (tx) nap kar
        try {
            val tx = TrafficStats.getTotalTxBytes()
            val now = System.currentTimeMillis()
            if (tx >= 0 && lastTxBytes >= 0 && now > lastTxAt) {
                netMbps = (tx - lastTxBytes) * 8.0 / ((now - lastTxAt) / 1000.0) / 1_000_000.0
                if (netMbps < 0) netMbps = 0.0
            }
            if (tx >= 0) { lastTxBytes = tx; lastTxAt = now }
        } catch (_: Exception) {}
        val streaming = ::camera.isInitialized && camera.isStreaming
        val kbps = if (streaming && actualBitrateKbps > 0) actualBitrateKbps else bitrateKbps
        // v6.21 (Askar): 720p 1280x720 hata diya — sirf FPS/kbps/Net
        val detail = "$fps FPS \u00B7 $kbps kbps \u00B7 " +
            "Net ${String.format(Locale.US, "%.1f", netMbps)} Mbps \u00B7 " +
            "\uD83D\uDD0B$battery%"
        detailPillRef?.text = detail
        liveStatusBar?.text = detail
    }

    // ---------- UI helpers ----------
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 13f, color: Int = muted, bold: Boolean = true): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            typeface = if (bold) fontBold else fontRegular
            letterSpacing = 0.01f
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(10), 0, dp(3))
        }

    private fun input(hint: String, value: String = "", password: Boolean = false, numeric: Boolean = false): EditText =
        EditText(this).apply {
            this.hint = hint; setText(value)
            setHintTextColor(Color.rgb(144, 164, 174)); setTextColor(Color.WHITE)
            textSize = 15f; typeface = fontRegular; setSingleLine(true)
            minHeight = dp(52)
            background = GradientDrawable().apply {
                setColor(Color.rgb(18, 54, 94)); cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.argb(90, 247, 201, 72))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            inputType = when {
                password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                numeric -> InputType.TYPE_CLASS_NUMBER
                else -> InputType.TYPE_CLASS_TEXT
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3); bottomMargin = dp(3) }
        }

    private fun actionButton(text: String, bg: Int, fg: Int = Color.BLACK): Button = Button(this).apply {
        this.text = text; setTextColor(fg); textSize = 14.5f
        typeface = fontBold; letterSpacing = 0.03f; isAllCaps = false
        minHeight = dp(50)
        background = GradientDrawable().apply { setColor(bg); cornerRadius = dp(10).toFloat() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(5); bottomMargin = dp(5) }
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    private fun chipRow(options: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val buttons = mutableListOf<Button>()
        fun refresh(sel: Int) {
            buttons.forEachIndexed { i, b ->
                val on = i == sel
                b.background = GradientDrawable().apply {
                    setColor(if (on) yellow else Color.rgb(18, 54, 94)); cornerRadius = dp(8).toFloat()
                }
                b.setTextColor(if (on) Color.BLACK else Color.WHITE)
            }
        }
        options.forEachIndexed { i, opt ->
            val b = Button(this).apply {
                text = opt; textSize = 13.5f; typeface = fontBold
                letterSpacing = 0.02f; isAllCaps = false; minHeight = dp(46)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(4); topMargin = dp(3); bottomMargin = dp(3) }
                setPadding(dp(2), dp(6), dp(2), dp(6))
                setOnClickListener { refresh(i); onPick(i) }
            }
            buttons.add(b); row.addView(b)
        }
        refresh(selected)
        return row
    }

    private fun EditText.onChange(block: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { if (!updatingFields) block(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
    }

    // ---------- Lifecycle ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // v6.2: professional photo thumbnail design background
        try {
            ThumbnailRenderer.backgrounds = listOf(
                BitmapFactory.decodeResource(resources, R.drawable.thumb_helmet_v97),
                BitmapFactory.decodeResource(resources, R.drawable.thumb_batsman_v97),
                BitmapFactory.decodeResource(resources, R.drawable.thumb_trophy_v97))
            // v6.24: thumbnail par team naam usi ke matching font me
            // (condensed extra-bold italic, LIVE CRICKET jaisa)
            ThumbnailRenderer.nameTypeface = try {
                if (Build.VERSION.SDK_INT >= 26)
                    resources.getFont(R.font.brand_display)
                else Typeface.create("sans-serif-condensed",
                    Typeface.BOLD_ITALIC)
            } catch (_: Throwable) {
                Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
            }
        } catch (_: Throwable) {}
        try {
            loadPrefs()
        } catch (_: Throwable) {}
        try {
            // v6.27 (Askar): naam/mobile login page hata diya —
            // app seedha home khulta hai, kuch bharna nahi padta.
            buildHomeUi() // camera stays OFF on home; starts only on GO LIVE
            // Strip 2 pehle se taiyaar rakho taaki Design page,
            // preview aur live me asal score ya khali strip dikhe.
            window.decorView.post { ensureBlueStripWebView() }
            UserTracking.register(this, currentVersionName())
        } catch (e: Throwable) {
            // v2.8: never die on open (catch Error too, e.g. OOM) — minimal home.
            try { buildHomeUi() } catch (_: Throwable) {
                setContentView(TextView(this).apply {
                    text = "CRIC CAST\nReopen the app"; textSize = 20f
                    setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    setBackgroundColor(Color.BLACK)
                })
            }
        }
        // v2.9 safe startup: nothing optional runs synchronously on open.
        try { handleOAuthRedirect(intent) } catch (_: Throwable) {}
        timerHandler.postDelayed(heartbeatRunnable, 60_000)
        timerHandler.postDelayed(timerRunnable, 2000)
        stripHandler.postDelayed(stripRunnable, 5000)
        // v6.8: update popup jaldi — app khulte hi 1.5 second me check
        timerHandler.postDelayed({
            try { maybeAutoCheckUpdate() } catch (_: Throwable) {}
        }, 1500)
        timerHandler.postDelayed({
            try {
                if (prefs().getBoolean("ch_connected", false) &&
                    (prefs().getString("cricheroes", "") ?: "").isNotBlank() && !liveMode
                ) connectCricHeroes()
            } catch (_: Throwable) {}
        }, 4000)
    }

    private var lastSeenYtChannel: String? = null

    override fun onResume() {
        super.onResume()
        // v6.6: browser login ke baad wapas aane par connected channel
        // ya saaf English error dikhao (service prefs me likh deti hai)
        try {
            val channel = prefs().getString("yt_channel", "") ?: ""
            val loginError = prefs().getString("yt_login_error", "") ?: ""
            if (lastSeenYtChannel == null) {
                lastSeenYtChannel = channel
            } else if (channel != lastSeenYtChannel) {
                lastSeenYtChannel = channel
                if (!liveMode) {
                    buildHomeUi()
                    if (channel.isNotBlank()) toast("$channel connected!")
                }
            } else if (loginError.isNotBlank() && ::ytStatus.isInitialized &&
                !liveMode) {
                ytStatus.text = loginError
                prefs().edit().remove("yt_login_error").apply()
            }
        } catch (_: Exception) {}
        // v6.8: app wapas saamne aane par bhi update check (60s throttle,
        // live/preview me nahi, snooze ka samman maybeAutoCheckUpdate me)
        try {
            val last = prefs().getLong(UpdateChecker.PREF_LAST_CHECK, 0L)
            if (System.currentTimeMillis() - last > 60_000 && !liveMode) {
                timerHandler.postDelayed({
                    try { maybeAutoCheckUpdate() } catch (_: Throwable) {}
                }, 1000)
            }
        } catch (_: Exception) {}
        // Score polling must survive rotation / preview / live switches.
        if (chConnected) forceChRefreshNow()
        // User may be returning from "Install unknown apps" settings.
        val pending = pendingInstallFile
        if (pending != null && canInstallPackages()) {
            pendingInstallFile = null
            launchInstaller(pending)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthRedirect(intent)
        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.post(timerRunnable)
    }

    private fun attachCamera() {
        // v6.10: wahi camera/view dobara use karo taaki Resume par
        // chalti live band na ho (naya camera purani stream chhod deta).
        if (cameraAttached && ::camera.isInitialized) return
        camera = RtmpCamera2(openGlView, this)
        // v6.19: asal mic amplitude bars ke liye (awaaz badalti nahi,
        // process() PCM waisa hi wapas karta hai)
        try {
            camera.setCustomAudioEffect(micAmplitudeEffect)
            if (!micAmplitudeEffect.isRunning()) micAmplitudeEffect.start()
        } catch (_: Exception) {}
        cameraAttached = true
        filterAdded = false
        // v6.12: net hichki par RTMP apne aap dobara judne ki koshish
        try { camera.streamClient.setReTries(10) } catch (_: Exception) {}
        openGlView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                glSurfaceReady = true
                // v6.12: naya GL surface = purane filter khatam.
                // Pehle filterAdded true reh jata tha, isliye strip
                // gayab ho jati thi aur wapas lagti hi nahi thi.
                filterAdded = false
                chromaAdded = false
                camFiltersAdded.clear()
                webFilterAdded = false
                if (liveMode && hasPermissions() && !previewPaused && !cameraUserOff) {
                    if (glWasDestroyed && (camera.isOnPreview ||
                            camera.isStreaming || camera.isRecording)) {
                        // v6.13: asal ilaaj — GL dobara bane par camera
                        // naye texture se jodo. stop/startPreview yahan
                        // library ignore kar deti thi (recording chalte
                        // hue), isliye camera black reh jata tha.
                        rebindCameraGl()
                    } else if (!camera.isStreaming && !camera.isRecording) {
                        previewNeedsRestart = false
                        try { camera.stopPreview() } catch (_: Exception) {}
                        startPreview()
                    }
                }
                glWasDestroyed = false
                ensureFilter()
                refreshOverlay()
                applyCameraSettings()
                if (webOverlayOn) captureWebOverlay()
                schedulePreviewWatchdog()
                if (pendingStart) {
                    pendingStart = false
                    chHandler.postDelayed({ startStreamNow() }, 900)
                }
            }
            override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, h: Int) {
                glSurfaceReady = true
                if (liveMode && hasPermissions() && !camera.isStreaming &&
                    !camera.isOnPreview && !previewPaused && !cameraUserOff) startPreview()
                ensureFilter(); refreshOverlay()
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                // v6.13: OpenGlView apna GL yahin band kar deta hai;
                // naya surface bante hi rebind karna padega
                glSurfaceReady = false
                glWasDestroyed = true
                filterAdded = false
                chromaAdded = false
                camFiltersAdded.clear()
                webFilterAdded = false
                if (!camera.isStreaming && !camera.isRecording) {
                    previewNeedsRestart = true
                    try { camera.stopPreview() } catch (_: Exception) {}
                }
            }
        })
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (streamStarting || (::camera.isInitialized && camera.isStreaming)) return
        captureInputs()
        if (liveMode) {
            // v6.13: rotation par poori live screen dobara banane se
            // OpenGlView window se hat-ta tha, surface destroy hokar
            // GL band ho jata tha aur camera black reh jata tha.
            // Controls gravity se lage hain, rotation par apne aap
            // jagah le lete hain — screen dobara mat banao, surface
            // waisa ka waisa rahega. Sirf halat check kar lo.
            ensureCameraOn()
            ensureFilter(); refreshOverlay()
        } else {
            buildHomeUi()
            updateScoreboardCard()
        }
    }

    private fun captureInputs() {
        if (::streamKeyInput.isInitialized) savedStreamKey = streamKeyInput.text.toString()
        if (::rtmpUrlInput.isInitialized) savedRtmpBase = rtmpUrlInput.text.toString()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (hasPermissions()) {
            if (pendingLiveEntry) {
                pendingLiveEntry = false
                enterLive(startStream = pendingEntryStartStream)
            }
        } else {
            pendingLiveEntry = false
            toast("Camera/Mic permission needed")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.removeCallbacks(heartbeatRunnable)
        stripHandler.removeCallbacks(stripRunnable)
        chConnected = false
        chPollRunning = false
        chHandler.removeCallbacks(chPoll)
        chWebView?.destroy()
        blueStripWebView?.destroy()
        if (::camera.isInitialized) {
            if (camera.isRecording) try { camera.stopRecord() } catch (_: Exception) {}
            if (camera.isStreaming) camera.stopStream()
            camera.stopPreview()
        }
        savePrefs()
    }

    private fun hasPermissions(): Boolean =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startPreview() {
        // v6.54: Camera Off user ne kiya hai — koi bhi route
        // (watchdog/surface/pause-resume) preview wapas na chalaye.
        if (cameraUserOff) {
            cameraBlackView?.visibility = View.VISIBLE
            return
        }
        // v6.12: surface taiyaar hone se pehle startPreview karne par
        // isOnPreview true ho jata tha par tasveer black rehti thi,
        // aur surface callback phir start hi nahi karta tha.
        if (!::openGlView.isInitialized || !glSurfaceReady ||
            !openGlView.holder.surface.isValid) {
            previewNeedsRestart = true
            schedulePreviewWatchdog()
            return
        }
        try {
            // v6.13: rotation hamesha 0 (live hamesha landscape hai).
            // Pehle portrait pal me rotation 90 set ho jata tha, phir
            // replay ke prepareVideo(rotation 0) par library khud
            // stopPreview karke camera band kar deti thi.
            camera.startPreview(CameraHelper.Facing.BACK,
                streamWidth, streamHeight, fps, 0)
            previewNeedsRestart = false
        } catch (e: Exception) {
            previewNeedsRestart = true
            if (::statusText.isInitialized)
                statusText.text = "Preview error: ${e.message}"
            schedulePreviewWatchdog()
        }
    }

    private fun ensureFilter() {
        if (!::camera.isInitialized) return
        if (!filterAdded && glSurfaceReady) {
            overlayFilter.setScale(100f, 100f)
            try { camera.glInterface.addFilter(overlayFilter) } catch (_: Exception) {}
            filterAdded = true
            lastOverlayKey = "" // naya filter = bitmap phir bhejo
        }
    }

    /** v6.52: strip pakki lagao — purana filter hata kar naya
     *  jodo, taaki filterAdded true rehne par bhi strip gayab
     *  na rahe. Camera ke saath hi strip wapas aati hai. */
    private fun forceEnsureFilter() {
        if (!::camera.isInitialized || !glSurfaceReady) {
            filterAdded = false; return
        }
        try { camera.glInterface.removeFilter(overlayFilter) } catch (_: Exception) {}
        overlayFilter.setScale(100f, 100f)
        try { camera.glInterface.addFilter(overlayFilter) } catch (_: Exception) {}
        filterAdded = true
        lastOverlayKey = "" // naya filter = bitmap phir bhejo
    }

    private fun refreshOverlay() {
        // v6.16: end animation chalte strip use na dhake
        if (endAnimationRunning) return
        // v6.12: home par Resume wali halat me bhi stream ke andar
        // strip score ke saath update hoti rahe
        if ((!liveMode && !liveInBackground) || !::camera.isInitialized) return
        // Strip refreshes on every score update (CricHeroes poll and
        // manual scoring both come through here).
        // Score badle to event (FOUR/SIX/WICKET) turant pakdo
        // (CricHeroes poll ya manual BALL, dono yahin aate hain).
        val snapshot = "${state.runs}/${state.wickets}/${state.legalBalls}/" +
            state.thisOver.joinToString(",")
        if (lastScoreSnapshot.isNotEmpty() && snapshot != lastScoreSnapshot) {
            stripHandler.postDelayed({ if (liveMode) refreshOverlay() }, 1900)
            detectScoreEvent()
        }
        prevEventRuns = state.runs; prevEventWickets = state.wickets; prevEventBalls = state.legalBalls
        lastScoreSnapshot = snapshot
        lastScoreWickets = state.wickets
        ensureFilter()
        if (!stripOn) {
            if (lastOverlayKey != "off") {
                lastOverlayKey = "off"
                overlayFilter.setImage(android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888))
            }
            return
        }
        detectCardEvents()
        if (stripDesign == 19) updateBlueStripData()
        val nowMs = System.currentTimeMillis()
        val cards = buildPlayerCards()
        val scorecardData = buildScorecard()
        val evText = if (nowMs < replayCardUntil) "REPLAY" else eventText
        val evProgress = if (nowMs < replayCardUntil)
                ((nowMs - replayCardStartAt) / 1400f).coerceIn(0f, 1f)
            else if (eventStartAt > 0)
                ((nowMs - eventStartAt) / 2800f).coerceIn(0f, 1f)
            else 0f
        // v6.98 (Askar: strip "blik kar rhi hai"): har second
        // wahi bitmap dobara bana-kar setImage karne se strip
        // jhapakti thi. Ab content badle tabhi naya bitmap —
        // score, card, event animation (progress bucket),
        // result band ki 10-sec expiry aur strip 2 bitmap
        // sab key me hain, isliye asal badlav kabhi rukega nahi.
        // v7.4: overlay HTML bitmap ab strip ko dhakta nahi —
        // native strip/scorecard hi render hoga (StripRenderer),
        // isliye WebView capture bhi band, blink ka raasta band.
        val resultVisible = state.matchResult.isNotBlank() &&
            (state.matchResultAt == 0L || nowMs - state.matchResultAt < 10000)
        val overlayKey = listOf(
            streamWidth, streamHeight, stripDesign, themeIndex,
            showScorecard,
            state.toString(), cards.toString(),
            scorecardData.toString(), evText, eventSub,
            eventColor, (evProgress * 30).toInt(), resultVisible,
            System.identityHashCode(StripRenderer.blueStripBitmap)
        ).joinToString("|")
        if (overlayKey == lastOverlayKey) return
        lastOverlayKey = overlayKey
        val bmp = StripRenderer.renderOverlay(
            streamWidth, streamHeight, state, theme, cards,
            showScorecard = showScorecard,
            scorecard = scorecardData,
            eventText = evText,
            eventSub = eventSub,
            eventColor = eventColor,
            eventProgress = evProgress
        )
        overlayFilter.setImage(bmp)
        // v6.96 (Askar screenshot: "Streep dubule lag rhi h",
        // sabhi strip me): strip SIRF GL overlay se render hogi —
        // wahi bitmap preview me bhi dikhta hai aur live stream
        // me bhi jata hai, isliye ek hi strip. v6.93 wali Android
        // view strip doosri jagah (28dp upar) render hokar double
        // dikhti thi, woh hata di. v6.98: GL filter girne par
        // hi wapas lagta hai (har 5 sec nahi), blink band.
    }


    // ---------- v9.4 Strip 2 (Askar ki nayi 1920x130 file) ----------
    // Purani strip 2 file/code hata diya, nayi file exact hai.
    // Assets wali criccast-strip-blue.html byte-to-byte waisi
    // hi hai; design, rang, size ya jagah nahi badalti. Neeche
    // sirf asal live score file ke updateStrip() ko milta hai.

    private fun ensureBlueStripWebView() {
        if (blueStripWebView != null) return
        try {
            val wv = WebView(this).apply {
                layoutParams = FrameLayout.LayoutParams(1920, 130)
                setBackgroundColor(Color.TRANSPARENT)
                alpha = 1f
                visibility = View.VISIBLE
                isClickable = false; isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
                // 1920 CSS px = 1920 device px, file ka size exact.
                setInitialScale((100f /
                    resources.displayMetrics.density).toInt()
                    .coerceAtLeast(1))
                settings.textZoom = 100
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        blueStripReady = true
                        blueStripSignature = ""
                        updateBlueStripData(force = true)
                    }
                }
            }
            blueStripWebView = wv
            // UI ke peeche, par attached/visible taaki render na ruke.
            val decor = window.decorView as? android.view.ViewGroup
            decor?.addView(wv, 0)
            wv.measure(
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(130, View.MeasureSpec.EXACTLY))
            wv.layout(0, 0, 1920, 130)
            wv.loadUrl("file:///android_asset/criccast-strip-blue.html")
        } catch (_: Exception) {
            blueStripWebView = null
            blueStripReady = false
        }
    }

    /** Strip 2 me jane wala asal data, nayi file ke fields me;
     *  na mile to khali/"-", sample nahi. */
    private fun updateBlueStripData(force: Boolean = false) {
        val wv = blueStripWebView ?: run {
            ensureBlueStripWebView(); return
        }
        if (!blueStripReady) return
        val started = state.scoreStarted
        // v10.5: score se pehle bhi asal team naam dikhega
        val team = state.teamName.trim().uppercase(Locale.ROOT)
        val teamWords = team.split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        val teamShort = if (team.isBlank()) "" else when {
            teamWords.size > 1 && teamWords.last().all { it.isDigit() } ->
                teamWords.first().take(1) + teamWords.last()
            teamWords.size > 1 ->
                teamWords.take(3).joinToString("") { it.take(1) }
            else -> team.take(2)
        }
        fun batterJson(bat: Batter, striker: Boolean) =
            org.json.JSONObject().apply {
                put("name", if (started && bat.name.isNotBlank())
                    bat.name.trim().uppercase(Locale.ROOT) else "")
                put("runs", if (started && bat.name.isNotBlank() &&
                    bat.runs >= 0) bat.runs.toString() else "-")
                put("balls", if (started && bat.name.isNotBlank() &&
                    bat.balls >= 0) bat.balls.toString() else "-")
                put("striker", striker)
            }
        val data = org.json.JSONObject().apply {
            put("short", teamShort)
            put("name", team)
            put("runs", if (started) state.runs else "")
            put("wickets", if (started) state.wickets else "")
            put("overs", if (started) state.oversText else "")
            put("batters", org.json.JSONArray()
                .put(batterJson(state.striker, true))
                .put(batterJson(state.nonStriker, false)))
            put("bowler", org.json.JSONObject().apply {
                put("name", if (started && state.bowler.name.isNotBlank())
                    state.bowler.name.trim().uppercase(Locale.ROOT) else "-")
                put("figures", if (started) state.bowler.figuresText else "-")
            })
            // File 6 gole banati hai; zyada ball aaye to aakhri 6,
            // gole chhote nahi honge.
            put("thisOver", org.json.JSONArray(
                if (started) state.thisOver.takeLast(6) else emptyList<String>()))
            put("target", if (started && state.isChase) state.target else 0)
            put("ballsLeft", if (started && state.isChase &&
                state.totalOversKnown) state.ballsLeft.toString() else "-")
        }
        val signature = data.toString()
        if (!force && signature == blueStripSignature) return
        blueStripSignature = signature
        // Score na aaya ho to file ke jode hue nishan ("/", "Overs",
        // "()") bhi saaf — strip khali dikhe, sample kabhi nahi.
        val clean = if (started) "" else
            "['runs','overs','r0','b0','r1','b1','bowler','fig','c1','c2']" +
            ".forEach(function(id){document.getElementById(id).textContent='';});"
        try {
            wv.evaluateJavascript("updateStrip($data);$clean") {
                captureBlueStripBitmap {
                    if (liveMode || liveInBackground) refreshOverlay()
                }
            }
        } catch (_: Exception) {}
    }

    private fun captureBlueStripBitmap(done: () -> Unit) {
        val wv = blueStripWebView ?: run { done(); return }
        val seq = ++blueStripCaptureSeq
        try {
            wv.measure(
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(130, View.MeasureSpec.EXACTLY))
            wv.layout(0, 0, 1920, 130)
            wv.postVisualStateCallback(seq, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    try {
                        val bmp = Bitmap.createBitmap(
                            1920, 130, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.TRANSPARENT,
                            android.graphics.PorterDuff.Mode.CLEAR)
                        wv.draw(canvas)
                        StripRenderer.blueStripBitmap = bmp
                    } catch (_: Exception) {}
                    done()
                }
            })
        } catch (_: Exception) { done() }
    }

    /** v6.51: naya match connect/remove ho to purane match ke
     *  event/card nishan saaf — warna naye match ka pehla WICKET
     *  purani key se ruk sakta tha ya purana event phir chal sakta tha. */
    private fun resetScoreEventState() {
        shownEventKeys.clear()
        shownOutCardKeys.clear()
        shownNewBatterKeys.clear()
        prevEventRuns = -1; prevEventWickets = -1; prevEventBalls = -1
        lastScoreSnapshot = ""; lastScoreWickets = -1
        prevBatterFigures = emptyMap(); prevCardWickets = -1
        prevBowlerName = ""; autoCardUntil.clear()
        eventText = ""; eventSub = ""; eventStartAt = 0
        eventAnimating = false
        chExtractSeq = 0; chExtractAppliedSeq = 0
    }

    /**
     * Score-change event detection (CricHeroes poll or manual scoring):
     * WICKET! > CENTURY! > FIFTY! > SIX! > FOUR!. Animated banner is
     * burned into preview + stream via the overlay bitmap (~2.8 s).
     */
    private fun detectScoreEvent() {
        if (!eventDesignOn) return // v5.7: sheet me design add OFF hai
        if (animationMode == 2) return // v5.6: animation OFF chuna hai
        if (prevEventRuns < 0) return
        if (state.matchResult.isNotBlank()) { refreshOverlay(); return } // result ke baad card nahi
        // v6.86: snapshot jump (wickets 1->7) par WICKET card
        // baar-baar aa raha tha — asal ek wicket par hi chalega.
        if (state.wickets - prevEventWickets > 1) return
        if (prevEventBalls >= 0 && state.legalBalls - prevEventBalls > 6) return
        if (state.runs < prevEventRuns) return // innings reset / new match
        val runsDelta = state.runs - prevEventRuns
        val lastBall = state.thisOver.lastOrNull()
        // batter milestone crossing (prev figures still hold old values here)
        var milestone: Pair<String, String>? = null
        for (b in listOf(state.batter1, state.batter2)) {
            val prev = prevBatterFigures[b.name]?.first ?: continue
            if (prev < 100 && b.runs >= 100) milestone = "CENTURY!" to "${b.name} ${b.runs}(${b.balls})"
            else if (prev < 50 && b.runs >= 50 && milestone == null)
                milestone = "FIFTY!" to "${b.name} ${b.runs}(${b.balls})"
        }
        val (text, sub, color) = when {
            prevEventWickets >= 0 && state.wickets > prevEventWickets ->
                Triple("WICKET!", "${state.teamName} ${state.runs}/${state.wickets} (${state.oversText} ov)", Color.rgb(220, 38, 38))
            milestone != null -> Triple(milestone.first, milestone.second, Color.rgb(255, 193, 37))
            lastBall == "6" || (runsDelta == 6 && state.legalBalls == prevEventBalls + 1) ->
                Triple("SIX!", "Chhakka! ${state.teamName} ${state.runs}/${state.wickets}", Color.rgb(22, 163, 74))
            lastBall == "4" || (runsDelta == 4 && state.legalBalls == prevEventBalls + 1) ->
                Triple("FOUR!", "Chauka! ${state.teamName} ${state.runs}/${state.wickets}", Color.rgb(0, 122, 230))
            else -> return
        }
        val eventKey = when (text) {
            "WICKET!" -> "W|${state.teamName}|${state.target}|${state.wickets}"
            "FOUR!", "SIX!" -> "$text|${state.teamName}|${state.target}|${state.legalBalls}"
            else -> "$text|$sub"
        }
        if (!shownEventKeys.add(eventKey)) return // ek baar hi
        eventText = text; eventSub = sub; eventColor = color
        eventStartAt = System.currentTimeMillis()
        if (!eventAnimating) {
            eventAnimating = true
            val step = object : Runnable {
                override fun run() {
                    if (!liveMode && !liveInBackground) {
                        eventAnimating = false; return
                    }
                    refreshOverlay()
                    if (System.currentTimeMillis() - eventStartAt < 2850)
                        stripHandler.postDelayed(this, 66)
                    else { eventText = ""; eventStartAt = 0; eventAnimating = false; refreshOverlay() }
                }
            }
            stripHandler.postDelayed(step, 66)
        }
    }

    // ---------- REPLAY (rolling ~15 s segments, slow-mo playback) ----------
    private fun replayFile(i: Int) = File(cacheDir, "cric_replay_$i.mp4")

    private fun startReplayBuffer() {
        if (!liveMode || replayBufferOn || replayPlaying) return
        if (!::camera.isInitialized || camera.isRecording) return // save-video recording wins
        // v6.52: camera preview pakka chale tabhi replay recording
        // shuru karo — pehle prepareVideo band preview par camera
        // black kar deta tha aur strip bhi gayab ho jati thi.
        if (!glRunning() || !glSurfaceReady ||
            (!camera.isOnPreview && !camera.isStreaming)) {
            replayHandler.postDelayed({ startReplayBuffer() }, 1500)
            schedulePreviewWatchdog()
            return
        }
        try {
            if (!camera.isStreaming) { // preview: encoder must be prepared to record
                camera.prepareAudio(128 * 1024, 44100, true)
                camera.prepareVideo(streamWidth, streamHeight, fps, bitrateKbps * 1024, 0)
            }
            val f = replayFile(replaySegIndex)
            camera.startRecord(f.absolutePath, object : RecordController.Listener {
                override fun onStatusChange(status: RecordController.Status) {}
                override fun onError(exception: Exception?) {
                    runOnUiThread { replayBufferOn = false }
                }
                override fun onNewBitrate(bitrate: Long) {
        // RootEncoder asal bitrate deta hai (bps); chhota aaye to kbps samjho
        actualBitrateKbps = if (bitrate > 100_000) (bitrate / 1024).toInt()
            else bitrate.toInt()
    }
            })
            replayCurrentFile = f
            replayRecordStartAt = System.currentTimeMillis()
            replayBufferOn = true
            // v6.13: recording shuru hote hi camera halat check —
            // GL band mile to rebind, black nahi rahega
            schedulePreviewWatchdog()
            replayHandler.postDelayed({ rotateReplaySegment() }, 10_000) // v4.6: 10s segment, replay last 5s
        } catch (e: Exception) {
            replayBufferOn = false // live/preview continue without replay buffer
        }
    }

    private fun rotateReplaySegment() {
        if (!liveMode || !replayBufferOn || replayPlaying) return
        try { if (camera.isRecording) camera.stopRecord() } catch (_: Exception) {}
        replayPrevFile = replayCurrentFile
        replayPrevStartAt = replayRecordStartAt
        replayPrevEndAt = System.currentTimeMillis()
        replayBufferOn = false
        replaySegIndex = 1 - replaySegIndex
        replayHandler.postDelayed({ startReplayBuffer() }, 400)
    }

    private fun stopReplayBuffer() {
        replayHandler.removeCallbacksAndMessages(null)
        if (replayBufferOn && ::camera.isInitialized && camera.isRecording) {
            try { camera.stopRecord() } catch (_: Exception) {}
        }
        replayBufferOn = false
    }

    // v6.7: BALL = gend save karo (dabane se pehle 3 sec + baad 3 sec)
    private fun markBallForReplay() {
        if (replayPlaying) { toast("Replay playing — tap LIVE"); return }
        if (ballClipSaving) { toast("Saving ball…"); return }
        if (!replayBufferOn) {
            toast("Wait a few seconds")
            startReplayBuffer(); return
        }
        ballMarkCount++
        ballClipReady = false
        pendingBallPressAt = System.currentTimeMillis()
        updateReplayBallButtons()
        toast("● Saving ball…")
        replayHandler.postDelayed({ finalizeBallClip() }, 3_200)
    }

    private fun finalizeBallClip() {
        val pressAt = pendingBallPressAt
        pendingBallPressAt = 0L
        if (pressAt == 0L || !liveMode || replayPlaying) return
        // Current segment band karo taaki file padhi ja sake
        val curFile = replayCurrentFile
        val curStart = replayRecordStartAt
        val prevFile = replayPrevFile
        val prevStart = replayPrevStartAt
        val prevEnd = replayPrevEndAt
        if (replayBufferOn) {
            try { if (camera.isRecording) camera.stopRecord() } catch (_: Exception) {}
            replayBufferOn = false
        }
        replayHandler.removeCallbacksAndMessages(null)
        ballClipSaving = true
        replayHandler.postDelayed({
            Thread {
                val windowStart = pressAt - 3_000
                val windowEnd = pressAt + 3_000
                val out = File(cacheDir, "cric_ball_replay.mp4")
                val sources = mutableListOf<Triple<File, Long, Long>>()
                if (prevFile != null && prevFile.exists() && prevEnd > windowStart)
                    sources.add(Triple(prevFile, prevStart, prevEnd))
                if (curFile != null && curFile.exists())
                    sources.add(Triple(curFile, curStart, windowEnd + 1_000))
                var ok = false
                var offsetMs = 0L
                try { ok = extractBallClip(out, windowStart, windowEnd, sources) }
                catch (_: Exception) { ok = false }
                if (!ok || !out.exists() || out.length() < 10_000) {
                    // Fallback: current segment hi rakho, seek offset se chalega
                    try {
                        if (curFile != null && curFile.exists() && curFile.length() > 10_000) {
                            curFile.copyTo(out, overwrite = true)
                            offsetMs = (windowStart - curStart).coerceAtLeast(0L)
                            ok = true
                        }
                    } catch (_: Exception) { ok = false }
                }
                runOnUiThread {
                    ballClipSaving = false
                    if (ok) {
                        ballClipFile = out
                        ballClipStartOffsetMs = offsetMs
                        ballClipReady = true
                        toast("✓ Ball replay ready")
                    } else {
                        ballClipReady = false
                        toast("Ball not saved — try again")
                    }
                    updateReplayBallButtons()
                    // Naya buffer segment shuru (saved clip alag file me hai)
                    replayPrevFile = curFile
                    replayPrevStartAt = curStart
                    replayPrevEndAt = System.currentTimeMillis()
                    replaySegIndex = 1 - replaySegIndex
                    if (liveMode && !replayPlaying) startReplayBuffer()
                }
            }.start()
        }, 700)
    }

    /** Window [windowStart, windowEnd] ka video (audio replay me band
     *  rehta hai) sources se kaat kar ek mp4 me rakho. Segment badalne
     *  par window do file me banta ho to dono se jud jata hai. */
    private fun extractBallClip(out: File, windowStart: Long, windowEnd: Long,
                                sources: List<Triple<File, Long, Long>>): Boolean {
        if (sources.isEmpty()) return false
        var muxer: MediaMuxer? = null
        var muxTrack = -1
        var baseAbsMs = -1L
        var lastPtsUs = -1L
        var wrote = 0
        try {
            for ((file, segStart, segEnd) in sources) {
                if (segEnd <= windowStart || segStart >= windowEnd) continue
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    var vTrack = -1
                    var format: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val f = extractor.getTrackFormat(i)
                        if ((f.getString(MediaFormat.KEY_MIME) ?: "")
                                .startsWith("video/")) { vTrack = i; format = f; break }
                    }
                    if (vTrack < 0 || format == null) continue
                    extractor.selectTrack(vTrack)
                    if (muxer == null) {
                        if (out.exists()) out.delete()
                        muxer = MediaMuxer(out.absolutePath,
                            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        muxTrack = muxer.addTrack(format)
                        muxer.start()
                    }
                    val seekMs = (maxOf(windowStart, segStart) - segStart)
                        .coerceAtLeast(0L)
                    extractor.seekTo(seekMs * 1000,
                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val buffer = ByteBuffer.allocate(1024 * 1024)
                    val info = MediaCodec.BufferInfo()
                    while (true) {
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleTimeUs < 0) break
                        val absMs = segStart + sampleTimeUs / 1000
                        if (absMs > windowEnd) break
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        if (baseAbsMs < 0) baseAbsMs = absMs
                        val ptsUs = (absMs - baseAbsMs) * 1000
                        if (ptsUs > lastPtsUs) {
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = ptsUs
                            info.flags = extractor.sampleFlags
                            muxer.writeSampleData(muxTrack, buffer, info)
                            lastPtsUs = ptsUs
                            wrote++
                        }
                        if (!extractor.advance()) break
                    }
                } finally {
                    try { extractor.release() } catch (_: Exception) {}
                }
            }
        } finally {
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
        return wrote > 10
    }

    private fun playReplay() {
        if (System.currentTimeMillis() < replayCardUntil) {
            endReplayPlayback(); toast("🔴 LIVE"); return
        }
        if (replayPlaying) { toast("Replay playing…"); return }
        if (pendingBallPressAt != 0L || ballClipSaving) {
            toast("Saving ball — wait 3 sec"); return
        }
        // Buffer band karo: replay stream me jata hai, wahi record na ho
        if (replayBufferOn) {
            try { if (camera.isRecording) camera.stopRecord() } catch (_: Exception) {}
            replayBufferOn = false
            replayHandler.removeCallbacksAndMessages(null)
        }
        // v6.7: BALL se save ki gend pehle — 3 sec pehle + 3 sec baad,
        // normal se thoda slow (0.7x), ekdam slow nahi
        val saved = ballClipFile
        if (ballClipReady && saved != null && saved.exists() &&
            saved.length() > 10_000) {
            showReplayCardThen {
                startReplayPlayback(saved, ballClipStartOffsetMs, 6_000)
            }
            return
        }
        val currentDur = System.currentTimeMillis() - replayRecordStartAt
        val file = when {
            currentDur >= 4_000 && replayCurrentFile?.exists() == true -> replayCurrentFile
            replayPrevFile?.exists() == true -> replayPrevFile
            replayCurrentFile?.exists() == true -> replayCurrentFile
            else -> null
        }
        if (file == null || file.length() < 10_000) {
            toast("No replay yet — tap BALL first")
            startReplayBuffer(); return
        }
        // file finalize + pehle REPLAY card, fir video
        replayHandler.postDelayed({
            showReplayCardThen {
                startReplayPlayback(file, -5_000, 5_000)
            }
        }, 700)
    }

    /** v6.53: pehle REPLAY blast card (strip matching) ~1.4s,
     *  fir replay video. Beech me LIVE dabaye to card/video rukega. */
    private fun showReplayCardThen(start: () -> Unit) {
        val gen = ++replayGen
        replayCardStartAt = System.currentTimeMillis()
        replayCardUntil = replayCardStartAt + 1400
        refreshOverlay()
        // card animation ke liye har 90ms overlay refresh
        var ticks = 0
        val tick = object : Runnable {
            override fun run() {
                if (gen != replayGen) return
                if (System.currentTimeMillis() < replayCardUntil &&
                    ticks++ < 20) {
                    refreshOverlay()
                    replayHandler.postDelayed(this, 90)
                }
            }
        }
        replayHandler.postDelayed(tick, 90)
        replayHandler.postDelayed({
            if (gen != replayGen) return@postDelayed
            replayCardUntil = 0
            refreshOverlay()
            start()
        }, 1450)
    }

    /** startOffsetMs >= 0: file me wahan se chalao; < 0: aakhir se
     *  utne ms pehle se. Speed 0.7x — thoda slow, ekdam slow nahi. */
    private fun startReplayPlayback(file: File, startOffsetMs: Long,
                                    contentMs: Long) {
        try {
            val filter = SurfaceFilterRender { surface ->
                runOnUiThread {
                    try {
                        val mp = MediaPlayer()
                        mp.setDataSource(file.absolutePath)
                        mp.setSurface(android.view.Surface(surface))
                        mp.setVolume(0f, 0f) // mic audio continues; no feedback
                        mp.setOnPreparedListener {
                            try {
                                val dur = it.duration.toLong()
                                val seek = if (startOffsetMs >= 0)
                                    startOffsetMs.coerceAtMost(maxOf(0L, dur - 500))
                                else maxOf(0L, dur + startOffsetMs)
                                if (seek > 0) it.seekTo(seek.toInt())
                                it.playbackParams =
                                    it.playbackParams.setSpeed(0.7f)
                            } catch (_: Exception) {}
                            it.start()
                        }
                        mp.setOnCompletionListener { endReplayPlayback() }
                        mp.setOnErrorListener { _, _, _ -> endReplayPlayback(); true }
                        mp.prepareAsync()
                        replayPlayer = mp
                    } catch (e: Exception) { endReplayPlayback() }
                }
            }
            filter.setScale(100f, 100f)
            replayFilter = filter
            camera.glInterface.addFilter(filter)
            replayPlaying = true
            updateReplayBallButtons() // wahi REPLAY button ab laal LIVE
            refreshOverlay()
            // 0.7x par content khatm hote hi wapas live camera
            val timeout = (contentMs / 0.7).toLong() + 900
            replayHandler.postDelayed({ if (replayPlaying) endReplayPlayback() }, timeout)
        } catch (e: Exception) {
            toast("Replay failed: ${e.message}")
            replayPlaying = false
            startReplayBuffer()
        }
    }

    private fun endReplayPlayback() {
        replayGen++
        replayCardUntil = 0
        if (!replayPlaying && replayPlayer == null) {
            refreshOverlay(); return
        }
        replayPlaying = false
        updateReplayBallButtons() // LIVE wapas REPLAY
        try { replayPlayer?.stop() } catch (_: Exception) {}
        try { replayPlayer?.release() } catch (_: Exception) {}
        replayPlayer = null
        try { replayFilter?.let { camera.glInterface.removeFilter(it) } } catch (_: Exception) {}
        replayFilter = null
        replaySegIndex = 1 - replaySegIndex
        if (liveMode) { refreshOverlay(); startReplayBuffer() }
    }

    /**
     * Auto-show player cards briefly (4 s) when the live data changes:
     * a new batter appears, a wicket falls (OUT card), or the bowler
     * changes. Manual toggles in the TICKER panel keep a card on.
     */
    private fun detectCardEvents() {
        val now = System.currentTimeMillis()
        val figures = listOf(state.batter1, state.batter2)
            .filter { it.name.isNotBlank() }
            .associate { it.name to (it.runs to it.balls) }
        if (animationMode == 0 && prevBatterFigures.isNotEmpty()) {
            val appeared = figures.keys - prevBatterFigures.keys
            val disappeared = prevBatterFigures.keys - figures.keys
            val freshAppeared = appeared.filter {
                shownNewBatterKeys.add("${state.teamName}|${state.target}|$it")
            }
            if (freshAppeared.isNotEmpty()) {
                lastNewBatterName = freshAppeared.first()
                autoCardUntil["batsman"] = now + 4_000
                stripHandler.postDelayed({ if (liveMode) refreshOverlay() }, 4_200)
            }
            val wicketRose = prevCardWickets >= 0 && state.wickets > prevCardWickets
            val outNameKey = disappeared.firstOrNull()
            val outKey = if (outNameKey != null)
                "${state.teamName}|${state.target}|$outNameKey"
            else "${state.teamName}|${state.target}|W${state.wickets}"
            if ((disappeared.isNotEmpty() || wicketRose) &&
                shownOutCardKeys.add(outKey)) {
                val outName = disappeared.firstOrNull()
                if (outName != null) {
                    // Fill OUT card from the last known figures of that batter;
                    // manual dismissal/4s/6s stay as entered. Nothing invented.
                    val fig = prevBatterFigures[outName]
                    outBatter.name = outName
                    if (fig != null) {
                        outBatter.runs = fig.first.toString()
                        outBatter.balls = fig.second.toString()
                        outBatter.strikeRate = ""
                    }
                }
                if (outName != null) {
                    trackedFall += FallWicket(outName,
                        "${state.runs}/${state.wickets}", state.oversText)
                }
                autoCardUntil["out"] = now + 4_000
                stripHandler.postDelayed({ if (liveMode) refreshOverlay() }, 4_200)
            }
        }
        prevBatterFigures = figures
        prevCardWickets = state.wickets
        val bowlerName = state.bowler.name
        if (animationMode == 0 && prevBowlerName.isNotBlank() && bowlerName.isNotBlank() &&
            bowlerName != prevBowlerName
        ) {
            // v6.56 (Askar): ek time ek hi card — pehle bowling
            // kar chuka ho to Bowler Return, warna This Match
            // Bowler. Dono ek saath overlap nahi honge.
            if (bowlerName.lowercase() in seenBowlers)
                autoCardUntil["return"] = now + 4_000
            else autoCardUntil["bowler"] = now + 4_000
            stripHandler.postDelayed({ if (liveMode) refreshOverlay() }, 4_200)
        }
        if (bowlerName.isNotBlank()) {
            seenBowlers.add(bowlerName.lowercase())
            prevBowlerName = bowlerName
        }
    }

    /**
     * Scorecard data: manual lists (typed in Player Card Data) win;
     * otherwise built honestly from the live score — current batters,
     * last out batter, current bowler, tracked fall of wickets.
     * Unknown 4s/6s/maidens stay blank ("-"), never invented.
     */
    private fun buildScorecard(): ScorecardData {
        // v6.30: manual list > CricHeroes full list > live pair.
        // Full list me current pair ke taaza runs/balls strip wale
        // score se milaye jate hain (list thodi peeche ho sakti hai).
        val batters = manualScorecard.batters.ifEmpty {
            if (liveScorecardBatters.isNotEmpty()) {
                liveScorecardBatters.map { r ->
                    val cur = listOf(state.batter1, state.batter2)
                        .firstOrNull { it.name.equals(r.name, true) }
                    if (cur != null) ScorecardBatter(r.name,
                        r.status.ifBlank { "not out" },
                        if (cur.runs >= 0) cur.runs.toString() else r.runs,
                        if (cur.balls >= 0) cur.balls.toString() else r.balls,
                        r.fours, r.sixes)
                    else r
                }
            } else {
                val rows = mutableListOf<ScorecardBatter>()
                if (outBatter.name.isNotBlank()) rows += ScorecardBatter(
                    outBatter.name, outBatter.dismissal.ifBlank { "Out" },
                    outBatter.runs, outBatter.balls, outBatter.fours, outBatter.sixes)
                // v7.4: naam na aaya ho to khali row — fake
                // "Not out 0 0" kabhi nahi (Askar screenshot).
                if (state.striker.name.isNotBlank()) rows += ScorecardBatter(
                    state.striker.name, "Not out",
                    if (state.striker.runs >= 0)
                        state.striker.runs.toString() else "",
                    if (state.striker.balls >= 0)
                        state.striker.balls.toString() else "")
                if (state.nonStriker.name.isNotBlank() &&
                    state.nonStriker.name != state.striker.name)
                    rows += ScorecardBatter(state.nonStriker.name, "Not out",
                        if (state.nonStriker.runs >= 0)
                            state.nonStriker.runs.toString() else "",
                        if (state.nonStriker.balls >= 0)
                            state.nonStriker.balls.toString() else "")
                rows
            }
        }
        val bowlers = manualScorecard.bowlers.ifEmpty {
            if (liveScorecardBowlers.isNotEmpty()) {
                // Current bowler list me na ho (abhi bowling shuru
                // ki, figures page par nahi) to aakhir me jodo.
                if (state.bowler.name.isNotBlank() &&
                    liveScorecardBowlers.none {
                        it.name.equals(state.bowler.name, true) })
                    liveScorecardBowlers + ScorecardBowler(
                        state.bowler.name, state.bowler.oversText,
                        bowlerMaidens,
                        if (state.bowler.runs >= 0)
                            state.bowler.runs.toString() else "",
                        if (state.bowler.wickets >= 0)
                            state.bowler.wickets.toString() else "")
                else liveScorecardBowlers
            }
            else listOf(ScorecardBowler(state.bowler.name, state.bowler.oversText,
                bowlerMaidens,
                if (state.bowler.runs >= 0) state.bowler.runs.toString() else "",
                if (state.bowler.wickets >= 0) state.bowler.wickets.toString() else ""))
        }
        // Full list ke saath fall-of-wickets row nahi (approved
        // design jaisa saaf card); manual list me jaisa likha ho.
        val fall = manualScorecard.fallOfWickets.ifEmpty {
            if (liveScorecardBatters.isNotEmpty()) emptyList()
            else trackedFall.toList()
        }
        return ScorecardData(batters.filter { it.name.isNotBlank() },
            bowlers.filter { it.name.isNotBlank() }, fall,
            manualScorecard.extrasDetail, liveYetToBat)
    }

    private fun parseScorecardText(batText: String, bowlText: String, fallText: String) {
        fun lines(t: String) = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .map { line -> line.split(",").map { it.trim() } }
        manualScorecard.batters = lines(batText).map { f ->
            ScorecardBatter(f.getOrElse(0) { "" }, f.getOrElse(1) { "" },
                f.getOrElse(2) { "" }, f.getOrElse(3) { "" },
                f.getOrElse(4) { "" }, f.getOrElse(5) { "" })
        }
        manualScorecard.bowlers = lines(bowlText).map { f ->
            ScorecardBowler(f.getOrElse(0) { "" }, f.getOrElse(1) { "" },
                f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, f.getOrElse(4) { "" })
        }
        manualScorecard.fallOfWickets = lines(fallText).map { f ->
            FallWicket(f.getOrElse(0) { "" }, f.getOrElse(1) { "" }, f.getOrElse(2) { "" })
        }
    }

    private fun cardVisible(key: String, manual: Boolean): Boolean =
        manual || System.currentTimeMillis() < (autoCardUntil[key] ?: 0L)

    /** v6.56: strip figures "-" hon to scorecard list ki asal
     *  row se bowler figures bharo — card par bhi asal aaye. */
    private fun bowlerWithFigures(): Bowler {
        val bw = state.bowler.copy()
        if (bw.name.isNotBlank() && (bw.runs < 0 || bw.wickets < 0 ||
                bw.balls < 0)) {
            liveScorecardBowlers.firstOrNull {
                it.name.equals(bw.name, true)
            }?.let { row ->
                if (bw.runs < 0) bw.runs = row.runs.toIntOrNull() ?: -1
                if (bw.wickets < 0)
                    bw.wickets = row.wickets.toIntOrNull() ?: -1
                if (bw.balls < 0 && row.overs.isNotBlank()) {
                    val parts = row.overs.split('.')
                    val ov = parts[0].toIntOrNull()
                    if (ov != null) bw.balls =
                        ov * 6 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
                }
            }
        }
        return bw
    }

    /** Cards currently on screen; blank stats render as "-" (never faked). */
    private fun buildPlayerCards(): List<PlayerCard> {
        val cards = mutableListOf<PlayerCard>()
        if (cardVisible("batsman", showNewBatsmanCard)) {
            // v4.3 Blue card: live figures of the new batter (4s unknown = "-")
            val name = lastNewBatterName.ifBlank { state.striker.name }
            val bat = listOf(state.batter1, state.batter2)
                .firstOrNull { it.name == name } ?: state.striker
            val sr = if (bat.balls > 0 && bat.runs >= 0)
                String.format(Locale.US, "%.2f", bat.runs * 100.0 / bat.balls) else ""
            val row = buildScorecard().batters.firstOrNull { it.name == name }
            val fours = row?.fours?.toIntOrNull()
            val sixes = row?.sixes?.toIntOrNull()
            cards += PlayerCard(
                side = 0,
                title = name,
                badge = "This Match", subBadge = state.teamName,
                labels = listOf("Balls", "Fours", "Sixes", "Strike Rate",
                    "Dismissal", "Boundaries", "Boundary Runs"),
                values = listOf(
                    if (bat.balls >= 0) bat.balls.toString() else "",
                    row?.fours ?: "",
                    row?.sixes ?: "", sr, "Not Out",
                    if (fours != null && sixes != null)
                        (fours + sixes).toString() else "",
                    if (fours != null && sixes != null)
                        (fours * 4 + sixes * 6).toString() else ""),
                team = state.teamName,
                bigValue = if (bat.runs >= 0) "${bat.runs}*" else "-",
                bigLabel = "Runs"
            )
        }
        if (cardVisible("out", showOutCard)) {
            val r = outBatter.runs.toIntOrNull()
            val b = outBatter.balls.toIntOrNull()
            val sr = outBatter.strikeRate.ifBlank {
                if (r != null && b != null && b > 0)
                    String.format(Locale.US, "%.2f", r * 100.0 / b) else ""
            }
            cards += PlayerCard(
                side = 0,
                title = outBatter.name.ifBlank { "BATTER" },
                badge = "Wicket", subBadge = state.teamName,
                labels = listOf("Balls", "Fours", "Sixes", "Strike Rate",
                    "Dismissal"),
                values = listOf(outBatter.balls, outBatter.fours,
                    outBatter.sixes, sr, outBatter.dismissal),
                team = state.teamName,
                bigValue = outBatter.runs, bigLabel = "Runs"
            )
        }
        if (cardVisible("bowler", showBowlerCard)) {
            // v4.3: NEW BOWLER auto card back (Askar asked for it), live
            // match figures as the details line — nothing invented.
            val bw = bowlerWithFigures()
            val econ = if (bw.balls > 0 && bw.runs >= 0)
                String.format(Locale.US, "%.2f", bw.runs * 6.0 / bw.balls) else ""
            cards += PlayerCard(
                side = 1,
                title = bw.name,
                badge = "This Match • Bowler", subBadge = state.opponentName,
                // v6.42 professional bowler card — asli figures hi,
                // dots na mile to "-"
                labels = listOf("Overs", "Maidens", "Runs", "Wickets",
                    "Economy", "Dots", "This Over"),
                values = listOf(bw.oversText, bowlerMaidens,
                    if (bw.runs >= 0) bw.runs.toString() else "",
                    if (bw.wickets >= 0) bw.wickets.toString() else "",
                    econ, "",
                    state.thisOver.takeLast(6).joinToString(" ")),
                team = state.opponentName,
                bigValue = bw.figuresDashText,
                bigLabel = "Figures"
            )
        }
        if (cardVisible("return", showBowlerReturnCard)) {
            val bw = bowlerWithFigures()
            val econ = if (bw.balls > 0 && bw.runs >= 0)
                String.format(Locale.US, "%.2f", bw.runs * 6.0 / bw.balls) else ""
            cards += PlayerCard(
                side = 1,
                title = bw.name,
                badge = "Bowler Return", subBadge = state.opponentName,
                labels = listOf("Overs", "Maidens", "Runs", "Wickets",
                    "Economy"),
                values = listOf(bw.oversText, bowlerMaidens,
                    if (bw.runs >= 0) bw.runs.toString() else "",
                    if (bw.wickets >= 0) bw.wickets.toString() else "", econ),
                team = state.opponentName,
                bigValue = bw.figuresDashText,
                bigLabel = "Figures"
            )
        }
        // v6.56: ek time ek hi card saaf dikhega.
        return cards.takeLast(1)
    }

    /** Home live score card (v7.7 file) — asal data hi, fake nahi. */
    private fun updateScoreboardCard() {
        val title = chScoreTitle ?: return
        val match = chMatch
        val connected = chConnected && match != null
        homeLiveBadge = null
        homeMatchBtn?.apply {
            text = if (connected) "Remove" else "Connect"
            setTextColor(if (connected) Color.rgb(255, 115, 137)
                else Color.rgb(6, 21, 44))
            background = GradientDrawable().apply {
                setColor(if (connected) Color.TRANSPARENT
                    else Color.rgb(255, 198, 26))
                cornerRadius = dp(12).toFloat()
                if (connected) setStroke(dp(1), Color.rgb(255, 115, 137))
            }
        }
        fun cleanDashes() {
            homeScoreBlock?.visibility = View.VISIBLE
            homeScoreTeam?.text = "\u2014"
            homeScoreBig?.text = "\u2014"
            homeScoreOvers?.text = "\u2014 overs\nCRR \u2014"
            homeBatter1?.text = "\u2014"; homeBatter1Fig?.text = "\u2014"
            homeBatter2?.text = "\u2014"; homeBatter2Fig?.text = "\u2014"
            homeBowler?.text = "Bowler: \u2014"; homeBowlerFig?.text = "\u2014"
        }
        if (!connected) {
            title.text = "Match not connected"
            cleanDashes()
            chScoreLine?.visibility = View.GONE
            if (::chStatus.isInitialized) {
                chStatus.visibility = View.VISIBLE
                chStatus.text = "Paste a link and tap Connect"
            }
            return
        }
        val teams = listOf(match!!.teamA, match.teamB)
            .filter { it.isNotBlank() }.joinToString(" vs ")
        title.text = teams.ifBlank { "CricHeroes Match" }
        if (lastChScoreAt <= 0 || !state.scoreStarted) {
            cleanDashes()
            return
        }
        homeScoreBlock?.visibility = View.VISIBLE
        homeScoreTeam?.text = state.teamName.uppercase(Locale.US)
        homeScoreBig?.text = "${state.runs}/${state.wickets}"
        val crr = if (state.legalBalls > 0) state.crr else 0.0
        homeScoreOvers?.text = "${state.oversText} overs\nCRR " +
            String.format(Locale.US, "%.2f", crr) +
            if (state.isChase) "\nNeed ${state.runsNeeded} off ${state.ballsLeft}" else ""
        fun batterRow(name: TextView?, fig: TextView?, b: Batter, star: Boolean) {
            val ok = b.name.isNotBlank() && b.name != "BATTER 1" && b.name != "BATTER 2"
            name?.text = if (ok) (if (star) "\u2605 " else "") + b.name else "\u2014"
            fig?.text = if (ok && b.runs >= 0 && b.balls >= 0)
                "${b.runs} (${b.balls})" else "\u2014"
        }
        batterRow(homeBatter1, homeBatter1Fig, state.striker, true)
        batterRow(homeBatter2, homeBatter2Fig, state.nonStriker, false)
        val bwOk = state.bowler.name.isNotBlank() && state.bowler.name != "BOWLER"
        homeBowler?.text = if (bwOk) "Bowler: ${state.bowler.name}" else "Bowler: \u2014"
        homeBowlerFig?.text = if (bwOk) state.bowler.figuresText else "\u2014"
    }

    private fun updateSummary() = updateScoreboardCard()

    // v9.6 (Askar): system grey toast hata diya — har notification
    // (match connect, strip select, warning, error, live) ek hi
    // professional broadcast design me aati hai: navy gradient card,
    // sunehri kinari, gol icon, bold title + chhoti line, neeche
    // samay wali patli line. Upar beech me aati hai, strip/buttons
    // nahi dhakti, stream me nahi jati, khud hat jati hai.
    private var appNoticeView: View? = null
    // v10.0 (Askar): Strip Design page khula ho to notification
    // page ke peeche chhup jati thi — strip chunne ki khabar hi
    // nahi milti thi. Ab notice sabse upar wale page (dialog)
    // par lagti hai, page band ho to wapas app par.
    private val appNoticeHosts = mutableListOf<FrameLayout>()
    private fun registerNoticeHost(dialog: AlertDialog) {
        val host = dialog.window?.decorView as? FrameLayout ?: return
        if (!appNoticeHosts.contains(host)) appNoticeHosts.add(host)
        dialog.setOnDismissListener { appNoticeHosts.remove(host) }
    }
    private val appNoticeHandler = Handler(Looper.getMainLooper())
    private fun toast(msg: String) {
        runOnUiThread {
            try {
                val decor = appNoticeHosts.lastOrNull { it.isAttachedToWindow }
                    ?: window.decorView as? FrameLayout
                    ?: return@runOnUiThread
                appNoticeHandler.removeCallbacksAndMessages(null)
                appNoticeView?.let { (it.parent as? FrameLayout)?.removeView(it) }
                val clean = msg.trim()
                    .removePrefix("\u2713").removePrefix("\uD83D\uDD34")
                    .removePrefix("\u274C").removePrefix("\u23F3")
                    .removePrefix("\u25CF").trim()
                val low = clean.lowercase(Locale.US)
                // 0 success, 1 info, 2 warning, 3 error, 4 live
                val kind = when {
                    low == "live" || low.startsWith("creating") &&
                        low.contains("live") -> 4
                    listOf("failed", "could not", "error", "not saved",
                        "not supported").any { low.contains(it) } -> 3
                    low.contains("latest") -> 0
                    listOf("first", "needed", "wait", "no ", "not ",
                        "already", "tap live", "check").any {
                        low.contains(it) } -> 2
                    listOf("connected", "selected", "ready", "ended",
                        "pasted", "latest", " on", "removed", "logged out",
                        "saved", "install", "filter", "zoom", "flip",
                        "wicket").any { low.contains(it) } -> 0
                    else -> 1
                }
                val accent = when (kind) {
                    3 -> Color.rgb(255, 82, 82)
                    4 -> Color.rgb(255, 45, 85)
                    2 -> Color.rgb(255, 176, 32)
                    1 -> Color.rgb(64, 196, 255)
                    else -> yellow
                }
                val iconText = when (kind) {
                    0 -> "\u2713"; 2 -> "!"; 3 -> "\u00D7"; 4 -> "\u25CF"
                    else -> "i"
                }
                val parts = clean.split(" \u00B7 ", limit = 2)
                val titleText = parts[0].ifBlank { "CRIC CAST" }
                val subText = when {
                    parts.size > 1 -> parts[1]
                    low.contains("match connected") ->
                        "Score will update automatically"
                    low.contains("connected") -> "Connected successfully"
                    kind == 4 && low == "live" -> "You are live now"
                    kind == 4 -> "Please wait\u2026"
                    kind == 3 -> "Please try again"
                    kind == 2 -> "Check and try again"
                    kind == 0 -> "Done"
                    else -> "CRIC CAST"
                }
                val icon = TextView(this).apply {
                    text = iconText; textSize = if (kind == 4) 12f else 14f
                    typeface = fontBold; gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTextColor(if (kind == 0 || kind == 2)
                        Color.rgb(4, 24, 48) else Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(accent)
                        setStroke(dp(2), Color.argb(90, 255, 255, 255))
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                }
                // v10.2 (Askar): sab notification match-connect
                // wali ek hi size/design — chaudi text ke hisaab
                // se nahi badlegi, har card utna hi bada dikhega.
                val cardW = if (decor.width > 0)
                    minOf(dp(252), decor.width - dp(32))
                        .coerceAtLeast(dp(200))
                    else dp(252)
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        (cardW - dp(61)).coerceAtLeast(dp(120)),
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = dp(9) }
                    addView(TextView(this@MainActivity).apply {
                        text = titleText; textSize = 13.5f
                        typeface = fontBold; setTextColor(Color.WHITE)
                        letterSpacing = 0.01f; maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        includeFontPadding = false
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = subText; textSize = 11f
                        typeface = fontRegular
                        setTextColor(Color.rgb(178, 198, 222))
                        maxLines = 1; includeFontPadding = false
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(2) }
                    })
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(8), dp(14), dp(10))
                    addView(icon); addView(texts)
                }
                val bar = View(this).apply {
                    background = GradientDrawable().apply {
                        setColor(accent); cornerRadius = dp(2).toFloat()
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        dp(80), dp(2), Gravity.BOTTOM
                    ).apply {
                        leftMargin = dp(12); rightMargin = dp(12)
                        bottomMargin = dp(4)
                    }
                }
                val card = FrameLayout(this).apply {
                    isClickable = false; isFocusable = false
                    background = GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(Color.argb(250, 13, 48, 88),
                            Color.argb(250, 4, 24, 48))
                    ).apply {
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), Color.argb(190, 255, 198, 25))
                    }
                    elevation = dp(14).toFloat()
                    minimumHeight = dp(54)
                    addView(row); addView(bar)
                    layoutParams = FrameLayout.LayoutParams(
                        cardW,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    ).apply {
                        topMargin = dp(10); leftMargin = dp(16)
                        rightMargin = dp(16)
                    }
                    alpha = 0f; translationY = -dp(16).toFloat()
                    scaleX = 0.96f; scaleY = 0.96f
                }
                decor.addView(card)
                appNoticeView = card
                card.announceForAccessibility(titleText)
                val holdMs = if (kind >= 2) 3000L else 2200L
                card.post {
                    // Bar card ki asal chaudi jitni hi rahe
                    (bar.layoutParams as FrameLayout.LayoutParams).width =
                        (card.width - dp(24)).coerceAtLeast(dp(40))
                    bar.requestLayout()
                    bar.pivotX = 0f
                    bar.animate().scaleX(0f).setDuration(holdMs).start()
                }
                card.animate().alpha(1f).translationY(0f)
                    .scaleX(1f).scaleY(1f).setDuration(240).start()
                appNoticeHandler.postDelayed({
                    card.animate().alpha(0f).translationY(-dp(10).toFloat())
                        .setDuration(200)
                        .withEndAction {
                            try {
                                (card.parent as? FrameLayout)
                                    ?.removeView(card)
                            }
                            catch (_: Exception) {}
                            if (appNoticeView === card) appNoticeView = null
                        }.start()
                }, holdMs)
            } catch (_: Exception) {}
        }
    }

    // ---------- UI construction ----------
    // Home screen (portrait, NO camera) -> GO LIVE opens live screen (landscape).
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(panel); cornerRadius = dp(20).toFloat()
            setStroke(dp(1), Color.argb(40, 255, 255, 255))
        }
        setPadding(dp(20), dp(18), dp(20), dp(20))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(18) }
    }



    /** Hidden-but-real-sized WebView: tiny/alpha views get throttled and
     *  challenge pages never finish. Full size, moved off-screen. */
    private fun ensureChWebView(): WebView {
        chWebView?.let { return it }
        val wv = WebView(this).apply {
            // v3.8 VISIBLE-ATTACHED trick: full-screen, alpha 1, on-screen,
            // inserted BEHIND the opaque home/live UI (index 0). The old
            // off-screen translationX=-10000 + alpha=0.01 view was treated
            // as invisible: JS timers/rendering throttled and Cloudflare's
            // challenge never completed, so score stayed "Waiting…".
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            alpha = 1f
            visibility = View.VISIBLE
            isClickable = false; isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            @Suppress("DEPRECATION") settings.databaseEnabled = true
            // v3.8: real WebView UA — spoofing an old Chrome UA while the
            // engine reports otherwise is a Cloudflare bot signal.
            settings.mixedContentMode =
                android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT // v4.6: CF clearance/cache bane rahe
            android.webkit.CookieManager.getInstance().setAcceptCookie(true)
            android.webkit.CookieManager.getInstance()
                .setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?,
                    favicon: android.graphics.Bitmap?) {
                    if (chConnected) chDebug = "page load: ${url?.substringBefore('?')?.takeLast(48)}"
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (chConnected) {
                        chPageLoadedAt = System.currentTimeMillis()
                        chDebug = "page ready"
                        // v4.0: score renders after nav; extract while
                        // JS renders (0.3s..8s), polling continues after.
                        listOf(300L, 1200L, 3000L, 5000L, 8000L).forEach { d ->
                            chHandler.postDelayed({ extractChScore() }, d)
                        }
                    }
                }
                override fun onReceivedHttpError(view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?) {
                    if (request?.isForMainFrame == true && chConnected) {
                        chDebug = "page HTTP ${errorResponse?.statusCode} " +
                            "${request.url?.path?.takeLast(40)}"
                    }
                }
                override fun onReceivedError(
                    view: WebView?, request: android.webkit.WebResourceRequest?,
                    error: android.webkit.WebResourceError?
                ) {
                    if (request?.isForMainFrame == true && chConnected) {
                        chDebug = "page error ${error?.errorCode} ${error?.description}"
                        chFailStreak++
                        updateChStatusLine()
                        chRetryBtn?.visibility = View.VISIBLE
                    }
                }
            }
        }
        chWebView = wv
        attachChWebView(wv)
        return wv
    }

    /** v3.7 FIX: WebView MUST be attached to the window or its JS/rendering
     *  is throttled and the score page never loads (teams resolved from the
     *  link slug, but score stayed "Waiting for score…"). Attach off-screen
     *  to the decor view so it survives home/live UI rebuilds. */
    private fun attachChWebView(wv: WebView) {
        try {
            if (chVerifyOverlay != null && wv.parent != null) {
                wv.visibility = View.VISIBLE; wv.alpha = 1f
                wv.onResume(); wv.resumeTimers(); return
            }
            if (wv.parent == null) {
                val decor = window.decorView as? android.view.ViewGroup
                decor?.addView(wv, 0)
            }
            wv.visibility = View.VISIBLE; wv.alpha = 1f
            wv.translationX = 0f; wv.translationY = 0f
            wv.onResume(); wv.resumeTimers()
        } catch (_: Exception) {}
    }


    /** v10.8: Cloudflare tick box saamne — Askar tick karega,
     *  score aate hi page apne aap peeche. Close dabaye to
     *  2 minute dobara saamne nahi aayega (baar-baar nahi). */
    private fun showChVerifyPage() {
        if (!chConnected || lastChScoreAt > 0) return
        if (chVerifyOverlay != null) return
        val now = System.currentTimeMillis()
        if (now - chVerifyDismissedAt < 120_000) return
        try {
            val wv = ensureChWebView()
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            val root = FrameLayout(this).apply {
                setBackgroundColor(Color.rgb(7,13,29))
                isClickable = true; isFocusable = true
            }
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.rgb(7,13,29))
                setPadding(dp(16), dp(10), dp(12), dp(10))
            }
            header.addView(TextView(this).apply {
                text = "Tap the box to verify — score will update"
                setTextColor(Color.WHITE); textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(Button(this).apply {
                text = "Close"; isAllCaps = false
                setOnClickListener { hideChVerifyPage(dismissed = true) }
            })
            root.addView(header, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(64)))
            wv.isClickable = true; wv.isFocusable = true
            wv.isFocusableInTouchMode = true
            root.addView(wv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT).apply { topMargin = dp(64) })
            (window.decorView as? android.view.ViewGroup)?.addView(root,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT))
            chVerifyOverlay = root; chVerifyShownAt = now
            wv.onResume(); wv.resumeTimers(); wv.requestFocus()
        } catch (_: Throwable) {}
    }

    private fun hideChVerifyPage(dismissed: Boolean = false) {
        val root = chVerifyOverlay ?: return
        chVerifyOverlay = null
        if (dismissed) chVerifyDismissedAt = System.currentTimeMillis()
        try {
            val wv = chWebView
            if (wv != null) {
                (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                wv.isClickable = false; wv.isFocusable = false
                attachChWebView(wv)
            }
            (root.parent as? android.view.ViewGroup)?.removeView(root)
        } catch (_: Throwable) {}
    }

    private fun buildHomeUi() {
        highlightsOpen = false
        profileOpen = false
        // v8.6: Askar nayi home file ke hisab se native home.
        // Home par match link nahi — sirf YouTube/Facebook/
        // Go Live/Resume. v8.3 Kotlin home file Design1
        // (Compose file; app Views hai isliye design exact Views me).
        // Pehle v8.0:
        // logo file exact — logo 96, Stream to YouTube/Facebook
        // alag box, peeli kinari photo, Resume, neeche menu.
        // File me match/GO LIVE nahi the; purane kaam bachane
        // ke liye match card + GO LIVE photo ke neeche scroll me.
        // PASTE/X/Connect/Remove, on-off menu, update barkarar.
        applyImmersive(false)
        window.statusBarColor = Color.rgb(8, 20, 44)
        window.navigationBarColor = Color.rgb(8, 20, 44)
        val bg = Color.rgb(8, 20, 44) // #08142C nayi home file
        val cardBg = Color.rgb(16, 32, 63) // #10203F file
        val insetBg = Color.rgb(26, 48, 96) // #1A3060 file
        val border = Color.rgb(58, 85, 133) // #3A5585 file
        val mutedBlue = Color.rgb(175, 192, 224) // #AFC0E0 nayi home file
        val fileYellow = Color.rgb(255, 200, 20) // #FFC814 nayi home file
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // v7.9: poora solid navy — peeche chhupi CricHeroes
            // WebView khali jagah/logo ke peeche se na dikhe.
            setBackgroundColor(bg)
            setPadding(dp(20), dp(40), dp(20), dp(20))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT)
        }
        // File main overflow-y:auto — match/GO LIVE ke liye scroll,
        // neeche menu fixed, uske upar content rukta hai.
        root.addView(ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            setPadding(0, 0, 0, dp(116))
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            addView(content)
        })
        chWebView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            root.addView(wv, 0)
            attachChWebView(wv)
        }
        setContentView(root)

        fun rounded(fill: Int, stroke: Int? = null, radius: Int = 12,
                    strokeDp: Float = 1f) =
            GradientDrawable().apply {
                setColor(fill); cornerRadius = dp(radius).toFloat()
                if (stroke != null)
                    setStroke((strokeDp * resources.displayMetrics.density)
                        .toInt().coerceAtLeast(1), stroke)
            }
        fun fileButton(text: String, fill: Int, fg: Int,
                       stroke: Int? = null, size: Float = 14f) =
            Button(this).apply {
                this.text = text; setTextColor(fg); textSize = size
                typeface = fontBold; isAllCaps = false
                includeFontPadding = false
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                background = rounded(fill, stroke, 12)
                setPadding(dp(12), 0, dp(12), 0); maxLines = 1
            }

        // ----- Logo (Askar ki logo file, height 96 file) -----
        val channelName = prefs().getString("yt_channel", "") ?: ""
        content.addView(ImageView(this).apply {
            setImageResource(R.drawable.criccast_logo_hd)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            contentDescription = "CricCast Live Studio"
            layoutParams = LinearLayout.LayoutParams(dp(260),
                LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(20)
            }
        })
        // File: logo ke neeche peeli gradient line
        content.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, fileYellow, Color.TRANSPARENT))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(2)
            ).apply { bottomMargin = dp(16) }
        })
        resumeLiveButtonRef = null
        // v8.4 order: Stream to, Go Live, Resume.
        val streamHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        content.addView(streamHolder)
        val resumeHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        // v8.4: Askar — home par match link/score card nahi.
        // Sirf logo, YouTube, Facebook, Go Live, Resume.
        // Match link Studio Panel/Quick me rahega.
        homeLiveBadge = null
        chScoreTitle = null; chScoreLine = null
        homeScoreBlock = null; homeScoreTeam = null
        homeScoreBig = null; homeScoreOvers = null
        homeBatter1 = null; homeBatter1Fig = null
        homeBatter2 = null; homeBatter2Fig = null
        homeBowler = null; homeBowlerFig = null
        homeMatchBtn = null; chRetryBtn = null

        // ----- Stream to (file: h2 + alag YouTube/Facebook box) -----
        streamHolder.addView(label("Stream to", 16f, mutedBlue)
            .apply {
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(16) }
            })
        fun circleBadge(text: String, color: Int, size: Float = 16f) =
            label(text, size, Color.WHITE).apply {
                gravity = Gravity.CENTER; setPadding(0, 0, 0, 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(color)
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            }
        fun platformBox(borderColor: Int) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(cardBg, borderColor, 20, 1.5f)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        fun optionsButton(onClick: () -> Unit) =
            fileButton("⋮", Color.TRANSPARENT, Color.WHITE, null, 20f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(44))
                setPadding(dp(6), 0, dp(6), 0)
                contentDescription = "Options"
                setOnClickListener { onClick() }
            }
        fun showOptions(title: String, items: List<Pair<String, () -> Unit>>) {
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle(title)
                .setItems(items.map { it.first }.toTypedArray()) { _, i ->
                    items[i].second()
                }.show()
        }
        // YouTube row
        val ytOn = prefs().getBoolean("stream_to_youtube", true)
        val initials = channelName.firstOrNull()?.uppercase() ?: "Y"
        val ytLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        }
        ytLeft.addView(label(channelName.ifBlank { "YouTube" }, 17f, Color.WHITE)
            .apply { setPadding(0, 0, 0, 0) })
        ytStatus = label(
            if (channelName.isNotBlank())
                if (ytOn) "✓ YouTube connected" else "YouTube off"
            else "Not connected",
            13f,
            if (channelName.isNotBlank() && ytOn) Color.rgb(91, 227, 154)
            else mutedBlue,
            bold = false).apply { setPadding(0, dp(2), 0, 0) }
        ytLeft.addView(ytStatus)
        val ytRow = platformBox(Color.rgb(61, 220, 132)).apply { // #3DDC84 file
            // File: laal gole me YouTube play wala nishan
            addView(FrameLayout(this@MainActivity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(217, 54, 67)) // #D93643 file
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_home_yt_outline)
                    layoutParams = FrameLayout.LayoutParams(dp(24), dp(24),
                        Gravity.CENTER)
                })
            })
            addView(ytLeft)
        }
        if (channelName.isNotBlank()) {
            // File jaisa peeli kinari wala on/off pill
            ytRow.addView(FrameLayout(this).apply {
                isClickable = true
                contentDescription = "YouTube on/off"
                background = rounded(Color.TRANSPARENT, fileYellow, 12, 2f)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(24))
                addView(View(this@MainActivity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (ytOn) fileYellow else mutedBlue)
                    }
                    layoutParams = FrameLayout.LayoutParams(dp(16), dp(16),
                        Gravity.CENTER_VERTICAL or
                            if (ytOn) Gravity.END else Gravity.START
                    ).apply { marginStart = dp(3); marginEnd = dp(3) }
                })
                setOnClickListener {
                    val on = !ytOn
                    val edit = prefs().edit().putBoolean("stream_to_youtube", on)
                    if (on) edit.putBoolean("stream_to_facebook", false)
                    edit.apply(); buildHomeUi()
                }
            })
            ytRow.addView(optionsButton {
                showOptions("YouTube", listOf(
                    (if (ytOn) "Stream: On (tap to turn Off)"
                     else "Stream: Off (tap to turn On)") to {
                        val on = !ytOn
                        val edit = prefs().edit()
                            .putBoolean("stream_to_youtube", on)
                        if (on) edit.putBoolean("stream_to_facebook", false)
                        edit.apply()
                        toast(if (on) "Stream to YouTube ON"
                              else "Stream to YouTube OFF")
                        buildHomeUi()
                    },
                    "Remove" to {
                        prefs().edit().remove("yt_refresh")
                            .remove("yt_channel")
                            .remove("yt_channel_logo").apply()
                        ytAccessToken = ""
                        toast("YouTube account removed")
                        buildHomeUi()
                    }
                ))
            })
        } else {
            ytRow.addView(fileButton("Connect", Color.rgb(229, 72, 77),
                Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(44))
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener { startYouTubeSignIn() }
            })
        }
        streamHolder.addView(ytRow)
        // Facebook row
        val fbPageName = prefs().getString("fb_page_name", "") ?: ""
        val fbConnected = fbPageName.isNotBlank() &&
            (prefs().getString("fb_page_token", "") ?: "").isNotBlank()
        val fbOn = prefs().getBoolean("stream_to_facebook", false) && fbConnected
        val fbLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        }
        fbLeft.addView(label(if (fbConnected) fbPageName else "Facebook", 17f, Color.WHITE)
            .apply { setPadding(0, 0, 0, 0) })
        fbStatus = label(
            if (fbConnected) "✓ Connected" else "Not connected",
            13f,
            if (fbConnected) Color.rgb(91, 227, 154) else mutedBlue,
            bold = false).apply { setPadding(0, dp(2), 0, 0) }
        fbLeft.addView(fbStatus)
        val fbRow = platformBox(Color.rgb(45, 123, 240)).apply { // #2D7BF0 file
            addView(circleBadge(
                if (fbConnected) fbPageName.first().uppercase() else "f",
                Color.rgb(23, 102, 214), 28f))
            addView(fbLeft)
        }
        if (fbConnected) {
            fbRow.addView(optionsButton {
                showOptions("Facebook", listOf(
                    (if (fbOn) "Stream: On (tap to turn Off)"
                     else "Stream: Off (tap to turn On)") to {
                        val on = !fbOn
                        val edit = prefs().edit()
                            .putBoolean("stream_to_facebook", on)
                        if (on) edit.putBoolean("stream_to_youtube", false)
                        edit.apply()
                        toast(if (on) "Stream to Facebook ON"
                              else "Stream to Facebook OFF")
                        buildHomeUi()
                    },
                    "Change page" to { showFacebookPagePicker() },
                    "Remove" to {
                        prefs().edit().remove("fb_user_token")
                            .remove("fb_page_id").remove("fb_page_name")
                            .remove("fb_page_token")
                            .putBoolean("stream_to_facebook", false).apply()
                        toast("Facebook account removed")
                        buildHomeUi()
                    }
                ))
            })
        } else {
            fbRow.addView(fileButton("Connect", Color.rgb(23, 102, 214),
                Color.WHITE).apply {
                setCompoundDrawablesWithIntrinsicBounds(
                    R.drawable.ic_home_link, 0, 0, 0)
                compoundDrawablePadding = dp(6)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(44))
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener { startFacebookSignIn() }
            })
        }
        streamHolder.addView(fbRow)

        // ----- GO LIVE (peela, file) + Resume -----
        val dest = when {
            shouldUseFacebookLive() -> "Facebook"
            shouldUseYouTubeLive() -> "YouTube"
            else -> "YouTube"
        }
        goLiveButton = fileButton("Go Live", fileYellow, bg, fileYellow, 22f)
            .apply {
                setCompoundDrawablesWithIntrinsicBounds(
                    R.drawable.ic_home_broadcast, 0, 0, 0)
                compoundDrawablePadding = dp(12)
                background = rounded(fileYellow, fileYellow, 22)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(68)
                ).apply { bottomMargin = dp(16) }
            }
        content.addView(goLiveButton)
        content.addView(resumeHolder)
        goLiveButton.setOnClickListener {
            if (requireYouTubeForGoLive(fromLive = false))
                openCameraPreviewFirst(useYouTube = true)
        }
        if (liveInBackground && isLiveSessionActive()) {
            val resumeSec = if (liveStartedAt > 0)
                (System.currentTimeMillis() - liveStartedAt) / 1000 else 0L
            val resumeBtn = fileButton(
                "▶ Resume Stream  " + String.format(Locale.US,
                    "%02d:%02d:%02d", resumeSec / 3600,
                    (resumeSec % 3600) / 60, resumeSec % 60),
                Color.TRANSPARENT, Color.WHITE, fileYellow, 17f)
                .apply {
                    background = rounded(Color.TRANSPARENT, fileYellow, 18)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
                    ).apply { bottomMargin = dp(12) }
                }
            resumeLiveButtonRef = resumeBtn
            resumeBtn.setOnClickListener { showResumeStreamList() }
            resumeHolder.addView(resumeBtn)
        }
        updateScoreboardCard()
        updateChStatusLine()
        addBottomNav(root, "Home", homeExact = true) { }
    }

    /** v6.10: bottom navigation — Home / Live / Gallery / Profile
     *  (Camera button hata). Jo chuna ho usi par peeli border +
     *  peela icon/naam, baaki safed. Live dabane par pehle camera
     *  preview aata hai, title sheet GO LIVE dabane par. */
    private fun addBottomNav(root: FrameLayout, selected: String,
                             profileExact: Boolean = false,
                             homeExact: Boolean = false,
                             onHome: () -> Unit) {
        // v8.7: Askar home file nav exact har page par — card
        // #10203F radius24 padding8, item60 radius16, icon22,
        // label12 bold gap4, selected peeli 2dp kinari + peela
        // icon/naam, baaki safed transparent kinari.
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(16, 32, 63))
                cornerRadius = dp(24).toFloat()
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(76),
                Gravity.BOTTOM).apply {
                marginStart = dp(20); marginEnd = dp(20)
                bottomMargin = dp(20)
            }
        }
        val navItems = mutableListOf<Triple<LinearLayout, ImageView, TextView>>()
        fun selectNav(chosen: LinearLayout) {
            navItems.forEach { (item, icon, text) ->
                val sel = item === chosen
                item.background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(16).toFloat()
                    setStroke((2 * resources.displayMetrics.density).toInt(),
                        if (sel) Color.rgb(255, 200, 20) else Color.TRANSPARENT)
                }
                val c = if (sel) Color.rgb(255, 200, 20) else Color.WHITE
                icon.setColorFilter(c); text.setTextColor(c)
                text.typeface = fontBold
            }
        }
        fun navItem(iconRes: Int, text: String, onClick: (View) -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(0, dp(60), 1f).apply {
                    marginStart = dp(3); marginEnd = dp(3)
                }
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes); contentDescription = text
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            }
            item.addView(icon)
            val labelView = label(text, 12f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0)
            }
            item.addView(labelView)
            navItems += Triple(item, icon, labelView)
            item.setOnClickListener { selectNav(item); onClick(it) }
            if (text == selected) selectNav(item)
            nav.addView(item)
        }
        navItem(R.drawable.ic_nav_home, "Home") { onHome() }
        navItem(R.drawable.ic_nav_live, "Live") {
            openCameraPreviewFirst(useYouTube = shouldUseYouTubeLive())
        }
        navItem(R.drawable.ic_nav_gallery, "Gallery") { buildHighlightsUi() }
        navItem(R.drawable.ic_nav_profile, "Profile") { buildProfileUi() }
        root.addView(View(this).apply {
            setBackgroundColor(Color.rgb(8, 20, 44))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(116), Gravity.BOTTOM)
        })
        root.addView(nav)
    }

    /** v5.4: Gallery = Highlights page (Askar ki photo jaisa,
     *  CRIC CAST branding). Match folder card — tap karne par us
     *  din ke saved clips khulte hain, clip tap karne par play.
     *  Clips wahi jo "Save video" se Movies/CRICCAST me save hue;
     *  koi clip na ho to saaf likha aayega, fake folder nahi. */
    /** v7.4: har live history me judta hai, purana link bhi
     *  pehle number par wapas dikhta hai — update me history
     *  gayab nahi hogi, data prefs me hi rehta hai. */
    private fun recordBroadcastHistory(title: String, link: String) {
        if (link.isBlank()) return
        val date = java.text.SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US)
            .format(java.util.Date())
        val entry = "$date\t${title.ifBlank { "Live Cricket Match" }}\t$link"
        val old = (prefs().getString("yt_history", "") ?: "")
            .lines().filter { it.isNotBlank() && !it.endsWith("\t$link") }
        prefs().edit()
            .putString("yt_history", (listOf(entry) + old).take(50)
                .joinToString("\n"))
            .putString("yt_prev_link", link).apply()
    }

    private fun broadcastHistoryEntries(): List<Triple<String, String, String>> {
        val entries = (prefs().getString("yt_history", "") ?: "")
            .lines().filter { it.isNotBlank() }.mapNotNull { line ->
                val f = line.split("\t")
                if (f.size >= 3) Triple(f[0], f[1], f[2]) else null
            }.toMutableList()
        val prev = prefs().getString("yt_prev_link", "") ?: ""
        if (prev.isNotBlank() && entries.none { it.third == prev })
            entries.add(Triple("", "Previous live", prev))
        return entries
    }

    private fun showBroadcastHistory() {
        val entries = broadcastHistoryEntries()
        if (entries.isEmpty()) {
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle("Broadcast History")
                .setMessage("No broadcast history yet.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = entries.map {
            if (it.first.isNotBlank()) "${it.second}\n${it.first}"
            else it.second
        }.toTypedArray()
        AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setTitle("Broadcast History")
            .setItems(labels) { _, i ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse(entries[i].third)))
                } catch (_: Exception) { toast("Link failed") }
            }
            .setNegativeButton("Close", null).show()
    }

    private fun buildHighlightsUi() {
        highlightsOpen = true
        profileOpen = false
        applyImmersive(false)
        window.statusBarColor = Color.rgb(7, 22, 41)
        window.navigationBarColor = Color.rgb(7, 22, 41)
        val bg = Color.rgb(7, 22, 41)
        val border = Color.rgb(39, 67, 95)
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(104))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            addView(content)
        }
        root.addView(scroll)
        chWebView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            root.addView(wv, 0)
            attachChWebView(wv)
        }
        setContentView(root)

        // Header: Highlights + subtitle, daayein CRIC CAST logo
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@MainActivity).apply {
                text = "Highlights"; textSize = 32f
                setTextColor(Color.WHITE); typeface = fontBold
                includeFontPadding = false
            })
            addView(TextView(this@MainActivity).apply {
                text = "Open a match folder — all clips of that match inside"
                textSize = 15f; setTextColor(muted); typeface = fontRegular
                setPadding(0, dp(4), dp(8), 0)
            })
        })
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.header_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(118), dp(52))
        })
        content.addView(header)

        // v7.4 (Askar: update ke baad History/Highlights dikhai
        // nahi de rahi): sirf ek folder nahi — app ke saare
        // purane folder (Movies/DCIM/Downloads ke andar CRICCAST,
        // sub-folder samet) aur gallery (MediaStore) me pade
        // CRICCAST video bhi. Data delete nahi hota, bas pehle
        // list ek hi jagah dekhti thi isliye khali lagti thi.
        val clipDirs = listOfNotNull(
            getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            getExternalFilesDir(Environment.DIRECTORY_DCIM),
            getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            getExternalFilesDir(null), filesDir, cacheDir
        ).map { File(it, "CRICCAST") } +
            listOfNotNull(getExternalFilesDir(Environment.DIRECTORY_MOVIES))
        val fileClips = clipDirs.distinctBy { it.absolutePath }
            .flatMap { d ->
                if (!d.isDirectory) emptyList()
                else d.walkTopDown().maxDepth(3)
                    .filter { it.isFile && it.length() > 0 &&
                        it.extension.lowercase(Locale.ROOT) in
                        listOf("mp4", "mov", "mkv", "webm") }
                    .map { ClipItem(it.name, it.lastModified(),
                        it.length(), file = it) }.toList()
            }
        val galleryClips = mutableListOf<ClipItem>()
        try {
            val cols = arrayOf(MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DATE_MODIFIED,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.RELATIVE_PATH)
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols,
                null, null,
                MediaStore.Video.Media.DATE_MODIFIED + " DESC")?.use { cur ->
                val idI = cur.getColumnIndexOrThrow(cols[0])
                val nameI = cur.getColumnIndexOrThrow(cols[1])
                val dateI = cur.getColumnIndexOrThrow(cols[2])
                val sizeI = cur.getColumnIndexOrThrow(cols[3])
                val pathI = cur.getColumnIndexOrThrow(cols[4])
                while (cur.moveToNext()) {
                    val name = cur.getString(nameI) ?: continue
                    val path = cur.getString(pathI) ?: ""
                    if (!path.contains("CRICCAST", true) &&
                        !name.startsWith("criccast_", true)) continue
                    val uri = android.content.ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        cur.getLong(idI))
                    galleryClips += ClipItem(name,
                        cur.getLong(dateI) * 1000L, cur.getLong(sizeI),
                        uri = uri)
                }
            }
        } catch (_: Exception) { /* gallery na mile to file wale hi */ }
        val clips = (fileClips + galleryClips)
            .distinctBy { it.name.lowercase(Locale.ROOT) }
            .sortedByDescending { it.modifiedMs }
        if (clips.isEmpty()) {
            content.addView(TextView(this).apply {
                text = "No highlights yet"
                textSize = 15f; setTextColor(muted); typeface = fontRegular
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(48), dp(12), 0)
            })
        } else {
            val dayFmt = java.text.SimpleDateFormat("d MMM yyyy", Locale.US)
            val byDay = clips.groupBy { dayFmt.format(java.util.Date(it.modifiedMs)) }
            byDay.forEach { (day, dayClips) ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(8, 24, 48))
                        cornerRadius = dp(20).toFloat()
                        setStroke(dp(1), border)
                    }
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(16) }
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                }
                row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_nav_gallery)
                    setColorFilter(yellow)
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(10, 28, 49))
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), border)
                    }
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
                        .apply { marginEnd = dp(16) }
                })
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@MainActivity).apply {
                        text = chMatch?.let { "${it.teamA} vs ${it.teamB}" }
                            ?: "CRIC CAST Clips"
                        textSize = 20f; setTextColor(Color.WHITE)
                        typeface = fontBold
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = day; textSize = 15f
                        setTextColor(muted); typeface = fontRegular
                        setPadding(0, dp(4), 0, dp(8))
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "${dayClips.size} Clips"
                        textSize = 14f; setTextColor(Color.BLACK)
                        typeface = fontBold; gravity = Gravity.CENTER
                        includeFontPadding = false
                        background = GradientDrawable().apply {
                            setColor(yellow); cornerRadius = dp(16).toFloat()
                        }
                        setPadding(dp(14), dp(5), dp(14), dp(5))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                })
                row.addView(TextView(this).apply {
                    text = "›"; textSize = 28f; setTextColor(yellow)
                    typeface = fontBold; includeFontPadding = false
                })
                card.addView(row)
                val clipBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    visibility = View.GONE
                    setPadding(0, dp(12), 0, 0)
                }
                val timeFmt = java.text.SimpleDateFormat("h:mm a", Locale.US)
                dayClips.forEach { clip ->
                    clipBox.addView(TextView(this).apply {
                        text = "▶  ${clip.name}  ·  " +
                            timeFmt.format(java.util.Date(clip.modifiedMs)) +
                            "  ·  ${clip.sizeBytes / (1024 * 1024)} MB"
                        textSize = 15f; setTextColor(Color.WHITE)
                        typeface = fontRegular
                        background = GradientDrawable().apply {
                            setColor(Color.rgb(10, 28, 49))
                            cornerRadius = dp(12).toFloat()
                            setStroke(dp(1), border)
                        }
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(8) }
                        isClickable = true
                        setOnClickListener { playHighlightClip(clip) }
                    })
                }
                card.addView(clipBox)
                row.setOnClickListener {
                    clipBox.visibility =
                        if (clipBox.visibility == View.VISIBLE) View.GONE
                        else View.VISIBLE
                }
                content.addView(card)
            }
            content.addView(TextView(this).apply {
                text = "Tap a folder — all highlight clips of that match"
                textSize = 15f; setTextColor(muted); typeface = fontRegular
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, 0)
            })
        }
        addBottomNav(root, "Gallery") { buildHomeUi() }
    }

    private fun playHighlightClip(clip: ClipItem) {
        try {
            val uri = clip.uri ?: clip.file?.let {
                UpdateFileProvider.uriFor(it) } ?: return
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) { toast("Clip failed") }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // v6.10: live me galti se back — live band nahi, home par
        // Resume Live button milega. Preview me back = home.
        if (liveMode) {
            if (isLiveSessionActive()) goHomeWhileLive()
            else exitLiveToHome()
            return
        }
        if (privacyOpen) { buildProfileUi(); return }
        if (highlightsOpen || profileOpen) { buildHomeUi(); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }


    /** v9.8: short Privacy Policy summary (31 Dec 2026) in-app,
     *  scrollable, with a Full Privacy Policy button opening:
     *  https://targetgaming27-dev.github.io/cric-cast-website/privacy.html
     *  Links inside open in the browser / mail app. */
    private fun showPrivacyPolicyUi() {
        privacyOpen = true
        applyImmersive(false)
        window.statusBarColor = Color.rgb(7, 22, 41)
        window.navigationBarColor = Color.rgb(7, 22, 41)
        val bg = Color.rgb(7, 22, 41) // #071629 policy page navy
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        // Header: back / title / close, yellow line below.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(36), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        fun headerBtn(label: String, desc: String) = TextView(this).apply {
            text = label; textSize = 26f
            setTextColor(Color.rgb(255, 198, 25))
            typeface = fontBold
            gravity = Gravity.CENTER
            contentDescription = desc
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            isClickable = true
            setOnClickListener { buildProfileUi() }
        }
        header.addView(headerBtn("‹", "Back"))
        header.addView(TextView(this).apply {
            text = "Privacy Policy"; textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(headerBtn("×", "Close"))
        root.addView(header)
        root.addView(View(this).apply {
            setBackgroundColor(Color.rgb(255, 198, 25))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(2))
        })
        val policyView = WebView(this).apply {
            setBackgroundColor(bg)
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(
                    view: WebView?, url: String?): Boolean {
                    if (url.isNullOrBlank()) return true
                    if (url.startsWith("file:///android_asset/")) return false
                    return try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    } catch (_: Exception) { true }
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            loadUrl("file:///android_asset/privacy-policy.html")
        }
        root.addView(policyView)
        // Neeche hamesha dikhne wala Full Privacy Policy button.
        root.addView(Button(this).apply {
            text = "Full Privacy Policy ↗"
            setTextColor(Color.rgb(7, 22, 41)); textSize = 16f
            typeface = fontBold
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.rgb(255, 198, 25))
                cornerRadius = dp(999).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ).apply {
                marginStart = dp(20); marginEnd = dp(20)
                topMargin = dp(12); bottomMargin = dp(20)
            }
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://targetgaming27-dev.github.io/" +
                            "cric-cast-website/privacy.html")))
                } catch (_: Exception) { toast("Could not open the link") }
            }
        })
        // Score WebView peeche zinda rahe, policy ke neeche nahi dikhega.
        val frame = FrameLayout(this).apply { setBackgroundColor(bg) }
        chWebView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            frame.addView(wv, 0)
            attachChWebView(wv)
        }
        frame.addView(root)
        setContentView(frame)
    }

    /** v6.29 professional Profile page; v6.30 (Askar): update
     *  card/button hata, purane function + LOGOUT wapas. */
    private fun buildProfileUi() {
        profileOpen = true
        privacyOpen = false
        highlightsOpen = false
        applyImmersive(false)
        // v6.99: Askar ki Profile file exact — #08182d / #0e213b /
        // #223c5e, upar padding 40, side 16, gap 14.
        window.statusBarColor = Color.rgb(8, 24, 45)
        window.navigationBarColor = Color.rgb(8, 24, 45)
        val bg = Color.rgb(8, 24, 45)
        val cardBg = Color.rgb(14, 33, 59)
        val border = Color.rgb(34, 60, 94)
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(40), dp(16), dp(104))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            addView(content)
        }
        root.addView(scroll)
        chWebView?.let { wv ->
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            root.addView(wv, 0)
            attachChWebView(wv)
        }
        setContentView(root)

        fun rounded(fill: Int, stroke: Int? = null, radius: Int = 20) =
            GradientDrawable().apply {
                setColor(fill); cornerRadius = dp(radius).toFloat()
                if (stroke != null) setStroke(dp(1), stroke)
            }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardBg, border, 14)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        fun text(t: String, size: Float, color: Int, bold: Boolean = true) =
            TextView(this).apply {
                text = t; textSize = size; setTextColor(color)
                typeface = if (bold) fontBold else fontRegular
                includeFontPadding = false
            }

        content.addView(text("Profile", 30f, Color.WHITE))
        content.addView(text("Your channel and app", 14f,
            Color.rgb(159, 179, 204), bold = false).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(14) }
        })

        // v6.53 (Askar): upar wala Cric Cast card hata diya —
        // YouTube login/account hi sabse upar rahega.
        // YouTube account card — asal connected halat hi dikhegi
        val channel = prefs().getString("yt_channel", "") ?: ""
        val yt = card()
        // File me YOUTUBE ACCOUNT wali line nahi hai; login card
        // sabse upar hi hai, connect na ho to dabane par login.
        val ytRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // v6.29 (Askar): jo channel connect ho, uska asal logo
        // Profile me gol dikhega. Logo save na ho (purana login)
        // to Profile khulte hi channel se laakar save kar lenge.
        val channelLogoUrl = prefs().getString("yt_channel_logo", "") ?: ""
        // File: 52 gol peela #e8c12f, andar channel naam (नगरी).
        // Asal channel logo mile to wahi gol logo upar dikhega.
        val avatarBox = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(232, 193, 47))
            }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
                .apply { marginEnd = dp(12) }
        }
        avatarBox.addView(TextView(this).apply {
            text = when {
                channel == "Thar Nagari" -> "नगरी"
                channel.isNotBlank() -> channel.take(2).uppercase()
                else -> "YT"
            }
            setTextColor(Color.rgb(51, 51, 51)); textSize = 15f
            typeface = fontBold; gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
        })
        val channelLogo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = if (channel.isNotBlank())
                "$channel logo" else "YouTube"
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
        }
        avatarBox.addView(channelLogo)
        ytRow.addView(avatarBox)
        if (channel.isNotBlank() && channelLogoUrl.isNotBlank()) {
            thread {
                try {
                    val bmp = java.net.URL(channelLogoUrl).openStream()
                        .use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        val size = minOf(bmp.width, bmp.height)
                        val square = Bitmap.createBitmap(bmp,
                            (bmp.width - size) / 2, (bmp.height - size) / 2,
                            size, size)
                        val round = Bitmap.createBitmap(size, size,
                            Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(round)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                        val path = android.graphics.Path().apply {
                            addCircle(size / 2f, size / 2f, size / 2f,
                                android.graphics.Path.Direction.CW)
                        }
                        canvas.clipPath(path)
                        canvas.drawBitmap(square, 0f, 0f, paint)
                        runOnUiThread {
                            if (profileOpen) channelLogo.setImageBitmap(round)
                        }
                    }
                } catch (_: Exception) { /* YouTube logo hi rahega */ }
            }
        } else if (channel.isNotBlank() &&
            (prefs().getString("yt_refresh", "") ?: "").isNotBlank()) {
            thread {
                try {
                    val access = YouTubeLive.refreshAccessTokenAuto(
                        prefs().getString("yt_client_id", "") ?: "",
                        prefs().getString("yt_client_secret", "") ?: "",
                        prefs().getBoolean("yt_auth_via_server", false),
                        prefs().getString("yt_refresh", "") ?: "")
                    val info = YouTubeLive.channelInfo(access)
                    prefs().edit()
                        .putString("yt_channel", info.title)
                        .putString("yt_channel_logo", info.logoUrl)
                        .apply()
                    if (info.logoUrl.isNotBlank()) runOnUiThread {
                        if (profileOpen) buildProfileUi()
                    }
                } catch (_: Exception) { /* agli baar phir koshish */ }
            }
        }
        val ytText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ytText.addView(text(
            if (channel.isNotBlank()) channel else "Not connected",
            17f, Color.WHITE))
        ytText.addView(text("YouTube channel", 13f,
            Color.rgb(159, 179, 204), bold = false).apply {
            setPadding(0, dp(2), 0, 0)
        })
        ytRow.addView(ytText)
        ytRow.addView(text(
            if (channel.isNotBlank()) "✓ Connected" else "Connect",
            12f,
            if (channel.isNotBlank()) Color.rgb(74, 222, 128)
            else Color.rgb(255, 198, 26), bold = false).apply {
            gravity = Gravity.CENTER
            background = rounded(
                if (channel.isNotBlank()) Color.rgb(15, 47, 42)
                else Color.rgb(43, 36, 10), null, 20)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        })
        yt.addView(ytRow)
        if (channel.isBlank()) {
            yt.isClickable = true
            yt.setOnClickListener { startYouTubeSignIn() }
        }
        content.addView(yt)

        // v6.30 (Askar approved design): update wala APP card aur
        // CHECK UPDATE button hata — neeche purane function wapas
        // (Broadcast History / Highlights / Features / Privacy
        // Policy / Terms of Use / Help) aur sabse neeche LOGOUT.
        // Update popup app khulte hi pehle jaisa aayega.
        fun info(title: String, msg: String) {
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle(title).setMessage(msg)
                .setPositiveButton("OK", null).show()
        }
        val menu = card().apply { setPadding(0, 0, 0, 0) }
        val rows = listOf(
            Triple(R.drawable.ic_profile_play, "Broadcast History") {
                showBroadcastHistory()
            },
            Triple(R.drawable.ic_profile_star, "Highlights") { buildHighlightsUi() },
            Triple(R.drawable.ic_profile_grid, "Features") {
                info("Features", "• CricHeroes auto score\n" +
                    "• Professional scoreboard designs\n" +
                    "• FOUR/SIX/WICKET animation\n• Replay\n" +
                    "• YouTube live + manual stream key")
            },
            Triple(R.drawable.ic_profile_shield, "Privacy Policy") {
                showPrivacyPolicyUi()
            },
            Triple(R.drawable.ic_profile_doc, "Terms of Use") {
                info("Terms of Use",
                    "Use the app for your own match streaming.")
            },
            Triple(R.drawable.ic_profile_help, "Help") {
                info("Help",
                    "1) Paste CricHeroes link, tap CONNECT MATCH.\n" +
                    "2) Connect YouTube.\n" +
                    "3) Tap Live, then GO LIVE, then START LIVE.")
            }
        )
        rows.forEachIndexed { idx, (icon, title, action) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
                isClickable = true
                setOnClickListener { action() }
            }
            row.addView(FrameLayout(this).apply {
                background = rounded(Color.rgb(21, 44, 77), null, 10)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                    .apply { marginEnd = dp(14) }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(icon)
                    setColorFilter(Color.rgb(255, 198, 26))
                    contentDescription = title
                    layoutParams = FrameLayout.LayoutParams(dp(18), dp(18),
                        Gravity.CENTER)
                })
            })
            row.addView(text(title, 15f, Color.WHITE, bold = false).apply {
                typeface = Typeface.create("sans-serif-medium",
                    Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(text("›", 18f, Color.rgb(127, 150, 179),
                bold = false))
            menu.addView(row)
            if (idx < rows.lastIndex) menu.addView(View(this).apply {
                setBackgroundColor(Color.rgb(29, 52, 85))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
        content.addView(menu)

        content.addView(Button(this).apply {
            // File: Sign Out, h48, laal kinari #e5484d, text #ff6b70
            text = "Sign Out"
            setTextColor(Color.rgb(255, 107, 112)); textSize = 15f
            typeface = Typeface.create("sans-serif-medium",
                Typeface.NORMAL)
            isAllCaps = false
            background = rounded(Color.TRANSPARENT,
                Color.rgb(229, 72, 77), 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
                .apply { bottomMargin = dp(14) }
            setOnClickListener {
                if (channel.isBlank()) {
                    toast("YouTube not connected")
                } else {
                    AlertDialog.Builder(this@MainActivity,
                        R.style.Theme_CricCast_Dialog)
                        .setTitle("Sign Out")
                        .setMessage("$channel will be disconnected.")
                        .setPositiveButton("Sign Out") { _, _ ->
                            prefs().edit().remove("yt_refresh")
                                .remove("yt_channel")
                                .remove("yt_channel_logo").apply()
                            ytAccessToken = ""
                            toast("Logged out")
                            buildProfileUi()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
        })
        content.addView(text("CricCast • Version ${currentVersionName()}",
            12f, Color.rgb(127, 150, 179), bold = false).apply {
            gravity = Gravity.CENTER
        })

        addBottomNav(root, "Profile", profileExact = true) { buildHomeUi() }
    }



    /** v2.1: immersive fullscreen for preview/live (hide system bars). */
    private fun applyImmersive(on: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(!on)
                val controller = window.insetsController
                if (on) {
                    controller?.hide(WindowInsets.Type.statusBars() or
                        WindowInsets.Type.navigationBars())
                    controller?.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    controller?.show(WindowInsets.Type.statusBars() or
                        WindowInsets.Type.navigationBars())
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (on)
                    (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                else View.SYSTEM_UI_FLAG_VISIBLE
            }
            if (Build.VERSION.SDK_INT >= 28) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = if (on)
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        } catch (_: Exception) {}
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && liveMode) applyImmersive(true)
    }

    /** Live screen: full-screen camera (landscape) + broadcast controls. */
    private fun buildLiveUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        // v6.10: wahi OpenGlView reuse — Resume par stream na toote
        if (!::openGlView.isInitialized) {
            openGlView = OpenGlView(this).apply {
                // v2.1: Fill (crop) edge-to-edge, no black bars.
                setAspectRatioMode(AspectRatioMode.Fill)
            }
        }
        (openGlView.parent as? android.view.ViewGroup)?.removeView(openGlView)
        openGlView.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        root.addView(openGlView)
        cameraBlackView = View(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            visibility = if (cameraUserOff) View.VISIBLE else View.GONE
            isClickable = false
        }
        root.addView(cameraBlackView)
        // v6.96: yahan v6.93 wali Android-view strip thi — GL
        // overlay strip ke saath double dikhti thi (Askar
        // screenshot), isliye hata di. Strip ab sirf GL overlay
        // se, preview + stream dono me ek hi.
        statusText = TextView(this).apply {
            // v6.4: Camera Studio ke neeche chhoti PREVIEW/LIVE timer line
            // v6.10: live timer bada aur saaf — kitni der live hui
            // v6.11: timer kata hua aa raha tha — font padding rakho,
            // ek line pakki, taaki pura 00:00:00 saaf dikhe
            textSize = 17f; setTextColor(Color.WHITE)
            typeface = fontBold; includeFontPadding = true
            setSingleLine(true); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.argb(200, 6, 24, 46)); cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(3), dp(12), dp(3))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.TOP or Gravity.START; setMargins(dp(12), dp(10), 0, 0) }
        }
        setLivePill(if (liveStartedAt > 0) "LIVE" else "PREVIEW",
            when {
                liveStartedAt > 0 ->
                    (System.currentTimeMillis() - liveStartedAt) / 1000
                previewStartedAt > 0 ->
                    (System.currentTimeMillis() - previewStartedAt) / 1000
                else -> 0
            },
            if (liveStartedAt > 0) Color.rgb(255, 70, 70) else yellow)
        statusText.visibility =
            if (liveStartedAt > 0 || setLiveIndicator) View.VISIBLE else View.GONE
        root.addView(statusText)
        val wv = ensureChWebView()
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        root.addView(wv, 0) // behind camera preview, JS stays alive
        attachChWebView(wv)
        addLiveControls(root)
        if (webOverlayOn) attachWebOverlayBox(root)
        setContentView(root)
    }

    private fun enterLive(startStream: Boolean) {
        if (liveInBackground && isLiveSessionActive()) {
            resumeLiveScreen(); return
        }
        captureInputs()
        if (!hasPermissions()) {
            pendingLiveEntry = true
            pendingEntryStartStream = startStream
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        liveMode = true
        stripOn = true // v6.12: strip pakki dikhegi
        previewNeedsRestart = true
        pendingStart = startStream
        // PREVIEW ONLY: camera + controls + strip, but no RTMP/stream key.
        previewStartedAt = if (startStream) 0 else System.currentTimeMillis()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        cameraVideoOn = true
        cameraUserOff = false
        fullscreenControls = false
        previewPaused = false; previewPausedAt = 0; ballMarkCount = 0
        applyImmersive(true)
        buildLiveUi()
        attachCamera()
        // v6.52: har live entry par strip design sync + filter
        // fresh, camera ke saath strip pakki lagegi.
        StripRenderer.stripDesign = stripDesign
        filterAdded = false
        ensureCameraOn() // v6.11: camera band wali halat saaf
        forceEnsureFilter(); refreshOverlay()
        applyCameraSettings()
        // v6.12: link ek baar laga ho to live me score auto chale
        if (chConnected) forceChRefreshNow()
        updatePipParams()
        replayHandler.postDelayed({ startReplayBuffer() }, 1800)
        // If already landscape (no config change coming), surface callback
        // still fires and starts the stream via pendingStart.
    }

    private fun exitLiveToHome() {
        countdownRunning = false
        countdownHandler.removeCallbacksAndMessages(null)
        countdownText?.visibility = View.GONE
        if (webOverlayOn) stopWebOverlay()
        endReplayPlayback()
        stopReplayBuffer()
        stopRecordingIfAny()
        if (::camera.isInitialized) {
            if (camera.isStreaming) camera.stopStream()
            camera.stopPreview()
        }
        liveMode = false
        liveInBackground = false
        previewPaused = false; previewPausedAt = 0
        pendingStart = false
        streamStarting = false
        userEndingLive = false
        lastStreamUrl = ""
        liveStartedAt = 0
        previewStartedAt = 0
        updatePipParams()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        applyImmersive(false)
        buildHomeUi()
        updateScoreboardCard()
    }

    private fun applyBall(code: String) {
        if (chConnected) {
            toast("Auto-score ON")
            return
        }
        undoStack.addLast(state.deepCopy())
        if (undoStack.size > 200) undoStack.removeFirst()
        state.applyBall(code)
        if (code == "W") toast("Wicket!")
        refreshOverlay(); updateSummary()
    }


    /** v6.5: look pehle wala professional hi, sirf button badle.
     *  Upar bar: back, asal logo, Camera Studio + PREVIEW/LIVE timer,
     *  Mic On, battery, ek laal GO LIVE/END button.
     *  Baayein sirf Quick button (dabane par poora menu: Templates/
     *  Score/Settings/Live/Camera/Audio + Studio Quick Controls +
     *  neeche camera filters), uske neeche T/B button wapas.
     *  Kone me detail line: quality/FPS/bitrate/net asal number.
     *  Strip ke upar Flip + Zoom (0.5x-10x, jo phone support kare).
     *  Daayein navy REPLAY, neeche neela BALL. Scoreboard/strip
     *  bilkul pehle jaisa, kuch change nahi. */
    private fun addLiveControls(frame: FrameLayout) {
        liveControlViews.clear()
        fun place(v: View, gravity: Int, l: Int, t: Int, r: Int, b: Int,
                  w: Int = FrameLayout.LayoutParams.WRAP_CONTENT,
                  h: Int = FrameLayout.LayoutParams.WRAP_CONTENT) {
            v.layoutParams = FrameLayout.LayoutParams(w, h)
                .apply { this.gravity = gravity; setMargins(dp(l), dp(t), dp(r), dp(b)) }
            frame.addView(v)
            liveControlViews.add(v)
        }
        // v7.0 Askar ki Live Screen file (_17) exact rang/size:
        // button rgba(8,24,45,.82), kinari safed .14, radius 12,
        // unchai 44, peela #ffc61a, GO LIVE #dc2626, BALL #2563eb.
        val navyBg = Color.argb(209, 8, 24, 45)
        val redBg = Color.rgb(220, 38, 38) // #dc2626
        val blueBg = Color.rgb(36, 99, 235) // #2463eb BALL
        fun roundedBg(fill: Int, radius: Int, stroke: Int? = null) =
            GradientDrawable().apply {
                setColor(fill); cornerRadius = dp(radius).toFloat()
                if (stroke != null) setStroke(dp(1), stroke)
            }

        // ---------- Upar bar ----------
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), 0)
        }
        topBarRef = topBar
        fun topPill(text: String, bg: Int, fg: Int = Color.WHITE,
                    size: Float = 13f, minW: Int = 0): Button =
            Button(this).apply {
                this.text = text; setTextColor(fg); textSize = size
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                typeface = fontBold; isAllCaps = false; includeFontPadding = false
                background = roundedBg(bg, 12, Color.argb(36, 255, 255, 255))
                setPadding(dp(7), 0, dp(7), 0)
                layoutParams = LinearLayout.LayoutParams(
                    if (minW > 0) dp(minW) else LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(44)).apply { marginStart = dp(8) }
            }
        val backBtn = topPill("", navyBg, Color.WHITE, 13f, 44).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setCompoundDrawablesWithIntrinsicBounds(
                R.drawable.ic_live_back, 0, 0, 0)
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                // v6.10: back se live band nahi — home, Resume Live se wapas
                if (isLiveSessionActive()) goHomeWhileLive()
                else exitLiveToHome()
            }
        }
        topBar.addView(backBtn)
        // v8.1 (Askar): live screen upar Cric Cast logo hata diya;
        // logo ab strip par hai.
        // File jaisa PREVIEW chip: upar peela ● PREVIEW (12),
        // neeche detail line (11, #c5d3e6) — FPS/kbps/Net/battery
        // asal number, sample wala 27% nahi.
        val studioCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(navyBg, 12, Color.argb(36, 255, 255, 255))
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44))
                .apply { marginStart = dp(8) }
        }
        (statusText.parent as? android.view.ViewGroup)?.removeView(statusText)
        statusText.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        statusText.gravity = Gravity.START
        statusText.textSize = 12f
        statusText.typeface = fontBold
        statusText.includeFontPadding = false
        statusText.setPadding(0, 0, 0, 0)
        statusText.background = null
        studioCol.addView(statusText)
        detailPillRef = TextView(this).apply {
            text = "30 FPS \u00B7 4000 kbps \u00B7 Net 0.0 Mbps"
            setTextColor(Color.rgb(197, 211, 230)); textSize = 11f
            typeface = fontRegular; includeFontPadding = false
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2) }
        }
        studioCol.addView(detailPillRef)
        // v8.4: Live indicator Off = FPS/kbps/Net/battery
        // wala poora box gayab, On = wapas. Setting save hai.
        liveIndicatorBoxRef = studioCol
        studioCol.visibility =
            if (setLiveIndicator && !fullscreenControls)
                View.VISIBLE else View.GONE
        topBar.addView(studioCol)
        topBar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(1), 1f)
        })
        // v7.0 file: battery detail line ke andar hai, alag pill
        // nahi. Upar right me Flip, Mic, SHARE, GO LIVE file order me.
        val flipBtn = topPill("Flip", navyBg, Color.WHITE, 13f, 76).apply {
            setCompoundDrawablesWithIntrinsicBounds(
                R.drawable.ic_qc_flip, 0, 0, 0)
            compoundDrawablePadding = dp(7)
            setOnClickListener { switchCameraNow() }
        }
        topBar.addView(flipBtn)
        // v6.21 (Askar photo): Mic icon + lambi green bar (awaaz
        // ke hisab se aage badhti hai), dabane par Mic On/Off.
        micPillRef = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(navyBg, 12, Color.argb(36, 255, 255, 255))
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(dp(90), dp(44))
                .apply { marginStart = dp(8) }
            isClickable = true
            setOnClickListener { toggleMic() }
        }
        micPillRef!!.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_qc_mic)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        micTrackRef = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(120, 128, 135)); cornerRadius = dp(3).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(6))
                .apply { marginStart = dp(7) }
        }
        micFillRef = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(46, 229, 132)); cornerRadius = dp(3).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
            visibility = View.INVISIBLE
        }
        micTrackRef!!.addView(micFillRef)
        micPillRef!!.addView(micTrackRef)
        micOffRef = TextView(this).apply {
            text = "\u2715"; setTextColor(Color.rgb(248, 80, 80))
            textSize = 15f; typeface = fontBold; includeFontPadding = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
        }
        micPillRef!!.addView(micOffRef)
        topBar.addView(micPillRef)
        updateMicPill()
        micBarHandler.removeCallbacks(micBarRunnable)
        micBarHandler.post(micBarRunnable)
        shareLiveButton = topPill("SHARE", navyBg, Color.WHITE, 13f, 86).apply {
            setCompoundDrawablesWithIntrinsicBounds(
                R.drawable.ic_live_share, 0, 0, 0)
            compoundDrawablePadding = dp(7)
        }
        shareLiveButton!!.setOnClickListener { shareLiveLink() }
        topBar.addView(shareLiveButton)
        // v6.14: END aur GO LIVE ka ek hi button (Askar) — preview
        // me ● GO LIVE dabane par title sheet khulti hai; live shuru
        // hote hi wahi button END ban jata hai (updateLiveTopButtons)
        // aur END par English confirm aata hai — End live? Cancel /
        // End, taaki galti se dabne par live band na ho.
        liveGoButton = topPill("● GO LIVE", redBg, Color.WHITE, 13f, 104).apply {
            background = roundedBg(redBg, 12)
        }
        liveGoButton!!.setOnClickListener {
            if (!isLiveSessionActive()) {
                goLiveNow()
                return@setOnClickListener
            }
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle("End live?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("End") { _, _ ->
                    // v6.16: pehle THANKS FOR WATCHING animation
                    // (stream me bhi), phir live band
                    if ((::camera.isInitialized && camera.isStreaming) ||
                        streamStarting) showEndAnimationThenStop()
                    else exitLiveToHome()
                }.show()
        }
        topBar.addView(liveGoButton)
        updateLiveTopButtons() // v6.14: live ho to wahi button END
        // v6.14: 3 dot wala button hata (Askar) — wahi menu baayein
        // Quick button se khulta hai, isliye kuch khoya nahi.
        // v6.11: bar unchi ki — Camera Studio + timer dono pure dikhein
        place(topBar, Gravity.TOP or Gravity.START, 0, 0, 0, 0,
            FrameLayout.LayoutParams.MATCH_PARENT, dp(58))
        liveControlViews.remove(topBar) // full view me bar alag se chhupe
        liveStatusBar = null
        updateLiveStatusBar()

        // ---------- Baayein sirf Quick + T/B (v6.5) ----------
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        leftPanelRef = leftCol
        val quickBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBg(navyBg, 12, Color.argb(36, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(44))
            isClickable = true
            setOnClickListener { showMoreMenu() }
        }
        quickBtn.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_live_quick)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        quickBtn.addView(TextView(this).apply {
            text = "Quick"; setTextColor(Color.WHITE); textSize = 13f
            typeface = fontBold; gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(7), 0, 0, 0)
        })
        leftCol.addView(quickBtn)
        fun tbBtn(letter: String, onClick: () -> Unit): Button =
            Button(this).apply {
                text = letter; setTextColor(Color.rgb(255, 198, 26)); textSize = 16f
                typeface = fontBold; isAllCaps = false; includeFontPadding = false
                minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                background = roundedBg(navyBg, 12, Color.argb(36, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                    .apply { topMargin = dp(8) }
                setOnClickListener { onClick() }
            }
        // T = team full scoreboard 4 second, B = sirf batsman
        // card 4 second (Askar v6.49: B par bowler card bilkul
        // nahi). Dobara dabane par turant band.
        leftCol.addView(tbBtn("T") {
            showScorecard = !showScorecard
            val token = ++scorecardToken
            refreshOverlay() // v7.4: toast scoreboard par chipakta tha, hata diya
            if (showScorecard) stripHandler.postDelayed({
                if (token == scorecardToken && showScorecard) {
                    showScorecard = false; refreshOverlay()
                }
            }, 4_000)
        })
        leftCol.addView(tbBtn("B") {
            val now = System.currentTimeMillis()
            val visible = now < (autoCardUntil["batsman"] ?: 0L)
            if (visible) {
                autoCardUntil["batsman"] = 0L
            } else {
                // v6.49: B par SIRF batsman card. Us pal auto bowler
                // card dikh raha ho to woh bhi hat jayega; auto card
                // ke apne niyam (naya bowler/wicket) waise hi rahenge.
                autoCardUntil["bowler"] = 0L
                autoCardUntil["return"] = 0L
                autoCardUntil["batsman"] = now + 4_000
                stripHandler.postDelayed({ refreshOverlay() }, 4_200)
            }
            refreshOverlay()
        })
        place(leftCol, Gravity.TOP or Gravity.START, 16, 96, 0, 0)

        // Detail line ab PREVIEW chip ke andar hai (v7.0 file).

        // ---------- Strip ke upar sirf Zoom (v6.15) ----------
        // Flip upar Mic ke paas chala gaya (Askar photo).
        val flipZoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        zoomButtonRef = Button(this).apply {
            text = "${zoomLabel(selectedZoom)}x \u25BE"
            setTextColor(Color.rgb(255, 198, 26)); textSize = 13f
            typeface = fontBold
            isAllCaps = false; includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = roundedBg(navyBg, 22, Color.argb(36, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(44))
            setOnClickListener { showZoomOptions() }
        }
        flipZoomRow.addView(zoomButtonRef)
        // v6.98: strip neeche (frame 90.5%) gayi, zoom pill
        // uske theek upar — dhake bhi na, beech me latke bhi na.
        place(flipZoomRow, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            0, 0, 0, 96)

        // ---------- Daayein REPLAY + neela BALL ----------
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        rightColRef = rightCol
        swipeHidden = false
        fun sideBtn(iconRes: Int, text: String, bg: Int,
                    w: Int, h: Int, size: Float): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = roundedBg(bg, 12, Color.argb(36, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(dp(w), dp(h))
                isClickable = true
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    if (text == "REPLAY") replayBtnIconRef = this
                })
                addView(TextView(this@MainActivity).apply {
                    this.text = text; setTextColor(Color.WHITE); textSize = size
                    typeface = fontBold; includeFontPadding = false
                    setPadding(dp(7), 0, 0, 0)
                    if (text == "REPLAY") replayBtnTextRef = this
                    if (text == "BALL") ballBtnTextRef = this
                })
            }
        // v6.29: dono button thoda-thoda chote (148x54 -> 132x48),
        // ek jitni size. Replay chalte samay wahi button laal
        // LIVE banega — dabate hi seedha live wapas.
        val replayBtn = sideBtn(R.drawable.ic_live_replay, "REPLAY",
            navyBg, 112, 44, 13f)
        replayBtnRef = replayBtn
        replayBtn.setOnClickListener {
            if (replayPlaying) {
                endReplayPlayback()
                toast("🔴 LIVE")
            } else playReplay()
        }
        rightCol.addView(replayBtn)
        val ballBtn = sideBtn(R.drawable.ic_live_ball, "BALL",
            blueBg, 112, 44, 13f).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
        }
        ballBtnRef = ballBtn
        ballBtn.setOnClickListener {
            // v6.7: BALL = gend save (pehle 3 sec + baad 3 sec).
            // Save hote hi button hara + tick (updateReplayBallButtons).
            markBallForReplay()
        }
        rightCol.addView(ballBtn)
        updateReplayBallButtons()
        // v6.10: wahi daayein side, side ke beech se thoda upar —
        // screen ke beech me nahi (Askar)
        // v7.0 file: right side upar se 144 par REPLAY/BALL
        place(rightCol, Gravity.TOP or Gravity.END, 0, 144, 16, 0)


        // v6.11: live shuru hone par bada 3-2-1 countdown, beech me
        countdownText = TextView(this).apply {
            textSize = 120f; setTextColor(Color.WHITE); typeface = fontBold
            gravity = Gravity.CENTER; includeFontPadding = true
            setShadowLayer(18f, 0f, 4f, Color.BLACK)
            visibility = View.GONE
        }
        place(countdownText!!, Gravity.CENTER, 0, 0, 0, 0)
        liveControlViews.remove(countdownText!!)
    }

    private fun toggleMic() {
        if (::camera.isInitialized) {
            if (camera.isAudioMuted) camera.enableAudio()
            else { camera.disableAudio(); micLevelTarget = 0f; micLevelShown = 0f }
            updateLiveStatusBar()
            toast(if (camera.isAudioMuted) "Mic Off" else "Mic On")
        }
    }

    /** v6.53 (Askar): Camera Off = camera sach me band.
     *  Preview me preview band, live me video mute (stream par
     *  kaala, awaaz chalti rahegi). On dabane par camera wapas. */
    private fun toggleCameraVideo() {
        if (!::camera.isInitialized) return
        cameraUserOff = !cameraUserOff
        cameraVideoOn = !cameraUserOff
        try {
            if (cameraUserOff) {
                // Pehle kaala parda, phir mute/stop — ek frame bhi
                // purana video nahi dikhega. Live me stream par
                // muteVideo se kaala jayega, awaaz chalti rahegi.
                cameraBlackView?.visibility = View.VISIBLE
                camera.glInterface.muteVideo()
                if (!camera.isStreaming && !camera.isRecording)
                    camera.stopPreview()
            } else {
                camera.glInterface.unMuteVideo()
                if (!camera.isStreaming && !camera.isOnPreview)
                    startPreview()
                ensureFilter(); refreshOverlay(); applyCameraSettings()
                cameraBlackView?.visibility = View.GONE
            }
        } catch (_: Exception) {
            // Galti ho tab bhi parda halat ke hisaab se rahe.
            cameraBlackView?.visibility =
                if (cameraUserOff) View.VISIBLE else View.GONE
        }
        toast(if (cameraVideoOn) "Camera ON" else "Camera OFF")
    }

    private fun switchCameraNow() {
        try {
            camera.switchCamera()
            selectedZoom = 1f
            zoomButtonRef?.text = "1x \u25BE"
            zoomButtonRef?.postDelayed({
                selectedZoom = 1f; updateLiveStatusBar(); applyCameraSettings()
            }, 700)
            toast("Camera flip")
        } catch (e: Exception) { toast("Camera switch failed") }
    }

    private fun goLiveNow() {
        if (isLiveSessionActive()) { updateLiveTopButtons(); return }
        if (!requireYouTubeForGoLive(fromLive = true)) return
        // v6.10: preview ke GO LIVE par title sheet; START LIVE par
        // YouTube broadcast (connected ho to) ya manual key live.
        showLiveSetupSheet {
            when {
                pendingGoLiveUseYouTube -> startYouTubeBroadcast()
                pendingGoLiveUseFacebook -> startFacebookBroadcast()
                else -> toggleStream()
            }
        }
    }


    private var zoomButtonRef: Button? = null

    private fun zoomLabel(z: Float): String =
        if (z == z.toInt().toFloat()) z.toInt().toString()
        else String.format(Locale.US, "%.1f", z)

    /** Physical back lenses with zoom ratio vs main (~24mm equiv) lens.
     *  v4.6: pehle setZoom sirf main lens par digital crop karta tha,
     *  telescope/telephoto lens khulta hi nahi tha. Ab asal physical
     *  tele lens openPhysicalCamera se khulta hai. */
    private fun physicalLenses(): List<Pair<String, Float>> {
        return try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val out = mutableListOf<Pair<String, Float>>()
            for (id in cm.cameraIdList) {
                val ch = cm.getCameraCharacteristics(id)
                if (ch.get(CameraCharacteristics.LENS_FACING) !=
                    CameraCharacteristics.LENS_FACING_BACK) continue
                val focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    ?.firstOrNull() ?: continue
                val sensor = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                    ?: continue
                val diag = kotlin.math.sqrt(
                    (sensor.width * sensor.width + sensor.height * sensor.height).toDouble())
                if (diag <= 0) continue
                val equiv = focal * 43.27 / diag
                out.add(id to (equiv / 24.0).toFloat())
            }
            out.sortedBy { it.second }
        } catch (_: Exception) { emptyList() }
    }

    private fun zoomSupported(z: Float): Boolean {
        if (z == 1f) return true
        val lenses = physicalLenses()
        if (z < 1f) {
            // 0.5x tabhi jab asal ultra-wide lens ho ya zoom range neeche jaye
            if (lenses.any { it.second <= 0.75f }) return true
            val range = try {
                if (::camera.isInitialized) camera.zoomRange else null
            } catch (_: Exception) { null }
            return range != null && range.lower <= z
        }
        if (lenses.any { it.second >= z * 0.8f }) return true
        val range = try {
            if (::camera.isInitialized) camera.zoomRange else null
        } catch (_: Exception) { null }
        return range != null && range.upper >= z
    }

    private fun applyZoom(z: Float) {
        try {
            val lenses = physicalLenses()
            val main = lenses.minByOrNull { kotlin.math.abs(it.second - 1f) }
            var note = ""
            if (z < 1f) {
                val wide = lenses.filter { it.second <= 0.75f }
                    .maxByOrNull { it.second }
                if (wide != null && Build.VERSION.SDK_INT >= 28) {
                    if (camera.currentCameraId != wide.first)
                        camera.openPhysicalCamera(wide.first)
                    zoomButtonRef?.postDelayed({
                        try { camera.setZoom(1f) } catch (_: Exception) {}
                    }, 350)
                    note = "ultra-wide lens"
                } else {
                    val r = camera.zoomRange
                    if (r.lower > z) { toast("0.5x not supported"); return }
                    camera.setZoom(z.coerceIn(r.lower, r.upper))
                }
            } else if (z == 1f) {
                if (main != null && Build.VERSION.SDK_INT >= 28 &&
                    camera.currentCameraId != main.first) {
                    camera.openPhysicalCamera(main.first)
                    note = "main lens"
                }
                camera.setZoom(1f)
            } else {
                val lens = lenses.filter { it.second <= z * 1.15f }
                    .maxByOrNull { it.second }
                if (lens != null && lens.second > 1.4f &&
                    Build.VERSION.SDK_INT >= 28) {
                    if (camera.currentCameraId != lens.first)
                        camera.openPhysicalCamera(lens.first)
                    val crop = (z / lens.second).coerceAtLeast(1f)
                    zoomButtonRef?.postDelayed({
                        try { camera.setZoom(crop) } catch (_: Exception) {}
                    }, 350)
                    note = "telephoto lens"
                } else {
                    val r = camera.zoomRange
                    camera.setZoom(z.coerceIn(r.lower, r.upper))
                    note = "digital zoom"
                }
            }
            selectedZoom = z
            zoomButtonRef?.text = "${zoomLabel(z)}x \u25BE"
            toast("Zoom ${zoomLabel(z)}x" + if (note.isNotBlank()) " ($note)" else "")
        } catch (e: Exception) {
            toast("Zoom not supported")
        }
    }

    private fun showZoomOptions() {
        // v6.7: andar chhote-chhote button do line me, chuna hua peela.
        // 0.5x se 10x — jo phone sach me na kar sake wo nahi dikhega
        val options = listOf(0.5f, 1f, 2f, 3f, 5f, 10f)
            .filter { zoomSupported(it) }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 25, 47))
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        layout.addView(TextView(this).apply {
            text = "Zoom"; setTextColor(Color.WHITE); textSize = 19f
            typeface = fontBold; includeFontPadding = false
            setPadding(0, 0, 0, dp(12))
        })
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(layout).create()
        options.chunked(3).forEach { chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            chunk.forEach { z ->
                val chosen = z == selectedZoom
                row.addView(Button(this).apply {
                    text = zoomLabel(z) + "x" + if (chosen) "  \u2713" else ""
                    setTextColor(if (chosen) Color.BLACK else Color.WHITE)
                    textSize = 16f; typeface = fontBold; isAllCaps = false
                    includeFontPadding = false
                    minWidth = 0; minimumWidth = 0
                    minHeight = 0; minimumHeight = 0
                    background = GradientDrawable().apply {
                        setColor(if (chosen) yellow else Color.rgb(10, 28, 49))
                        cornerRadius = dp(16).toFloat()
                        if (!chosen) setStroke(dp(1), Color.rgb(39, 67, 95))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        0, dp(54), 1f).apply {
                        marginStart = dp(4); marginEnd = dp(4)
                        bottomMargin = dp(8)
                    }
                    setOnClickListener { dialog.dismiss(); applyZoom(z) }
                })
            }
            // Line me 3 se kam hon to jagah barabar rakho
            repeat(3 - chunk.size) {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
                        .apply { marginStart = dp(4); marginEnd = dp(4) }
                })
            }
            layout.addView(row)
        }
        dialog.show()
    }

    private fun showBallScoring() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(navy); setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        layout.addView(label("🏏 Ball-by-ball score", 18f, yellow))
        layout.addView(label(
            if (chConnected) "CricHeroes auto-score ON"
            else "${state.teamName} ${state.runs}/${state.wickets} (${state.oversText} ov)",
            14f, Color.WHITE, bold = false))
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog).setView(layout).create()
        listOf("0", "1", "2", "3", "4", "6", "W", "WD", "NB").chunked(5).forEach { chunk ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { code ->
                row.addView(Button(this).apply {
                    text = code; textSize = 17f; setTextColor(Color.WHITE)
                    setTypeface(typeface, Typeface.BOLD)
                    background = GradientDrawable().apply {
                        setColor(when (code) {
                            "4", "6" -> Color.rgb(160, 110, 10)
                            "W" -> Color.rgb(220, 38, 38)
                            else -> Color.rgb(18, 54, 94)
                        }); cornerRadius = dp(10).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginEnd = dp(4); topMargin = dp(4) }
                    setOnClickListener { applyBall(code); dialog.dismiss() }
                })
            }
            layout.addView(row)
        }
        dialog.show()
    }



    /**
     * v7.8 (Askar file strip-design_12_bur4.html, asset me
     * byte-to-byte): Strip Design page file jaisa exact —
     * bg #070d1d padding 16, upar gol back 40 (#141d36) +
     * "Strip Design" 22 + "5 designs" #afb8d0, neeche hamesha
     * 2-2 card grid gap 12 (akeli aakhri strip aadhi jagah
     * me), card #111b33, kinari 2 #24345a, chuni hui par
     * peeli #ffc61a kinari, radius 16, padding 18/8. Card me
     * sirf strip preview hai — naam/button file me nahi hai.
     * Preview asal strip ka hai: match juda ho to asal live
     * score, na ho to khali saaf strip; file ka sample score
     * (UMRANI 11, 68/6) app me nahi jata. Card dabate hi
     * wahi strip lagti hai aur chunav save ho jata hai.
     * Kul 5 strip: CricCast Default, Blue, Purple,
     * Black-Red, Green (design 15, 19, 16, 17, 18).
     */
    private fun showStripDesignPanel() {
        ensureBlueStripWebView()
        updateBlueStripData(force = true)
        val pageBg = Color.rgb(7, 13, 29)        // #070d1d
        val backBg = Color.rgb(20, 29, 54)       // #141d36
        val cardBg = Color.rgb(17, 27, 51)       // #111b33
        val cardBorder = Color.rgb(36, 52, 90)   // #24345a
        val accent = Color.rgb(255, 198, 26)     // #ffc61a
        val countText = Color.rgb(175, 184, 208) // #afb8d0
        val pageNames = listOf(
            "CricCast Default", "Blue", "Purple", "Black-Red", "Green")
        // Asal score ho to wahi, warna khali saaf strip
        val previewState = if (state.scoreStarted) state else ScoreState()
        // File me strip ki unchai card ki chaudi ka 9% (9cqw)
        val screenWdp = resources.displayMetrics.widthPixels /
            resources.displayMetrics.density
        val cardWdp = (screenWdp - 32f - 12f) / 2f
        val stripHdp = (cardWdp * 0.09f).toInt().coerceAtLeast(24)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBg)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(root).create()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 24f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER; includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(backBg)
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            isClickable = true; isFocusable = true
            contentDescription = "Back"
            setOnClickListener { dialog.dismiss() }
        })
        header.addView(TextView(this).apply {
            text = "Strip Design"; textSize = 22f
            setTextColor(Color.WHITE); typeface = fontBold
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = dp(12) }
        })
        header.addView(TextView(this).apply {
            text = StripRenderer.STRIP_DESIGN_ORDER.size.toString() + " designs"
            textSize = 16f; setTextColor(countText)
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(12) }
        })
        // v9.5 (Askar): page par × kat/close button bhi.
        header.addView(TextView(this).apply {
            text = "×"; textSize = 26f; setTextColor(Color.WHITE)
            typeface = fontBold
            gravity = Gravity.CENTER; includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(backBg)
                setStroke(dp(1), cardBorder)
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            isClickable = true; isFocusable = true
            contentDescription = "Close"
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(header)

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        // v7.9: card dabane par page band nahi hoga — strip wahi
        // lagegi, peeli kinari nayi chuni strip par aa jayegi.
        val designCards = mutableMapOf<Int, LinearLayout>()
        val designNameViews = mutableMapOf<Int, TextView>()
        StripRenderer.STRIP_DESIGN_ORDER.chunked(2).forEachIndexed { rowIdx, rowDesigns ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (rowIdx > 0) topMargin = dp(12) }
            }
            rowDesigns.forEachIndexed { colIdx, i ->
                val pos = rowIdx * 2 + colIdx
                val chosen = i == stripDesign
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(cardBg); cornerRadius = dp(16).toFloat()
                        setStroke(dp(2), if (chosen) accent else cardBorder)
                    }
                    setPadding(dp(8), dp(18), dp(8), dp(12))
                    layoutParams = LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { if (colIdx > 0) marginStart = dp(12) }
                    isClickable = true; isFocusable = true
                    contentDescription = pageNames[pos] +
                        if (chosen) " selected" else ""
                    setOnClickListener {
                        pickStripDesign(i)
                        designCards.forEach { (d, c) ->
                            val sel = d == stripDesign
                            c.background = GradientDrawable().apply {
                                setColor(cardBg)
                                cornerRadius = dp(16).toFloat()
                                setStroke(dp(2),
                                    if (sel) accent else cardBorder)
                            }
                            val posOfD = StripRenderer
                                .STRIP_DESIGN_ORDER.indexOf(d)
                            designNameViews[d]?.apply {
                                text = (if (sel) "✓ " else "") +
                                    pageNames[posOfD]
                                setTextColor(
                                    if (sel) accent else Color.WHITE)
                            }
                            c.contentDescription = pageNames[posOfD] +
                                if (sel) " selected" else ""
                        }
                    }
                }
                val previewImage = ImageView(this).apply {
                    setImageBitmap(
                        StripRenderer.renderStripDesignPreview(i, previewState))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(stripHdp))
                }
                card.addView(previewImage)
                // v9.5 (Askar): har card par strip ka naam.
                val nameView = TextView(this).apply {
                    text = (if (chosen) "✓ " else "") + pageNames[pos]
                    textSize = 15f; typeface = fontBold
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTextColor(if (chosen) accent else Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                }
                designNameViews[i] = nameView
                card.addView(nameView)
                if (i == 19) {
                    // Blue strip ka bitmap asal score se banta hai;
                    // page khulte hi update chalta hai, capture ke
                    // baad preview taza karo taaki purana/sample
                    // naam (MARUDI jaisa) card par na rahe — asal
                    // score ya khali saaf strip hi dikhe.
                    listOf(800L, 2000L).forEach { delay ->
                        previewImage.postDelayed({
                            if (previewImage.isAttachedToWindow) {
                                previewImage.setImageBitmap(
                                    StripRenderer
                                        .renderStripDesignPreview(
                                            i, previewState))
                            }
                        }, delay)
                    }
                }
                designCards[i] = card
                row.addView(card)
            }
            // Akeli aakhri strip aadhi jagah mein rahegi (file jaisa)
            if (rowDesigns.size == 1) {
                row.addView(android.view.View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginStart = dp(12) }
                })
            }
            grid.addView(row)
        }
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(grid)
        })
        dialog.show()
        registerNoticeHost(dialog)
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(pageBg))
        dialog.window?.setLayout(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT)
    }


    /**
     * v6.31 (Askar approved design): Template dabane par sirf naam
     * ki list nahi — chaaron design apni score strip ki photo ke
     * saath. Chune hue par peeli kinari, ✓ aur Selected; photo
     * dabate hi wahi design lag jata hai, chunav save rehta hai.
     */
    private fun showTemplatePhotoChooser(
        title: String, names: List<String>, photos: List<Bitmap>,
        selected: Int, onPick: (Int) -> Unit) {
        val bgSheet = Color.rgb(7, 22, 41)
        val cardBg = Color.rgb(16, 37, 65)
        val fieldBorder = Color.rgb(39, 67, 95)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(bgSheet); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), fieldBorder)
            }
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        layout.addView(label(title, 22f, Color.WHITE)
            .apply { setPadding(0, 0, 0, 0) })
        layout.addView(label("Tap a photo to choose", 14f, muted, bold = false)
            .apply { setPadding(0, dp(2), 0, dp(4)) })
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(ScrollView(this).apply { addView(layout) }).create()
        names.forEachIndexed { i, name ->
            val chosen = i == selected
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(cardBg); cornerRadius = dp(16).toFloat()
                    setStroke(dp(if (chosen) 2 else 1),
                        if (chosen) yellow else fieldBorder)
                }
                setPadding(dp(14), dp(12), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
                isClickable = true
                isFocusable = true
            }
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(TextView(this).apply {
                text = if (chosen) "✓" else ""
                gravity = Gravity.CENTER
                setTextColor(Color.BLACK); textSize = 16f; typeface = fontBold
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (chosen) setColor(yellow)
                    else {
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(2), muted)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            })
            head.addView(label(name, 17f, Color.WHITE).apply {
                setPadding(dp(10), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (chosen) head.addView(label("Selected", 14f, yellow)
                .apply { setPadding(0, 0, 0, 0) })
            card.addView(head)
            card.addView(ImageView(this).apply {
                setImageBitmap(photos[i])
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply {
                    setColor(Color.rgb(4, 18, 44)); cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), if (chosen) yellow else fieldBorder)
                }
                setPadding(dp(4), dp(4), dp(4), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            })
            card.setOnClickListener {
                onPick(i)
                dialog.dismiss()
            }
            layout.addView(card)
        }
        dialog.show()
        registerNoticeHost(dialog)
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        dialog.window?.setLayout(
            minOf(dp(460), (w * 0.94f).toInt()),
            minOf(LinearLayout.LayoutParams.WRAP_CONTENT, (h * 0.92f).toInt()))
        dialog.window?.setGravity(Gravity.CENTER)
    }

    private fun pickStripDesign(i: Int) {
        stripDesign = i.coerceIn(0, StripRenderer.STRIP_DESIGN_NAMES.size - 1)
        StripRenderer.stripDesign = stripDesign
        if (stripDesign == 19) {
            ensureBlueStripWebView()
            updateBlueStripData(force = true)
        }
        prefs().edit().putInt("strip_design", stripDesign).apply()
        savePrefs()
        refreshOverlay()
        toast("Strip selected \u00B7 " + StripRenderer.STRIP_DESIGN_NAMES[stripDesign])
    }


    /**
     * Manual player-card data (v2.2). Career stats are not available from
     * CricHeroes parsing, so they are typed here; blank = "-" on the card.
     * OUT name/runs/balls and BOWLER RETURN overs/runs/wkts/econ come from
     * the live score automatically.
     */

    /** CricCast Studio panel (v4.5, Askar ki bheji photo jaisa setup):
     *  title + X, pill rows, 3x2 bade button grid, Live section. */
    private fun showMoreMenu() {
        // v6.99: Askar ki Studio Panel file exact — #08182d,
        // padding 18, gap 10, peela #ffc61a.
        val navy = Color.rgb(8, 24, 45) // #08182d
        val inset = Color.rgb(14, 33, 59) // #0e213b
        val borderC = Color.rgb(42, 74, 112) // #2a4a70
        val panelYellow = Color.rgb(255, 198, 26) // #ffc61a
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(navy); cornerRadius = dp(22).toFloat()
                setStroke(dp(1), borderC)
            }
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                addView(layout)
            }).create()
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))

        fun rounded(fill: Int, stroke: Int? = null, radius: Int = 14) =
            GradientDrawable().apply {
                setColor(fill); cornerRadius = dp(radius).toFloat()
                if (stroke != null) setStroke(dp(1), stroke)
            }
        fun section(title: String) {
            // File h2: 16px #ffc61a, upar 6 + gap 10, neeche gap 10
            layout.addView(label(title, 16f, panelYellow).apply {
                typeface = fontBold
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(16); bottomMargin = dp(10) }
            })
        }
        fun divider() {
            layout.addView(View(this).apply {
                setBackgroundColor(Color.argb(80, 39, 67, 95))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                ).apply { topMargin = dp(12); bottomMargin = dp(2) }
            })
        }
        // Pill row: gol-kon wala inset box, daayein peeli pill me haalat.
        fun pillRow(title: String, pill: String,
                    onClick: () -> Unit): TextView {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.TRANSPARENT, borderC, 12)
                setPadding(dp(16), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
                ).apply { bottomMargin = dp(10) }
                isClickable = true
                setOnClickListener { onClick() }
            }
            r.addView(TextView(this).apply {
                text = title; setTextColor(Color.WHITE); textSize = 16f
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val pillView = TextView(this).apply {
                text = pill; setTextColor(panelYellow); textSize = 14f
                typeface = fontBold; gravity = Gravity.CENTER
                background = rounded(Color.TRANSPARENT, borderC, 20)
                setPadding(dp(14), dp(5), dp(14), dp(5))
            }
            r.addView(pillView)
            layout.addView(r)
            return pillView
        }
        // v6.15 (Askar): on/off dabane par screen wahi rukegi —
        // pehle menu band hokar top se khulta tha. Ab wahi row
        // par ON/OFF badal jata hai, scroll hilta hi nahi.
        // File wala toggle: track 46x26, on peela/gola #08182d,
        // off track #2a3f5c gola #c5d3e6. Row h58 radius 12.
        fun toggleRow(title: String, checked: Boolean,
                      onTap: (() -> Unit)? = null,
                      onChange: (Boolean) -> Unit) {
            var state = checked
            val track = FrameLayout(this)
            val knob = View(this)
            fun paint() {
                track.background = rounded(
                    if (state) panelYellow else Color.rgb(42, 63, 92),
                    null, 13)
                knob.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (state) navy
                        else Color.rgb(197, 211, 230))
                }
                knob.layoutParams = FrameLayout.LayoutParams(dp(20), dp(20),
                    Gravity.CENTER_VERTICAL or
                        if (state) Gravity.END else Gravity.START
                ).apply {
                    if (state) marginEnd = dp(3) else marginStart = dp(3)
                }
            }
            track.layoutParams = LinearLayout.LayoutParams(dp(46), dp(26))
            track.addView(knob)
            paint()
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.TRANSPARENT, borderC, 12)
                setPadding(dp(16), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
                ).apply { bottomMargin = dp(10) }
                isClickable = true
                setOnClickListener {
                    if (onTap != null) onTap()
                    else {
                        state = !state; onChange(state); paint()
                    }
                }
            }
            r.addView(TextView(this).apply {
                text = title; setTextColor(Color.WHITE); textSize = 16f
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            r.addView(track)
            layout.addView(r)
        }
        fun switchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            toggleRow(title, checked, null, onChange)
        }
        fun navRow(title: String, action: String = "›", onClick: () -> Unit) {
            pillRow(title, action, onClick)
        }

        // ---- Title: CricCast Studio + X ----
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this).apply {
            text = "CricCast Studio"; setTextColor(Color.WHITE); textSize = 23f
            typeface = fontBold
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        titleRow.addView(TextView(this).apply {
            text = "×"; setTextColor(Color.WHITE); textSize = 24f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), borderC)
            }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        })
        layout.addView(titleRow)

        // ---- CricHeroes Live (file me sabse upar) ----
        section("CricHeroes Live")
        val linkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val scoreWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(64), 1.9f)
                .apply { marginEnd = dp(8) }
        }
        val scoreLinkInput = input("https://chshare.link/scorecard/…",
            prefs().getString("cricheroes", "") ?: "").apply {
            textSize = 14f
            background = rounded(Color.rgb(20, 54, 94),
                Color.rgb(122, 116, 62), 18)
            setPadding(dp(14), 0, dp(46), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
        }
        scoreWrap.addView(scoreLinkInput)
        scoreWrap.addView(Button(this).apply {
            text = "✕"; textSize = 15f; typeface = fontBold
            setTextColor(Color.WHITE); isAllCaps = false
            includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = rounded(Color.rgb(52, 84, 122), null, 18)
            setPadding(0, 0, 0, 0)
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36),
                Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(8) }
            setOnClickListener {
                scoreLinkInput.setText("")
                prefs().edit().putString("cricheroes", "").apply()
                if (::chInput.isInitialized) chInput.setText("")
            }
        })
        linkRow.addView(scoreWrap)
        linkRow.addView(Button(this).apply {
            text = "PASTE"; textSize = 15f; typeface = fontBold
            setTextColor(panelYellow); isAllCaps = false
            includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = rounded(Color.rgb(7, 22, 44), panelYellow, 18)
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f)
                .apply { marginEnd = dp(8) }
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager
                val clip = cm.primaryClip?.getItemAt(0)?.text
                    ?.toString()?.trim() ?: ""
                if (clip.isBlank()) toast("Copy match link first")
                else scoreLinkInput.setText(clip)
            }
        })
        linkRow.addView(Button(this).apply {
            text = "CONNECT"; textSize = 15f; typeface = fontBold
            setTextColor(navy); isAllCaps = false
            includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = rounded(panelYellow, null, 18)
            layoutParams = LinearLayout.LayoutParams(0, dp(64), 1.25f)
            setOnClickListener {
                val link = scoreLinkInput.text.toString().trim()
                if (link.isBlank()) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                        as ClipboardManager
                    val clip = cm.primaryClip?.getItemAt(0)?.text
                        ?.toString() ?: ""
                    if (clip.isBlank()) toast("Paste match link first")
                    else scoreLinkInput.setText(clip)
                } else {
                    prefs().edit().putString("cricheroes", link).apply()
                    if (::chInput.isInitialized) chInput.setText(link)
                    dialog.dismiss()
                    connectCricHeroes(link)
                }
            }
        })
        layout.addView(linkRow)

        // ---- Quick Controls grid 3x2 (file exact) ----
        // off: #0e213b/#223c5e, icon+state #9fb3cc
        // on:  #1b2b33/#8a7428, icon+state #ffc61a, naam safed
        fun gridItem(parent: LinearLayout, iconRes: Int, name: String,
                     state: String, on: Boolean,
                     onClick: () -> Unit): (Boolean) -> Unit {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(
                    if (on) Color.rgb(27, 43, 51) else inset,
                    if (on) Color.rgb(138, 116, 40)
                    else Color.rgb(34, 60, 94), 12)
                layoutParams = LinearLayout.LayoutParams(
                    0, dp(80), 1f).apply {
                    marginStart = dp(4); marginEnd = dp(4)
                    bottomMargin = dp(8)
                }
                isClickable = true
                setOnClickListener { onClick() }
            }
            val icon = ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(if (on) panelYellow
                    else Color.rgb(159, 179, 204))
                contentDescription = name
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            }
            col.addView(icon)
            val nameView = TextView(this).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium",
                    Typeface.NORMAL)
                gravity = Gravity.CENTER; includeFontPadding = false
                setPadding(0, dp(4), 0, 0)
            }
            col.addView(nameView)
            val stateView = TextView(this).apply {
                text = state
                setTextColor(if (on) panelYellow
                    else Color.rgb(159, 179, 204))
                textSize = 11f; gravity = Gravity.CENTER
                includeFontPadding = false
            }
            col.addView(stateView)
            parent.addView(col)
            return { nowOn ->
                col.background = rounded(
                    if (nowOn) Color.rgb(27, 43, 51) else inset,
                    if (nowOn) Color.rgb(138, 116, 40)
                    else Color.rgb(34, 60, 94), 12)
                icon.setColorFilter(if (nowOn) panelYellow
                    else Color.rgb(159, 179, 204))
                stateView.setTextColor(if (nowOn) panelYellow
                    else Color.rgb(159, 179, 204))
                stateView.text = if (nowOn) "On" else "Off"
            }
        }
        fun gridRow(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        section("Quick Controls")
        val flashOn = ::camera.isInitialized && camera.isLanternEnabled
        val row1 = gridRow()
        lateinit var flashUpdate: (Boolean) -> Unit
        flashUpdate = gridItem(row1, R.drawable.ic_qc_flash, "Flash",
            if (flashOn) "On" else "Off", flashOn) {
            try {
                if (camera.isLanternEnabled) camera.disableLantern()
                else camera.enableLantern()
            } catch (e: Exception) { toast("Flash not supported") }
            flashUpdate(::camera.isInitialized && camera.isLanternEnabled)
        }
        gridItem(row1, R.drawable.ic_live_templates, "Design", "Open", false) {
            showStripDesignPanel()
        }
        lateinit var stripUpdate: (Boolean) -> Unit
        stripUpdate = gridItem(row1, R.drawable.ic_qc_strip, "Strip",
            if (stripOn) "On" else "Off", stripOn) {
            stripOn = !stripOn; refreshOverlay(); stripUpdate(stripOn)
        }
        layout.addView(row1)
        val row2 = gridRow()
        gridItem(row2, R.drawable.ic_qc_view, "View",
            if (fullscreenControls) "Normal" else "Full", !fullscreenControls) {
            fullscreenControls = !fullscreenControls
            liveControlViews.forEach {
                it.visibility = if (fullscreenControls) View.GONE else View.VISIBLE
            }
            leftPanelRef?.let { col ->
                col.visibility = View.VISIBLE
                for (i in 1 until col.childCount) {
                    col.getChildAt(i).visibility =
                        if (fullscreenControls) View.GONE else View.VISIBLE
                }
            }
            topBarRef?.let { bar ->
                for (i in 0 until bar.childCount) {
                    val child = bar.getChildAt(i)
                    child.visibility = when {
                        fullscreenControls -> View.INVISIBLE
                        child === liveIndicatorBoxRef && !setLiveIndicator ->
                            View.GONE
                        child === shareLiveButton && !isLiveSessionActive() ->
                            View.GONE
                        else -> View.VISIBLE
                    }
                }
            }
            if (::statusText.isInitialized) {
                statusText.visibility =
                    if (!fullscreenControls && setLiveIndicator)
                        View.VISIBLE else View.GONE
            }
            toast(if (fullscreenControls)
                "Full screen — tap Quick to exit" else "Controls back")
            dialog.dismiss()
        }
        // v8.5 (Askar): Comments button hata, uski jagah
        // Monetization asal on/off (wahi setting jo live
        // banate time YouTube par lagti hai).
        lateinit var monetUpdate: (Boolean) -> Unit
        val monetOn = prefs().getBoolean("monetization", false)
        monetUpdate = gridItem(row2, R.drawable.ic_qc_monetization,
            "Monetization", if (monetOn) "On" else "Off", monetOn) {
            val on = !prefs().getBoolean("monetization", false)
            prefs().edit().putBoolean("monetization", on).apply()
            monetUpdate(on)
            toast(if (on) "Monetization ON" else "Monetization OFF")
        }
        lateinit var camUpdate: (Boolean) -> Unit
        camUpdate = gridItem(row2, R.drawable.ic_nav_camera, "Camera",
            if (cameraVideoOn) "On" else "Off", cameraVideoOn) {
            toggleCameraVideo()
            camUpdate(cameraVideoOn)
        }
        layout.addView(row2)

                // ---- Web Link / Auto Review (file toggle rows) ----
        toggleRow("Web Link", webOverlayOn,
            onTap = { showWebOverlayPanel() }) {}
        switchRow("Auto Review", prefs().getBoolean("auto_review", true)) { on ->
            prefs().edit().putBoolean("auto_review", on).apply()
        }
        // v6.53 (Askar): Camera Filter menu me niche
        section("Camera Filter")
        val filterBtns = mutableListOf<Pair<Int, Button>>()
        fun paintFilters() {
            filterBtns.forEach { (mode, btn) ->
                val chosen = cameraFilterMode == mode
                btn.text = FILTER_NAMES[mode] + if (chosen) "  ✓" else ""
                btn.setTextColor(if (chosen) navy else Color.WHITE)
                btn.background = rounded(
                    if (chosen) panelYellow else inset,
                    if (chosen) null else Color.rgb(34, 60, 94), 12)
            }
        }
        FILTER_NAMES.chunked(3).forEach { chunk ->
            val fRow = gridRow()
            chunk.forEach { name ->
                val mode = FILTER_NAMES.indexOf(name)
                val btn = Button(this).apply {
                    textSize = 13.5f; typeface = fontBold; isAllCaps = false
                    includeFontPadding = false
                    minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
                    layoutParams = LinearLayout.LayoutParams(
                        0, dp(48), 1f).apply {
                        marginStart = dp(4); marginEnd = dp(4); bottomMargin = dp(8)
                    }
                    setOnClickListener {
                        cameraFilterMode = mode
                        applyCameraFilter()
                        toast("$name filter" + if (mode == 0) "" else " ON")
                        paintFilters()
                    }
                }
                filterBtns += mode to btn
                fRow.addView(btn)
            }
            layout.addView(fRow)
        }
        paintFilters()

        divider()

        // ---- Live ----
        section("Live")
        lateinit var liveIndPill: TextView
        liveIndPill = pillRow("Use live status indicator",
            if (setLiveIndicator) "On" else "Off") {
            setLiveIndicator = !setLiveIndicator
            saveCameraSettings(); applyCameraSettings()
            liveIndPill.text = if (setLiveIndicator) "On" else "Off"
        }
        var manualAuto = prefs().getBoolean("manual_score_auto", true)
        lateinit var manualPill: TextView
        manualPill = pillRow("Manual Score", if (manualAuto) "Auto" else "Manual") {
            manualAuto = !manualAuto
            prefs().edit().putBoolean("manual_score_auto", manualAuto).apply()
            manualPill.text = if (manualAuto) "Auto" else "Manual"
            if (manualAuto) toast("Auto score ON") else showBallScoring()
        }
        lateinit var saveVidPill: TextView
        saveVidPill = pillRow("Save video after streaming",
            if (setSaveVideo) "On" else "Off") {
            setSaveVideo = !setSaveVideo; saveCameraSettings()
            toast(if (setSaveVideo) "Video save ON"
                  else "Video save OFF")
            saveVidPill.text = if (setSaveVideo) "On" else "Off"
        }
                divider()

        // ---- Camera ----
        section("Camera")
                switchRow("Stabilization", setStabilization) { on ->
            setStabilization = on; saveCameraSettings()
            var ok = true
            if (::camera.isInitialized && on) {
                ok = try {
                    camera.enableVideoStabilization() ||
                        camera.enableOpticalVideoStabilization()
                } catch (_: Exception) { false }
                if (!ok) toast("Not supported")
            } else applyCameraSettings()
        }
        val focusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = rounded(inset, borderC, 16)
            setPadding(dp(16), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        focusRow.addView(TextView(this).apply {
            text = "Focus mode"; setTextColor(Color.WHITE); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        lateinit var focusSeekBox: LinearLayout
        focusRow.addView(chipRow(listOf("AF", "MF"), if (setFocusMF) 1 else 0) { i ->
            setFocusMF = i == 1; saveCameraSettings(); applyCameraSettings()
            focusSeekBox.visibility = if (setFocusMF) View.VISIBLE else View.GONE
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(150),
                LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        layout.addView(focusRow)
        // v6.15: MF chunne par seekbar wahi khule, screen top par na jaye
        focusSeekBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (setFocusMF) View.VISIBLE else View.GONE
        }
        layout.addView(focusSeekBox)
        run {
            focusSeekBox.addView(label("Manual focus (paas ← → door)", 13f, muted, bold = false))
            focusSeekBox.addView(SeekBar(this).apply {
                max = 100
                progress = (setFocusDistance * 10).toInt().coerceIn(0, 100)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) {
                        setFocusDistance = p / 10f
                        if (::camera.isInitialized) try {
                            camera.setFocusDistance(setFocusDistance)
                        } catch (_: Exception) {}
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) { saveCameraSettings() }
                })
            })
        }
        // v6.7: Camera Filter / Camera Pro yahan se hataye — filter
        // Quick menu me hi hai, do jagah nahi
        navRow("Camera Chroma Key",
            if (setChroma) "ON" else "OFF") {
            showChromaPanel()
        }
        divider()

                dialog.show()
        // Panel baayein taraf, screen se bahar nahi (photo jaisa).
        try {
            val w = resources.displayMetrics.widthPixels
            val h = resources.displayMetrics.heightPixels
            dialog.window?.setLayout(
                minOf(dp(416), (w * 0.52f).toInt()),
                LinearLayout.LayoutParams.MATCH_PARENT)
            dialog.window?.setGravity(Gravity.START or Gravity.CENTER_VERTICAL)
            dialog.window?.attributes = dialog.window?.attributes?.apply {
                x = (w * 0.08f).toInt()
            }
        } catch (_: Exception) {}
    }

    private fun settingsPanel(title: String): Pair<AlertDialog, LinearLayout> {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(28, 22, 13)); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.argb(140, 240, 193, 78))
            }
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        layout.addView(label(title, 18f, yellow))
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(ScrollView(this).apply { addView(layout) }).create()
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        return dialog to layout
    }

    /** v6.5 Web overlay panel: URL paste karo (Paste button), galat
     *  link ho to saaf English me batao, crash kabhi nahi. */
    private fun showWebOverlayPanel() {
        webOverlayBig = prefs().getBoolean("web_overlay_big", webOverlayBig)
        val (dialog, layout) = settingsPanel("Web Overlay")
        layout.addView(label(
            "Paste a web page link. The page will show in a window " +
                "over the camera and in the live stream. Drag the top " +
                "bar to move it, drag the corner to change its size.",
            14f, Color.WHITE, bold = false))
        val urlInput = input("Web page link (https://…)",
            prefs().getString("web_overlay_url", "") ?: "")
        layout.addView(urlInput)
        val msg = label("", 13.5f, Color.rgb(255, 120, 120), bold = false)
        layout.addView(msg)
        layout.addView(actionButton("Paste Link", Color.rgb(18, 54, 94),
            Color.WHITE).apply {
            setOnClickListener {
                try {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                        as ClipboardManager
                    val clip = cm.primaryClip?.getItemAt(0)?.text
                        ?.toString()?.trim() ?: ""
                    if (clip.isBlank()) {
                        msg.text = "Nothing copied yet. Copy a link first, " +
                            "then tap Paste Link."
                    } else {
                        val fixed = normalizeWebUrl(clip)
                        urlInput.setText(fixed ?: clip)
                        urlInput.setSelection(urlInput.text.length)
                        msg.text = if (fixed == null)
                            "This link looks wrong. Copy the full link " +
                                "and try again." else ""
                        if (fixed != null) toast("Link pasted")
                    }
                } catch (_: Exception) {
                    msg.text = "Paste failed. Type or paste the link in the box."
                }
            }
        })
        layout.addView(label("Window size", 13f, muted, bold = false))
        layout.addView(chipRow(listOf("Small", "Big"),
            if (webOverlayBig) 1 else 0) { i ->
            webOverlayBig = i == 1
            prefs().edit().putBoolean("web_overlay_big", webOverlayBig).apply()
            if (webOverlayBig) { webBoxWF = 0.55f; webBoxHF = 0.62f }
            else { webBoxWF = 0.36f; webBoxHF = 0.44f }
            saveWebBoxGeometry()
            (webOverlayBox?.parent as? FrameLayout)?.let {
                applyWebOverlayGeometry(it) }
        })
        layout.addView(actionButton("Show Web Page", yellow).apply {
            setOnClickListener {
                val raw = urlInput.text.toString().trim()
                val url = normalizeWebUrl(raw)
                if (url == null) {
                    msg.text = "This link looks wrong. Paste a full web " +
                        "link like https://example.com and try again."
                    return@setOnClickListener
                }
                prefs().edit().putString("web_overlay_url", url).apply()
                dialog.dismiss()
                startWebOverlay(url)
            }
        })
        if (webOverlayOn) {
            layout.addView(actionButton("Hide Web Page",
                Color.rgb(18, 54, 94), Color.WHITE).apply {
                setOnClickListener { stopWebOverlay(); dialog.dismiss() }
            })
        }
        layout.addView(actionButton("Close", Color.rgb(18, 54, 94),
            Color.WHITE).apply {
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }

    /** Link sudharna: copy kiye hue text me se link nikalo,
     *  https:// na ho to jodo, lamba ticker link bhi chalega. */
    private fun normalizeWebUrl(raw: String): String? {
        var u = raw.trim()
        val found = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
            .find(u)?.value
            ?: Regex("(?:www\\.)?[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+\\S*")
                .find(u)?.value
            ?: return null
        u = found.trim().trim('"', '\'', '<', '>', '(', ')', '[', ']',
            '{', '}', ',', ';')
        if (u.isBlank()) return null
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true))
            u = "https://$u"
        return try {
            val parsed = java.net.URL(u)
            val host = parsed.host ?: return null
            if (host.isBlank() || (!host.contains(".") &&
                    host != "localhost")) null else u
        } catch (_: Exception) { null }
    }

    private fun loadWebBoxGeometry() {
        if (webBoxXF >= 0f) return
        val p = prefs()
        webOverlayBig = p.getBoolean("web_overlay_big", false)
        webBoxXF = p.getFloat("web_box_x", 0.615f)
        webBoxYF = p.getFloat("web_box_y", 0.05f)
        webBoxWF = p.getFloat("web_box_w", if (webOverlayBig) 0.55f else 0.36f)
        webBoxHF = p.getFloat("web_box_h", if (webOverlayBig) 0.62f else 0.44f)
    }

    private fun saveWebBoxGeometry() {
        if (webBoxXF < 0f) return
        prefs().edit()
            .putFloat("web_box_x", webBoxXF).putFloat("web_box_y", webBoxYF)
            .putFloat("web_box_w", webBoxWF).putFloat("web_box_h", webBoxHF)
            .putBoolean("web_overlay_big", webOverlayBig).apply()
    }

    /** v10.9: dikhne wali web window — upar drag wali patti + x,
     *  neeche kone par size wala handle, navy/yellow design. */
    private fun ensureWebOverlayBox(): FrameLayout {
        webOverlayBox?.let { return it }
        val box = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 4, 24, 48))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(2), yellow)
            }
            elevation = dp(10).toFloat()
        }
        val headerH = dp(34)
        val header = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, headerH)
            background = GradientDrawable().apply {
                setColor(Color.rgb(10, 42, 77))
                cornerRadius = dp(10).toFloat()
            }
        }
        header.addView(TextView(this).apply {
            text = "\u283F  Web Overlay — drag to move"
            setTextColor(yellow); textSize = 12.5f; typeface = fontBold
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(40), 0)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
        })
        header.addView(TextView(this).apply {
            text = "\u00D7"; setTextColor(Color.WHITE); textSize = 20f
            typeface = fontBold; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.rgb(200, 40, 40)); shape = GradientDrawable.OVAL
            }
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(26)).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                marginEnd = dp(5)
            }
            setOnClickListener { stopWebOverlay() }
        })
        var downX = 0f; var downY = 0f; var startXF = 0f; var startYF = 0f
        header.setOnTouchListener { v, e ->
            val root = box.parent as? FrameLayout ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startXF = webBoxXF; startYF = webBoxYF
                    box.bringToFront(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (root.width > 0 && root.height > 0) {
                        webBoxXF = (startXF + (e.rawX - downX) / root.width)
                            .coerceIn(0f, (1f - webBoxWF).coerceAtLeast(0f))
                        webBoxYF = (startYF + (e.rawY - downY) / root.height)
                            .coerceIn(0f, (1f - webBoxHF).coerceAtLeast(0f))
                        applyWebOverlayGeometry(root)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveWebBoxGeometry(); true
                }
                else -> false
            }
        }
        box.addView(header)
        var wv = webOverlayView
        if (wv == null) {
            wv = WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                setBackgroundColor(Color.TRANSPARENT)
                webViewClient = WebViewClient()
            }
            webOverlayView = wv
        }
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        wv.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT).apply {
            topMargin = headerH; leftMargin = dp(2)
            rightMargin = dp(2); bottomMargin = dp(2)
        }
        box.addView(wv)
        val grip = TextView(this).apply {
            text = "\u2922"; setTextColor(Color.BLACK); textSize = 17f
            typeface = fontBold; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(yellow); cornerRadius = dp(9).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36)).apply {
                gravity = Gravity.END or Gravity.BOTTOM
            }
        }
        var gDownX = 0f; var gDownY = 0f; var gStartW = 0f; var gStartH = 0f
        grip.setOnTouchListener { v, e ->
            val root = box.parent as? FrameLayout ?: return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gDownX = e.rawX; gDownY = e.rawY
                    gStartW = webBoxWF; gStartH = webBoxHF
                    box.bringToFront(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (root.width > 0 && root.height > 0) {
                        webBoxWF = (gStartW + (e.rawX - gDownX) / root.width)
                            .coerceIn(0.18f, (1f - webBoxXF).coerceAtLeast(0.18f))
                        webBoxHF = (gStartH + (e.rawY - gDownY) / root.height)
                            .coerceIn(0.20f, (1f - webBoxYF).coerceAtLeast(0.20f))
                        applyWebOverlayGeometry(root)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveWebBoxGeometry(); captureWebOverlay(); true
                }
                else -> false
            }
        }
        box.addView(grip)
        webOverlayBox = box
        return box
    }

    private fun attachWebOverlayBox(root: FrameLayout) {
        loadWebBoxGeometry()
        val box = ensureWebOverlayBox()
        (box.parent as? android.view.ViewGroup)?.removeView(box)
        box.visibility = View.VISIBLE
        root.addView(box)
        root.post { applyWebOverlayGeometry(root) }
    }

    /** Window ki jagah/size screen par lagao aur stream filter ko
     *  bilkul wahi jagah/size do, taaki live me bhi wahi dikhe. */
    private fun applyWebOverlayGeometry(root: FrameLayout) {
        try {
            loadWebBoxGeometry()
            val box = webOverlayBox ?: return
            val rw = if (root.width > 0) root.width
                else resources.displayMetrics.widthPixels
            val rh = if (root.height > 0) root.height
                else resources.displayMetrics.heightPixels
            webBoxWF = webBoxWF.coerceIn(0.18f, 1f)
            webBoxHF = webBoxHF.coerceIn(0.20f, 1f)
            webBoxXF = webBoxXF.coerceIn(0f, (1f - webBoxWF).coerceAtLeast(0f))
            webBoxYF = webBoxYF.coerceIn(0f, (1f - webBoxHF).coerceAtLeast(0f))
            val bw = (webBoxWF * rw).toInt().coerceAtLeast(dp(160))
            val bh = (webBoxHF * rh).toInt().coerceAtLeast(dp(120))
            val bx = (webBoxXF * rw).toInt()
            val by = (webBoxYF * rh).toInt()
            box.layoutParams = FrameLayout.LayoutParams(bw, bh).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = bx; topMargin = by
            }
            box.requestLayout()
            val headerH = dp(34); val pad = dp(2)
            val webW = (bw - pad * 2).coerceAtLeast(1)
            val webH = (bh - headerH - pad).coerceAtLeast(1)
            webFilter.setScale(webW * 100f / rw, webH * 100f / rh)
            webFilter.setPosition((bx + pad) * 100f / rw,
                (by + headerH) * 100f / rh)
        } catch (_: Exception) {}
    }

    private fun startWebOverlay(url: String) {
        try {
            if (!liveMode) { toast("Open Preview or Live first"); return }
            val root = (openGlView.parent as? FrameLayout) ?: return
            attachWebOverlayBox(root)
            webOverlayView?.loadUrl(url)
            webOverlayOn = true
            ensureFilter()
            if (!webFilterAdded && ::camera.isInitialized) {
                camera.glInterface.addFilter(webFilter)
                webFilterAdded = true
            }
            applyWebOverlayGeometry(root)
            webHandler.removeCallbacks(webCapture)
            webHandler.postDelayed(webCapture, 1200)
            toast("Web page ON — drag the top bar to move it")
        } catch (_: Exception) {
            toast("Web page could not open. Check the link and try again.")
        }
    }

    private fun captureWebOverlay() {
        try {
            val wv = webOverlayView ?: return
            if (!::camera.isInitialized) return
            val vw = wv.width; val vh = wv.height
            if (vw <= 0 || vh <= 0) return
            val scale = minOf(1f, 960f / vw)
            val bw = (vw * scale).toInt().coerceAtLeast(1)
            val bh = (vh * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            wv.draw(canvas)
            if (!webFilterAdded) {
                camera.glInterface.addFilter(webFilter)
                webFilterAdded = true
                (webOverlayBox?.parent as? FrameLayout)?.let {
                    applyWebOverlayGeometry(it) }
            }
            webFilter.setImage(bmp)
        } catch (_: Exception) { /* page abhi taiyaar nahi, phir try hoga */ }
    }

    private fun stopWebOverlay() {
        webOverlayOn = false
        webHandler.removeCallbacks(webCapture)
        try {
            if (webFilterAdded && ::camera.isInitialized)
                camera.glInterface.removeFilter(webFilter)
        } catch (_: Exception) {}
        webFilterAdded = false
        try { webOverlayView?.loadUrl("about:blank") } catch (_: Exception) {}
        webOverlayBox?.let {
            it.visibility = View.GONE
            (it.parent as? android.view.ViewGroup)?.removeView(it)
        }
        toast("Web page OFF")
    }

    private fun showChromaPanel() {
        val (dialog, layout) = settingsPanel("🟩 Camera Chroma Key")
        layout.addView(label(
            "Green screen background.",
            14f, Color.WHITE, bold = false))
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        r.addView(TextView(this).apply {
            text = "Chroma Key"; setTextColor(Color.WHITE); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, dp(10), dp(8), dp(10))
        })
        r.addView(Switch(this).apply {
            isChecked = setChroma
            setOnCheckedChangeListener { _, on ->
                setChroma = on; saveCameraSettings(); applyChroma()
                toast(if (on) "Chroma Key ON 🟩" else "Chroma Key OFF")
            }
        })
        layout.addView(r)
        layout.addView(label("Background", 13f, muted, bold = false))
        layout.addView(chipRow(
            listOf("Royal", "Navy", "Black"), setChromaBg) { i ->
            setChromaBg = i; saveCameraSettings(); applyChroma()
        })
        layout.addView(label("Sensitivity", 13f, muted, bold = false))
        layout.addView(SeekBar(this).apply {
            max = 100
            progress = (setChromaSensitivity * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) {
                    setChromaSensitivity = p / 100f
                    applyChroma()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveCameraSettings() }
            })
        })
        layout.addView(actionButton("OK", yellow).apply {
            setOnClickListener { dialog.dismiss() }
        })
        dialog.show()
    }

    // ---------- CricHeroes auto-score ----------
    private fun connectCricHeroes(pastedOverride: String? = null) {
        if (chConnecting) return
        // v8.4: home link box gaya; saved/Studio link hi source hai.
        val pasted = (pastedOverride
            ?: prefs().getString("cricheroes", "") ?: "").trim()
        if (pasted.isBlank()) { toast("Paste match link first"); return }
        if (CricHeroes.extractUrl(pasted) == null) {
            if (::chStatus.isInitialized) {
                chStatus.visibility = View.VISIBLE; chStatus.text = "❌ Link not found"
            }
            toast("Link not found")
            return
        }
        chConnecting = true
        if (::chStatus.isInitialized) {
            chStatus.visibility = View.VISIBLE; chStatus.text = "⏳ Fetching match…"
        }
        thread {
            try {
                val match = CricHeroes.resolve(pasted)
                runOnUiThread {
                    chConnecting = false
                    // v10.4 (Askar recording): wahi match dobara
                    // CONNECT karne par score saaf ho jata tha aur
                    // fetch slow ho to strip der tak khaali rehti
                    // thi. Wahi matchId ho to score/team/lock
                    // bana rahega, fresh score usi par update hoga.
                    val sameMatch = chMatch?.matchId == match.matchId &&
                        state.scoreStarted
                    chMatch = match
                    chConnected = true
                    chPollCount = 0
                    if (!sameMatch) {
                        lastChScoreAt = 0; lastChCheckAt = 0
                        lastChSignature = ""
                    }
                    chFailStreak = 0
                    chNoScoreToastShown = sameMatch
                    chConnectAt = System.currentTimeMillis()
                    chPageLoadedAt = chConnectAt
                    lastChChangeAt = chConnectAt; lastChReloadAt = 0
                    chDirectBlocked = 0; chDirectBlockedAt = 0
                    chBlockedAt = 0; chVerifyDismissedAt = 0
                    hideChVerifyPage()
                    chLastDirectAt = 0; chTabFlip = false
                    // v4.6: naya match = saaf strip, purana score/naam nahi
                    if (!sameMatch) {
                    state.scoreStarted = false
                    state.runs = 0; state.wickets = 0; state.legalBalls = 0
                    state.extras = 0; state.target = 0; state.thisOver.clear()
                    state.matchResult = ""; state.matchResultAt = 0L; state.inningsBreak = false
                    state.totalOversKnown = false
                    // v10.5: connect hote hi asal team naam strip
                    // par — score aane tak strip khaali CC nahi
                    // dikhegi, match juda hai ye saaf dikhega.
                    state.teamName = match.teamA.uppercase(Locale.ROOT)
                    state.opponentName = match.teamB.uppercase(Locale.ROOT)
                    state.batter1.name = ""; state.batter2.name = ""
                    state.batter1.runs = -1; state.batter1.balls = -1
                    state.batter2.runs = -1; state.batter2.balls = -1
                    state.bowler.name = ""
                    state.bowler.runs = -1; state.bowler.wickets = -1
                    state.bowler.balls = -1
                    lockedTeamName = ""; lockedOpponentName = ""
                    lockedTeamInnings = 0; chDetailTabIdx = 0
                    chOnDetailTab = false
                    liveScorecardBatters = emptyList()
                    liveScorecardBowlers = emptyList()
                    liveScorecardTeam = ""
                    liveYetToBat = emptyList()
                    trackedFall.clear()
                    resetScoreEventState()
                    }
                    refreshOverlay()
                    val cleanLink = CricHeroes.extractUrl(pasted) ?: pasted
                    if (::chInput.isInitialized) chInput.setText(cleanLink)
                    prefs().edit().putBoolean("ch_connected", true)
                        .putString("cricheroes", cleanLink).apply()
                    val teams = listOf(match.teamA, match.teamB)
                        .filter { it.isNotBlank() }.joinToString(" vs ")
                    if (::chStatus.isInitialized) {
                        chStatus.visibility = View.VISIBLE; chStatus.text = "⏳ Fetching match…"
                    }
                    chRetryBtn?.visibility = View.GONE
                    toast("Match connected!")
                    // v7.4 (Askar): jis match connect karo usi team
                    // ka title/thumbnail — purana title chipka na
                    // rahe. Naya paste/connect = naya title turant.
                    if (match.teamA.isNotBlank() && match.teamB.isNotBlank()) {
                        liveTitle = "${match.teamA} vs ${match.teamB} | Live Cricket Match"
                        titleMatchLink = cleanLink
                        prefs().edit().putString("live_title", liveTitle)
                            .putString("title_match_link", cleanLink).apply()
                    }
                    if (!sameMatch) {
                        lastThumbnailTeams = ""
                        selectedThumbnail = null
                    }
                    refreshThumbnailFromMatch()
                    updateScoreboardCard()
                    val wv = ensureChWebView(); attachChWebView(wv)
                    // v3.8: do NOT clearCache — it can drop the Cloudflare
                    // clearance the page just earned. Live tab first (the
                    // format with batters/bowler), tabs rotate after.
                    chDebug = "connecting"
                    wv.loadUrl(match.liveUrl) // v4.6: no cache-bust, page settle ho
                    chPollRunning = false
                    startChPolling()
                    // v10.7: connect par direct fetch nahi —
                    // pehle page ko shanti se load/verify hone do.
                    chHandler.postDelayed({ extractChScore() }, 800)
                    chHandler.postDelayed({ extractChScore() }, 2000)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    chConnecting = false
                    chConnected = false
                    if (::chStatus.isInitialized) {
                        chStatus.visibility = View.VISIBLE; chStatus.text = "❌ ${e.message}"
                    }
                    chRetryBtn?.visibility = View.VISIBLE
                    updateScoreboardCard()
                }
            }
        }
    }


    /** v4.6 direct fetch: sirf summary page, 15s me ek baar, aur
     *  Cloudflare block kare to 3 baar ke baad band — pehle har 2s me
     *  8 URL parallel jaate the, wahi bot-signal ban raha tha. */
    private fun fetchChDirect(match: CricHeroes.ResolvedMatch? = chMatch) {
        val m = match ?: return
        if (!chConnected && chMatch == null) return
        val now = System.currentTimeMillis()
        // v6.61: batsmen/this-over khaali hon to route jaldi
        // ghumao, warna 8s wala aaram rakho.
        val detailMissing = state.batter1.name.isBlank() ||
            state.batter2.name.isBlank() || state.thisOver.isEmpty()
        // v10.4: pehla score aane tak direct fetch jaldi-jaldi,
        // score aa jaye to aaram wala antar.
        // v10.6: direct fetch ki bheed kam — har 2s fetch
        // bot jaisa lag kar page block karwa raha tha.
        // v10.7: pehla score aane tak direct fetch bilkul
        // nahi — uske paas browser cookie nahi hoti, woh
        // har baar block hota tha aur wahi block poori
        // score page ko bhi bot bana deta tha.
        if (lastChScoreAt == 0L) return
        val directGap = if (detailMissing) 15_000L else 20_000L
        if (now - chLastDirectAt < directGap) return
        // v6.12: block ke baad hamesha ke liye band nahi — v10.4
        // me rukawat 45s se 15s, warna khaali strip der tak rehti thi
        if (chDirectBlocked >= 2 && now - chDirectBlockedAt < 60_000) return
        if (chDirectBlocked >= 2) chDirectBlocked = 0
        if (!chFetchRunning.compareAndSet(false, true)) return
        chLastDirectAt = now
        // v4.7: bowler/this-over summary (bowling table) aur commentary
        // (ball-by-ball) par hote hain — dono baari-baari, 15s me ek hi.
        // v5.9: naam aa gaya par figures "-" hon to bhi summary/
        // commentary ghumao — pehle sirf naam dekh kar ruk jata tha,
        // isliye figures khali reh jate the (Askar screenshot).
        // v6.30: scorecard tab bhi ghumao — full batsman/bowler
        // list wahi milti hai. Scorecard khula ho to har dusri
        // baar, warna har chauthi baar.
        chDirectCount++
        val directUrl = when {
            showScorecard && chDirectCount % 2 == 0 -> m.scorecardTabUrl
            state.bowler.name.isBlank() || state.bowler.runs < 0 ||
                state.bowler.wickets < 0 || state.bowler.balls < 0 ||
                state.batter1.name.isBlank() ||
                state.batter2.name.isBlank() ||
                state.thisOver.isEmpty() -> {
                // v6.55: dusra batsman/bowler/this-over scorecard
                // table + commentary par milte hain — teeno route
                // baari-baari, ek hi route par atko mat.
                chDirectFlip = !chDirectFlip
                when (chDirectCount % 3) {
                    0 -> m.commentaryUrl
                    1 -> m.scorecardTabUrl
                    else -> m.summaryUrl
                }
            }
            chDirectCount % 4 == 0 -> m.scorecardTabUrl
            else -> m.summaryUrl
        }
        thread {
            try {
                val r = CricHeroes.fetchWithCode(directUrl)
                val blocked = r.code == 403 || CricHeroes.isBlockedPage(r.body)
                if (blocked) {
                    // v10.7: direct block se score page ko
                    // blocked mat mano — page apne cookie se
                    // chal rahi hai. Sirf direct roko.
                    chDirectBlocked++
                    chDirectBlockedAt = System.currentTimeMillis()
                    runOnUiThread {
                        chDirectDebug = "direct blocked ${r.code}"
                        if (lastChScoreAt == 0L) chDebug = "page blocked, retrying"
                        updateChStatusLine()
                    }
                } else if (r.body.length > 200) {
                    val parsed = CricHeroes.parseScore(r.body, m.teamA, m.teamB)
                    runOnUiThread {
                        chDirectDebug = "direct ${r.code}/${r.body.length / 1024}k"
                        if (chConnected && (parsed.hasScore ||
                                parsed.bowlerName.isNotBlank() ||
                                parsed.thisOver.isNotEmpty() ||
                                parsed.scorecardBatters.isNotEmpty()))
                            applyChScore(parsed)
                        else if (lastChScoreAt == 0L) {
                            chDebug = "page ${r.code}, no score yet"
                            updateChStatusLine()
                        }
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (lastChScoreAt == 0L) chDebug = "network error"
                    updateChStatusLine()
                }
            } finally {
                chFetchRunning.set(false)
            }
        }
    }

    private fun extractChScore() {
        val match = chMatch ?: return
        val wv = chWebView ?: return
        // v4.0: field screenshot showed fetch 200 but text=554 (nav only) —
        // score renders later via JS / arrives in JSON. So: scroll to trigger
        // lazy render, collect ALL script payloads (__NEXT_DATA__/RSC/JSON),
        // re-fetch every tab + Next data JSON + the page's own API resource
        // URLs (performance entries) in parallel with cookies, and return
        // everything for the parser. No debug text is shown on screen.
        // v4.6: page ke andar fetch-storm band. Sirf DOM text + meta +
        // __NEXT_DATA__ pehle, baaki scripts baad me; page ki apni API
        // resource URLs (JSON) 5s me ek baar, zyada se zyada 4.
        val js = """
            (function(){
              try {
                // v6.51 ball-to-ball: har 1s fresh live/commentary/
                // summary JSON (scorecard direct fetch se aata hai),
                // par ek batch chalte hue dusra nahi — 3s se zyada
                // atke tabhi naya batch, aur seq guard se purana
                // batch baad me aakar naye score ko nahi dhakega.
                var __ccChallenge = /just a moment|verify you are human|cloudflare|सुरक्षा वेरिफ़िकेशन|वेरिफ़ाई कर रहा/i.test((document.title||'') + ' ' + ((document.body&&document.body.innerText)||'').substring(0,2000));
                if (__ccChallenge) { window.__ccBlocked = Date.now(); }
                if (!__ccChallenge && (!window.__ccAt || Date.now() - window.__ccAt > 1200) &&
                    (!window.__ccBusyAt ||
                     Date.now() - window.__ccBusyAt > 2500)) {
                  window.__ccAt = Date.now();
                  window.__ccBusyAt = Date.now();
                  var seq = (window.__ccSeq || 0) + 1;
                  window.__ccSeq = seq;
                  var paths = [];
                  // v10.5 ROOT CAUSE (Askar: match connect, title
                  // auto, par strip khaali): pehle sirf
                  // __NEXT_DATA__ wala JSON route tha. Naye page
                  // par woh hissa hota hi nahi, to page ke andar
                  // se score kabhi aata hi nahi tha aur bahar
                  // wala direct fetch block ho jata tha. Ab page
                  // ke andar se hi live/summary/scorecard page
                  // fresh laate hain — browser ke cookie ke saath,
                  // isliye block nahi hota, aur un page ke andar
                  // asal score hota hai.
                  try {
                    // v10.6: ek baar me EK page — pehle har
                    // 1.5s me 3 bade page + direct fetch ja
                    // raha tha, wahi bheed page ko block
                    // karwa rahi thi. Tab baari-baari ghumega.
                    var base2 = location.pathname.replace(/\/(summary|live|scorecard|commentary)\/?$/,'');
                    var tabs2 = ['/live','/summary','/scorecard','/commentary'];
                    window.__ccTab = ((window.__ccTab || 0) + 1) % tabs2.length;
                    paths.push(base2 + tabs2[window.__ccTab]);
                  } catch(e) {}
                  try {
                    var nd0 = document.getElementById('__NEXT_DATA__');
                    var ndj = nd0 ? JSON.parse(nd0.textContent) : null;
                    if (ndj && ndj.buildId) {
                      var base = location.pathname.replace(/\/(summary|live|scorecard|commentary)\/?$/,'');
                      paths.push('/_next/data/' + ndj.buildId + base + '/live.json');
                      paths.push('/_next/data/' + ndj.buildId + base + '/summary.json');
                    }
                  } catch(e) {}
                  try {
                    var res = performance.getEntriesByType('resource') || [];
                    res.forEach(function(r){
                      var u = r.name || '';
                      if (/api/i.test(u) && /match|score|live/i.test(u) &&
                          !/\.(js|css|png|jpg|jpeg|svg|woff2?)(\?|$)/i.test(u) &&
                          paths.indexOf(u) < 0) paths.push(u);
                    });
                  } catch(e) {}
                  paths = paths.slice(0, 3);
                  if (paths.length) {
                    var jobs = paths.map(function(target){
                      // v6.12: har baar fresh — cache wala purana
                      // score hi strip par chipka rehta tha
                      return fetch(target,
                        {credentials:'include', cache:'no-store',
                        headers:{'Accept':'text/html,application/json',
                        'Cache-Control':'no-cache'}})
                        .then(function(r){ return r.text(); })
                        .then(function(t){
                          // v10.6: block wala page pehchano aur
                          // bade HTML ki jagah sirf dikhai dene
                          // wala text + script data bhejo —
                          // har second 7 lakh akshar parse karna
                          // phone ko sust kar raha tha.
                          if (/just a moment|verify you are human|attention required|cloudflare|सुरक्षा वेरिफ़िकेशन|वेरिफ़ाई कर रहा/i.test(t.substring(0,6000))) {
                            window.__ccBlocked = Date.now();
                            return '';
                          }
                          window.__ccBlocked = 0;
                          try {
                            var doc = new DOMParser().parseFromString(t, 'text/html');
                            var scr = '';
                            var ss2 = doc.querySelectorAll('script');
                            for (var k = 0; k < ss2.length && scr.length < 60000; k++) {
                              var st = ss2[k].textContent || '';
                              if (st.length > 40 && /score|batter|bowler|wicket|over/i.test(st))
                                scr += st.substring(0, 30000) + '\n';
                            }
                            doc.querySelectorAll('script,style').forEach(function(n){ n.remove(); });
                            var bodyText = doc.body ? (doc.body.textContent || '') : '';
                            return (bodyText.substring(0, 60000) + '\n' + scr);
                          } catch(e2) { return t.substring(0, 120000); }
                        })
                        .catch(function(e){ return ''; });
                    });
                    Promise.all(jobs).then(function(parts){
                      if (window.__ccSeq === seq) {
                        window.__cc = parts.join('\n').substring(0, 150000);
                        window.__ccBusyAt = 0;
                      }
                    }).catch(function(e){
                      if (window.__ccSeq === seq) window.__ccBusyAt = 0;
                    });
                  } else {
                    window.__ccBusyAt = 0;
                  }
                }
              } catch(e) {}
              var meta = document.querySelector('meta[name="description"]');
              var og = document.querySelector('meta[property="og:description"]');
              var scripts = '';
              try {
                var nd = document.getElementById('__NEXT_DATA__');
                if (nd) scripts += (nd.textContent || '').substring(0, 80000) + '\n';
                var ss = document.querySelectorAll('script');
                for (var i = 0; i < ss.length && scripts.length < 90000; i++) {
                  if (ss[i] === nd) continue;
                  var t = ss[i].textContent || '';
                  if (t.length > 20 && /score|batter|bowler|wicket/i.test(t)) scripts += t.substring(0, 40000) + '\n';
                }
              } catch(e) {}
              var text = document.body ? (document.body.innerText || '') : '';
              // v10.4: peeche chhupi WebView me innerText kabhi
              // khaali aata hai jabki page load hai — tab
              // textContent se score padho.
              if (text.length < 200 && document.body) {
                text = (document.body.textContent || '').substring(0, 200000);
              }
              return JSON.stringify({
                title: document.title || '',
                url: location.href || '',
                ready: document.readyState || '',
                text: text.substring(0, 40000),
                meta: (meta ? meta.content : '') + ' ' + (og ? og.content : ''),
                next: scripts.substring(0, 90000),
                html: window.__cc || '',
                blocked: window.__ccBlocked ? '1' : '',
                code: ''
              });
            })()
        """.trimIndent()
        val extractSeq = ++chExtractSeq
        wv.evaluateJavascript(js) { raw ->
            if (!chConnected) return@evaluateJavascript
            // v6.51: purana extract jawab naye ke baad aaye to chhodo.
            if (extractSeq < chExtractAppliedSeq) return@evaluateJavascript
            chExtractAppliedSeq = extractSeq
            val jsonText = try {
                org.json.JSONArray("[$raw]").getString(0)
            } catch (_: Exception) { "" }
            if (jsonText.isBlank()) return@evaluateJavascript
            val obj = try { org.json.JSONObject(jsonText) } catch (_: Exception) { null }
                ?: return@evaluateJavascript
            val text = obj.optString("text")
            // v6.55: aadha load hua page parse karke '-' chipkana
            // band — data aane do, agla 1s wala check le lega.
            if (obj.optString("ready") == "loading" &&
                text.length < 800 &&
                obj.optString("html").length < 200) {
                chDebug = "page loading"
                return@evaluateJavascript
            }
            if (obj.optString("blocked") == "1" ||
                CricHeroes.isBlockedPage(text) ||
                CricHeroes.isBlockedPage(obj.optString("title"))) {
                // Pehla block time rakho — har second naya
                // time likhne se 60s wali shanti kabhi khatm
                // hi nahi hoti thi.
                if (chBlockedAt == 0L ||
                    System.currentTimeMillis() - chBlockedAt > 60_000)
                    chBlockedAt = System.currentTimeMillis()
                chDebug = "score page verifying"
                chRetryBtn?.visibility = View.VISIBLE
                updateChStatusLine()
                return@evaluateJavascript
            }
            // v6.12: fresh fetch wala JSON sabse upar, phir dikhai
            // dene wala page text, aakhir me page ke purane script
            // (__NEXT_DATA__ pehle load ka score hota hai — wahi
            // purana score strip par chipka deta tha).
            val fresh = CricHeroes.parseScore(
                obj.optString("html"), match.teamA, match.teamB)
            val visible = CricHeroes.parseScore(
                text + "\n" + obj.optString("meta"), match.teamA, match.teamB)
            // v6.61: scripts hamesha teesra route — score fresh
            // JSON se aa jaye par batsmen sirf script/scorecard
            // data me hon to woh bhi bharenge (94/6 par dono
            // batsman '-' the).
            val scripts = CricHeroes.parseScore(
                obj.optString("next"), match.teamA, match.teamB)
            val parsed = when {
                fresh.hasScore ->
                    mergeChScore(mergeChScore(fresh, visible), scripts)
                visible.hasScore ->
                    mergeChScore(mergeChScore(visible, fresh), scripts)
                else -> mergeChScore(
                    mergeChScore(visible, fresh), scripts)
            }
            // v5.9: commentary/summary page par score pattern na mile
            // tab bhi bowler/this-over fenkna nahi — partial merge karo.
            if (parsed.hasScore || parsed.bowlerName.isNotBlank() ||
                parsed.thisOver.isNotEmpty() ||
                parsed.scorecardBatters.isNotEmpty()) applyChScore(parsed)
            else if (lastChScoreAt == 0L) {
                chBlockedAt = 0; hideChVerifyPage()
                chDebug = if (text.length < 300) "page loading (text ${text.length})"
                          else "page OK, no score yet"
                updateChStatusLine()
            }
        }
    }

    /** v6.12: pehle wale (fresh) score ko rakho, dusre se sirf
     *  khali jagah bharo (bowler/this-over/batter). */
    private fun mergeChScore(a: CricHeroes.LiveScore,
        b: CricHeroes.LiveScore): CricHeroes.LiveScore {
        // v6.45: ek route dusri pari dikhaye aur dusra pehli par
        // atka ho to dusri pari hi sahi hai.
        if (a.innings < 2 && b.innings >= 2 && b.hasScore)
            return mergeChScore(b, a)
        if (!a.hasScore && b.hasScore) return mergeChScore(b, a)
        // v6.51 ball-to-ball: dono route ek hi pari/team ka score
        // dein to aage wala score jeetega, chahe woh DOM se aaya
        // ho ya JSON se. Pehle fresh JSON purana ho tab bhi wahi
        // jeet jata tha aur strip ek ball peeche reh jati thi.
        // Barabar balls par wide/no-ball se runs ya wicket badha
        // ho to woh bhi naya hai.
        if (a.hasScore && b.hasScore && a.innings == b.innings &&
            (a.battingTeam.isBlank() || b.battingTeam.isBlank() ||
                a.battingTeam.equals(b.battingTeam, true)) &&
            (b.legalBalls > a.legalBalls ||
                b.legalBalls == a.legalBalls &&
                    (b.wickets > a.wickets ||
                        b.wickets == a.wickets && b.runs > a.runs)))
            return mergeChScore(b, a)
        if (a.innings == 0) a.innings = b.innings
        if (b.inningsBreak && a.innings >= 2) a.inningsBreak = true
        if (a.opponentRuns < 0) a.opponentRuns = b.opponentRuns
        if (a.opponentWickets < 0) a.opponentWickets = b.opponentWickets
        // v10.0: pakki pehchan wala route guess wale par jeetega
        // (wahi pari ho tab), warna team naam flip hota tha.
        if (!a.teamKnown && b.teamKnown && b.battingTeam.isNotBlank() &&
            (a.innings == 0 || b.innings == 0 || a.innings == b.innings)) {
            a.battingTeam = b.battingTeam
            a.opponentTeam = b.opponentTeam
            a.teamKnown = true
        }
        if (a.battingTeam.isBlank()) a.battingTeam = b.battingTeam
        if (a.opponentTeam.isBlank()) a.opponentTeam = b.opponentTeam
        if (a.totalOvers == 0) a.totalOvers = b.totalOvers
        if (a.extras < 0) a.extras = b.extras
        // v6.49: saaf likha TARGET, NEED se bane target se upar.
        if (b.targetExplicit && b.target > 0 &&
            (!a.targetExplicit || a.target == 0)) {
            a.target = b.target; a.targetExplicit = true
        } else if (a.target == 0 && b.target > 0) {
            a.target = b.target; a.targetExplicit = b.targetExplicit
        }
        if (a.needRuns < 0) { a.needRuns = b.needRuns; a.needBalls = b.needBalls }
        // v6.54 (Askar screenshot): fresh score ke saath purane
        // route ke batter/bowler/this-over mix ho rahe the
        // (32/0 par batter 1+16, bowler 0 BALLS). Dusra route
        // score me peeche hai to uske batter/bowler/gendein
        // fresh snapshot me bilkul nahi ghusengi. Score na ho
        // to bhi value a ke score se milti ho tabhi bharegi.
        val bBehind = a.hasScore && b.hasScore &&
            (b.legalBalls < a.legalBalls ||
                b.legalBalls == a.legalBalls &&
                    (b.wickets < a.wickets ||
                        b.wickets == a.wickets && b.runs < a.runs))
        val bBatRuns = listOf(b.batter1Runs, b.batter2Runs)
            .filter { it >= 0 }.sum()
        val bBatBalls = listOf(b.batter1Balls, b.batter2Balls)
            .filter { it >= 0 }.sum()
        val bBatterOk = !bBehind && (!a.hasScore ||
            bBatRuns <= a.runs &&
                bBatBalls <= a.legalBalls + 6 &&
                !(a.wickets == 0 && b.batter1Name.isNotBlank() &&
                    b.batter2Name.isNotBlank() && b.batter1Balls >= 0 &&
                    b.batter2Balls >= 0 &&
                    bBatBalls < a.legalBalls - 12))
        // v6.71: dusre route ki gend-list me pichhle over ki
        // gendein bhi hon to current over ka hissa kaat kar lo —
        // pehle poori list reject ho jati thi aur gole khaali
        // reh jate the.
        if (a.hasScore && b.thisOver.isNotEmpty()) {
            val want = if (a.legalBalls % 6 == 0) 6 else a.legalBalls % 6
            val legalIdx = b.thisOver.indices.filter {
                b.thisOver[it] != "WD" && b.thisOver[it] != "NB" }
            if (legalIdx.size > want && want > 0)
                b.thisOver = b.thisOver.subList(
                    legalIdx[legalIdx.size - want], b.thisOver.size)
        }
        val bOverLegal = b.thisOver.count { it != "WD" && it != "NB" }
        // v6.55: over poora (4.0) ho to poore over ki 6 gendein
        // hi This Over hain — khaali gole nahi.
        // v6.60: dusre route ki gendein score se milti hon tabhi
        // ghusengi — W hai par wickets 0 ho to woh dusra snapshot hai.
        val bOverOk = !b.hasScore || (!a.hasScore ||
            bOverLegal in 1..(if (a.legalBalls % 6 == 0) 6
                else a.legalBalls % 6)) &&
            (!a.hasScore ||
                b.thisOver.count { it == "W" } <= a.wickets)
        val bBowlerOk = !bBehind && (!a.hasScore ||
            !(a.legalBalls % 6 > 0 && b.bowlerBalls == 0) &&
                b.bowlerBalls <= a.legalBalls)
        if (!bBatterOk) {
            // Purane batter figures fresh score par nahi chipkenge.
            // v6.61: par jagah khaali ho aur dusra route paas ka
            // ho to naam+figures bharo — '-' se asal behtar hai.
            val bClose = a.hasScore && b.hasScore &&
                a.legalBalls - b.legalBalls in 0..36 &&
                bBatRuns <= a.runs
            if (a.batter1Name.isBlank()) {
                a.batter1Name = b.batter1Name
                if (bClose) {
                    a.batter1Runs = b.batter1Runs
                    a.batter1Balls = b.batter1Balls
                }
            }
            if (a.batter2Name.isBlank()) {
                a.batter2Name = b.batter2Name
                if (bClose) {
                    a.batter2Runs = b.batter2Runs
                    a.batter2Balls = b.batter2Balls
                }
            }
        } else {
        if (a.batter1Name.isBlank()) {
            a.batter1Name = b.batter1Name
            a.batter1Runs = b.batter1Runs; a.batter1Balls = b.batter1Balls
        } else if (a.batter1Name.equals(b.batter1Name, true)) {
            // v6.51: wahi batter ke aage wale figures lo.
            if (b.batter1Runs > a.batter1Runs) a.batter1Runs = b.batter1Runs
            if (b.batter1Balls > a.batter1Balls) a.batter1Balls = b.batter1Balls
        } else if (a.batter1Name.equals(b.batter2Name, true)) {
            if (b.batter2Runs > a.batter1Runs) a.batter1Runs = b.batter2Runs
            if (b.batter2Balls > a.batter1Balls) a.batter1Balls = b.batter2Balls
        }
        if (a.batter2Name.isBlank()) {
            a.batter2Name = b.batter2Name
            a.batter2Runs = b.batter2Runs; a.batter2Balls = b.batter2Balls
        } else if (a.batter2Name.equals(b.batter2Name, true)) {
            if (b.batter2Runs > a.batter2Runs) a.batter2Runs = b.batter2Runs
            if (b.batter2Balls > a.batter2Balls) a.batter2Balls = b.batter2Balls
        } else if (a.batter2Name.equals(b.batter1Name, true)) {
            if (b.batter1Runs > a.batter2Runs) a.batter2Runs = b.batter1Runs
            if (b.batter1Balls > a.batter2Balls) a.batter2Balls = b.batter1Balls
        }
        }
        // v6.49: striker pakka dusre route se mile to naam mila
        // kar wahi striker rakho (bat nishan sahi jagah jayega).
        if (!a.strikerKnown && b.strikerKnown) {
            val bStriker = if (b.strikerIsBatter1) b.batter1Name
                else b.batter2Name
            when {
                bStriker.isNotBlank() &&
                    bStriker.equals(a.batter1Name, true) -> {
                    a.strikerIsBatter1 = true; a.strikerKnown = true
                }
                bStriker.isNotBlank() &&
                    bStriker.equals(a.batter2Name, true) -> {
                    a.strikerIsBatter1 = false; a.strikerKnown = true
                }
                a.batter1Name.isBlank() && a.batter2Name.isBlank() -> {
                    a.strikerIsBatter1 = b.strikerIsBatter1
                    a.strikerKnown = true
                }
            }
        }
        if (!bBowlerOk) {
            if (a.bowlerName.isBlank()) a.bowlerName = b.bowlerName
        } else if (a.bowlerName.isBlank()) {
            a.bowlerName = b.bowlerName
            a.bowlerRuns = b.bowlerRuns; a.bowlerWickets = b.bowlerWickets
            a.bowlerBalls = b.bowlerBalls
        } else if (a.bowlerName.equals(b.bowlerName, true)) {
            if (b.bowlerRuns > a.bowlerRuns) a.bowlerRuns = b.bowlerRuns
            if (b.bowlerWickets > a.bowlerWickets)
                a.bowlerWickets = b.bowlerWickets
            if (b.bowlerBalls > a.bowlerBalls) a.bowlerBalls = b.bowlerBalls
        }
        // v10.2 This Over bug: over badalte hi nayi list chhoti
        // hoti hai (purani 6, nayi 1) — sirf lambi list lene se
        // purane over ki gendein chipki rehti thi. Current over
        // ki exact legal gendon wali nayi list hamesha lo.
        val aOverLegal = a.thisOver.count { it != "WD" && it != "NB" }
        val wantOverLegal = if (!a.hasScore || a.legalBalls <= 0) bOverLegal
            else if (a.legalBalls % 6 == 0) 6 else a.legalBalls % 6
        if (bOverOk && !bBehind && (a.thisOver.isEmpty() ||
            bOverLegal == wantOverLegal && aOverLegal > wantOverLegal ||
            b.legalBalls >= a.legalBalls && bOverLegal > aOverLegal))
            a.thisOver = b.thisOver
        if (!bBehind && b.scorecardBatters.size > a.scorecardBatters.size)
            a.scorecardBatters = b.scorecardBatters
        if (!bBehind && b.scorecardBowlers.size > a.scorecardBowlers.size)
            a.scorecardBowlers = b.scorecardBowlers
        if (b.yetToBat.size > a.yetToBat.size) a.yetToBat = b.yetToBat
        // v6.51: result ek route par aaye to dusra route use na mitaye.
        if (isMatchResult(b.statusLine) && !isMatchResult(a.statusLine))
            a.statusLine = b.statusLine
        else if (a.statusLine.isBlank()) a.statusLine = b.statusLine
        return a
    }

    /** v6.51: status line asal result hai ya nahi (toss/break nahi). */
    private fun isMatchResult(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("won by") || t.contains("won the match") ||
            t.contains("match tied") || t.contains("match drawn") ||
            t.contains("no result") || t.contains("abandoned")
    }

    private fun setMatchResult(text: String) {
        if (text.isBlank()) return
        if (state.matchResult != text) {
            state.matchResult = text
            state.matchResultAt = System.currentTimeMillis()
        }
    }

    private fun applyChScore(p: CricHeroes.LiveScore) {
        if (p.hasScore) { chBlockedAt = 0; hideChVerifyPage() }
        // v6.86 (Askar video): result aa gaya to score freeze —
        // purana snapshot (34/1) aur final (72/7) baari-baari
        // aakar strip blink kar rahe the. Result ke baad koi
        // score/team change nahi hoga.
        if (state.matchResult.isNotBlank()) { refreshOverlay(); return }
        // v4.7: summary/commentary se purana score aaye to score peeche
        // nahi jayega, par bowler/this-over phir bhi bhar jayenge.
        // v5.9: p.hasScore false ho (commentary page par sirf bowler/
        // gendein mili) to score wala hissa bilkul mat chhuo, sirf
        // bowler/this-over/batter merge karo — pehle ye data fenk
        // diya jata tha, isliye figures "-" aur gole khali rehte the.
        // v6.45 ROOT CAUSE: dusri pari me overs 0 se shuru hote
        // hain, purana stale guard use purana score samajh kar
        // rok deta tha — score pehli pari par atka rehta tha.
        val teamChanged = p.battingTeam.isNotBlank() &&
            state.teamName.isNotBlank() &&
            !p.battingTeam.equals(state.teamName, true)
        val keepChaseTeam = state.target > 0 && teamChanged && !p.inningsBreak
        val newInnings = !keepChaseTeam && p.hasScore && state.scoreStarted &&
            (p.innings >= 2 && state.target == 0 ||
                p.inningsBreak && !state.inningsBreak ||
                teamChanged && p.legalBalls < state.legalBalls &&
                    (p.target > 0 || p.innings >= 2))
        // v6.51 ball-to-ball: sirf balls peeche hona hi purana nahi
        // hai — barabar balls par wickets/runs peeche wala route bhi
        // purana hai (6 wicket -> 5 -> 6 wali flip yahi thi). Aisa
        // data score/batter/bowler ko peeche nahi karega; sirf khali
        // jagah bharega. Result line final hoti hai, woh le lenge.
        val stale = state.scoreStarted && p.hasScore && !newInnings &&
            (p.legalBalls < state.legalBalls ||
                p.legalBalls == state.legalBalls &&
                    (p.wickets < state.wickets ||
                        p.wickets == state.wickets && p.runs < state.runs))
        if (stale) {
            var filled = false
            if (isMatchResult(p.statusLine) &&
                state.matchResult != p.statusLine.uppercase()) {
                setMatchResult(p.statusLine.uppercase()); filled = true
            }
            if (state.bowler.name.isBlank() && p.bowlerName.isNotBlank()) {
                state.bowler.name = p.bowlerName
                state.bowler.runs = p.bowlerRuns
                state.bowler.wickets = p.bowlerWickets
                state.bowler.balls = p.bowlerBalls
                filled = true
            }
            if (state.thisOver.isEmpty() && p.thisOver.isNotEmpty() &&
                state.legalBalls - p.legalBalls in 0..6) {
                state.thisOver.addAll(p.thisOver); filled = true
            }
            // v6.61: purane score wala route (scorecard tab) hi
            // batsmen lata hai — score peeche ho tab bhi khaali
            // batsman jagah usi se bharo, warna '-' chipka
            // rehta hai. Figures score se zyada hon to nahi.
            val pBatRuns = listOf(p.batter1Runs, p.batter2Runs)
                .filter { it >= 0 }.sum()
            if (pBatRuns <= state.runs &&
                state.legalBalls - p.legalBalls in 0..36) {
                if (state.batter1.name.isBlank() &&
                    p.batter1Name.isNotBlank()) {
                    state.batter1.name = p.batter1Name
                    state.batter1.runs = p.batter1Runs
                    state.batter1.balls = p.batter1Balls
                    filled = true
                }
                if (state.batter2.name.isBlank() &&
                    p.batter2Name.isNotBlank() &&
                    !p.batter2Name.equals(state.batter1.name, true)) {
                    state.batter2.name = p.batter2Name
                    state.batter2.runs = p.batter2Runs
                    state.batter2.balls = p.batter2Balls
                    filled = true
                }
            }
            if (filled) { refreshOverlay(); updateScoreboardCard() }
            return
        }
        if (newInnings) {
            // v6.49: nayi pari me purana bandha target khulega,
            // total overs wahi rahega (match ke overs nahi badalte).
            state.target = 0
            state.matchResult = ""; state.matchResultAt = 0L
            state.thisOver.clear()
            state.batter1 = Batter(""); state.batter2 = Batter("")
            state.bowler = Bowler("", -1, -1, -1)
            liveScorecardBatters = emptyList()
            liveScorecardBowlers = emptyList()
            liveYetToBat = emptyList()
        }
        if (p.hasScore && !stale) {
            state.inningsBreak = p.inningsBreak
            if (p.opponentRuns >= 0) state.opponentRuns = p.opponentRuns
            if (p.opponentWickets >= 0)
                state.opponentWickets = p.opponentWickets
        }
        val prevOver = state.legalBalls / 6
        val prevLegalBalls = if (state.scoreStarted) state.legalBalls else -1
        val prevRuns = state.runs; val prevWickets = state.wickets
        if (p.hasScore) state.scoreStarted = true // v4.6: asli score aaya
        // v10.0 (Askar): team naam stable — pakki pehchan lock,
        // guess/flip wala route naam nahi badlega. Lock sirf
        // nayi pari (innings badle) par khulega.
        if (newInnings) {
            lockedTeamName = ""; lockedOpponentName = ""
            lockedTeamInnings = 0
        }
        val inningsKey = if (p.innings >= 2 || p.target > 0 ||
            state.target > 0 || p.inningsBreak) 2 else 1
        if (lockedTeamName.isNotBlank() &&
            lockedTeamInnings == inningsKey) {
            state.teamName = lockedTeamName
            if (lockedOpponentName.isNotBlank())
                state.opponentName = lockedOpponentName
        } else if (p.battingTeam.isNotBlank() && !keepChaseTeam) {
            state.teamName = p.battingTeam.uppercase()
            if (p.opponentTeam.isNotBlank())
                state.opponentName = p.opponentTeam.uppercase()
            if (p.teamKnown) {
                lockedTeamName = state.teamName
                lockedOpponentName = state.opponentName
                lockedTeamInnings = inningsKey
            }
        } else if (p.opponentTeam.isNotBlank() &&
            lockedTeamName.isBlank()) {
            state.opponentName = p.opponentTeam.uppercase()
        }
        // v5.7: team naam score se aaye to thumbnail me bhi jud jayein
        refreshThumbnailFromMatch()
        if (p.hasScore && !stale) {
            state.runs = p.runs; state.wickets = p.wickets; state.legalBalls = p.legalBalls
        }
        // v6.49 NEED/OFF live: target aur total overs match me
        // badalte nahi. Ek baar asal value mil jaye to use bandh
        // do — purani NEED line wala route har poll par target
        // score ke saath badha deta tha, isliye NEED/OFF sthir
        // dikhta tha. Ab score badhte hi NEED = target - runs aur
        // OFF = kul balls - bowled balls turant badlega. Saaf
        // likha TARGET aaye to wahi pakka mana jayega.
        if (p.totalOvers in 1..50 && !state.totalOversKnown &&
            p.totalOvers * 6 >= state.legalBalls) {
            state.totalOvers = p.totalOvers
            state.totalOversKnown = true
        }
        if (p.hasScore && !stale && p.extras >= 0) state.extras = p.extras
        if (p.hasScore && !stale) {
            when {
                p.targetExplicit && p.target > 0 -> state.target = p.target
                state.target == 0 -> state.target = p.target
                // target pehle se bandha hai: purani NEED line se
                // bana naya target nahi liya jayega.
                else -> Unit
            }
            // v6.71 NEED/OFF sahi: page ki asal NEED line isi
            // score ke saath mili ho aur OFF balls bhi score se
            // milti hon to target wahi pakka hai jo page bol
            // raha hai — pehle bandha galat target NEED ko
            // hamesha galat rakhta tha.
            if (p.needRuns > 0 && p.needBalls >= 0 &&
                p.legalBalls + p.needBalls in 6..300 &&
                (p.legalBalls + p.needBalls) % 6 == 0) {
                state.target = p.runs + p.needRuns
                if (!state.totalOversKnown) {
                    state.totalOvers = (p.legalBalls + p.needBalls) / 6
                    state.totalOversKnown = true
                }
            }
        }
        // v6.53 (Askar screenshot): dusre route/innings ke batter
        // figures score se mix na hon. Batter runs ka jod team
        // runs se zyada ya balls legal balls se zyada ho to ye
        // batter data is score ka nahi hai — strip par mat lagao.
        run {
            val effRuns = if (p.hasScore) p.runs else state.runs
            val effBalls = if (p.hasScore) p.legalBalls else state.legalBalls
            val inRuns = listOf(p.batter1Runs, p.batter2Runs)
                .filter { it >= 0 }.sum()
            val inBalls = listOf(p.batter1Balls, p.batter2Balls)
                .filter { it >= 0 }.sum()
            val nb = p.thisOver.count { it == "NB" } +
                state.thisOver.count { it == "NB" }
            if (state.scoreStarted && effRuns >= 0 &&
                (inRuns > effRuns || inBalls > effBalls + nb)) {
                // v6.60: naam asal hai, figures purane snapshot ke
                // hain — naam rakho, figures "-" karo. Naam mitane
                // se strip par dono batsman '-' dikhte the.
                p.batter1Runs = -1; p.batter1Balls = -1
                p.batter2Runs = -1; p.batter2Balls = -1
            }
        }
        // v6.71: summary route par batter naam na aaya ho par
        // scorecard rows aayi hon to not-out jodi wahi se bharo
        // — strip par batsman "-" chipka nahi rahega.
        if ((p.batter1Name.isBlank() || p.batter2Name.isBlank()) &&
            p.scorecardBatters.isNotEmpty()) {
            val notOut = p.scorecardBatters.filter { row ->
                val st = row.status.lowercase()
                row.name.isNotBlank() &&
                    (st.contains("not out") || st.contains("*") ||
                        st.isBlank())
            }
            val pair = notOut.takeLast(2)
            if (pair.size == 2) {
                if (p.batter1Name.isBlank()) {
                    p.batter1Name = pair[0].name
                    p.batter1Runs = pair[0].runs.toIntOrNull() ?: -1
                    p.batter1Balls = pair[0].balls.toIntOrNull() ?: -1
                }
                if (p.batter2Name.isBlank() &&
                    !pair[1].name.equals(p.batter1Name, true)) {
                    p.batter2Name = pair[1].name
                    p.batter2Runs = pair[1].runs.toIntOrNull() ?: -1
                    p.batter2Balls = pair[1].balls.toIntOrNull() ?: -1
                }
            }
        }
        val prevBatter1Name = state.batter1.name
        val prevBatter2Name = state.batter2.name
        val prevStrikerIsBatter1 = state.strikerIsBatter1
        // v6.51 ball-to-ball: wahi jodi ulta kram me aaye to jagah
        // na badlo (bat nishan/card flip hota tha), aur wahi batter
        // ke runs/balls peeche na jayein.
        var inB1Name = p.batter1Name; var inB1Runs = p.batter1Runs
        var inB1Balls = p.batter1Balls
        var inB2Name = p.batter2Name; var inB2Runs = p.batter2Runs
        var inB2Balls = p.batter2Balls
        var inStrikerIsBatter1 = p.strikerIsBatter1
        if (inB1Name.isNotBlank() && inB2Name.isNotBlank() &&
            prevBatter1Name.isNotBlank() && prevBatter2Name.isNotBlank() &&
            inB1Name.equals(prevBatter2Name, true) &&
            inB2Name.equals(prevBatter1Name, true)) {
            val tName = inB1Name; inB1Name = inB2Name; inB2Name = tName
            val tRuns = inB1Runs; inB1Runs = inB2Runs; inB2Runs = tRuns
            val tBalls = inB1Balls; inB1Balls = inB2Balls; inB2Balls = tBalls
            inStrikerIsBatter1 = !inStrikerIsBatter1
        }
        if (inB1Name.isNotBlank()) {
            val same = inB1Name.equals(state.batter1.name, true)
            // v6.72: naya batsman aaye aur figures na milein to
            // purane batsman ke runs chipke nahi rahenge.
            if (!same && state.batter1.name.isNotBlank()) {
                state.batter1.runs = -1; state.batter1.balls = -1
            }
            state.batter1.name = inB1Name
            if (inB1Runs >= 0 && (!same || inB1Runs >= state.batter1.runs))
                state.batter1.runs = inB1Runs
            if (inB1Balls >= 0 && (!same || inB1Balls >= state.batter1.balls))
                state.batter1.balls = inB1Balls
        }
        if (inB2Name.isNotBlank()) {
            val same = inB2Name.equals(state.batter2.name, true)
            // v6.72: naya batsman aaye aur figures na milein to
            // purane batsman ke runs chipke nahi rahenge.
            if (!same && state.batter2.name.isNotBlank()) {
                state.batter2.runs = -1; state.batter2.balls = -1
            }
            state.batter2.name = inB2Name
            if (inB2Runs >= 0 && (!same || inB2Runs >= state.batter2.runs))
                state.batter2.runs = inB2Runs
            if (inB2Balls >= 0 && (!same || inB2Balls >= state.batter2.balls))
                state.batter2.balls = inB2Balls
        }
        // v5.9: batter naam na aaya ho to striker mat badlo (partial
        // commentary parse me default true purana striker ulta kar deta tha)
        // v6.49: "*" se pakka striker mile tabhi badlo. Pakka na ho
        // to purana striker naye pair me hai to wahi striker rahega,
        // warna pehla batter — bat nishan bina wajah nahi udega,
        // aur strike badalte hi pakke data se bat bhi badlega.
        if (p.strikerKnown &&
            (inB1Name.isNotBlank() || inB2Name.isNotBlank())) {
            state.strikerIsBatter1 = inStrikerIsBatter1
        } else if (inB1Name.isNotBlank() || inB2Name.isNotBlank()) {
            val prevStrikerName = if (prevStrikerIsBatter1)
                prevBatter1Name else prevBatter2Name
            state.strikerIsBatter1 = when {
                prevStrikerName.isNotBlank() &&
                    prevStrikerName.equals(state.batter1.name, true) -> true
                prevStrikerName.isNotBlank() &&
                    prevStrikerName.equals(state.batter2.name, true) -> false
                else -> state.strikerIsBatter1
            }
        }
        if (p.bowlerName.isNotBlank()) {
            // v5.9: naam ka case route-route par badalta hai
            // ("Adreem Umarani" / "ADREEM UMARANI") — pehle har baar
            // naya bowler samajh kar figures "-" kar diye jate the.
            val sameBowler = p.bowlerName.trim().equals(
                state.bowler.name.trim(), ignoreCase = true)
            if (!sameBowler && state.bowler.name.isNotBlank()) {
                // naya bowler: purane figures na chipkein
                state.bowler.runs = -1; state.bowler.wickets = -1; state.bowler.balls = -1
            }
            state.bowler.name = p.bowlerName
            // v6.51: wahi bowler ke figures peeche na jayein.
            if (p.bowlerRuns >= 0 &&
                (!sameBowler || p.bowlerRuns >= state.bowler.runs))
                state.bowler.runs = p.bowlerRuns
            if (p.bowlerWickets >= 0 &&
                (!sameBowler || p.bowlerWickets >= state.bowler.wickets))
                state.bowler.wickets = p.bowlerWickets
            // v6.41: bowler overs innings se zyada aaye (25.0 wali
            // galti) to mat lo — purana sahi / "-" hi rahega.
            if (p.bowlerBalls >= 0 &&
                (!sameBowler || p.bowlerBalls >= state.bowler.balls) &&
                (state.legalBalls <= 0 || p.bowlerBalls <= state.legalBalls))
                state.bowler.balls = p.bowlerBalls
            if (state.legalBalls > 0 && state.bowler.balls > state.legalBalls)
                state.bowler.balls = -1
        }
        // v6.51: wahi over ki chhoti/purani gend-list nayi list ko
        // peeche na kare (gole gayab-wapas hote the).
        // v6.71: gend-list current over se lambi ho (pichhle
        // over ki gendein saath) to kaat kar current hissa lo,
        // poori list mat fenko — gole khaali yahi se hote the.
        if (p.thisOver.isNotEmpty() && state.legalBalls > 0) {
            val want = if (state.legalBalls % 6 == 0) 6
                else state.legalBalls % 6
            val legalIdx = p.thisOver.indices.filter {
                p.thisOver[it] != "WD" && p.thisOver[it] != "NB" }
            if (legalIdx.size > want)
                p.thisOver = p.thisOver.subList(
                    legalIdx[legalIdx.size - want], p.thisOver.size)
        }
        val pLegalInOver = p.thisOver.count { it != "WD" && it != "NB" }
        // v6.54: This Over sirf tabhi lo jab uski legal gendein
        // current over ki gendon barabar hon. Over poora hote hi
        // reset — purani 6 gendein naye bowler ke saath nahi.
        val inOverNow = state.legalBalls % 6
        // v6.55 (Askar khaas This Over): over poora hone par bhi
        // us over ki har gend strip par rahegi; naye over ki
        // pehli gend aate hi nayi list uski jagah legi.
        // v6.61: aadhi list bhi lo (jo gend mili woh dikhe),
        // bas current over se zyada legal gend na ho aur
        // maujooda list se chhoti na ho.
        // v10.2 This Over bug: over badla to nayi list lo, chahe
        // woh purani 6 gendon se chhoti ho. Exact current-over
        // list bhi purani lambi list ki jagah legi.
        val prevDisplayOver = when {
            prevLegalBalls <= 0 -> -1
            prevLegalBalls % 6 == 0 -> prevLegalBalls / 6 - 1
            else -> prevLegalBalls / 6
        }
        val newDisplayOver = when {
            state.legalBalls <= 0 -> -1
            state.legalBalls % 6 == 0 -> state.legalBalls / 6 - 1
            else -> state.legalBalls / 6
        }
        val overChanged = p.hasScore && prevLegalBalls >= 0 &&
            p.legalBalls > prevLegalBalls &&
            newDisplayOver > prevDisplayOver
        val oldLegalInOver = state.thisOver.count {
            it != "WD" && it != "NB" }
        val exactCurrentList = pLegalInOver ==
            (if (inOverNow == 0) 6 else inOverNow)
        val thisOverAccept = p.thisOver.isNotEmpty() &&
            pLegalInOver in 1..(if (inOverNow == 0) 6 else inOverNow) &&
            (overChanged || exactCurrentList &&
                oldLegalInOver > pLegalInOver ||
                pLegalInOver >= oldLegalInOver) &&
            // v6.60: W wali gend wickets se zyada ho to dusra
            // snapshot hai — 3/0 ke saath W nahi dikhega.
            p.thisOver.count { it == "W" } <= state.wickets &&
            !(state.legalBalls in 1..6 &&
                p.thisOver.sumOf {
                    it.toIntOrNull() ?: if (it == "WD" || it == "NB") 1 else 0
                } > state.runs)
        if (thisOverAccept) {
            state.thisOver.clear(); state.thisOver.addAll(p.thisOver)
        } else if (overChanged && p.thisOver.isEmpty()) {
            // Naye over ki pehli gend aa gayi par list nahi mili:
            // purane over ki gendein naye over me mat dikhao.
            state.thisOver.clear()
        }
        if (!thisOverAccept && p.hasScore && !stale && prevLegalBalls >= 0 &&
            p.legalBalls == prevLegalBalls + 1 &&
            p.runs - prevRuns in 0..6 && p.wickets - prevWickets in 0..1) {
            // v5.2: page se gendein na milein to score ke asal badlav se
            // gend jodo (1 legal ball, run/wicket ka farak) — gole
            // khali nahi rahenge, aur ye fake nahi, dekha hua score hai.
            if (overChanged || prevLegalBalls % 6 == 0 && inOverNow != 0)
                state.thisOver.clear()
            if (state.thisOver.count { it != "WD" && it != "NB" } <
                if (inOverNow == 0) 6 else inOverNow)
            state.thisOver.add(
                if (p.wickets > prevWickets) "W" else (p.runs - prevRuns).toString())
        }
        // v6.55: over badalne par This Over saaf mat karo — poore
        // hue over ki gendein nayi list aane tak dikhengi.
        // v6.54 hatho-hath: score 1 legal ball aage badha par
        // batter/bowler figures fresh nahi aaye to dekhe hue
        // badlav se hi figures aage badhao (2.1 par bowler
        // 0 BALLS chipka rehta tha). Fresh figures aaye hon to
        // unhi ko rakho, dohra mat jodo.
        if (p.hasScore && !stale && prevLegalBalls >= 0 &&
            p.legalBalls == prevLegalBalls + 1 &&
            p.runs - prevRuns in 0..7 && p.wickets - prevWickets in 0..1) {
            val runDiff = p.runs - prevRuns
            val wktDiff = p.wickets - prevWickets
            val freshBatter = inB1Runs >= 0 || inB2Runs >= 0
            if (!freshBatter && state.striker.name.isNotBlank() &&
                state.striker.runs >= 0 && state.striker.balls >= 0) {
                state.striker.balls += 1
                state.striker.runs += runDiff
                if (wktDiff == 1) {
                    // Out hua batter gaya; naya naam aane tak "-".
                    state.striker.name = ""
                    state.striker.runs = -1; state.striker.balls = -1
                } else if (runDiff % 2 == 1 || inOverNow == 0) {
                    state.strikerIsBatter1 = !state.strikerIsBatter1
                }
            }
            val freshBowler = p.bowlerBalls > 0 &&
                p.bowlerName.equals(state.bowler.name, true)
            if (!freshBowler && state.bowler.name.isNotBlank() &&
                state.bowler.balls >= 0) {
                state.bowler.balls += 1
                if (state.bowler.runs >= 0) state.bowler.runs += runDiff
                if (state.bowler.wickets >= 0)
                    state.bowler.wickets += wktDiff
            }
        }
        // v6.54: phir bhi batter figures score se peeche/galat
        // hon to "-" — purani value strip par chipki na rahe.
        run {
            val bRuns = listOf(state.batter1.runs, state.batter2.runs)
                .filter { it >= 0 }.sum()
            val bBalls = listOf(state.batter1.balls, state.batter2.balls)
                .filter { it >= 0 }.sum()
            val bothKnown = state.batter1.name.isNotBlank() &&
                state.batter2.name.isNotBlank() &&
                state.batter1.balls >= 0 && state.batter2.balls >= 0
            if (state.scoreStarted && (bRuns > state.runs ||
                    state.wickets == 0 && bothKnown &&
                        bBalls < state.legalBalls - 12)) {
                state.batter1.runs = -1; state.batter1.balls = -1
                state.batter2.runs = -1; state.batter2.balls = -1
            }
            if (inOverNow > 0 && state.bowler.balls == 0) {
                state.bowler.runs = -1; state.bowler.wickets = -1
                state.bowler.balls = -1
            }
        }
        // v6.30: full scorecard list save — nayi innings (batting
        // team badli) par purani list saaf, warna lambi/taaza list
        // purani chhoti list ki jagah legi, chhoti list lambi ko
        // kabhi nahi hatayegi (summary page par sirf pair hota hai).
        if (state.teamName.isNotBlank() && liveScorecardTeam.isNotBlank() &&
            !state.teamName.equals(liveScorecardTeam, true) && p.hasScore &&
            !stale) {
            liveScorecardBatters = emptyList()
            liveScorecardBowlers = emptyList()
            liveYetToBat = emptyList()
        }
        if (state.teamName.isNotBlank()) liveScorecardTeam = state.teamName
        // v6.54: scorecard list bhi score se milti ho tabhi lo;
        // purani list score se peeche pad jaye to saaf karo.
        val pCardBalls = p.scorecardBatters
            .mapNotNull { it.balls.toIntOrNull() }.sum()
        if (p.scorecardBatters.size >= 2 &&
            p.scorecardBatters.size >= liveScorecardBatters.size &&
            !(p.hasScore && pCardBalls in 1 until p.legalBalls))
            liveScorecardBatters = p.scorecardBatters
        val liveCardBalls = liveScorecardBatters
            .mapNotNull { it.balls.toIntOrNull() }.sum()
        if (state.scoreStarted && liveCardBalls in 1 until state.legalBalls)
            liveScorecardBatters = emptyList()
        if (p.scorecardBowlers.isNotEmpty() &&
            p.scorecardBowlers.size >= liveScorecardBowlers.size)
            liveScorecardBowlers = p.scorecardBowlers
        if (p.yetToBat.isNotEmpty()) liveYetToBat = p.yetToBat
        // v6.53: bowler figures "-" hon to scorecard list wali
        // asal row se bharo — naam ke saath gende/figures dikhe.
        if (state.bowler.name.isNotBlank() &&
            (state.bowler.runs < 0 || state.bowler.wickets < 0 ||
                state.bowler.balls < 0)) {
            liveScorecardBowlers.firstOrNull {
                it.name.equals(state.bowler.name, true) &&
                    !(state.legalBalls % 6 > 0 &&
                        (it.overs == "0" || it.overs == "0.0"))
            }?.let { row ->
                if (state.bowler.runs < 0)
                    state.bowler.runs = row.runs.toIntOrNull() ?: -1
                if (state.bowler.wickets < 0)
                    state.bowler.wickets = row.wickets.toIntOrNull() ?: -1
                if (state.bowler.balls < 0 && row.overs.isNotBlank()) {
                    val parts = row.overs.split('.')
                    val ov = parts[0].toIntOrNull()
                    if (ov != null) state.bowler.balls =
                        ov * 6 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
                }
            }
        }
        // v6.51 (Askar): jeet ho jaye to result strip par likha ho.
        // Page ki asal result line sabse upar; woh na aayi ho par
        // chase poora ho gaya ho to asal score se hi result banta
        // hai (target paar / all out / overs poore) — andaza nahi.
        if (isMatchResult(p.statusLine)) {
            setMatchResult(p.statusLine.uppercase())
        } else if (state.matchResult.isBlank() && state.target > 0 &&
            !state.inningsBreak && state.scoreStarted) {
            val inningsDone = state.wickets >= 10 ||
                (state.totalOversKnown &&
                    state.legalBalls >= state.totalOvers * 6)
            setMatchResult(when {
                state.runs >= state.target && state.wickets < 10 ->
                    "${state.teamName} WON BY ${10 - state.wickets} " +
                        if (10 - state.wickets == 1) "WICKET" else "WICKETS"
                inningsDone && state.runs == state.target - 1 ->
                    "MATCH TIED"
                inningsDone && state.opponentName.isNotBlank() ->
                    "${state.opponentName} WON BY " +
                        "${state.target - 1 - state.runs} " +
                        if (state.target - 1 - state.runs == 1) "RUN"
                        else "RUNS"
                else -> ""
            })
        }
        // Fresh data arrived: reset backoff, stamp the check; stamp the
        // score-change time only when the score actually moved.
        // v6.51: signature asal state se, aaye hue data se nahi —
        // purana/naya route badal-badal kar aaye to change time
        // aage badhta rehta tha aur fresh reload kabhi hota hi nahi tha.
        chFailStreak = 0
        lastChCheckAt = System.currentTimeMillis()
        val signature = "${state.teamName}/${state.runs}/${state.wickets}/" +
            "${state.legalBalls}/${state.target}/${state.matchResult}/" +
            "${state.batter1.name}${state.batter1.runs}(${state.batter1.balls})/" +
            "${state.batter2.name}${state.batter2.runs}(${state.batter2.balls})/" +
            "${state.strikerIsBatter1}/" +
            "${state.bowler.name}${state.bowler.wickets}-${state.bowler.runs}-${state.bowler.balls}/" +
            state.thisOver.joinToString(",")
        if (signature != lastChSignature) {
            lastChSignature = signature
            lastChChangeAt = lastChCheckAt // v6.12: score badla
        }
        // v4.0: a parsed score always clears "Waiting", even when the
        // score is unchanged since the previous poll/reconnect.
        if (p.hasScore) {
            lastChScoreAt = lastChCheckAt
            chNoScoreToastShown = false
            chBlockedAt = 0
        }
        updateChStatusLine(p.statusLine)
        chRetryBtn?.visibility = View.GONE
        refreshOverlay(); updateScoreboardCard()
    }

    // ---------- YouTube account ----------
    /** v6.26: seedha login. User Client ID/Secret paste nahi karta:
     *  Client ID CRIC CAST server se aata hai, secret server par hi
     *  rehta hai. Server taiyaar na ho to purane install ka pehle
     *  se save login chup-chaap fallback hai (box nahi dikhta).
     *  Browser login ke baad http://127.0.0.1:8765/ par wapas aata
     *  hai aur app wahi code pakad leta hai (PKCE ke saath). */
    private fun startYouTubeSignIn() {
        ytStatus.text = "Opening Google sign-in…"
        thread {
            var clientId = ""
            var viaServer = false
            try {
                clientId = YouTubeLive.fetchServerClientId()
                viaServer = true
            } catch (_: Exception) {
                val savedId = prefs().getString("yt_client_id", "") ?: ""
                val savedSecret =
                    prefs().getString("yt_client_secret", "") ?: ""
                if (savedId.isNotBlank() && savedSecret.isNotBlank())
                    clientId = savedId
            }
            if (clientId.isBlank()) {
                runOnUiThread {
                    ytStatus.text =
                        "YouTube login is being set up. Try again later."
                    toast("YouTube login setup pending")
                }
                return@thread
            }
            val verifier = YouTubeLive.newCodeVerifier()
            val edit = prefs().edit()
                .putString("yt_client_id", clientId)
                .putBoolean("yt_auth_via_server", viaServer)
                .putString("yt_code_verifier", verifier)
                .remove("yt_login_error")
            // Server route chale to secret phone par rakho hi mat.
            if (viaServer) edit.remove("yt_client_secret")
            edit.apply()
            // Loopback server foreground service me — browser khulne
            // par app background me band/freeze nahi hoga. Server
            // sunne lage tabhi browser kholo.
            OAuthLoopbackService.start(this)
            val url = YouTubeLive.authUrl(clientId, verifier)
            val deadline = System.currentTimeMillis() + 4000
            while (!OAuthLoopbackService.listening &&
                OAuthLoopbackService.startError == null &&
                System.currentTimeMillis() < deadline) {
                Thread.sleep(100)
            }
            runOnUiThread {
                if (OAuthLoopbackService.listening) {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        ytStatus.text = "Finish Google sign-in, " +
                            "then return to the app."
                    } catch (e: Exception) {
                        ytStatus.text =
                            "Browser did not open: ${e.message}"
                    }
                } else {
                    ytStatus.text = "Google login failed: " +
                        (OAuthLoopbackService.startError ?: "timeout") +
                        ". Tap Connect YouTube and try again."
                }
            }
        }
    }

    private fun handleOAuthRedirect(intent: Intent?) {
        // v6.32: Facebook login server callback se deep link par
        // wapas aata hai: com.askar.criccast://facebook-auth
        val data = intent?.data ?: return
        if (data.scheme != "com.askar.criccast" ||
            data.host != "facebook-auth") return
        val code = data.getQueryParameter("code") ?: ""
        val state = data.getQueryParameter("state") ?: ""
        val error = data.getQueryParameter("error") ?: ""
        val savedState = prefs().getString("fb_auth_state", "") ?: ""
        val redirectUri = prefs().getString("fb_redirect_uri", "") ?: ""
        prefs().edit().remove("fb_auth_state").apply()
        if (error.isNotBlank() || code.isBlank() ||
            savedState.isBlank() || state != savedState) {
            toast("Facebook login failed — try again")
            if (!liveMode) buildHomeUi()
            return
        }
        fbStatus?.text = "Connecting Facebook…"
        thread {
            try {
                val userToken = FacebookLive.exchangeCode(code, redirectUri)
                val pages = FacebookLive.pages(userToken)
                if (pages.isEmpty()) throw IllegalStateException(
                    "No Facebook Page found on this account")
                val first = pages.first()
                prefs().edit()
                    .putString("fb_user_token", userToken)
                    .putString("fb_page_id", first.id)
                    .putString("fb_page_name", first.name)
                    .putString("fb_page_token", first.accessToken)
                    .apply()
                runOnUiThread {
                    toast("${first.name} connected!")
                    if (!liveMode) buildHomeUi()
                    if (pages.size > 1) showFacebookPagePicker()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    toast(e.message ?: "Facebook login failed")
                    if (!liveMode) buildHomeUi()
                }
            }
        }
    }

    /** v6.32: seedha Facebook login. User kuch paste nahi karta:
     *  App ID CRIC CAST server se aata hai, App Secret server par
     *  hi rehta hai. Meta/server setup taiyaar na ho to saaf
     *  "setup pending" dikhega, jhootha Connected nahi. */
    private fun startFacebookSignIn() {
        fbStatus?.text = "Opening Facebook sign-in…"
        thread {
            try {
                val config = FacebookLive.fetchConfig()
                val state = FacebookLive.newState()
                prefs().edit()
                    .putString("fb_auth_state", state)
                    .putString("fb_redirect_uri", config.redirectUri)
                    .apply()
                val url = FacebookLive.authUrl(config, state)
                runOnUiThread {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        fbStatus?.text =
                            "Finish Facebook sign-in, then return to the app."
                    } catch (e: Exception) {
                        fbStatus?.text = "Browser did not open: ${e.message}"
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    fbStatus?.text =
                        "Facebook login is being set up. Try again later."
                    toast("Facebook login setup pending")
                }
            }
        }
    }

    /** v6.32: connected account ke Pages me se live wala Page chuno. */
    private fun showFacebookPagePicker() {
        val userToken = prefs().getString("fb_user_token", "") ?: ""
        if (userToken.isBlank()) { startFacebookSignIn(); return }
        toast("Loading Pages…")
        thread {
            try {
                val pages = FacebookLive.pages(userToken)
                if (pages.isEmpty()) throw IllegalStateException(
                    "No Facebook Page found on this account")
                runOnUiThread {
                    AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                        .setTitle("Live on")
                        .setItems(pages.map { it.name }.toTypedArray()) { _, i ->
                            val page = pages[i]
                            prefs().edit()
                                .putString("fb_page_id", page.id)
                                .putString("fb_page_name", page.name)
                                .putString("fb_page_token", page.accessToken)
                                .apply()
                            toast("${page.name} selected")
                            if (!liveMode) buildHomeUi()
                        }
                        .setNegativeButton("Cancel", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    toast(e.message ?: "No pages found")
                }
            }
        }
    }

    /** v6.32: START LIVE par Facebook Page par live video banta
     *  hai aur wahi RTMPS URL par stream chalti hai. */
    private fun startFacebookBroadcast() {
        if (::camera.isInitialized && camera.isStreaming) {
            toast("Already LIVE"); return
        }
        val pageId = prefs().getString("fb_page_id", "") ?: ""
        val pageName = prefs().getString("fb_page_name", "") ?: ""
        val pageToken = prefs().getString("fb_page_token", "") ?: ""
        if (pageId.isBlank() || pageToken.isBlank()) {
            toast("Connect Facebook first")
            return
        }
        streamStarting = true
        userEndingLive = false
        updateLiveTopButtons()
        if (liveMode) toast("⏳ Creating Facebook live…")
        thread {
            try {
                val title = liveTitle.ifBlank { "Live Cricket Match" }
                val desc = buildString {
                    if (tournamentName.isNotBlank())
                        append(tournamentName).append("\n\n")
                    append(cleanLiveDescription(liveDescription).ifBlank {
                        defaultLiveDescription() })
                }
                val broadcast = FacebookLive.createLive(
                    FacebookLive.Page(pageId, pageName, pageToken),
                    title, desc)
                fbLiveVideoId = broadcast.liveVideoId
                fbIngestionUrl = broadcast.streamUrl
                runOnUiThread {
                    if (!liveMode && !liveInBackground) {
                        val id = fbLiveVideoId
                        fbLiveVideoId = ""; fbIngestionUrl = ""
                        streamStarting = false
                        if (id.isNotBlank()) thread {
                            FacebookLive.endLive(pageToken, id)
                        }
                        return@runOnUiThread
                    }
                    streamStarting = false // countdown apna set karega
                    toggleStream()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    streamStarting = false
                    fbLiveVideoId = ""; fbIngestionUrl = ""
                    updateLiveTopButtons()
                    toast("❌ Facebook live failed: ${e.message}")
                }
            }
        }
    }

    private fun startYouTubeBroadcast() {
        if (::camera.isInitialized && camera.isStreaming) {
            toast("Already LIVE"); return
        }
        val clientId = prefs().getString("yt_client_id", "") ?: ""
        val refresh = prefs().getString("yt_refresh", "") ?: ""
        if (refresh.isBlank()) {
            toast("Connect YouTube first")
            return
        }
        ytStatus.text = "⏳ Creating live…"
        if (liveMode) toast("⏳ Creating live…")
        // v6.14: START LIVE dabte hi wahi button END ban jaye,
        // YouTube broadcast bante time bhi doosra GO LIVE na dikhe
        streamStarting = true
        userEndingLive = false
        updateLiveTopButtons()
        thread {
            try {
                val access = YouTubeLive.refreshAccessTokenAuto(clientId,
                    prefs().getString("yt_client_secret", "") ?: "",
                    prefs().getBoolean("yt_auth_via_server", false), refresh)
                ytAccessToken = access
                val title = liveTitle.ifBlank { "Live Cricket Match" }
                val desc = buildString {
                    if (tournamentName.isNotBlank()) append(tournamentName).append("\n\n")
                    append(cleanLiveDescription(liveDescription).ifBlank { defaultLiveDescription() })
                }
                val broadcast = YouTubeLive.createBroadcast(access, title, desc, livePrivacy)
                var monetNote = ""
                if (prefs().getBoolean("monetization", false)) {
                    monetNote = try {
                        YouTubeLive.enableMonetization(access, broadcast.broadcastId)
                        "\n💰 Monetization ON"
                    } catch (e: Exception) {
                        "\n⚠ Monetization not ON — Partner Program required"
                    }
                }
                ytBroadcastId = broadcast.broadcastId
                ytIngestionUrl = broadcast.ingestionUrl
                selectedThumbnail?.let { bmp ->
                    try { YouTubeLive.uploadThumbnail(access, broadcast.broadcastId, jpegBytes(bmp)) } catch (_: Exception) {}
                }
                recordBroadcastHistory(liveTitle, broadcast.watchUrl)
                runOnUiThread {
                    // v6.14: broadcast bante time END confirm karke
                    // home chale gaye hon to live dobara na khule —
                    // bana hua broadcast band karke ruk jao
                    if (!liveMode && !liveInBackground) {
                        val token = ytAccessToken; val bid = ytBroadcastId
                        ytBroadcastId = ""; ytIngestionUrl = ""
                        streamStarting = false
                        if (token.isNotBlank() && bid.isNotBlank())
                            thread { YouTubeLive.complete(token, bid) }
                        return@runOnUiThread
                    }
                    ytStatus.text = "✅ Live ready: ${broadcast.watchUrl}$monetNote"
                    streamStarting = false // countdown apna set karega
                    toggleStream()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    streamStarting = false
                    updateLiveTopButtons() // button wapas GO LIVE
                    ytStatus.text = "❌ ${e.message}"
                    if (liveMode) toast("❌ Live failed: ${e.message}")
                }
            }
        }
    }

    // ---------- In-app update (v1.2) ----------
    private fun currentVersionCode(): Int = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    } catch (_: Exception) { 0 }

    private fun currentVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }

    /**
     * Auto-check on every app launch (v1.5): silent if no update, offline or
     * hosting not set up yet; never during live/preview. If a newer version
     * exists, the screenshot-style dialog shows unless the user pressed
     * REMIND LATER for that version within the last 24 hours.
     */
    private fun maybeAutoCheckUpdate() {
        if (liveMode || (::camera.isInitialized && camera.isStreaming)) return
        checkForUpdate(manual = false)
    }

    private fun maybeAutoCheckUpdateRetry(attempt: Int) {
        if (liveMode || (::camera.isInitialized && camera.isStreaming)) return
        checkForUpdate(manual = false, attempt = attempt)
    }

    private fun isUpdateSnoozed(info: UpdateChecker.UpdateInfo): Boolean {
        val p = prefs()
        return p.getInt(UpdateChecker.PREF_SNOOZE_VERSION, -1) == info.versionCode &&
            System.currentTimeMillis() < p.getLong(UpdateChecker.PREF_SNOOZE_UNTIL, 0L)
    }

    private fun checkForUpdate(manual: Boolean, attempt: Int = 0) {
        if (updateCheckRunning) {
            if (manual) toast("Checking update…")
            return
        }
        updateCheckRunning = true
        if (manual && ::updateStatus.isInitialized) updateStatus.text = "⏳ Checking update…"
        val url = UpdateChecker.effectiveUrl(this)
        thread {
            try {
                val fetched = UpdateChecker.fetch(url)
                // v7.1: card par asal size — version.json me na ho to
                // server se poochho, sample size kabhi nahi.
                val info = if (fetched.versionCode > currentVersionCode() &&
                    fetched.sizeBytes <= 0L
                ) fetched.copy(sizeBytes = UpdateChecker.fetchApkSize(fetched.apkUrl))
                else fetched
                prefs().edit()
                    .putLong(UpdateChecker.PREF_LAST_CHECK, System.currentTimeMillis()).apply()
                runOnUiThread {
                    updateCheckRunning = false
                    if (info.versionCode > currentVersionCode()) {
                        if (::updateStatus.isInitialized) {
                            updateStatus.text = "🎉 New update: v${info.versionName}"
                        }
                        // Manual CHECK UPDATE always shows it; the launch
                        // dialog respects the 24h REMIND LATER snooze.
                        // Never interrupt live/preview.
                        if (!isFinishing && !isDestroyed && !liveMode &&
                            !(::camera.isInitialized && camera.isStreaming) &&
                            (manual || !isUpdateSnoozed(info))
                        ) showUpdateDialog(info)
                    } else if (manual) {
                        if (::updateStatus.isInitialized) {
                            updateStatus.text =
                                "✅ Latest version (v${currentVersionName()})"
                        }
                        toast("Already latest ✓")
                    }
                }
            } catch (e: Exception) {
                // Record the attempt so auto-check doesn't hammer a dead URL.
                prefs().edit()
                    .putLong(UpdateChecker.PREF_LAST_CHECK, System.currentTimeMillis()).apply()
                runOnUiThread {
                    updateCheckRunning = false
                    if (manual) {
                        val msg = "❌ Update check failed: ${e.message ?: "check internet"}"
                        if (::updateStatus.isInitialized) updateStatus.text = msg
                        toast("Update check failed")
                    }
                    // v6.8: auto-check fail ho to chup mat raho — net/CDN
                    // der se taiyaar ho sakta hai, 8s aur 20s par dobara try.
                    if (!manual && attempt < 2 && !isFinishing && !isDestroyed) {
                        timerHandler.postDelayed({
                            try { maybeAutoCheckUpdateRetry(attempt + 1) }
                            catch (_: Throwable) {}
                        }, if (attempt == 0) 8_000 else 20_000)
                    }
                }
            }
        }
    }

    /**
     * v7.1: Askar ki update file exact (criccast-update_19_qzl3.html) —
     * body #020812, card #0a1424 peeli kinari #ffc61a radius 28 padding 26,
     * UPDATE • vX • size MB, "New update available", row #121f35 radius 14,
     * Later (yellow border) / Update now (yellow filled) button.
     * Version, size aur notes asal version.json se — sample v7.0/45MB nahi.
     * Naya version ho tabhi ye dikhta hai (checkForUpdate me shart hai).
     */
    private fun showUpdateDialog(info: UpdateChecker.UpdateInfo) {
        if (updateDialogShowing || isFinishing || isDestroyed) return
        val gold = Color.rgb(255, 198, 26) // #ffc61a file wala

        fun updateCard(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(10, 20, 36)) // #0a1424
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), gold)
            }
            setPadding(dp(26), dp(26), dp(26), dp(26))
        }
        fun goldLine(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(gold); textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
        }
        fun heading(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE); textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        fun updateButton(text: String, main: Boolean) = Button(this).apply {
            this.text = text
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = false
            if (main) {
                setTextColor(Color.rgb(10, 20, 36))
                background = GradientDrawable().apply {
                    setColor(gold); cornerRadius = dp(16).toFloat()
                }
            } else {
                setTextColor(gold)
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT); cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), gold)
                }
            }
            minHeight = dp(54)
        }

        val card = updateCard()
        val sizeText = if (info.sizeBytes > 0)
            " • ${"%.1f".format(info.sizeBytes / 1048576.0)} MB" else ""
        card.addView(goldLine("UPDATE • v${info.versionName}$sizeText"))
        card.addView(heading("New update available"))

        // Notes ki har line ek row (file me 3 row thi). Notes na ho to
        // koi row nahi — sample feature kabhi nahi.
        info.notes.lines().map { it.trim().trim('•', '-', ' ') }
            .filter { it.isNotBlank() }
            .forEach { line ->
                card.addView(TextView(this).apply {
                    text = line
                    setTextColor(Color.rgb(227, 233, 245)) // #e3e9f5
                    textSize = 15f
                    gravity = android.view.Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(18, 31, 53)) // #121f35
                        cornerRadius = dp(14).toFloat()
                    }
                    setPadding(dp(13), dp(13), dp(13), dp(13))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(16) }
                })
            }

        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(card).create()
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        val laterBtn = updateButton("Later", main = false).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
                .apply { marginEnd = dp(6) }
            setOnClickListener {
                // Baad me: is version ka popup 24 ghante nahi aayega.
                prefs().edit()
                    .putInt(UpdateChecker.PREF_SNOOZE_VERSION, info.versionCode)
                    .putLong(UpdateChecker.PREF_SNOOZE_UNTIL,
                        System.currentTimeMillis() + UpdateChecker.SNOOZE_MS)
                    .apply()
                dialog.dismiss()
            }
        }
        val updateBtn = updateButton("Update now", main = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
                .apply { marginStart = dp(6) }
            setOnClickListener {
                dialog.dismiss()
                downloadAndInstall(info)
            }
        }
        buttons.addView(laterBtn)
        buttons.addView(updateBtn)
        card.addView(buttons)

        dialog.setOnShowListener {
            updateDialogShowing = true
            dialog.window?.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            )
            dialog.window?.setDimAmount(0.85f)
            // Card file jaisa: zyada se zyada 360dp chaura, beech me.
            dialog.window?.setLayout(
                minOf(dp(360), (resources.displayMetrics.widthPixels * 0.92).toInt()),
                android.view.WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.setOnDismissListener { updateDialogShowing = false }
        dialog.show()
    }

    /**
     * v7.1 download card file exact: CricCast vX, "Downloading update",
     * bada peela percent, bar #1c2b47 bhara peela, "X MB / Y MB", Back button.
     * Percent aur MB asal download se; Back dabane par download rukta hai
     * aur popup wapas aata hai (file jaisa).
     */
    private fun downloadAndInstall(info: UpdateChecker.UpdateInfo) {
        val gold = Color.rgb(255, 198, 26)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(10, 20, 36))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), gold)
            }
            setPadding(dp(26), dp(26), dp(26), dp(26))
        }
        card.addView(TextView(this).apply {
            text = "CricCast v${info.versionName}"
            setTextColor(gold); textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
        })
        val heading = TextView(this).apply {
            text = "Downloading update"
            setTextColor(Color.WHITE); textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        card.addView(heading)
        val percentText = TextView(this).apply {
            text = "0%"
            setTextColor(gold); textSize = 52f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        card.addView(percentText)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0; isIndeterminate = false
            progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(
                GradientDrawable().apply {
                    setColor(Color.rgb(28, 43, 71)) // #1c2b47
                    cornerRadius = dp(7).toFloat()
                },
                android.graphics.drawable.ClipDrawable(
                    GradientDrawable().apply {
                        setColor(gold); cornerRadius = dp(7).toFloat()
                    },
                    android.view.Gravity.START,
                    android.graphics.drawable.ClipDrawable.HORIZONTAL
                )
            ))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(14)
            ).apply { topMargin = dp(16) }
        }
        card.addView(bar)
        val mbText = TextView(this).apply {
            text = if (info.sizeBytes > 0)
                "0.0 MB / ${"%.1f".format(info.sizeBytes / 1048576.0)} MB"
            else "0.0 MB"
            setTextColor(Color.WHITE); textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        card.addView(mbText)

        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(card).setCancelable(false).create()
        card.addView(Button(this).apply {
            text = "Back"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = false
            setTextColor(gold)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT); cornerRadius = dp(16).toFloat()
                setStroke(dp(1), gold)
            }
            minHeight = dp(54)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
            ).apply { topMargin = dp(16) }
            setOnClickListener {
                cancelled.set(true)
                dialog.dismiss()
                showUpdateDialog(info)
            }
        })
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            )
            dialog.window?.setDimAmount(0.85f)
            dialog.window?.setLayout(
                minOf(dp(360), (resources.displayMetrics.widthPixels * 0.92).toInt()),
                android.view.WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
        thread {
            try {
                val file = UpdateChecker.downloadApk(
                    this, info, isCancelled = { cancelled.get() }
                ) { percent, downloaded, total ->
                    runOnUiThread {
                        if (cancelled.get()) return@runOnUiThread
                        if (percent >= 0) {
                            bar.isIndeterminate = false
                            bar.progress = percent
                            percentText.text = "$percent%"
                            heading.text = if (percent >= 100)
                                "Download complete" else "Downloading update"
                        } else {
                            bar.isIndeterminate = true
                        }
                        val doneMb = "%.1f".format(downloaded / 1048576.0)
                        mbText.text = if (total > 0)
                            "$doneMb MB / ${"%.1f".format(total / 1048576.0)} MB"
                        else "$doneMb MB"
                    }
                }
                runOnUiThread {
                    if (cancelled.get()) return@runOnUiThread
                    dialog.dismiss()
                    if (::updateStatus.isInitialized) {
                        updateStatus.text = "✅ v${info.versionName} downloaded — Install"
                    }
                    installApk(file)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (cancelled.get()) return@runOnUiThread
                    dialog.dismiss()
                    val msg = "❌ Download failed: ${e.message ?: "check internet"}"
                    if (::updateStatus.isInitialized) updateStatus.text = msg
                    AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                        .setTitle("Download failed")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()

    /** Asks Android to install the downloaded APK. User always confirms. */
    private fun installApk(file: File) {
        if (!file.exists() || file.length() <= 0L) {
            toast("APK not found")
            return
        }
        if (!canInstallPackages()) {
            pendingInstallFile = file
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle("Install permission needed")
                .setMessage("Allow \"Install unknown apps\" for CRIC CAST in Settings.")
                .setPositiveButton("Open Settings") { _, _ ->
                    try {
                        startActivity(Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        ))
                    } catch (e: Exception) {
                        toast("Settings failed: ${e.message}")
                    }
                }
                .setNegativeButton("Later") { _, _ -> pendingInstallFile = null }
                .show()
            return
        }
        launchInstaller(file)
    }

    private fun launchInstaller(file: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(UpdateFileProvider.uriFor(file), UpdateFileProvider.APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            toast("Tap Install ✓")
        } catch (e: Exception) {
            AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
                .setTitle("Install failed")
                .setMessage("❌ ${e.message}")
                .setPositiveButton("OK", null)
                .show()
        }
    }


    // ---------- v5.6 Live setup sheet (Askar ki photo jaisa layout) ----------
    private fun showLiveSetupSheet(onConfirm: () -> Unit) {
        captureInputs()
        // v6.99: Askar ki Go Live Setup file exact — #08182d,
        // field #0e213b/#223c5e radius 12, peela #ffc61a.
        val bgSheet = Color.rgb(8, 24, 45)
        val fieldBg = Color.rgb(14, 33, 59)
        val fieldBorder = Color.rgb(34, 60, 94)
        val labelColor = Color.rgb(159, 179, 204)
        val sheetYellow = Color.rgb(255, 198, 26)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgSheet)
            setPadding(dp(16), dp(20), dp(16), dp(20))
        }
        fun sheetLabel(text: String) = label(text, 14f, labelColor, bold = false)
            .apply {
                typeface = Typeface.create("sans-serif-medium",
                    Typeface.NORMAL)
                setPadding(0, dp(16), 0, dp(7))
            }
        fun sheetInput(hint: String, value: String): EditText =
            input(hint, value).apply {
                background = GradientDrawable().apply {
                    setColor(fieldBg); cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), fieldBorder)
                }
                textSize = 15f; minHeight = dp(48)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
            }
        // File wala toggle 46x26 (Monetization / Event Design)
        fun sheetToggle(checked: Boolean,
                        onChange: (Boolean) -> Unit): FrameLayout {
            var state = checked
            val track = FrameLayout(this)
            val knob = View(this)
            fun paint() {
                track.background = GradientDrawable().apply {
                    setColor(if (state) sheetYellow
                        else Color.rgb(42, 63, 92))
                    cornerRadius = dp(13).toFloat()
                }
                knob.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (state) bgSheet
                        else Color.rgb(197, 211, 230))
                }
                knob.layoutParams = FrameLayout.LayoutParams(dp(20), dp(20),
                    Gravity.CENTER_VERTICAL or
                        if (state) Gravity.END else Gravity.START
                ).apply {
                    if (state) marginEnd = dp(3) else marginStart = dp(3)
                }
            }
            track.layoutParams = LinearLayout.LayoutParams(dp(46), dp(26))
            track.addView(knob); paint()
            track.isClickable = true
            track.setOnClickListener {
                state = !state; onChange(state); paint()
            }
            return track
        }
        // File wale chip: h46 radius12, on #1b2b33/#ffc61a
        fun sheetChips(options: List<String>, selected: Int,
                       onPick: (Int) -> Unit): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val btns = mutableListOf<Button>()
            fun paint(sel: Int) {
                btns.forEachIndexed { i, b ->
                    val on = i == sel
                    b.background = GradientDrawable().apply {
                        setColor(if (on) Color.rgb(27, 43, 51) else fieldBg)
                        cornerRadius = dp(12).toFloat()
                        setStroke(dp(1),
                            if (on) sheetYellow else fieldBorder)
                    }
                    b.setTextColor(if (on) sheetYellow else Color.WHITE)
                }
            }
            options.forEachIndexed { i, opt ->
                val b = Button(this).apply {
                    text = opt; textSize = 14f; isAllCaps = false
                    typeface = Typeface.create("sans-serif-medium",
                        Typeface.NORMAL)
                    includeFontPadding = false
                    minWidth = 0; minimumWidth = 0
                    minHeight = 0; minimumHeight = 0
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                        .apply {
                            if (i > 0) marginStart = dp(4)
                            if (i < options.lastIndex) marginEnd = dp(4)
                        }
                    setOnClickListener { paint(i); onPick(i) }
                }
                btns.add(b); row.addView(b)
            }
            paint(selected)
            return row
        }

        // v6.24: approved portrait design wala header
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headCol.addView(label("CricCast", 28f, Color.WHITE)
            .apply { setPadding(0, 0, 0, 0) })
        headCol.addView(label("GO LIVE SETUP", 13f, sheetYellow)
            .apply { setPadding(0, dp(2), 0, 0) })
        headRow.addView(headCol)
        headRow.addView(label("● LIVE", 13f, Color.rgb(255, 107, 112)).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT); cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(229, 72, 77))
            }
            setPadding(dp(14), dp(7), dp(14), dp(7))
        })
        box.addView(headRow)

        // ----- Title -----
        box.addView(sheetLabel("Title"))
        val autoTitle = chMatch?.let {
            if (it.teamA.isNotBlank() && it.teamB.isNotBlank())
                "${it.teamA} vs ${it.teamB} | Live Cricket Match" else null
        }
        // v7.4: match connected hai to usi ka title; purana
        // saved title (dusre match ka) kabhi chipka na rahe.
        val sheetTitle = when {
            autoTitle != null && titleMatchLink.isNotBlank() &&
                liveTitle.isNotBlank() -> liveTitle
            autoTitle != null -> autoTitle
            chMatch == null -> "Live Cricket Match"
            else -> liveTitle.ifBlank { "Live Cricket Match" }
        }
        val titleInput = sheetInput("Live Cricket Match", sheetTitle)
        box.addView(titleInput)
        box.addView(label("Stream by CricCast", 12f,
            Color.rgb(142, 163, 189), bold = false)
            .apply { setPadding(dp(2), dp(6), 0, 0) })

        // ----- Tournament Name -----
        box.addView(sheetLabel("Tournament Name"))
        val tournamentInput = sheetInput("Tournament Name", tournamentName)
        box.addView(tournamentInput)

        // ----- Description -----
        box.addView(sheetLabel("Description"))
        val descInput = sheetInput("Description",
            cleanLiveDescription(liveDescription).ifBlank { defaultLiveDescription() }).apply {
            setSingleLine(false); minLines = 3
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(128))
            setLineSpacing(0f, 1.45f)
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        box.addView(descInput)

        // ----- Template | Animation -----
        val taRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val templateCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(4) }
        }
        templateCol.addView(sheetLabel("Template"))
        // v6.31: Template dabane par photo wala chooser (approved
        // design) — chaaron strip photo ke saath, chunav save.
        var refreshEventDesign: (() -> Unit)? = null
        val templateBtn = Button(this).apply {
            text = "${StripRenderer.STRIP_DESIGN_NAMES[stripDesign]}  ▾"
            setTextColor(Color.WHITE); textSize = 15f
            typeface = fontRegular; isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(fieldBg); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), sheetYellow)
            }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
            setOnClickListener {
                // v6.50: wahi order jo Design panel me hai —
                // 1 number par CricCast Default, Navy-Gold nahi.
                val order = StripRenderer.STRIP_DESIGN_ORDER
                ensureBlueStripWebView()
                updateBlueStripData(force = true)
                val previewState =
                    if (state.scoreStarted) state else ScoreState()
                showTemplatePhotoChooser(
                    "Choose Template",
                    order.map { StripRenderer.STRIP_DESIGN_NAMES[it] },
                    order.map {
                        StripRenderer.renderStripPreview(
                            it, s = previewState)
                    },
                    order.indexOf(stripDesign).coerceAtLeast(0)) { pos ->
                    val i = order[pos]
                    pickStripDesign(i)
                    text = "${StripRenderer.STRIP_DESIGN_NAMES[i]}  ▾"
                    refreshEventDesign?.invoke()
                }
            }
        }
        templateCol.addView(templateBtn)
        val animCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(4) }
        }
        animCol.addView(sheetLabel("Animation"))
        // v6.31 (Askar): Animation me bhi photo dikhe — teeno
        // option apni photo ke saath, photo dabate hi chunav lage.
        val animNames = listOf("Event + Cards", "Event Only", "Off")
        animCol.addView(Button(this).apply {
            text = "${animNames[animationMode]}  ▾"
            setTextColor(Color.WHITE); textSize = 15f
            typeface = fontRegular; isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(fieldBg); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), fieldBorder)
            }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
            setOnClickListener {
                showTemplatePhotoChooser(
                    "Choose Animation", animNames,
                    animNames.indices.map {
                        StripRenderer.renderAnimationPreview(it) },
                    animationMode) { i ->
                    animationMode = i
                    text = "${animNames[i]}  ▾"
                }
            }
        })
        taRow.addView(templateCol); taRow.addView(animCol)
        box.addView(taRow)

        // ----- Privacy -----
        box.addView(sheetLabel("Privacy"))
        val privacyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val publicBtn = Button(this)
        val unlistedBtn = Button(this)
        fun stylePrivacy() {
            listOf(publicBtn to "public", unlistedBtn to "unlisted")
                .forEach { (btn, value) ->
                    val on = livePrivacy == value
                    btn.text = (if (on) "◉  " else "○  ") + value.uppercase()
                    btn.setTextColor(if (on) sheetYellow else Color.WHITE)
                    btn.textSize = 14f
                    btn.typeface = Typeface.create("sans-serif-medium",
                        Typeface.NORMAL)
                    btn.isAllCaps = false
                    btn.background = GradientDrawable().apply {
                        setColor(if (on) Color.rgb(27, 43, 51) else fieldBg)
                        cornerRadius = dp(12).toFloat()
                        setStroke(dp(1),
                            if (on) sheetYellow else fieldBorder)
                    }
                    btn.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                        .apply {
                            if (value == "public") marginEnd = dp(4)
                            else marginStart = dp(4)
                        }
                }
        }
        publicBtn.setOnClickListener { livePrivacy = "public"; stylePrivacy() }
        unlistedBtn.setOnClickListener { livePrivacy = "unlisted"; stylePrivacy() }
        stylePrivacy()
        privacyRow.addView(publicBtn); privacyRow.addView(unlistedBtn)
        box.addView(privacyRow)

        // ----- Monetization -----
        box.addView(sheetLabel("Monetization"))
        val monetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(fieldBg); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), fieldBorder)
            }
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        }
        monetRow.addView(label("Monetization", 15f, Color.WHITE, bold = false)
            .apply {
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        monetRow.addView(sheetToggle(
            prefs().getBoolean("monetization", false)) { on ->
            prefs().edit().putBoolean("monetization", on).apply()
        })
        box.addView(monetRow)
        box.addView(label(
            "Turn on to monetize this live. Works only if your channel " +
                "is monetized (YouTube Partner Program).",
            12f, Color.rgb(142, 163, 189), bold = false)
            .apply { setPadding(dp(2), dp(6), 0, 0) })

        // ----- v5.7: Event Design section (Title/Thumbnail ke neeche) -----
        // Askar: yahan poora section ho — abhi wala matching design
        // preview ke saath dikhe, yahin se chalu/band ho, aur aage aur
        // design aayein to yahin se chun sakenge.
        box.addView(sheetLabel("Event Design"))
        val eventPreview = ImageView(this).apply {
            setImageBitmap(StripRenderer.renderEventDesignPreview())
            scaleType = ImageView.ScaleType.FIT_CENTER
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: android.view.View,
                                        o: android.graphics.Outline) {
                    o.setRoundRect(0, 0, v.width, v.height,
                        dp(12).toFloat())
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(180)
            ).apply { bottomMargin = dp(8) }
        }
        box.addView(eventPreview)
        // v6.3: event design chuni strip se matching — naam wahi dikhta hai.
        // v6.31: Template badalte hi ye preview/naam bhi turant badle.
        val eventChipBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        box.addView(eventChipBox)
        refreshEventDesign = {
            eventPreview.setImageBitmap(StripRenderer.renderEventDesignPreview())
            eventChipBox.removeAllViews()
            eventChipBox.addView(Button(this).apply {
                text = StripRenderer.STRIP_DESIGN_NAMES[stripDesign] +
                    " (Matching)"
                setTextColor(sheetYellow); textSize = 14f
                typeface = Typeface.create("sans-serif-medium",
                    Typeface.NORMAL)
                isAllCaps = false; includeFontPadding = false
                minWidth = 0; minimumWidth = 0
                minHeight = 0; minimumHeight = 0
                background = GradientDrawable().apply {
                    setColor(Color.rgb(19, 42, 74))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.rgb(138, 116, 40))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
                ).apply { bottomMargin = dp(8) }
            })
        }
        refreshEventDesign?.invoke()
        val eventRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(fieldBg); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), fieldBorder)
            }
            setPadding(dp(16), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        }
        eventRow.addView(label(
            "Event Design",
            15f, Color.WHITE, bold = false)
            .apply {
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        eventRow.addView(sheetToggle(eventDesignOn) { on ->
            eventDesignOn = on
            prefs().edit().putBoolean("event_design_on", on).apply()
        })
        box.addView(eventRow)

        // ----- Thumbnail: bada preview (purana), 3 design grid -----
        val thumbHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        thumbHead.addView(sheetLabel("Thumbnail").apply {
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val thumbStatus = label("", 12f, Color.rgb(142, 163, 189),
            bold = false).apply {
            gravity = Gravity.END
            setPadding(0, dp(16), 0, dp(7))
        }
        setupThumbnailStatus = thumbStatus
        thumbHead.addView(thumbStatus)
        box.addView(thumbHead)
        val preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: android.view.View,
                                        o: android.graphics.Outline) {
                    o.setRoundRect(0, 0, v.width, v.height,
                        dp(12).toFloat())
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(202)
            ).apply { bottomMargin = dp(8) }
        }
        setupThumbnailPreview = preview
        box.addView(preview)
        fun refreshThumb() {
            tournamentName = tournamentInput.text.toString().trim()
            when (thumbnailMode) {
                "custom" -> {
                    if (selectedThumbnail == null) selectedThumbnail = loadCustomThumbnail()
                    if (selectedThumbnail == null) thumbnailMode = "auto"
                }
                "auto" -> selectedThumbnail = renderChosenThumbnail()
                else -> selectedThumbnail = null
            }
            preview.setImageBitmap(selectedThumbnail)
            preview.visibility = if (selectedThumbnail == null) View.GONE else View.VISIBLE
            thumbStatus.text = when (thumbnailMode) {
                "custom" -> "Custom thumbnail selected"
                "none" -> "No thumbnail"
                else -> {
                    val a = chMatch?.teamA?.takeIf { it.isNotBlank() }
                        ?: state.teamName.takeIf { it.isNotBlank() } ?: "Team A"
                    val b = chMatch?.teamB?.takeIf { it.isNotBlank() }
                        ?: state.opponentName.takeIf { it.isNotBlank() } ?: "Team B"
                    "Design ready ✓ — $a vs $b"
                }
            }
        }
        refreshThumb()
        tournamentInput.onChange { if (thumbnailMode == "auto") refreshThumb() }
        // v6.2: neeche 3 design chhoti photo ke saath chunne ke liye
        val designRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val designViews = mutableListOf<ImageView>()
        fun refreshDesignRow() {
            designViews.forEachIndexed { i, iv ->
                val on = i == thumbnailDesign && thumbnailMode == "auto"
                iv.background = GradientDrawable().apply {
                    setColor(fieldBg); cornerRadius = dp(10).toFloat()
                    setStroke(dp(if (on) 2 else 1),
                        if (on) sheetYellow else fieldBorder)
                }
                iv.setPadding(dp(2), dp(2), dp(2), dp(2))
            }
        }
        ThumbnailRenderer.DESIGN_NAMES.forEachIndexed { i, _ ->
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = object :
                    android.view.ViewOutlineProvider() {
                    override fun getOutline(v: android.view.View,
                                            o: android.graphics.Outline) {
                        o.setRoundRect(0, 0, v.width, v.height,
                            dp(10).toFloat())
                    }
                }
                setImageBitmap(ThumbnailRenderer.render(i,
                    chMatch?.teamA?.takeIf { it.isNotBlank() } ?: "Team One",
                    chMatch?.teamB?.takeIf { it.isNotBlank() } ?: "Team Two",
                    tournamentName, thumbnailOvers()))
                layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f)
                    .apply {
                        if (i > 0) marginStart = dp(4)
                        if (i < 2) marginEnd = dp(4)
                        bottomMargin = dp(8)
                    }
                setOnClickListener {
                    thumbnailDesign = i; thumbnailMode = "auto"
                    refreshThumb(); refreshDesignRow()
                }
            }
            designViews.add(iv); designRow.addView(iv)
        }
        refreshDesignRow()
        box.addView(designRow)
        val thumbBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun thumbBtn(t: String) = Button(this).apply {
            text = t; setTextColor(Color.WHITE); textSize = 14f
            typeface = Typeface.create("sans-serif-medium",
                Typeface.NORMAL)
            isAllCaps = false; includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = GradientDrawable().apply {
                setColor(Color.rgb(19, 42, 74))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.rgb(58, 90, 133))
            }
        }
        val editBtn = thumbBtn("Edit Thumbnail")
        editBtn.setOnClickListener {
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
                }, 702)
            } catch (e: Exception) { toast("Picker failed") }
        }
        val noneBtn = thumbBtn("No Thumbnail")
        noneBtn.setOnClickListener { thumbnailMode = "none"; refreshThumb() }
        editBtn.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
            .apply { marginEnd = dp(4) }
        noneBtn.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
            .apply { marginStart = dp(4) }
        thumbBtnRow.addView(editBtn); thumbBtnRow.addView(noneBtn)
        box.addView(thumbBtnRow)

        // ----- Video Quality / Frame Rate / Bitrate -----
        box.addView(sheetLabel("Video Quality"))
        box.addView(sheetChips(listOf("480p", "720p", "1080p"),
            when (streamHeight) { 480 -> 0; 1080 -> 2; else -> 1 }) { i ->
            val sizes = listOf(854 to 480, 1280 to 720, 1920 to 1080)
            streamWidth = sizes[i].first; streamHeight = sizes[i].second
        })
        box.addView(sheetLabel("Frame Rate"))
        box.addView(sheetChips(listOf("30 FPS", "60 FPS"), if (fps == 60) 1 else 0) {
            fps = if (it == 0) 30 else 60
        })
        box.addView(sheetLabel("Bitrate (kbps)"))
        box.addView(sheetChips(listOf("1500", "2500", "4000", "6000"),
            listOf(1500, 2500, 4000, 6000).indexOf(bitrateKbps).coerceAtLeast(0)) {
            bitrateKbps = listOf(1500, 2500, 4000, 6000)[it]
        })


        // v6.24 (Askar): Title vagera dalte time phone seedha
        // (portrait) rahe. Sheet poori portrait screen par, START
        // LIVE neeche fixed. Camera preview peeche chalta rahega.
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgSheet)
        }
        outer.addView(ScrollView(this).apply { addView(box) },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgSheet)
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        outer.addView(bottomBar)
        val dialog = AlertDialog.Builder(this, R.style.Theme_CricCast_Dialog)
            .setView(outer).create()
        val startBtn = Button(this).apply {
            text = "● START LIVE"; setTextColor(Color.WHITE)
            textSize = 17f; typeface = fontBold; isAllCaps = false
            includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            background = GradientDrawable().apply {
                setColor(Color.rgb(220, 38, 38))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        }
        startBtn.setOnClickListener {
            liveTitle = titleInput.text.toString().trim()
                .ifBlank { "Live Cricket Match" }
            tournamentName = tournamentInput.text.toString().trim()
            liveDescription = cleanLiveDescription(descInput.text.toString())
            captureInputs(); savePrefs()
            if (thumbnailMode == "auto") selectedThumbnail = renderChosenThumbnail()
            selectedThumbnail?.let { saveThumbnailToGallery(it) }
            // v6.12: yahan stopPreview/startPreview ki race live ko
            // black/wapas kar deti thi — camera chalta rahe, encoder
            // prepareStream me quality ke hisaab se banega.
            if (liveMode) { ensureCameraOn(); ensureFilter(); refreshOverlay() }
            dialog.dismiss()
            // v6.24: START LIVE par phone wapas aada (landscape),
            // camera live landscape me hi chalegi. Rotation settle
            // hone ka chhota samay do, phir live shuru (countdown
            // 3-2-1 bhi usi beech chalega).
            timerHandler.postDelayed({
                if (liveMode) {
                    ensureCameraOn(); ensureFilter(); refreshOverlay()
                    applyCameraSettings()
                }
                onConfirm()
            }, 700)
        }
        bottomBar.addView(startBtn)
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setTextColor(Color.rgb(159, 179, 204)); textSize = 15f
            typeface = Typeface.create("sans-serif-medium",
                Typeface.NORMAL)
            isAllCaps = false; includeFontPadding = false
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(8) }
        }
        cancelBtn.setOnClickListener { dialog.dismiss() }
        bottomBar.addView(cancelBtn)
        dialog.setOnDismissListener {
            (dialog.window?.decorView as? FrameLayout)
                ?.let { appNoticeHosts.remove(it) }
            setupThumbnailPreview = null; setupThumbnailStatus = null
            // v6.24: sheet band (START LIVE / CANCEL / back) = wapas
            // landscape camera. Live chal rahi ho to use haath nahi.
            if (setupSheetOpen) {
                setupSheetOpen = false
                if (liveMode) {
                    requestedOrientation =
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    applyImmersive(true)
                    ensureCameraOn(); ensureFilter(); refreshOverlay()
                    applyCameraSettings(); schedulePreviewWatchdog()
                }
            }
        }
        if (liveMode) {
            setupSheetOpen = true
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            applyImmersive(false)
        }
        dialog.show()
        (dialog.window?.decorView as? FrameLayout)?.let {
            if (!appNoticeHosts.contains(it)) appNoticeHosts.add(it)
        }
        dialog.window?.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(bgSheet))
        dialog.window?.setLayout(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        dialog.window?.setGravity(Gravity.CENTER)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 702 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val bmp = decodeThumbnail(uri) ?: throw IllegalStateException("image read fail")
            selectedThumbnail = bmp; thumbnailMode = "custom"
            // Apni photo jaisi hai waisi — PNG me save, quality change nahi
            File(filesDir, "custom_thumbnail.png").outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            try { File(filesDir, "custom_thumbnail.jpg").delete() } catch (_: Exception) {}
            try { File(filesDir, "custom_thumbnail.png").delete() } catch (_: Exception) {}
            setupThumbnailPreview?.visibility = View.VISIBLE
            setupThumbnailPreview?.setImageBitmap(bmp)
            setupThumbnailStatus?.text = "Custom thumbnail selected ✓"
            savePrefs()
        } catch (e: Exception) { toast("Thumbnail failed") }
    }

    private fun decodeThumbnail(uri: Uri): Bitmap? {
        // Apni photo jaisi hai waisi: crop/scale nahi, border cut nahi.
        // Sirf bahut badi photo memory ke liye sample hoti hai.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 2560 || bounds.outHeight / sample > 2560) sample *= 2
        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    private fun loadCustomThumbnail(): Bitmap? = try {
        val png = File(filesDir, "custom_thumbnail.png")
        val jpg = File(filesDir, "custom_thumbnail.jpg")
        when {
            png.exists() -> BitmapFactory.decodeFile(png.absolutePath)
            jpg.exists() -> BitmapFactory.decodeFile(jpg.absolutePath)
            else -> null
        }
    } catch (_: Exception) { null }

    private fun jpegBytes(bmp: Bitmap): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return out.toByteArray()
    }

    private fun saveThumbnailToGallery(bmp: Bitmap) {
        try {
            val name = "criccast_thumbnail_${System.currentTimeMillis()}.jpg"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CRICCAST")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                uri?.let { contentResolver.openOutputStream(it)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out) } }
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "CRICCAST")
                dir.mkdirs()
                File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            }
        } catch (_: Exception) {}
    }

    // v10.1 (Askar): Description me kisi dusri app/company ka naam
    // nahi jayega (copyright risk). Purani saved description me woh
    // line ho to use bhi saaf karke dikhao/bhejo.
    private fun cleanLiveDescription(desc: String): String = desc
        .replace(Regex("(?i)Scores update live from CricHeroes\\.?"), "Scores update live.")
        .replace(Regex("(?i)\\bCricHeroes\\b"), "")
        .replace(Regex("[ \\t]{2,}"), " ")
        .lines().joinToString("\n") { it.trim() }.trim()

    private fun defaultLiveDescription(): String =
        "Live cricket match — streaming live with CRIC CAST\n" +
            "Scores update live.\n" +
            "#CRICCAST #LiveCricket #Cricket"

    // v5.7: thumbnail me team naam usi time jud jayein jab match ki
    // link paste/connect ho (Askar). Naam badle tabhi dobara banta hai.
    private var lastThumbnailTeams = ""

    private fun refreshThumbnailFromMatch() {
        if (thumbnailMode != "auto") return
        val a = chMatch?.teamA?.takeIf { it.isNotBlank() }
            ?: state.teamName.takeIf { it.isNotBlank() } ?: "Team A"
        val b = chMatch?.teamB?.takeIf { it.isNotBlank() }
            ?: state.opponentName.takeIf { it.isNotBlank() } ?: "Team B"
        val key = "$thumbnailDesign|$a|$b|$tournamentName|${thumbnailOvers()}"
        if (key == lastThumbnailTeams && selectedThumbnail != null) return
        lastThumbnailTeams = key
        selectedThumbnail = renderChosenThumbnail()
        // GO LIVE sheet khuli ho to preview me naam turant dikhe
        setupThumbnailPreview?.let {
            it.visibility = View.VISIBLE
            it.setImageBitmap(selectedThumbnail)
        }
        setupThumbnailStatus?.text =
            "Design ready ✓ — it will be applied when you go live. " +
                        "${ThumbnailRenderer.DESIGN_NAMES[thumbnailDesign]} — $a vs $b"
    }

    private fun thumbnailOvers(): Int =
        if (state.totalOversKnown && state.totalOvers in 1..50) state.totalOvers else 0

    /** v9.7: chuna hua thumbnail design, team naam + overs connected match se. */
    private fun renderChosenThumbnail(): Bitmap {
        val teamA = chMatch?.teamA?.takeIf { it.isNotBlank() }
            ?: state.teamName.takeIf { it.isNotBlank() } ?: "Team A"
        val teamB = chMatch?.teamB?.takeIf { it.isNotBlank() }
            ?: state.opponentName.takeIf { it.isNotBlank() } ?: "Team B"
        return ThumbnailRenderer.render(thumbnailDesign, teamA, teamB, tournamentName, thumbnailOvers())
    }

    // ---------- v10.2 End stream HTML ----------
    /** END confirm ke baad Askar ki nayi thanks HTML file exact
     *  full-screen chalegi — phone par WebView se aur live stream
     *  ke andar usi WebView ke frame overlay se. File asset me
     *  byte-to-byte hai; design/animation me koi badlav nahi.
     *  HTML ki 8-second background animation poori hone par live
     *  band hokar home. Page load na ho to purani end screen. */
    private fun showEndAnimationThenStop() {
        if (endAnimationRunning) return
        endAnimationRunning = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        userEndingLive = true
        countdownRunning = false
        countdownHandler.removeCallbacksAndMessages(null)
        countdownText?.visibility = View.GONE
        val wasStreaming = ::camera.isInitialized && camera.isStreaming
        val bgBmp = try {
            BitmapFactory.decodeResource(resources, R.drawable.end_screen)
        } catch (_: Exception) { null }
        val decor = window.decorView as? FrameLayout
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(1, 5, 32))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            isClickable = true
        }
        val fallbackImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(1, 5, 32))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
        }
        if (bgBmp != null) fallbackImg.setImageBitmap(bgBmp)
        container.addView(fallbackImg)
        val webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false; isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = false
            settings.textZoom = 100
            webViewClient = WebViewClient()
            loadUrl("file:///android_asset/criccast-thanks.html")
        }
        endAnimWebView = webView
        container.addView(webView)
        try { decor?.addView(container) } catch (_: Exception) {}
        val startedAt = System.currentTimeMillis()
        val frame = object : Runnable {
            override fun run() {
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed >= 8250 || isFinishing || isDestroyed) {
                    finishEndAnimation(container, wasStreaming)
                    return
                }
                if (wasStreaming && webView.width > 0 && webView.height > 0) {
                    try {
                        val bmp = Bitmap.createBitmap(
                            streamWidth.coerceAtLeast(640),
                            streamHeight.coerceAtLeast(360),
                            Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.rgb(1, 5, 32))
                        canvas.scale(
                            bmp.width.toFloat() / webView.width,
                            bmp.height.toFloat() / webView.height)
                        webView.draw(canvas)
                        ensureFilter()
                        overlayFilter.setImage(bmp)
                    } catch (_: Exception) {}
                }
                endAnimHandler.postDelayed(this, 100)
            }
        }
        endAnimHandler.post(frame)
    }

    private fun finishEndAnimation(screenView: View, wasStreaming: Boolean) {
        if (!endAnimationRunning) return
        endAnimationRunning = false
        endAnimHandler.removeCallbacksAndMessages(null)
        try {
            endAnimWebView?.stopLoading()
            endAnimWebView?.destroy()
        } catch (_: Exception) {}
        endAnimWebView = null
        try { (screenView.parent as? FrameLayout)?.removeView(screenView) }
        catch (_: Exception) {}
        try { endAnimPlayer?.stop() } catch (_: Exception) {}
        try { endAnimPlayer?.release() } catch (_: Exception) {}
        endAnimPlayer = null
        if (wasStreaming || streamStarting) {
            stopRecordingIfAny()
            try { if (::camera.isInitialized) camera.stopStream() }
            catch (_: Exception) {}
            onStreamStopped("")
        } else exitLiveToHome()
    }

    /** v6.37 End card: Askar approved landscape design photo hi
     *  full screen aati hai — logo chota, THANKS FOR WATCHING upar,
     *  SEE YOU IN THE NEXT MATCH neeche. Design change nahi,
     *  sirf halka fade-in. */
    private fun renderEndCard(bg: Bitmap?, logo: Bitmap?, t: Float): Bitmap {
        val w = streamWidth.coerceAtLeast(640)
        val h = streamHeight.coerceAtLeast(360)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(2, 8, 40))
        if (bg != null) {
            // Cover: poori screen bhare, design kata nahi (16:9 same hai)
            val scale = maxOf(w.toFloat() / bg.width, h.toFloat() / bg.height)
            val dw = bg.width * scale
            val dh = bg.height * scale
            val fade = (t / 0.25f).coerceIn(0f, 1f)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255 * fade).toInt()
            }
            canvas.drawBitmap(bg, null,
                RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f),
                paint)
        }
        return bmp
    }

    // ---------- Streaming ----------
    private fun toggleStream() {
        if (::camera.isInitialized && camera.isStreaming) {
            userEndingLive = true // v6.12: ye Askar ka END hai
            stopRecordingIfAny()
            camera.stopStream()
            onStreamStopped("Stream ended")
            return
        }
        captureInputs()
        val key = savedStreamKey.trim()
        val ytAllowed = prefs().getBoolean("stream_to_youtube", true)
        val fbAllowed = prefs().getBoolean("stream_to_facebook", false)
        if ((!ytAllowed || ytIngestionUrl.isBlank()) &&
            (!fbAllowed || fbIngestionUrl.isBlank()) && key.isBlank() &&
            !savedRtmpBase.contains("live2/")
        ) {
            toast(if (liveMode)
                "Add stream key or sign in"
            else "Add stream key or sign in")
            return
        }
        if (liveMode) {
            // Already on preview screen: start RTMP in place, camera stays on.
            startStreamNow()
            return
        }
        // Camera turns ON only now, on the live screen.
        enterLive(startStream = true)
    }

    /** v6.11: START LIVE par pehle 3-2-1 countdown, phir live. */
    private fun startStreamNow() {
        if (!liveMode || !::camera.isInitialized || camera.isStreaming) return
        if (countdownRunning || streamStarting) return
        ensureCameraOn()
        countdownRunning = true
        streamStarting = true
        updateLiveTopButtons()
        var n = 3
        fun step() {
            if (!countdownRunning || !liveMode) return
            if (n == 0) {
                countdownText?.visibility = View.GONE
                countdownRunning = false
                streamStarting = false
                startStreamNowReal()
                return
            }
            countdownText?.apply {
                text = n.toString(); visibility = View.VISIBLE
                scaleX = 1.35f; scaleY = 1.35f; alpha = 1f
                animate().scaleX(1f).scaleY(1f).setDuration(650).start()
            }
            statusText.visibility = View.VISIBLE
            statusText.text = "Going live… $n"
            n--
            countdownHandler.postDelayed({ step() }, 1000)
        }
        step()
    }

    private fun startStreamNowReal() {
        if (!liveMode || !::camera.isInitialized || camera.isStreaming) return
        ensureCameraOn()
        stripOn = true
        userEndingLive = false
        val wasRecording = camera.isRecording
        endReplayPlayback(); stopReplayBuffer()
        val key = savedStreamKey.trim()
        val base = savedRtmpBase.trim().trimEnd('/')
        val url = when {
            fbIngestionUrl.isNotBlank() &&
                prefs().getBoolean("stream_to_facebook", false) ->
                fbIngestionUrl
            ytIngestionUrl.isNotBlank() &&
                prefs().getBoolean("stream_to_youtube", true) -> ytIngestionUrl
            key.isNotBlank() && base.isNotBlank() -> "$base/$key"
            base.contains("live2/") -> base
            else -> {
                // v6.12: key na ho to bhi live screen par hi raho,
                // wapas home nahi phenko
                toast("No stream key")
                streamStarting = false
                updateLiveTopButtons()
                return
            }
        }
        lastStreamUrl = url
        streamStarting = true
        updateLiveTopButtons()
        statusText.visibility = View.VISIBLE
        statusText.text = "⏳ Connecting…"
        // v6.12: replay recording band hone me thoda samay lagta hai;
        // turant encoder prepare karne se live start hokar gir jati
        // thi. Recording chal rahi thi to ruk kar shuru karo.
        if (wasRecording) {
            timerHandler.postDelayed({
                if (liveMode && !userEndingLive) beginStream(url)
            }, 800)
        } else beginStream(url)
    }

    private fun beginStream(url: String) {
        if (!liveMode || !::camera.isInitialized || camera.isStreaming) return
        if (!camera.isOnPreview) {
            // Camera abhi khula nahi — pehle preview, phir live
            ensureCameraOn()
            timerHandler.postDelayed({
                if (liveMode && !userEndingLive && !camera.isStreaming)
                    beginStream(url)
            }, 900)
            return
        }
        val audioOk = camera.prepareAudio(128 * 1024, 44100, true)
        val videoOk = camera.prepareVideo(streamWidth, streamHeight, fps, bitrateKbps * 1024, 0)
        if (!audioOk || !videoOk) {
            statusText.text = "⚠ Encoder failed — lower quality"
            toast("Encoder failed")
            streamStarting = false
            updateLiveTopButtons()
            ensureCameraOn()
            return
        }
        ensureFilter(); refreshOverlay()
        applyCameraSettings()
        streamStarting = true
        statusText.text = "⏳ Connecting…"
        // v6.14: live start hote hi wahi button END ban jayega
        updateLiveTopButtons()
        if (setSaveVideo) {
            try {
                val dir = File(
                    getExternalFilesDir(Environment.DIRECTORY_MOVIES), "CRICCAST")
                dir.mkdirs()
                val file = File(dir, "criccast_" +
                    java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                        .format(java.util.Date()) + ".mp4")
                recordingFile = file
                camera.startStreamAndRecord(url, file.absolutePath,
                    object : RecordController.Listener {
                        override fun onStatusChange(status: RecordController.Status) {}
                        override fun onError(exception: Exception?) {
                            runOnUiThread {
                            }
                        }
                        override fun onNewBitrate(bitrate: Long) {}
                    })
            } catch (e: Exception) {
                recordingFile = null
                camera.startStream(url)
            }
        } else {
            camera.startStream(url)
        }
    }

    private fun onStreamStopped(msg: String) {
        if (liveStartedAt > 0) {
            UserTracking.liveEvent(this, currentVersionName(), started = false)
        }
        if (ytBroadcastId.isNotBlank() && ytAccessToken.isNotBlank()) {
            val token = ytAccessToken; val bid = ytBroadcastId
            thread { YouTubeLive.complete(token, bid) }
        }
        ytBroadcastId = ""; ytIngestionUrl = ""
        if (fbLiveVideoId.isNotBlank()) {
            val token = prefs().getString("fb_page_token", "") ?: ""
            val id = fbLiveVideoId
            if (token.isNotBlank())
                thread { FacebookLive.endLive(token, id) }
        }
        fbLiveVideoId = ""; fbIngestionUrl = ""
        streamStarting = false
        liveStartedAt = 0
        liveInBackground = false
        updateLiveTopButtons()
        // v6.11: stream band/chalu wala toast nahi (Askar)
        // Back to home: camera OFF, CricHeroes score keeps updating.
        exitLiveToHome()
    }

    // ConnectChecker callbacks (may arrive off the UI thread; never log the URL/key)
    override fun onConnectionStarted(url: String) {
        runOnUiThread { statusText.text = "⏳ Connecting…" }
    }
    override fun onConnectionSuccess() {
        runOnUiThread {
            liveStartedAt = System.currentTimeMillis()
            previewStartedAt = 0
            streamStarting = false
            stripOn = true
            ensureFilter(); refreshOverlay()
            updateLiveTopButtons()
            updatePipParams()
            timerHandler.removeCallbacks(timerRunnable)
            timerHandler.post(timerRunnable)
            if (chConnected) { startChPolling(); refreshChFresh() }
            replayHandler.postDelayed({ startReplayBuffer() }, 4000)
            UserTracking.liveEvent(this, currentVersionName(), started = true)
            if (ytBroadcastId.isNotBlank() && ytAccessToken.isNotBlank()) {
                val token = ytAccessToken; val bid = ytBroadcastId
                thread { YouTubeLive.goLive(token, bid) }
            }
        }
    }
    override fun onConnectionFailed(reason: String) {
        runOnUiThread {
            if (userEndingLive) return@runOnUiThread
            // v6.12: pehle apne aap dobara judne ki koshish karo;
            // pehle fail hote hi app home par phenk deta tha —
            // "live start hokar wapas aa jati hai" wahi tha.
            val retrying = try {
                lastStreamUrl.isNotBlank() &&
                    camera.streamClient.reTry(4000, reason, lastStreamUrl)
            } catch (_: Exception) { false }
            if (retrying) {
                streamStarting = true
                statusText.visibility = View.VISIBLE
                statusText.text = "⏳ Reconnecting…"
                updateLiveTopButtons()
                return@runOnUiThread
            }
            liveFailedStayOnScreen("Connection failed — tap GO LIVE")
        }
    }
    override fun onDisconnect() {
        runOnUiThread {
            if (userEndingLive) return@runOnUiThread
            if (liveStartedAt > 0 || streamStarting)
                liveFailedStayOnScreen("Live disconnected — tap GO LIVE")
        }
    }

    /** v6.12: live gire to live screen par hi raho — camera chalta
     *  rahe, GO LIVE dobara dabakar phir live ho sake. Home sirf
     *  END confirm ya back se. */
    private fun liveFailedStayOnScreen(msg: String) {
        stopRecordingIfAny()
        stopReplayBuffer()
        try { if (camera.isStreaming) camera.stopStream() }
        catch (_: Exception) {}
        streamStarting = false
        liveStartedAt = 0
        liveInBackground = false
        previewStartedAt = System.currentTimeMillis()
        if (liveMode) {
            statusText.visibility = View.VISIBLE
            statusText.text = "⚠ $msg"
            toast(msg)
            updateLiveTopButtons()
            ensureCameraOn()
            ensureFilter(); refreshOverlay()
        }
    }
    override fun onAuthError() {
        runOnUiThread { toast("Auth error — check stream key") }
    }
    override fun onAuthSuccess() {}
    override fun onNewBitrate(bitrate: Long) {}

    // ---------- Prefs (stream key is never stored) ----------
    private fun prefs() = getSharedPreferences("criccast", Context.MODE_PRIVATE)

    private fun loadPrefs() {
        // v6.95: Askar ki black_red strip background asal PNG
        // jaisi hai waisi (2290x169, transparent kone).
        if (StripRenderer.blackRedStripBitmap == null) {
            StripRenderer.blackRedStripBitmap = try {
                BitmapFactory.decodeResource(resources,
                    R.drawable.black_red_strip,
                    BitmapFactory.Options().apply { inScaled = false })
            } catch (_: Exception) { null }
        }
        // v6.71: Askar ki khali purple strip PNG byte-to-byte
        // waisi hi background; resize/recompress bilkul nahi.
        // v6.80: Askar ki nayi navy-yellow strip image byte-to-byte
        // waisi hi background; resize/recompress bilkul nahi.
        // v6.83: Askar ki CRIC CAST wali strip, safed kone
        // transparent, design same-to-same background.
        // v6.87: Askar purple-cyan strip, safed kone transparent.
        val p = prefs()
        // v5.4: sirf Navy Yellow Live strip hai — purani chuni strip
        // jo bhi ho, hamesha yahi lagegi.
        themeIndex = 0
        p.edit().putInt("theme", 0).apply()
        streamWidth = p.getInt("stream_width", 1280); streamHeight = p.getInt("stream_height", 720)
        fps = p.getInt("stream_fps", 30); bitrateKbps = p.getInt("stream_bitrate", 4000)
        thumbnailMode = p.getString("thumbnail_mode", "auto") ?: "auto"
        thumbnailDesign = p.getInt("thumbnail_design", 0)
            .coerceIn(0, ThumbnailRenderer.DESIGN_NAMES.size - 1)
        // Askar: pehle ek baar chuna custom thumbnail har baar app
        // kholne par aage aa jata tha — use ek baar saaf karke
        // default naya design lagao. Uske baad gallery se naya
        // custom chunna phir se kaam karega.
        if (!p.getBoolean("thumbnail_custom_cleared_v62", false)) {
            try { File(filesDir, "custom_thumbnail.jpg").delete() } catch (_: Exception) {}
            try { File(filesDir, "custom_thumbnail.png").delete() } catch (_: Exception) {}
            thumbnailMode = "auto"
            thumbnailDesign = 0
            selectedThumbnail = null
            p.edit().putBoolean("thumbnail_custom_cleared_v62", true)
                .putString("thumbnail_mode", "auto")
                .putInt("thumbnail_design", 0).apply()
        }
        liveTitle = p.getString("live_title", "") ?: ""
        titleMatchLink = p.getString("title_match_link", "") ?: ""
        tournamentName = p.getString("tournament_name", "") ?: ""
        liveDescription = cleanLiveDescription(p.getString("live_description", "") ?: "")
        livePrivacy = p.getString("live_privacy", "public") ?: "public"
        animationMode = p.getInt("animation_mode", 0).coerceIn(0, 2)
        eventDesignOn = p.getBoolean("event_design_on", true)
        // Purana chunav jo bhi ho, app Default strip se khulta hai
        // — purana chunav jo bhi ho yahi lagegi.
        stripDesign = StripRenderer.DEFAULT_STRIP_DESIGN
        StripRenderer.stripDesign = stripDesign
        p.edit().putInt("strip_design", stripDesign).apply()
        // v6.35 (Askar): Neon Purple strip + Shield thumbnail
        // ek baar default lagao, baad me chunav uska apna rahega.
        if (!p.getBoolean("neon_shield_v635", false)) {
            stripDesign = 4
            thumbnailDesign = 2
            thumbnailMode = "auto"
            p.edit().putBoolean("neon_shield_v635", true)
                .putInt("strip_design", 4)
                .putInt("thumbnail_design", 2)
                .putString("thumbnail_mode", "auto").apply()
        }
        // v9.7 (Askar): naye thumbnail design pehli baar default
        // Helmet VS + auto, baad me chunav uska apna rahega.
        if (!p.getBoolean("thumbnail_v97", false)) {
            thumbnailDesign = 0
            thumbnailMode = "auto"
            selectedThumbnail = null
            p.edit().putBoolean("thumbnail_v97", true)
                .putInt("thumbnail_design", 0)
                .putString("thumbnail_mode", "auto").apply()
        }
        // v6.3: purani list me 1 = Photo Strip thi, nayi list me
        // design badal gaye — pehli baar default Navy-Gold lagao,
        // uske baad chunav save rahega.
        if (!p.getBoolean("strip_design_v63", false)) {
            stripDesign = 0
            p.edit().putBoolean("strip_design_v63", true)
                .putInt("strip_design", 0).apply()
        }
        // v6.18 (Askar): 3 number Emerald Teal strip pehli baar
        // apne aap lag jaye (Floating Capsule ki jagah); baad me
        // Design se badal sakte hain, chunav save rahega.
        if (!p.getBoolean("strip_design_v618", false)) {
            stripDesign = 3
            p.edit().putBoolean("strip_design_v618", true)
                .putInt("strip_design", 3).apply()
        }
        // v6.38 (Askar approved photo): sahi set Neon strip
        // ek baar apne aap lag jaye; baad me chunav uska apna.
        if (!p.getBoolean("neon_strip_v638", false)) {
            stripDesign = 4
            p.edit().putBoolean("neon_strip_v638", true)
                .putInt("strip_design", 4).apply()
        }
        // v6.39 (Askar reference photo): exact wahi strip
        // ek baar apne aap lag jaye; baad me chunav uska apna.
        if (!p.getBoolean("exact_strip_v639", false)) {
            stripDesign = 4
            p.edit().putBoolean("exact_strip_v639", true)
                .putInt("strip_design", 4).apply()
        }
        // v6.40 (Askar approved photo): side crop saaf wali
        // Neon strip ek baar apne aap lag jaye; baad me chunav uska apna.
        if (!p.getBoolean("exact_strip_v640", false)) {
            stripDesign = 4
            p.edit().putBoolean("exact_strip_v640", true)
                .putInt("strip_design", 4).apply()
        }
        // v6.42 (Askar ki PNG): PNG strip ek baar apne aap lag
        // jaye; baad me Design se chunav uska apna rahega.
        if (!p.getBoolean("png_strip_v642", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v642", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.43 (Askar: Dalo): professional border wali PNG strip
        // ek baar apne aap lag jaye; baad me chunav uska apna.
        if (!p.getBoolean("png_strip_v643", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v643", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.44: asal quality wali strip ek baar apne aap lag
        // jaye; baad me Design se chunav uska apna rahega.
        if (!p.getBoolean("png_strip_v645", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v645", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.46 (Askar: jo strip bheji thi wahi lagao): bheji hui
        // PNG strip is update par pakka apne aap lag jaye, purani
        // saved choice dusri strip na laaye.
        if (!p.getBoolean("png_strip_v646", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v646", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.47 (Askar: white background kyo hai): transparent
        // background wali wahi PNG strip is update par apne aap
        // lag jaye; baad me Design se chunav uska apna rahega.
        if (!p.getBoolean("png_strip_v647", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v647", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.48 (Askar: black border hatao, peeli border halki
        // rakho): wahi PNG strip is update par apne aap lag jaye;
        // baad me Design se chunav uska apna rahega.
        if (!p.getBoolean("png_strip_v648", false)) {
            stripDesign = 5
            p.edit().putBoolean("png_strip_v648", true)
                .putInt("strip_design", 5).apply()
        }
        // v6.50 (Askar): Navy-Gold Premium remove, CricCast
        // Default number 1 — jab bhi koi app khole, pehle yahi
        // strip lagi ho; baad me woh Design se badal sakta hai.
        // Isliye har app open par default yahi lagta hai, purani
        // saved choice (Navy-Gold samet) pehle nahi aayegi.
        stripDesign = StripRenderer.DEFAULT_STRIP_DESIGN
        p.edit().putInt("strip_design", stripDesign).apply()
        StripRenderer.stripDesign = stripDesign
        // v4.6: purane match ke team/batter/bowler naam wapas load nahi —
        // strip score aane tak saaf khali rahegi.
        state.totalOvers = p.getInt("overs", 20)
        setLiveIndicator = p.getBoolean("set_live_indicator", true)
        setSaveVideo = p.getBoolean("set_save_video", false)
        setFlipFront = p.getBoolean("set_flip_front", false)
        setStabilization = p.getBoolean("set_stabilization", false)
        setFocusMF = p.getBoolean("set_focus_mf", false)
        setFocusDistance = p.getFloat("set_focus_dist", 2f)
        setChroma = p.getBoolean("set_chroma", false)
        setChromaSensitivity = p.getFloat("set_chroma_sens", 0.4f)
        setChromaBg = p.getInt("set_chroma_bg", 0)
    }

    private fun saveCameraSettings() {
        prefs().edit()
            .putBoolean("set_live_indicator", setLiveIndicator)
            .putBoolean("set_save_video", setSaveVideo)
            .putBoolean("set_flip_front", setFlipFront)
            .putBoolean("set_stabilization", setStabilization)
            .putBoolean("set_focus_mf", setFocusMF)
            .putFloat("set_focus_dist", setFocusDistance)
            .putBoolean("set_chroma", setChroma)
            .putFloat("set_chroma_sens", setChromaSensitivity)
            .putInt("set_chroma_bg", setChromaBg)
            .apply()
    }

    /** Apply persisted camera settings to the running preview/stream. */
    private fun applyCameraSettings() {
        if (!::camera.isInitialized) return
        try {
            val flip = setFlipFront && camera.isFrontCamera()
            camera.glInterface.setIsPreviewHorizontalFlip(flip)
            camera.glInterface.setIsStreamHorizontalFlip(flip)
        } catch (_: Exception) {}
        try {
            if (setStabilization) {
                camera.enableVideoStabilization()
                camera.enableOpticalVideoStabilization()
            } else {
                camera.disableVideoStabilization()
                camera.disableOpticalVideoStabilization()
            }
        } catch (_: Exception) {}
        try {
            if (setFocusMF) {
                camera.disableAutoFocus()
                camera.setFocusDistance(setFocusDistance)
            } else camera.enableAutoFocus()
        } catch (_: Exception) {}
        applyChroma()
        applyCameraFilter()
        if (::statusText.isInitialized) {
            statusText.visibility =
                if (!fullscreenControls && setLiveIndicator)
                    View.VISIBLE else View.GONE
        }
        liveIndicatorBoxRef?.visibility =
            if (!fullscreenControls && setLiveIndicator)
                View.VISIBLE else View.GONE
    }

    companion object {
        val FILTER_NAMES = listOf("Original", "Natural HD", "Pro Sports HD",
            "Bright Sun", "Night Pro", "Cloudy")
    }



    /** Asli GL filter camera par; overlay strip se pehle lagta hai
     *  taaki score strip ka rang na badle, sirf camera video badle. */
    private fun applyCameraFilter() {
        if (!::camera.isInitialized) return
        try {
            // pehle saare camera filter hatao, phir chuna hua lagao
            listOf(temperatureFilter, brightnessFilter, contrastFilter,
                exposureFilter, sharpnessFilter).forEach { f ->
                if (camFiltersAdded.remove(f)) {
                    try { camera.glInterface.removeFilter(f) } catch (_: Exception) {}
                }
            }
            fun add(f: com.pedro.encoder.input.gl.render.filters.BaseFilterRender) {
                camera.glInterface.addFilter(0, f)
                camFiltersAdded.add(f)
            }
            when (cameraFilterMode) {
                1 -> { // Natural HD — halka saaf, asal rang
                    contrastFilter.setContrast(1.08f); add(contrastFilter)
                    sharpnessFilter.setSharpness(0.35f); add(sharpnessFilter)
                    brightnessFilter.setBrightness(0.02f); add(brightnessFilter)
                }
                2 -> { // Pro Sports HD — tez rang, saaf kinare
                    contrastFilter.setContrast(1.18f); add(contrastFilter)
                    sharpnessFilter.setSharpness(0.6f); add(sharpnessFilter)
                    temperatureFilter.setTemperature(0.15f); add(temperatureFilter)
                    brightnessFilter.setBrightness(0.03f); add(brightnessFilter)
                }
                3 -> { // Bright Sun — tez dhoop me exposure kam
                    exposureFilter.setExposure(-0.25f); add(exposureFilter)
                    contrastFilter.setContrast(1.12f); add(contrastFilter)
                    temperatureFilter.setTemperature(0.1f); add(temperatureFilter)
                }
                4 -> { // Night Pro — andhere me ujala
                    exposureFilter.setExposure(0.45f); add(exposureFilter)
                    brightnessFilter.setBrightness(0.06f); add(brightnessFilter)
                    contrastFilter.setContrast(1.05f); add(contrastFilter)
                    sharpnessFilter.setSharpness(0.3f); add(sharpnessFilter)
                }
                5 -> { // Cloudy — badal wale din garam saaf rang
                    temperatureFilter.setTemperature(0.35f); add(temperatureFilter)
                    brightnessFilter.setBrightness(0.05f); add(brightnessFilter)
                    contrastFilter.setContrast(1.1f); add(contrastFilter)
                    sharpnessFilter.setSharpness(0.3f); add(sharpnessFilter)
                }
                else -> { /* Original — koi filter nahi */ }
            }
        } catch (_: Exception) {}
    }

    private fun applyChroma() {
        if (!::camera.isInitialized) return
        try {
            if (setChroma) {
                val bgColor = when (setChromaBg) {
                    1 -> Color.rgb(10, 25, 60)
                    2 -> Color.BLACK
                    else -> Color.rgb(28, 22, 13)
                }
                val bmp = android.graphics.Bitmap.createBitmap(
                    64, 64, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.eraseColor(bgColor)
                chromaFilter.setImage(bmp)
                chromaFilter.setSensitive(setChromaSensitivity)
                if (!chromaAdded) {
                    camera.glInterface.addFilter(0, chromaFilter)
                    chromaAdded = true
                }
            } else if (chromaAdded) {
                camera.glInterface.removeFilter(chromaFilter)
                chromaAdded = false
            }
        } catch (_: Exception) {}
    }

    private fun stopRecordingIfAny() {
        if (::camera.isInitialized && camera.isRecording) {
            try { camera.stopRecord() } catch (_: Exception) {}
            recordingFile?.let {
            }
        }
        recordingFile = null
    }

    private fun savePrefs() {
        prefs().edit()
            .putInt("theme", themeIndex)
            .putInt("stream_width", streamWidth).putInt("stream_height", streamHeight)
            .putInt("stream_fps", fps).putInt("stream_bitrate", bitrateKbps)
            .putString("thumbnail_mode", thumbnailMode)
            .putInt("thumbnail_design", thumbnailDesign)
            .putString("live_title", liveTitle)
            .putString("tournament_name", tournamentName)
            .putString("live_description", liveDescription)
            .putString("live_privacy", livePrivacy)
            .putInt("animation_mode", animationMode)
            .putBoolean("event_design_on", eventDesignOn)
            .putInt("strip_design", stripDesign)
            .putInt("overs", state.totalOvers)
            .apply()
    }
}
