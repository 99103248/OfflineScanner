package com.scanner.offline.engine.ocr

import android.graphics.Bitmap
import android.media.Image
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class BarcodeHit(
    val rawValue: String,
    val format: String
)

@Singleton
class BarcodeScannerEngine @Inject constructor() {

    private val client by lazy { BarcodeScanning.getClient() }

    suspend fun scan(bitmap: Bitmap): List<BarcodeHit> =
        scanInputImage(InputImage.fromBitmap(bitmap, 0))

    /** 直接消费 CameraX MediaImage，避免每帧分配/旋转 Bitmap。 */
    suspend fun scanMediaImage(mediaImage: Image, rotationDegrees: Int): List<BarcodeHit> =
        scanInputImage(InputImage.fromMediaImage(mediaImage, rotationDegrees))

    private suspend fun scanInputImage(image: InputImage): List<BarcodeHit> {
        val codes = client.process(image).await()
        return codes.mapNotNull { b ->
            val v = b.rawValue ?: b.displayValue ?: return@mapNotNull null
            BarcodeHit(v, formatName(b.format))
        }
    }

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR"
        Barcode.FORMAT_CODE_128 -> "Code128"
        Barcode.FORMAT_CODE_39 -> "Code39"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_DATA_MATRIX -> "DataMatrix"
        Barcode.FORMAT_PDF417 -> "PDF417"
        else -> "Barcode"
    }
}
