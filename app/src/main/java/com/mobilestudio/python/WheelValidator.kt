package com.mobilestudio.python

import android.os.Build

object WheelValidator {
    data class Verdict(val compatible: Boolean, val reason: String)

    private val wheelName = Regex("^([A-Za-z0-9_.]+)-([A-Za-z0-9_.!+]+)(?:-(\\d[A-Za-z0-9_.]*))?-([A-Za-z0-9_.]+)-([A-Za-z0-9_.]+)-([A-Za-z0-9_.]+)\\.whl$")

    fun validate(fileName: String, pythonMinor: String, abi: AbiInfo, apiLevel: Int = Build.VERSION.SDK_INT): Verdict {
        if (!abi.pythonSupported || abi.wheelPlatformTag == null) {
            return Verdict(false, "Python is not available on ${abi.processAbi}")
        }
        val match = wheelName.matchEntire(fileName)
            ?: return Verdict(false, "Not a valid wheel file name: $fileName")
        val pythonTags = match.groupValues[4].split('.')
        val abiTags = match.groupValues[5].split('.')
        val platformTags = match.groupValues[6].split('.')

        val parts = pythonMinor.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 3
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val compactVersion = "$major$minor"

        val supportedPython = HashSet<String>().apply {
            add("py$major")
            add("py$compactVersion")
            add("cp$compactVersion")
            for (m in 0..minor) add("py$major$m")
            for (m in 2..minor) add("cp$major$m")
        }
        val supportedAbi = setOf("none", "abi3", "cp$compactVersion")

        val pythonOk = pythonTags.any { it in supportedPython }
        if (!pythonOk) {
            return Verdict(false, "Built for ${pythonTags.joinToString(".")}, but this runtime is Python $pythonMinor")
        }
        val abiOk = abiTags.any { it in supportedAbi }
        if (!abiOk) {
            return Verdict(false, "Python ABI tag ${abiTags.joinToString(".")} does not match Python $pythonMinor")
        }

        if (platformTags.any { it == "any" }) {
            return Verdict(true, "Pure Python wheel")
        }

        val androidTags = platformTags.filter { it.startsWith("android_") }
        if (androidTags.isEmpty()) {
            val first = platformTags.first()
            val hint = if (first.startsWith("manylinux") || first.startsWith("musllinux") || first.startsWith("linux")) {
                "It targets desktop Linux, which uses a different C library. Android needs android_<api>_${abi.wheelPlatformTag}."
            } else {
                "Android needs android_<api>_${abi.wheelPlatformTag}."
            }
            return Verdict(false, "Platform tag ${platformTags.joinToString(".")} is not usable. $hint")
        }

        for (tag in androidTags) {
            val pieces = tag.removePrefix("android_").split('_', limit = 2)
            val api = pieces.getOrNull(0)?.toIntOrNull() ?: continue
            val tagAbi = pieces.getOrNull(1) ?: continue
            if (tagAbi == abi.wheelPlatformTag && api <= apiLevel) {
                return Verdict(true, "Native wheel for ${abi.processAbi}, API $api")
            }
        }
        val mismatchedAbi = androidTags.none { it.endsWith(abi.wheelPlatformTag) }
        return if (mismatchedAbi) {
            Verdict(false, "Wheel is built for ${androidTags.joinToString(".")}, this device needs ${abi.wheelPlatformTag}")
        } else {
            Verdict(false, "Wheel needs a newer Android API than this device provides ($apiLevel)")
        }
    }
}
