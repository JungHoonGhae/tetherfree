package com.junghoonghae.tetherfree

import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/** Shizuku user service — 셸 명령을 실행하고 출력을 돌려준다. */
class ShellService : IShellService.Stub() {

    override fun runCommand(command: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val out = StringBuilder()
            reader.forEachLine { out.appendLine(it) }
            process.waitFor()
            out.toString().trim()
        } catch (e: Exception) {
            ""
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
