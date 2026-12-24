package com.neurofotorf.model

import android.content.Context
import java.io.File

/** Published Real-ESRGAN x4plus ONNX artifact; user-triggered download only. */
object ModelCatalog {
    const val FILE_NAME = "realesrgan-x4plus.onnx"
    const val DOWNLOAD_URL =
        "https://huggingface.co/skillsafe-ai/realesrgan-x4plus/resolve/107475e49b7d46412cc966481efccc3500955801/model.onnx"
    const val SHA256 =
        "4851ec156207d271f5328605d0582eeb851e656227da8aca093ced9e60789291"
    const val INPUT_NAME = "input"
    const val OUTPUT_NAME = "output"
    const val SCALE_FACTOR = 4

    fun file(context: Context): File = File(File(context.filesDir, "models"), FILE_NAME)
}
