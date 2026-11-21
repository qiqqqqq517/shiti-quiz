package com.shiti.quiz.importer.assets

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** 以实际读取字节数限制 SAF 输入，不依赖文件提供者声明的大小。 */
internal object BoundedImportReader {
    const val MAX_FILE_BYTES = 80L * 1024L * 1024L

    class FileTooLargeException : IOException("Import file exceeds the byte limit")

    fun readBytes(input: InputStream, maximumBytes: Long = MAX_FILE_BYTES): ByteArray = input.use {
        require(maximumBytes in 1..Int.MAX_VALUE.toLong())
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            // 只多读一个字节判断超限；不能让虚报大小或无穷流继续分配内存。
            val requested = minOf(buffer.size.toLong(), maximumBytes - total + 1).toInt()
            val count = it.read(buffer, 0, requested)
            if (count < 0) break
            if (count == 0) {
                val value = it.read()
                if (value < 0) break
                total++
                if (total > maximumBytes) throw FileTooLargeException()
                output.write(value)
            } else {
                total += count
                if (total > maximumBytes) throw FileTooLargeException()
                output.write(buffer, 0, count)
            }
        }
        output.toByteArray()
    }
}
