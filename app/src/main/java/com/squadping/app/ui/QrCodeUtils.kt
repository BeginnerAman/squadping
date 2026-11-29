package com.squadping.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.squadping.app.model.SquadMode
import com.squadping.app.ui.theme.SquadColors

data class ParsedSquadQr(
    val squadCode: String,
    val mode: SquadMode? = null
)

object QrPayloadCodec {
    private const val PREFIX = "SQUADPING:1:"

    fun encode(squadCode: String, mode: SquadMode): String {
        val normalized = squadCode
            .trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "")
            .ifEmpty { "SQUAD-01" }
        return "$PREFIX$normalized:${mode.name}"
    }

    fun parse(raw: String): ParsedSquadQr? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith(PREFIX)) {
            val parts = trimmed.removePrefix(PREFIX).split(":")
            val code = parts.getOrNull(0)?.uppercase()?.replace(Regex("[^A-Z0-9_-]"), "") ?: return null
            if (code.isEmpty() || code.length > 16) return null
            val mode = parts.getOrNull(1)?.let { runCatching { SquadMode.valueOf(it) }.getOrNull() }
            return ParsedSquadQr(squadCode = code, mode = mode)
        }
        // Fallback: plain short squad channel code
        val plain = trimmed.uppercase().replace(Regex("[^A-Z0-9_-]"), "")
        return if (plain.length in 2..16 && trimmed.length <= 20) {
            ParsedSquadQr(squadCode = plain, mode = null)
        } else null
    }

    fun createQrMatrix(content: String, size: Int = 45): BitMatrix? {
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        }.getOrNull()
    }
}

@Composable
fun ShowSquadQrDialog(
    squadCode: String,
    mode: SquadMode,
    onDismiss: () -> Unit
) {
    val payload = remember(squadCode, mode) { QrPayloadCodec.encode(squadCode, mode) }
    val matrix = remember(payload) { QrPayloadCodec.createQrMatrix(payload, 45) }
    val cleanCode = remember(squadCode) {
        squadCode.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "").ifEmpty { "SQUAD-01" }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = SquadColors.Surface,
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Scan to Join Offline",
                    color = SquadColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Friends scan this code with SquadPing to join $cleanCode instantly.",
                    color = SquadColors.TextMuted,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )

                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .aspectRatio(1f)
                ) {
                    if (matrix != null) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .padding(14.dp)
                        ) {
                            val cellW = size.width / matrix.width
                            val cellH = size.height / matrix.height
                            for (y in 0 until matrix.height) {
                                for (x in 0 until matrix.width) {
                                    if (matrix.get(x, y)) {
                                        drawRect(
                                            color = Color(0xFF0B0F17),
                                            topLeft = Offset(x * cellW, y * cellH),
                                            size = Size(cellW + 0.6f, cellH + 0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = SquadColors.SurfaceElevated,
                    border = BorderStroke(1.dp, SquadColors.Border),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "$cleanCode • ${mode.title}",
                        color = SquadColors.AccentSoft,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    onClick = onDismiss,
                    color = SquadColors.Platinum,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Done",
                            color = SquadColors.Background,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
