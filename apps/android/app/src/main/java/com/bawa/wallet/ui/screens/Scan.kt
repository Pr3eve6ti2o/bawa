package com.bawa.wallet.ui.screens

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.bawa.wallet.qr.PaymentRequest
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.ScanLatchRipple
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.theme.AlphaTokens
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import java.util.concurrent.Executors

/**
 * QR scanner: CameraX preview + ML Kit barcode analysis.
 *
 * G15 (GPT-03 §6): every payload — camera or pasted — routes
 * through the one [ScanRouting] classifier. The viewfinder is
 * L-corner marks over a 60%-dimmed surround (no sweep
 * animation); exactly one QR in the frame latches, two or more
 * ask the user to centre one and never latch. Unsupported
 * codes refuse by name, with no latch and no success haptic.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
// QG-01: imageProxy.image is gated by CameraX's
// @ExperimentalGetImage, an AndroidX @RequiresOptIn marker —
// Kotlin's @OptIn has no effect on it (compiler warning:
// "not annotated with '@RequiresOptIn'"), which is what left
// lint's UnsafeOptInUsageError firing at the AppRoot call
// site. The AndroidX opt-in below acknowledges the usage at
// this declaration, so callers need no marker or suppression.
// The wrapped Image is never closed directly; the ImageProxy
// is closed on completion (see the analyzer below).
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
fun ScanScreen(
    onScanned: (PaymentRequest) -> Unit,
    onBack: () -> Unit,
    onNonEvmRequest: (ScanRoute) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    fun cameraGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    val hasBackCamera = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA) }
    var hasPermission by remember { mutableStateOf(cameraGranted()) }
    var needsSettings by remember { mutableStateOf(false) }
    var cameraFailed by remember { mutableStateOf(!hasBackCamera) }
    var resumed by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = cameraGranted()
                resumed = true
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                resumed = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        needsSettings = !granted && (context as? Activity)
            ?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }
    var manual by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val refusal = remember { BringIntoViewRequester() }
    LaunchedEffect(error) {
        if (error != null) refusal.bringIntoView()
    }
    var handled by remember { mutableStateOf(false) }
    // DS-5 (MAPPING S12): the latch counter the ripple
    // overlay below counts — incremented on exactly the
    // routes that latch (and fire the SCAN_SUCCESS
    // haptic), nowhere else.
    var latchPulse by remember { mutableStateOf(0) }
    val haptics = rememberHapticPerformer()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // SA-01 batch12: hoisted — handleRaw and the camera
    // analyzer callback are not composable.
    val webLinkNotSupported = stringResource(R.string.scan_web_link_not_supported)
    val centreOneQr = stringResource(R.string.scan_centre_one_qr)

    // AUD-098: the ML Kit client and the analyzer executor
    // are created ONCE for the screen and closed on dispose —
    // the AndroidView factory used to mint a new pair on
    // every (re)creation and never close either, leaking a
    // thread and a native scanner per visit.
    val scanner = remember { BarcodeScanning.getClient() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            analysisExecutor.shutdown()
        }
    }

    // DL-261: an unroutable code left in the frame used to
    // re-run classify and re-assign error on EVERY analysed
    // frame. The last unroutable raw value latches: the same
    // value is classified once, and only a different value
    // (or a routable one) is processed again.
    var lastUnroutableRaw by remember { mutableStateOf<String?>(null) }

    fun handleRaw(raw: String) {
        if (handled) return
        if (raw == lastUnroutableRaw) return
        when (val route = ScanRouting.classify(raw) { chainId, contract ->
            TokenRegistry.find(chainId, contract)?.decimals
        }) {
            is ScanRoute.Evm -> {
                handled = true
                latchPulse += 1
                haptics.perform(Haptics.Action.SCAN_SUCCESS)
                onScanned(route.request)
            }
            is ScanRoute.Bitcoin, is ScanRoute.SolanaPay, is ScanRoute.NonEvm -> {
                handled = true
                latchPulse += 1
                haptics.perform(Haptics.Action.SCAN_SUCCESS)
                onNonEvmRequest(route)
            }
            is ScanRoute.WebLink -> {
                lastUnroutableRaw = raw
                // BUGFIX B4b (WB-3): bundled phishing check at
                // scan entry — a listed/lookalike web link is
                // named as such, not a generic refusal.
                val verdict = com.bawa.wallet.send.PhishingDomains
                    .check(route.url)
                error = com.bawa.wallet.send.PhishingDomains
                    .warningLine(verdict)
                    ?: webLinkNotSupported
            }
            is ScanRoute.Unsupported -> {
                lastUnroutableRaw = raw
                error = route.reason
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding().padding(Spacing.lg)) {
        val previewHeight = (maxHeight / 2).coerceIn(SizeTokens.MascotSmall, SizeTokens.ScanPreviewHeight)
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.md),
        ) {
            HouseTopBar(title = stringResource(R.string.scan_scan_payment_qr), onBack = onBack, wrapTitle = true)
            if (cameraFailed) {
                HouseBanner(
                    text = stringResource(R.string.scan_camera_couldnt_start),
                    tone = HouseBannerTone.DANGER,
                    testTag = if (error == null) "scan-error" else null,
                )
            } else if (!hasPermission) {
                CameraAccessPanel(needsSettings, manual.isNotBlank()) {
                    if (!needsSettings) {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    } else {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"),
                        )
                        try {
                            context.startActivity(intent)
                        } catch (failure: android.content.ActivityNotFoundException) {
                            android.util.Log.w("Scan", "App settings unavailable: ${failure.javaClass.simpleName}")
                            cameraFailed = true
                        } catch (failure: SecurityException) {
                            android.util.Log.w("Scan", "App settings blocked: ${failure.javaClass.simpleName}")
                            cameraFailed = true
                        }
                    }
                }
            } else {
                val previewView = remember(context) {
                    PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
                }
                var streaming by remember(previewView) { mutableStateOf(false) }
                var guideVisible by remember(previewView) { mutableStateOf(false) }
                // A permission grant is not a working camera. Only show the
                // aiming guide over a live stream; bound startup while resumed.
                LaunchedEffect(resumed, streaming) {
                    if (resumed && !streaming) {
                        kotlinx.coroutines.delay(10_000L)
                        if (resumed && !streaming) cameraFailed = true
                    }
                }
                DisposableEffect(previewView, lifecycleOwner) {
                    var disposed = false
                    var release: (() -> Unit)? = null
                    fun failCamera(failure: Throwable) {
                        android.util.Log.w("Scan", "Camera unavailable: ${failure.javaClass.simpleName}")
                        cameraFailed = true
                    }
                    val observer = Observer<PreviewView.StreamState> { streaming = it == PreviewView.StreamState.STREAMING }
                    previewView.previewStreamState.observe(lifecycleOwner, observer)
                    val providerFuture = runCatching { ProcessCameraProvider.getInstance(context) }
                        .onFailure { failCamera(it) }.getOrNull()
                    if (providerFuture != null) providerFuture.addListener({
                        if (disposed) return@addListener
                        runCatching {
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                val mediaImage = imageProxy.image
                                if (mediaImage != null) {
                                    val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                    scanner.process(input)
                                        .addOnSuccessListener { barcodes ->
                                            if (disposed || !streaming || !resumed || !guideVisible) return@addOnSuccessListener
                                            // §6 capture discipline: exactly one QR
                                            // latches. Two or more in one frame ask
                                            // the user to centre one — never a
                                            // first-pick latch.
                                            // SA-06: collect raw values
                                            // null-safely; no force-unwrap
                                            // on camera-frame data.
                                            val qrCodes = barcodes.mapNotNull { barcode ->
                                                barcode.rawValue?.takeIf {
                                                    barcode.format == Barcode.FORMAT_QR_CODE
                                                }
                                            }
                                            when {
                                                // DL-261: don't re-assign the
                                                // same error every frame.
                                                qrCodes.size > 1 -> {
                                                    if (error != centreOneQr) {
                                                        error = centreOneQr
                                                    }
                                                }
                                                qrCodes.size == 1 -> handleRaw(qrCodes[0])
                                            }
                                        }
                                        .addOnFailureListener { failure ->
                                            if (!disposed && resumed) failCamera(failure)
                                        }
                                        .addOnCompleteListener { imageProxy.close() }
                                } else {
                                    imageProxy.close()
                                }
                            }
                            release = {
                                analysis.clearAnalyzer()
                                provider.unbind(preview, analysis)
                            }
                            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                        }.onFailure { failCamera(it) }
                    }, ContextCompat.getMainExecutor(context))
                    onDispose {
                        disposed = true
                        previewView.previewStreamState.removeObserver(observer)
                        release?.invoke()
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().height(previewHeight).clip(MaterialTheme.shapes.large)
                        .onGloballyPositioned { coordinates ->
                            // Scrolling down to paste must not latch an unseen QR.
                            guideVisible = coordinates.boundsInWindow().height > coordinates.size.height / 2f
                        },
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                    if (!streaming) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            // Wave29: scan loading surface content ink explicit.
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                                // Wave27: loading spinner
                                // explicit house primary.
                                androidx.compose.material3.CircularProgressIndicator(
                                    // Wave33: scan spinner house
                                    // size/stroke/track, not
                                    // library defaults.
                                    modifier = Modifier.size(
                                        com.bawa.wallet.ui.theme
                                            .SizeTokens.IconDisc,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme
                                        .colorScheme.surface,
                                    strokeWidth = com.bawa.wallet
                                        .ui.theme.SizeTokens.RingStroke,
                                )
                            }
                        }
                    } else {
                        ScanGuide(latchPulse)
                    }
                }
                if (streaming && error == null) {
                    Text(stringResource(R.string.scan_centre_one_wallet_qr_code_in_the_frame),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().testTag("scan-instruction"),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            error?.let {
                HouseBanner(
                    text = it,
                    tone = HouseBannerTone.DANGER,
                    modifier = Modifier.bringIntoViewRequester(refusal),
                    testTag = "scan-error",
                )
            }
            HouseSectionLabel(stringResource(R.string.scan_or_paste_a_payment_link_address))
            HouseField(
                value = manual, onValueChange = { manual = it },
                label = stringResource(R.string.scan_manual_hint),
                singleLine = true,
                trailingIcon = {
                    HouseTextButton(
                        label = stringResource(R.string.scan_paste),
                        testTag = "scan-paste",
                        onClick = {
                            clipboard.getText()?.text?.let { manual = it.trim() }
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("scan-manual"),
            )
            HousePrimaryButton(
                label = stringResource(R.string.scan_use_pasted_value),
                blockerLabel = stringResource(R.string.scan_paste_a_code),
                enabled = manual.isNotBlank(),
                testTag = "scan-use-pasted",
                onClick = { handleRaw(manual.trim()) },
            )
        }
    }
}

@Composable
private fun ScanGuide(latchPulse: Int) {
    // G15 viewfinder: 60%-dimmed surround + L-corner
    // marks around a centred square of side
    // min(280 dp, preview − 32 dp). No sweep animation.
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Wave8: never a negative frame in a tiny preview.
        val side = minOf(SizeTokens.ScanFrame.toPx(), size.minDimension - Spacing.xxl.toPx())
            .coerceAtLeast(0f)
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val dim = com.bawa.wallet.ui.theme.OverlayColors.ImageScrim.copy(alpha = AlphaTokens.ImageScrim)
        drawRect(dim, Offset.Zero, Size(size.width, top))
        drawRect(dim, Offset(0f, top + side), Size(size.width, size.height - top - side))
        drawRect(dim, Offset(0f, top), Size(left, side))
        drawRect(dim, Offset(left + side, top), Size(size.width - left - side, side))
        val corner = SizeTokens.IconGlyph.toPx()
        val corners = listOf(
            Offset(left, top) to (1f to 1f),
            Offset(left + side, top) to (-1f to 1f),
            Offset(left, top + side) to (1f to -1f),
            Offset(left + side, top + side) to (-1f to -1f),
        )
        for ((origin, dir) in corners) {
            val (dx, dy) = dir
            // 5 dp black under-stroke, 3 dp white over it (§6).
            for ((strokeWidth, colour) in listOf(SizeTokens.ScanCornerStroke.toPx() to com.bawa.wallet.ui.theme.OverlayColors.ImageScrim, SizeTokens.ScanCornerStrokeInner.toPx() to com.bawa.wallet.ui.theme.OverlayColors.OnImage)) {
                drawLine(
                    colour, origin,
                    Offset(origin.x + dx * corner, origin.y),
                    strokeWidth = strokeWidth, cap = StrokeCap.Square,
                )
                drawLine(
                    colour, origin,
                    Offset(origin.x, origin.y + dy * corner),
                    strokeWidth = strokeWidth, cap = StrokeCap.Square,
                )
            }
        }
    }
    // DS-5 (MAPPING S12): the latch ripple — one
    // ring expanding from the viewfinder centre
    // when a payload latches, the visual pair of
    // the SCAN_SUCCESS haptic (Aceternity
    // Background Ripple Effect translated by
    // ui/BrandMotion.kt). Purely decorative: it
    // draws nothing at rest and changes no latch,
    // primer or routing behaviour.
    ScanLatchRipple(
        pulse = latchPulse,
        modifier = Modifier.fillMaxSize(),
    )
}


@Composable
private fun CameraAccessPanel(needsSettings: Boolean, hasManualInput: Boolean, onAllow: () -> Unit) {
    // Wave8: one padding, not card padding + column
    // padding stacked (panel pushed paste below the fold
    // in landscape / at font 2.0).
    HouseGroupCard(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.lg),
    ) {
        Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.md),
        ) {
            Mascot(SizeTokens.EmptyArt)
            Text(
                stringResource(R.string.scan_the_camera_is_only_used_to_read_payment_qr_codes_nothing_is),
// Wave25: explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            val allow = stringResource(R.string.scan_allow_camera_access)
            if (needsSettings) HouseSectionLabel(allow)
            val label = if (needsSettings) stringResource(R.string.settings_settings) else allow
            val tag = "scan-allow-camera"
            if (hasManualInput) {
                HouseTextButton(label = label, testTag = tag, onClick = onAllow)
            } else {
                HousePrimaryButton(label = label, testTag = tag, onClick = onAllow)
            }
        }
    }
}
