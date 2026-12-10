package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

@Composable
fun QrCodeCard(
    url: String,
    isOnline: Boolean,
    modifier: Modifier = Modifier,
    qrSize: Dp = 176.dp
) {
    val matrix = remember(url) {
        try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1
            )
            QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0, hints)
        } catch (_: Throwable) {
            null
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(qrSize + 24.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .padding(12.dp)
                .semantics { contentDescription = "QR Code para $url" },
            contentAlignment = Alignment.Center
        ) {
            if (matrix != null) {
                Canvas(modifier = Modifier.size(qrSize)) {
                    val cols = matrix.width
                    val rows = matrix.height
                    val cellW = size.width / cols
                    val cellH = size.height / rows
                    val dark = if (isOnline) Color(0xFF0B101B) else Color(0xFF64748B)
                    for (y in 0 until rows) {
                        for (x in 0 until cols) {
                            if (matrix.get(x, y)) {
                                drawRect(
                                    color = dark,
                                    topLeft = Offset(x * cellW, y * cellH),
                                    size = Size(cellW + 0.5f, cellH + 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isOnline) "Escaneie para abrir no navegador" else "Inicie o servidor para conectar via QR Code",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
