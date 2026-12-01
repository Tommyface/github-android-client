/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.auth.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * 从相册导入的二维码图片解析（ZXing core，纯解码，不引相机权限）。
 *
 * 与扫码相机不同：这里只有一张用户挑选的图片，解码失败就是"换张清晰的图再试"，
 * 不存在实时预览与对焦问题，因此不复用 CameraX。
 */
object QrImageDecoder {
    /** 解码图片 URI 中的二维码文本；失败返回 null（统一交给调用方提示）。 */
    fun decode(context: Context, uri: Uri): String? =
        runCatching {
            val bitmap = loadBitmap(context, uri) ?: return null
            try {
                decodeBitmap(bitmap)
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

    private fun loadBitmap(
        context: Context,
        uri: Uri,
    ): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            // 采样读入：相册原图常常几十 MB 像素，先缩到 1024 级别再解码，避免 OOM。
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1024 && bounds.outHeight / (sample * 2) >= 1024) sample *= 2
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()

    private fun decodeBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val reader =
            MultiFormatReader().apply {
                setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
            }
        return runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(source))).text
        }.getOrElse {
            // 整图失败时旋转 90° 再试一次：竖拍二维码偶发方向标记缺失。
            runCatching {
                reader.reset()
                val rotated = IntArray(pixels.size)
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        rotated[x * height + (height - 1 - y)] = pixels[y * width + x]
                    }
                }
                reader.decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(height, width, rotated)))).text
            }.getOrNull()
        }
    }
}
