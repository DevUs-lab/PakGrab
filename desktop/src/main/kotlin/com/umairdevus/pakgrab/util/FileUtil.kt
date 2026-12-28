package com.umairdevus.pakgrab.util

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Small file helpers: atomic text writes so a crash never truncates data. */
object FileUtil {

    fun atomicWriteText(file: File, content: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Exception) {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
