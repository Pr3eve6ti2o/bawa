package com.bawa.wallet.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.qr.QrCode
import com.bawa.wallet.ui.AddressFormat
import com.bawa.wallet.ui.houseSheetPadding
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseSheet
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.SettleButtonContent
import com.bawa.wallet.ui.icons.AppIcons

/**
 * G13 (GPT-03 §3/§5): the grouped-chunk address block — the
 * only way a full address is presented on a surface that
 * authorises value movement. Monospace, forced LTR, never
 * ellipsised, never shrunk. One tap opens the address sheet:
 * the full unspaced address, its QR, and Copy — and Copy always
 * copies the canonical address this block was given (on review:
 * the address in the signed draft), never an alias or a name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressBlock(
    address: String,
    modifier: Modifier = Modifier,
    testTag: String = "address-block",
    // B1: inside the white QR card the ink is fixed dark in both
    // themes; elsewhere theme ink on a hairline ground (no grey slab).
    onLightCard: Boolean = false,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    Surface(
        // D6 polish: concentric radii. Inside the QR card
        // (large 24, padding md 12) the inner box takes
        // small (12 = 24 - 12); standalone it stays the
        // card radius (medium 18).
        shape = if (onLightCard) {
            MaterialTheme.shapes.small
        } else {
            MaterialTheme.shapes.medium
        },
        // Anatomy loop 6: flat grey panel, no outline box
        // (reference anatomy; fill separates).
        color = if (onLightCard) {
            // Makeover V: address sits plain on the QR card —
            // no grey slab inside the white card.
            androidx.compose.ui.graphics.Color.Transparent
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        // Wave29: address surface content ink explicit.
        contentColor = if (onLightCard) {
            com.bawa.wallet.ui.theme.QrCardColors.Ink
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier.fillMaxWidth()
            // Wave13: 48dp touch floor — padding sm + one
            // body line stood under TouchTarget at font 1.0.
            .heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
            // Wave31: address panel ripple clipped to
            // its silhouette + paired panel ink.
            .clip(
                if (onLightCard) {
                    MaterialTheme.shapes.small
                } else {
                    MaterialTheme.shapes.medium
                },
            )
            // D5 a11y: says what the tap does.
            .clickable(
                interactionSource = null,
                indication = androidx.compose.material3.ripple(
                    color = if (onLightCard) {
                        com.bawa.wallet.ui.theme.QrCardColors.Ink
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                ),
                role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = stringResource(R.string.address_show_qr_copy_options),
            ) { sheetOpen = true }
            .testTag(testTag),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                AddressFormat.grouped(address),
                // MK-1: the bundled mono role replaces the
                // platform monospace for address text.
                style = (if (onLightCard) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyMedium
                }).copy(fontFamily = com.bawa.wallet.ui.theme.MonoFamily),
                textAlign = if (onLightCard) {
                    androidx.compose.ui.text.style.TextAlign.Center
                } else {
                    androidx.compose.ui.text.style.TextAlign.Start
                },
                color = if (onLightCard) {
                    com.bawa.wallet.ui.theme.QrCardColors.Ink
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                // BH-215/026: grouped lines are visual only;
                // assistive/hierarchy text is the plain
                // address, never a literal newline join.
                modifier = Modifier.fillMaxWidth()
                    .padding(com.bawa.wallet.ui.theme.Spacing.sm)
                    .clearAndSetSemantics { contentDescription = address },
                // Wave44: address identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
    }
    if (sheetOpen) {
        // DS-2: house sheet container (full detent — an
        // address shown beside a review never rests folded).
        HouseSheet(onDismissRequest = { sheetOpen = false }) {
            AddressSheetContent(address = address, onClose = { sheetOpen = false })
        }
    }
}

/** The address sheet's content (GPT-03 §3): full unspaced
 *  address, QR of the bare address, Copy with the 2-second
 *  Copied flip. Extracted so it is capture-testable without
 *  driving a sheet. */
@Composable
fun AddressSheetContent(address: String, onClose: () -> Unit) {
    val copyContext = androidx.compose.ui.platform.LocalContext.current
    val haptics = rememberHapticPerformer()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(com.bawa.wallet.ui.theme.MotionTokens.SettleMs)
            copied = false
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().houseSheetPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        // C1: top-right Close too — after Copy, the system
        // clipboard preview overlays the sheet's bottom
        // Close and eats its tap (Phase B PB-04: ready-sheet
        // Close dead). This one is always reachable.
        HouseSheetTitle(
            stringResource(R.string.address_title),
            trailing = {
                HouseIconButton(
                    icon = AppIcons.CloseOutline,
                    contentDescription = stringResource(
                        R.string.address_close,
                    ),
                    testTag = "address-sheet-close-top",
                    onClick = onClose,
                )
            },
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                // Wave10: grouped house grammar like the
                // block above — ungrouped broke with an
                // orphan "db" line at 320dp/font1.3.
                // Copy still copies the canonical address.
                AddressFormat.grouped(address),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.bawa.wallet.ui.theme.MonoFamily),
                // Wave24: sheet address explicit full ink.
                color = MaterialTheme.colorScheme.onSurface,
                // Wave6: wrapped lines centre under the title.
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.testTag("address-sheet-full"),
                // Wave44: sheet address identity uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        val bitmap = remember(address) { addressQrBitmap(QrCode.encode(address)) }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = com.bawa.wallet.ui.theme.OverlayColors.OnImage,
            // Wave29: QR card surface content ink explicit.
            contentColor = com.bawa.wallet.ui.theme.QrCardColors.Ink,
        ) {
            // Wave6: QrDisplay species like Receive/Xpub
            // (was a hardcoded 160dp, smallest QR in the
            // app), capped to the sheet width at 320dp.
            androidx.compose.foundation.layout.BoxWithConstraints {
                val qrSize = minOf(
                    com.bawa.wallet.ui.theme.SizeTokens.QrDisplay,
                    maxWidth - Spacing.md * 2,
                )
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.address_qr_code),
                    modifier = Modifier.padding(Spacing.md).size(qrSize),
                )
            }
        }
        HousePrimaryButton(
            label = stringResource(R.string.common_copy_address),
            testTag = "address-sheet-copy",
            content = {
                // DS-4 (X4): the copy settle — both labels stay
                // mounted and crossfade, so the flip moves nothing.
                SettleButtonContent(
                    settled = copied,
                    idle = { Text(stringResource(R.string.common_copy_address), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary) }, // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                    done = { Text(stringResource(R.string.common_copied), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary) }, // Wave26: settle verb explicit ink // Wave25: settle verb titleMedium
                )
            },
            onClick = {
                com.bawa.wallet.ui.ClipboardGuard.copyPublic(copyContext, copyContext.getString(R.string.address_clip_label), address)
                copied = true
                haptics.perform(Haptics.Action.COPY)
            },
        )
        HouseSecondaryButton(
            label = stringResource(R.string.address_close),
            modifier = Modifier.fillMaxWidth(),
            testTag = "address-sheet-close",
            onClick = onClose,
        )
        Spacer(Modifier.height(Spacing.sm))
    }
}

/** Renders the QR module matrix (with a quiet zone) into a
 *  Bitmap — the Receive screen's renderer, kept local to this
 *  file (that one is file-private there). */
private fun addressQrBitmap(matrix: Array<BooleanArray>): android.graphics.Bitmap {
    val modules = matrix.size
    val quiet = 2
    // AUD-031: QrCode.encode returns the writer's 512×512 grid,
    // not a module-sized matrix — the old scale of 12 rasterised
    // a ~6,192 px, ~150 MB bitmap on every sheet open (the same
    // defect MK-1 fixed in StyledQr). Scale 2 keeps the bitmap
    // ~1,032 px / ~4 MB with identical geometry.
    val scale = 2
    val size = (modules + quiet * 2) * scale
    val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
    for (y in matrix.indices) {
        for (x in matrix[y].indices) {
            if (matrix[y][x]) {
                canvas.drawRect(
                    ((x + quiet) * scale).toFloat(), ((y + quiet) * scale).toFloat(),
                    ((x + quiet + 1) * scale).toFloat(), ((y + quiet + 1) * scale).toFloat(),
                    paint,
                )
            }
        }
    }
    return bitmap
}
