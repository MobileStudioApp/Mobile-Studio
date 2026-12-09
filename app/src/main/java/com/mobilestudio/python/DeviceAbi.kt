package com.mobilestudio.python

import android.content.Context
import android.os.Build
import java.io.File

data class AbiInfo(
    val deviceAbis: List<String>,
    val processAbi: String,
    val wheelPlatformTag: String?,
    val pythonSupported: Boolean
)

object DeviceAbi {
    private val pythonAbis = setOf("arm64-v8a", "x86_64")

    fun detect(context: Context): AbiInfo {
        val libDirName = File(context.applicationInfo.nativeLibraryDir).name
        val processAbi = when (libDirName) {
            "arm64" -> "arm64-v8a"
            "arm" -> "armeabi-v7a"
            "x86_64" -> "x86_64"
            "x86" -> "x86"
            else -> Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        }
        val tag = when (processAbi) {
            "arm64-v8a" -> "arm64_v8a"
            "armeabi-v7a" -> "armeabi_v7a"
            "x86_64" -> "x86_64"
            "x86" -> "x86"
            else -> null
        }
        return AbiInfo(
            deviceAbis = Build.SUPPORTED_ABIS.toList(),
            processAbi = processAbi,
            wheelPlatformTag = tag,
            pythonSupported = processAbi in pythonAbis
        )
    }
}
