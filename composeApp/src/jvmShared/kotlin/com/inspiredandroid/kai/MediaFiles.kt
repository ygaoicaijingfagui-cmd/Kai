package com.inspiredandroid.kai

import java.io.File

private fun mediaDirectory(folder: String): File {
    val dir = File(folder)
    require(dir.isAbsolute && (dir.isDirectory || dir.mkdirs() || dir.isDirectory))
    return dir
}

internal fun checkMediaDirectory(folder: String): Boolean = try {
    val probe = File.createTempFile(".kai-", ".tmp", mediaDirectory(folder))
    try {
        probe.writeBytes(byteArrayOf(0))
        true
    } finally {
        probe.delete()
    }
} catch (_: Exception) {
    false
}

internal fun writeMediaOutput(folder: String, name: String, bytes: ByteArray): File {
    require(name == File(name).name && bytes.isNotEmpty())
    val dir = mediaDirectory(folder)
    val target = File(dir, name)
    val temp = File.createTempFile(".kai-", ".tmp", dir)
    try {
        temp.writeBytes(bytes)
        check(!target.exists() && temp.renameTo(target))
        return target
    } finally {
        temp.delete()
    }
}
