package com.junghoonghae.tetherfree

import android.content.ComponentName
import android.content.Context
import android.os.IBinder
import android.os.Process
import rikka.shizuku.Shizuku
import android.content.ServiceConnection

/**
 * 시스템 APN 테이블(carrier_apns)을 Shizuku user service 셸로 읽고/쓴다.
 * `dun` 토글: 핫스팟이 DUN 베어러(공유데이터 통)냐, 기본 베어러(본체 통)이냐를 결정한다.
 */
object ApnManager {

    private var shellService: IShellService? = null

    data class Apn(
        val id: Long,
        val name: String,
        val apn: String,
        val type: String,
        val current: Boolean,
    ) {
        val hasDun: Boolean get() = type.split(",").any { it.trim().equals("dun", ignoreCase = true) }
    }

    private const val URI = "content://telephony/carrier_apns"

    fun bind(context: Context, onReady: () -> Unit) {
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        )
            .daemon(false)
            .tag("tetherfree-shell")
        Shizuku.bindUserService(args, object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                shellService = IShellService.Stub.asInterface(service)
                onReady()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                shellService = null
            }
        })
    }

    private fun runShell(command: String): String {
        return shellService?.runCommand(command) ?: ""
    }

    fun listApns(): List<Apn> {
        val raw = runShell(
            "content query --uri $URI --projection _id:name:apn:apn_type:current"
        )
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.startsWith("row:") }
            .mapNotNull { parseRow(it) }
            .toList()
    }

    private fun parseRow(row: String): Apn? {
        // row: 1, name=LGU_5G_DUN, apn=internet.lguplus.co.kr, apn_type=default,supl,rcs,mms,dun, current=1
        val fields = Regex("""(\w+)=([^,]*)""").findAll(row)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val id = fields["_id"]?.toLongOrNull() ?: return null
        return Apn(
            id = id,
            name = fields["name"] ?: "",
            apn = fields["apn"] ?: "",
            type = fields["apn_type"] ?: "",
            current = fields["current"] == "1",
        )
    }

    /** apn_type에서 dun을 넣거나 뺀다. */
    fun setDun(apn: Apn, enable: Boolean): Boolean {
        val parts = apn.type.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        val hasDun = parts.any { it.equals("dun", ignoreCase = true) }
        if (enable && !hasDun) parts.add("dun")
        if (!enable && hasDun) parts.removeAll { it.equals("dun", ignoreCase = true) }
        val newType = parts.joinToString(",")
        val cmd = "content update --uri $URI --where \"_id=${apn.id}\" --bind apn_type:s:\"$newType\""
        val result = runShell(cmd)
        return result.contains("rows updated", ignoreCase = true)
    }
}
