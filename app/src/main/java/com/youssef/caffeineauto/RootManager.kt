package com.youssef.caffeineauto

import java.util.concurrent.TimeUnit

/**
 * Runs a one-shot root script through Magisk/KernelSU. The user sees one superuser prompt.
 */
object RootManager {

    data class Result(val success: Boolean, val output: String)

    fun run(script: String, timeoutMs: Long = 90_000L): Result {
        val process = try {
            startSu(script)
        } catch (e: Exception) {
            return Result(false, e.message ?: "su is not available")
        }

        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        synchronized(output) { output.append(line).append('\n') }
                    }
                }
            } catch (_: Exception) {
                // Process died; output is best-effort.
            }
        }
        reader.isDaemon = true
        reader.start()

        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            return Result(false, "Root setup was interrupted")
        }

        if (!finished) {
            process.destroyForcibly()
            reader.join(1_000)
            return Result(false, "Timed out waiting for root. Approve the Magisk prompt and retry.")
        }

        reader.join(1_500)
        val text = synchronized(output) { output.toString().trim() }
        return Result(process.exitValue() == 0, text)
    }

    private fun startSu(script: String): Process {
        val variants = listOf(
            "su",
            "/system/bin/su",
            "/system/xbin/su",
            "/debug_ramdisk/su"
        )
        var lastError: Exception? = null
        for (binary in variants) {
            try {
                return ProcessBuilder(binary, "-c", script)
                    .redirectErrorStream(true)
                    .start()
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("su is not available")
    }
}
