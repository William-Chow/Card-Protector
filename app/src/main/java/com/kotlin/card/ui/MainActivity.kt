package com.kotlin.card.ui

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.kotlin.card.BuildConfig
import com.kotlin.card.R
import com.kotlin.card.data.MASK_SYMBOLS
import com.kotlin.card.data.RedactPrefs
import com.kotlin.card.filter.CardTools
import com.kotlin.card.filter.MAX_REVEALED_DIGITS
import com.kotlin.card.filter.MaskMode
import com.kotlin.card.filter.MaskPolicy
import com.kotlin.card.filter.Redactor
import com.kotlin.card.filter.SensitiveType
import com.kotlin.card.filter.asciiDigits
import com.kotlin.card.filter.extractFirstCardDigits
import com.kotlin.card.filter.keepCounts
import com.kotlin.card.filter.maskNumber
import com.kotlin.card.filter.summarizeCounts
import com.kotlin.card.photo.PhotoRedactActivity
import com.kotlin.card.ui.theme.CardProTheme
import com.kotlin.card.ui.theme.Success
import com.kotlin.card.ui.theme.ThemeMode
import com.kotlin.card.ui.theme.successAccent
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ScreenMode { Photo, Single, Batch }

/**
 * Interstitial frequency cap. The first ones a session would show are skipped
 * outright, and after that one is shown at most every few minutes: 5.2 showed one
 * on every tap of the main button and the unit ran an 11% click rate, the
 * accidental-click pattern AdMob deducts for.
 */
private const val INTERSTITIAL_FREE_ACTIONS = 2
private const val INTERSTITIAL_MIN_GAP_MS = 4 * 60 * 1000L

/**
 * No interstitial in the first day after install: someone still finding their
 * way around is the likeliest to tap one by accident. Updating keeps the
 * original install time, so people coming from an older version are unaffected.
 */
private const val INSTALL_GRACE_MS = 24 * 60 * 60 * 1000L

/** A clock set back before the install time counts as still inside the grace day. */
internal fun inInstallGrace(firstInstallTime: Long, now: Long): Boolean =
    now - firstInstallTime < INSTALL_GRACE_MS

/**
 * The largest paste the batch field accepts. One rule bounds two things: the
 * saved-state Binder transaction that carries this text across a recreation, and
 * the per-keystroke scan cost of the redactor.
 */
private const val MAX_BATCH_CHARS = 64 * 1024

/**
 * Up to this length the batch preview is computed inline, so typing feels
 * exactly as it did before the multi-type engine landed. Longer input debounces
 * onto a background thread instead.
 */
private const val SYNC_SCAN_LIMIT = 2_000

/** How long a long paste sits still before it is scanned. */
private const val SCAN_DEBOUNCE_MS = 120L

// Enums go into saved state as ordinals rather than through the autoSaver's
// Serializable path, which would put a whole class name in the Bundle.
private val ScreenModeSaver =
    Saver<ScreenMode, Int>(save = { it.ordinal }, restore = { ScreenMode.entries[it] })
private val MaskModeSaver =
    Saver<MaskMode, Int>(save = { it.ordinal }, restore = { MaskMode.entries[it] })
private val ThemeModeSaver =
    Saver<ThemeMode, Int>(save = { it.ordinal }, restore = { ThemeMode.entries[it] })

class MainActivity : ComponentActivity() {

    private var mInterstitialAd: InterstitialAd? = null

    private val prefs by lazy { RedactPrefs(this) }

    /** Completed actions this session, and when the last interstitial showed. */
    private var completedActions = 0
    private var lastInterstitialAt = 0L

    private val firstInstallTime by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }.firstInstallTime
    }

    private fun inInstallGrace() = inInstallGrace(firstInstallTime, System.currentTimeMillis())

    /**
     * Photo tab: the system photo picker (no storage permission, and the app
     * sees only the one picture chosen), then the editor. A finished export
     * there is a natural break, and the one place outside the main button where
     * an interstitial may show. The editor reports RESULT_OK only for an export
     * where it did not just ask for a rating — see [ReviewPrompt].
     */
    private val photoEditor = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) maybeShowInterstitial()
    }
    private val photoPicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            photoEditor.launch(
                Intent(this, PhotoRedactActivity::class.java)
                    .setData(uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
    }

    /**
     * The share / selection payload, held as state rather than read inline so a
     * second share landing on a live instance (see [onNewIntent]) re-seeds the
     * screen. [shareToken] is bumped on every delivery, which is what lets the
     * composable tell a fresh share apart from one it has already consumed.
     */
    private var sharedText by mutableStateOf<String?>(null)
    private var shareToken by mutableStateOf(0)

    /**
     * Ad state, gated on consent.
     *
     * [adsAllowed] keeps the banner out of the layout entirely until an ad may
     * legally be requested, rather than composing an `AdView` that quietly fails
     * — an empty 50dp gap is a worse answer than no gap. [adsInitialized] exists
     * because `AdConsent.gather` may resolve twice and `MobileAds.initialize` is
     * a once-per-process call.
     */
    private var adsAllowed by mutableStateOf(false)
    private var privacyOptionsRequired by mutableStateOf(false)
    private val adsInitialized = AtomicBoolean(false)
    private lateinit var adConsent: AdConsent

    private lateinit var inAppUpdate: InAppUpdate
    private val appUpdateResultLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdate.onActivityResult(result.resultCode)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeSharedText(intent)
        setContent {
            var themeMode by rememberSaveable(stateSaver = ThemeModeSaver) {
                mutableStateOf(prefs.themeMode)
            }
            val darkTheme = when (themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Dark -> true
                ThemeMode.Light -> false
            }
            // Draw behind the system bars on every API level, not only where
            // Android 15 forces it (Play flagged 5.2 for relying on that), with
            // bar icons that follow the in-app theme rather than the system one.
            DisposableEffect(darkTheme) {
                enableEdgeToEdgeFor(darkTheme)
                onDispose {}
            }
            CardProTheme(darkTheme = darkTheme) {
                MainScreen(
                    sharedText = sharedText,
                    shareToken = shareToken,
                    prefs = prefs,
                    onCommit = {
                        // A copy is a finished action; the photo screen counts
                        // its own, so the editor's result below does not.
                        if (ReviewPrompt.countFinished(prefs)) ReviewPrompt.ask(this) else maybeShowInterstitial()
                    },
                    onChoosePhoto = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    themeMode = themeMode,
                    onThemeChange = {
                        themeMode = it
                        prefs.themeMode = it
                    },
                    adsAllowed = adsAllowed,
                    privacyOptionsRequired = privacyOptionsRequired,
                    onPrivacyOptions = ::showPrivacyOptions
                )
            }
        }

        // Consent first, ads second. Calling MobileAds.initialize here
        // unconditionally — which is what this line used to do — makes the ad
        // request before the EEA user has been asked anything, which is the
        // exact ordering the policy is about.
        adConsent = AdConsent(this)
        adConsent.gather(::onConsentResolved)
        inAppUpdate = InAppUpdate(
            activity = this@MainActivity,
            updateLauncher = appUpdateResultLauncher,
            onUpdateFlowFailed = { }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeSharedText(intent)
    }

    /**
     * Lift the payload out of [source] and hand it to the UI exactly once.
     *
     * The Activity's own `intent` is then replaced with an empty one: it holds
     * an unmasked card number otherwise, and a recreated instance re-reads that
     * same field. Nothing leaves the device either way — this only shortens how
     * long the plaintext sits in a field we control.
     */
    private fun consumeSharedText(source: Intent) {
        val text = parseSharedText(source) ?: return
        sharedText = text
        shareToken++
        intent = Intent()
    }

    /**
     * Text handed to us by a SEND share. The selection action, PROCESS_TEXT, is
     * routed to [RedactActivity] by the manifest and never reaches this screen.
     */
    private fun parseSharedText(intent: Intent): String? =
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }

    /**
     * Consent has settled. Safe to call more than once — see [AdConsent.gather].
     */
    private fun onConsentResolved() {
        privacyOptionsRequired = adConsent.privacyOptionsRequired
        if (!adConsent.canRequestAds) return
        adsAllowed = true
        if (adsInitialized.compareAndSet(false, true)) {
            // The banner still loads on the install day; only the interstitial waits.
            MobileAds.initialize(this) { if (!inInstallGrace()) loadInterstitial() }
        }
    }

    /** Let the user change the answer they gave. Reached from the overflow menu. */
    private fun showPrivacyOptions() {
        adConsent.showPrivacyOptions {
            // The choice may have gone either way, so re-read rather than assume:
            // withdrawing consent has to actually stop the next ad request.
            privacyOptionsRequired = adConsent.privacyOptionsRequired
            adsAllowed = adConsent.canRequestAds
        }
    }

    private fun loadInterstitial() {
        InterstitialAd.load(
            this@MainActivity,
            BuildConfig.ADMOB_INTERSTITIAL,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    mInterstitialAd = null
                }

                override fun onAdLoaded(interstitialAd: InterstitialAd) {
                    mInterstitialAd = interstitialAd
                }
            }
        )
    }

    /**
     * Show a pre-loaded interstitial at a natural break — the user has just
     * finished something — if the frequency cap allows one, then reload for
     * next time. The result never depends on this: a missing or failed ad simply
     * shows nothing extra instead of blocking the output.
     */
    private fun maybeShowInterstitial() {
        // Without this the reload below would fire an ad request on a user who
        // declined, or who was never asked because no form is published yet.
        if (!adsAllowed) return
        if (inInstallGrace()) return
        completedActions++
        if (completedActions <= INTERSTITIAL_FREE_ACTIONS) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastInterstitialAt != 0L && now - lastInterstitialAt < INTERSTITIAL_MIN_GAP_MS) return
        val ad = mInterstitialAd
        if (ad == null) {
            loadInterstitial()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                mInterstitialAd = null
                loadInterstitial()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                mInterstitialAd = null
                loadInterstitial()
            }
        }
        lastInterstitialAt = now
        ad.show(this@MainActivity)
    }

    override fun onResume() {
        super.onResume()
        inAppUpdate.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()
        inAppUpdate.onDestroy()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun MainScreen(
        sharedText: String?,
        shareToken: Int,
        prefs: RedactPrefs,
        onCommit: () -> Unit,
        onChoosePhoto: () -> Unit,
        themeMode: ThemeMode,
        onThemeChange: (ThemeMode) -> Unit,
        adsAllowed: Boolean,
        privacyOptionsRequired: Boolean,
        onPrivacyOptions: () -> Unit
    ) {
        val context = LocalContext.current
        val clipboard = LocalClipboard.current
        val haptic = LocalHapticFeedback.current
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val colors = MaterialTheme.colorScheme

        /** Put masked text on the clipboard, labelled so the Android 13+ preview says what it is. */
        fun copyMasked(text: String) {
            val clip = ClipData.newPlainText(getString(R.string.clip_label_redacted), text)
            scope.launch { clipboard.setClipEntry(ClipEntry(clip)) }
        }

        // Everything the user typed or chose goes through rememberSaveable, so a
        // theme flip or a rotation — both of which destroy and recreate the
        // Activity — no longer wipes the screen. `remember` survives
        // recomposition only; saved state is what survives recreation.
        //
        // Privacy note: this puts the card number into the saved-instance-state
        // Bundle, which crosses a Binder into system_server. It is not written to
        // disk (persistableMode defaults to persistRootOnly, which persists only
        // the launch Intent) and is not covered by allowBackup. It never leaves
        // the device, so the "On-device" badge still holds.
        var screenMode by rememberSaveable(stateSaver = ScreenModeSaver) {
            mutableStateOf(ScreenMode.Photo)
        }
        var cardNumber by rememberSaveable { mutableStateOf("") }
        var batchText by rememberSaveable { mutableStateOf("") }
        var maskMode by rememberSaveable(stateSaver = MaskModeSaver) { mutableStateOf(prefs.maskMode) }
        var keepN by rememberSaveable { mutableStateOf(prefs.keepN) }
        var maskSymbolIndex by rememberSaveable { mutableStateOf(prefs.maskSymbolIndex) }
        // Deliberately NOT saveable: it only drives the hero's bounce animation,
        // and restoring it would replay the bounce on every theme flip.
        var commitPulse by remember { mutableStateOf(0) }
        var consumedShareToken by rememberSaveable { mutableStateOf(0) }

        val symbols = MASK_SYMBOLS
        val symbolNames = stringArrayResource(R.array.mask_symbol_names)
        // The engine's summarizeCounts stays Android-free; this is how the
        // string it builds gets translated.
        val typeLabel = remember(context) { typeLabeller(context) }
        val maskSymbol = symbols[maskSymbolIndex.coerceIn(symbols.indices)]
        val (keepLeading, keepTrailing) = keepCounts(maskMode, keepN.coerceIn(0, MAX_REVEALED_DIGITS))
        val policy = MaskPolicy(maskSymbol, keepLeading, keepTrailing)

        // Seed from a share exactly once per delivery. This runs as an effect
        // rather than in the state initializers above on purpose: initializers
        // are skipped on restore, so seeding there worked, but a share that had
        // been edited and then survived a recreation would quietly get the
        // original shared value written back over the edit. Gating on a token
        // that itself lives in saved state removes that path entirely.
        LaunchedEffect(shareToken) {
            val text = sharedText
            if (text == null || shareToken == consumedShareToken) return@LaunchedEffect
            consumedShareToken = shareToken
            // Single-card mode only when the selection is exactly one card and
            // nothing else. The old test was "not more than one card", which
            // sent a shared email or phone number into Single mode and dropped
            // the user on an empty card field.
            val counts = Redactor.redactAllInText(text, policy).counts
            if (counts == mapOf(SensitiveType.CARD to 1)) {
                screenMode = ScreenMode.Single
                cardNumber = extractFirstCardDigits(text)
            } else {
                screenMode = ScreenMode.Batch
                batchText = text
            }
        }

        val singleMasked = remember(cardNumber, maskSymbol, keepLeading, keepTrailing) {
            maskNumber(cardNumber, maskSymbol, keepLeading, keepTrailing)
        }
        // Short input redacts synchronously so typing feels exactly as it did.
        // Long input debounces onto a background thread instead — the 64 KB cap
        // on the field below is what bounds the worst case.
        val syncBatch = remember(batchText, policy) {
            if (batchText.length <= SYNC_SCAN_LIMIT) Redactor.redactAllInText(batchText, policy) else null
        }
        var asyncBatch by remember { mutableStateOf<BatchScan?>(null) }
        LaunchedEffect(batchText, policy) {
            if (syncBatch != null) return@LaunchedEffect
            val text = batchText
            val scanPolicy = policy
            delay(SCAN_DEBOUNCE_MS)
            val result = withContext(Dispatchers.Default) { Redactor.redactAllInText(text, scanPolicy) }
            asyncBatch = BatchScan(text, scanPolicy, result)
        }
        // A stale scan may stay on screen, but only a current one enables Copy,
        // Share and the CTA. See batchView.
        val batch = batchView(batchText, policy, syncBatch, asyncBatch)
        val batchMasked = batch.result.output
        val batchSummary = summarizeCounts(batch.result.counts, typeLabel)
        val batchFound = batch.found
        val batchReady = batch.ready

        val hasInput = cardNumber.isNotEmpty()
        val brand = CardTools.detectBrand(cardNumber)
        val luhnOk = hasInput && CardTools.isLuhnValid(cardNumber)
        val canCommit = when (screenMode) {
            ScreenMode.Photo -> true
            ScreenMode.Single -> hasInput
            ScreenMode.Batch -> batchReady
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = colors.background
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    // The Scaffold already pads for the navigation bar, so the
                    // CTA's imePadding must only add what the keyboard adds.
                    .consumeWindowInsets(innerPadding)
                    .fillMaxSize()
            ) {
                // ── Slim header ──────────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = getString(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = getString(R.string.on_device),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.successAccent,
                            modifier = Modifier
                                .border(1.dp, colors.successAccent, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                        OverflowMenu(
                            themeMode = themeMode,
                            onThemeChange = onThemeChange,
                            privacyOptionsRequired = privacyOptionsRequired,
                            onPrivacyOptions = onPrivacyOptions
                        )
                    }
                }

                // ── Fenced banner ad slot ────────────────────────────────────
                // Composed only once consent allows an ad request. Keeping the
                // AdView out of the tree rather than letting it fail quietly is
                // what stops an empty 50dp gap sitting under the header for
                // every user who declined or was never asked.
                if (adsAllowed) {
                    // The slot holds the banner's full 50dp from the start. An
                    // AdView is 0dp tall until its ad arrives, so without this the
                    // tabs jumped down the moment it loaded, under a finger already
                    // on its way to them.
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(top = 4.dp)
                            .height(50.dp),
                        factory = { ctx ->
                            AdView(ctx).apply {
                                setAdSize(AdSize.BANNER)
                                adUnitId = BuildConfig.ADMOB_BANNER
                                loadAd(AdRequest.Builder().build())
                            }
                        }
                    )
                    // Dead zone between the ad and the Single/Batch tabs. With
                    // only 8dp between them, taps meant for a tab landed on the
                    // banner: it ran a 12% CTR against roughly 1% for a banner
                    // nobody hits by mistake, and AdMob counts accidental clicks
                    // as invalid traffic. The divider marks where the app starts.
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = colors.outlineVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }

                // ── Photo / Text / Card mode tabs ────────────────────────────
                // Photo first: covering a screenshot before sharing it is what
                // people look for; text and single cards are the narrower jobs.
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    val tabs = listOf(
                        ScreenMode.Photo to R.string.tab_photo,
                        ScreenMode.Batch to R.string.tab_batch,
                        ScreenMode.Single to R.string.tab_single
                    )
                    tabs.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = screenMode == mode,
                            onClick = { screenMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(index, tabs.size)
                        ) { Text(getString(label), maxLines = 1) }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp)
                ) {
                    Spacer(Modifier.height(8.dp))

                    if (screenMode == ScreenMode.Photo) {
                        PhotoIntro()
                    } else if (screenMode == ScreenMode.Single) {
                        // ── Hero ─────────────────────────────────────────────
                        CardHero(
                            masked = singleMasked,
                            brand = brand,
                            luhnOk = luhnOk,
                            hasInput = hasInput,
                            pulse = commitPulse
                        )

                        Spacer(Modifier.height(14.dp))

                        // ── Action row ───────────────────────────────────────
                        val actionPadding = PaddingValues(horizontal = 4.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = hasInput,
                                contentPadding = actionPadding,
                                onClick = {
                                    copyMasked(singleMasked)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch { snackbarHostState.showSnackbar(getString(R.string.copied_card)) }
                                }
                            ) { Text(getString(R.string.action_copy), maxLines = 1, softWrap = false) }

                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = hasInput,
                                contentPadding = actionPadding,
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, singleMasked)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                            ) { Text(getString(R.string.action_share), maxLines = 1, softWrap = false) }

                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = hasInput,
                                contentPadding = actionPadding,
                                onClick = {
                                    scope.launch {
                                        val bitmap = renderCardBitmap(
                                            singleMasked,
                                            brand,
                                            getString(R.string.image_footer)
                                        )
                                        shareCardImage(context, bitmap)
                                    }
                                }
                            ) { Text(getString(R.string.action_image), maxLines = 1, softWrap = false) }

                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                enabled = hasInput,
                                contentPadding = actionPadding,
                                onClick = {
                                    cardNumber = ""
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            ) { Text(getString(R.string.action_clear), maxLines = 1, softWrap = false) }
                        }

                        Spacer(Modifier.height(14.dp))

                        // ── Card number input ────────────────────────────────
                        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                OutlinedTextField(
                                    value = cardNumber,
                                    onValueChange = { value ->
                                        // Folded to ASCII, so a full-width or
                                        // mathematical-bold paste reaches the
                                        // brand and Luhn checks as the digits it is.
                                        val onlyDigits = asciiDigits(value)
                                        if (onlyDigits.length <= 19) cardNumber = onlyDigits
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(getString(R.string.card_number)) },
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                                    visualTransformation = CardGroupingTransformation,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                )
                            }
                        }
                    } else {
                        // ── Batch text ───────────────────────────────────────
                        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                OutlinedTextField(
                                    value = batchText,
                                    onValueChange = { value ->
                                        // The cap bounds both the saved-state
                                        // Binder transaction and the per-keystroke
                                        // scan cost, in one rule.
                                        if (value.length <= MAX_BATCH_CHARS) {
                                            batchText = value
                                        } else {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    getString(R.string.batch_over_limit, MAX_BATCH_CHARS / 1024)
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(getString(R.string.batch_hint)) },
                                    minLines = 4,
                                    maxLines = 8,
                                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (batchFound) {
                                        getString(R.string.batch_found, batchSummary)
                                    } else {
                                        getString(R.string.batch_nothing)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (batchFound) colors.successAccent else colors.onSurfaceVariant
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = getString(R.string.result),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surfaceVariant)
                                        .padding(12.dp)
                                ) {
                                    SelectionContainer {
                                        Text(
                                            text = batchMasked.ifEmpty { getString(R.string.result_placeholder) },
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (batchMasked.isEmpty()) colors.onSurfaceVariant else colors.onSurface
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                // Batch mode had Copy and nothing else, while
                                // Single mode had Copy, Share, Image and Clear.
                                // Share is the action that finishes the job —
                                // the whole point is handing the masked text to
                                // somebody — and it was the one missing. Image
                                // stays out: it renders a card mockup, which is
                                // not what arbitrary text is.
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        modifier = Modifier.weight(2f),
                                        enabled = batchReady,
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                        onClick = {
                                            copyMasked(batchMasked)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(getString(R.string.copied_text))
                                            }
                                        }
                                    ) { Text(getString(R.string.action_copy_result), maxLines = 1, softWrap = false) }

                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        enabled = batchReady,
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                        onClick = {
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, batchMasked)
                                            }
                                            context.startActivity(Intent.createChooser(send, null))
                                        }
                                    ) { Text(getString(R.string.action_share), maxLines = 1, softWrap = false) }

                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        enabled = batchText.isNotEmpty(),
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                        onClick = {
                                            batchText = ""
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    ) { Text(getString(R.string.action_clear), maxLines = 1, softWrap = false) }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // ── Shared masking settings ──────────────────────────────
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // Scoped on purpose. The slider only ever governs
                            // card numbers; every other type carries a fixed
                            // safe default in its own detector. Without this
                            // label a user would reasonably assume dragging to
                            // 10 reveals ten digits of their IC too — it does
                            // not, and SliderScopeTest asserts that mechanically.
                            Text(
                                text = getString(R.string.reveal_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = getString(R.string.reveal_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                val modes = listOf(
                                    getString(R.string.mode_last) to MaskMode.LAST,
                                    getString(R.string.mode_first) to MaskMode.FIRST,
                                    getString(R.string.mode_first6_last4) to MaskMode.FIRST6_LAST4
                                )
                                modes.forEachIndexed { index, (label, mode) ->
                                    SegmentedButton(
                                        selected = maskMode == mode,
                                        onClick = {
                                            maskMode = mode
                                            prefs.maskMode = mode
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                                    ) { Text(label) }
                                }
                            }
                            if (maskMode != MaskMode.FIRST6_LAST4) {
                                // Ceiling matches the masking clamp, so the readout
                                // below never promises more than the mask reveals.
                                Slider(
                                    value = keepN.toFloat(),
                                    onValueChange = { keepN = it.roundToInt() },
                                    onValueChangeFinished = { prefs.keepN = keepN },
                                    valueRange = 0f..MAX_REVEALED_DIGITS.toFloat(),
                                    steps = MAX_REVEALED_DIGITS - 1
                                )
                            }
                            Text(
                                text = when (maskMode) {
                                    MaskMode.FIRST6_LAST4 -> getString(R.string.reveal_first6_last4)
                                    MaskMode.LAST ->
                                        if (keepN == 0) getString(R.string.reveal_none)
                                        else getString(R.string.reveal_last_n, keepN)
                                    MaskMode.FIRST ->
                                        if (keepN == 0) getString(R.string.reveal_none)
                                        else getString(R.string.reveal_first_n, keepN)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )

                            // A picture is covered with boxes, not glyphs.
                            if (screenMode != ScreenMode.Photo) {
                                Spacer(Modifier.height(16.dp))

                                Text(
                                    text = getString(R.string.masked),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    symbols.forEachIndexed { index, symbol ->
                                        FilterChip(
                                            selected = maskSymbolIndex == index,
                                            onClick = {
                                                maskSymbolIndex = index
                                                prefs.maskSymbolIndex = index
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            },
                                            // The glyph is the whole label, so without
                                            // this a screen reader offers ten chips
                                            // announced as "bullet", "caret" or
                                            // nothing at all.
                                            modifier = Modifier.semantics {
                                                contentDescription =
                                                    getString(
                                                    R.string.mask_with,
                                                    symbolNames.getOrElse(index) { symbol.toString() }
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = symbol.toString(),
                                                    modifier = Modifier.clearAndSetSemantics { }
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }

                // ── Primary CTA ──────────────────────────────────────────────
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .imePadding(),
                    enabled = canCommit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Success,
                        contentColor = colors.onSecondary
                    ),
                    // Both modes put the result on the clipboard. In Single mode
                    // this button used to do nothing at all but bounce the hero
                    // and fire the interstitial: masking is live, so there was no
                    // "mask" left to perform, and the only real terminal action —
                    // copying — sat in the cramped four-button row above. A
                    // primary CTA whose only observable effect is an ad is the
                    // one thing it must not be.
                    onClick = {
                        if (screenMode == ScreenMode.Photo) {
                            onChoosePhoto()
                            return@Button
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        commitPulse++
                        val single = screenMode == ScreenMode.Single
                        copyMasked(if (single) singleMasked else batchMasked)
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                getString(if (single) R.string.copied_card else R.string.copied_text)
                            )
                        }
                        onCommit()
                    }
                ) {
                    Text(
                        text = getString(
                            when (screenMode) {
                                ScreenMode.Photo -> R.string.cta_choose_photo
                                ScreenMode.Single -> R.string.cta_copy_card
                                ScreenMode.Batch -> R.string.cta_copy_text
                            }
                        )
                    )
                }
            }
        }
    }
}
