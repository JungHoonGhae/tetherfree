package com.junghoonghae.tetherfree

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import rikka.shizuku.Shizuku

/**
 * 시스템 APN 테이블(Telephony.Carriers)을 Shizuku user service 셸로 읽고/쓴다.
 * `dun` 토글: 핫스팟이 DUN 베어러(공유데이터 통)냐, 기본 베어러(본체 통)이냐를 결정한다.
 */
object ApnManager {

    private var shellService: IShellService? = null
    private var connection: ServiceConnection? = null

    data class Apn(
        val id: Long,
        val name: String,
        val apn: String,
        val type: String,
        val current: Boolean,
    ) {
        val hasDun: Boolean get() = type.split(",").any { it.trim().equals("dun", ignoreCase = true) }
    }

    private const val URI = "content://telephony/carriers"

    fun bind(context: Context, onReady: () -> Unit) {
        if (shellService?.asBinder()?.isBinderAlive == true) {
            onReady()
            return
        }
        if (connection != null) return // 바인딩 대기 중
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        )
            .processNameSuffix(":tetherfree-shell")
            .daemon(false)
            .tag("tetherfree-shell")
        connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                shellService = IShellService.Stub.asInterface(service)
                onReady()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                shellService = null
                connection = null
            }
        }
        Shizuku.bindUserService(args, connection!!)
    }

    private fun runShell(command: String): String {
        return try {
            shellService?.runCommand(command) ?: ""
        } catch (e: RemoteException) {
            ""
        }
    }

    fun listApns(): List<Apn> {
        val raw = runShell(
            "content query --uri $URI --projection _id:name:apn:type:current"
        )
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.startsWith("Row:") }
            .mapNotNull { parseRow(it) }
            .toList()
    }

    private fun parseRow(row: String): Apn? {
        // Row: 1, name=LGU_5G_DUN, apn=internet.lguplus.co.kr, type=default,supl,rcs,mms,dun, current=1
        // type 값 안에 쉼표가 들어 있으므로 다음 필드(, key=) 전까지만 캡처한다.
        val fields = Regex("""(\w+)=([^,]*?)(?=, \w+=|$)""").findAll(row)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val id = fields["_id"]?.toLongOrNull() ?: return null
        return Apn(
            id = id,
            name = fields["name"] ?: "",
            apn = fields["apn"] ?: "",
            type = fields["type"] ?: "",
            current = fields["current"] == "1",
        )
    }

    /** apn_type에서 dun을 넣거나 뺀다. 변경 후 실제 저장 값을 다시 읽어 확인한다. */
    fun setDun(apn: Apn, enable: Boolean): Boolean {
        val parts = apn.type.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        val hasDun = parts.any { it.equals("dun", ignoreCase = true) }
        if (enable && !hasDun) parts.add("dun")
        if (!enable && hasDun) parts.removeAll { it.equals("dun", ignoreCase = true) }
        if (parts.isEmpty()) parts.add("default") // 빈 type은 "모든 타입"으로 해석되므로 dun이 다시 붙는다
        val newType = parts.joinToString(",")
        val cmd = "content update --uri $URI --where \"_id=${apn.id}\" --bind type:s:\"$newType\""
        runShell(cmd)
        // read-back 검증
        val after = listApns().firstOrNull { it.id == apn.id } ?: return false
        return after.type == newType
    }
}
