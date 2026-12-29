package com.junghoonghae.tetherfree

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.os.PersistableBundle
import android.os.RemoteException
import android.provider.Telephony
import android.telephony.TelephonyManager
import android.util.Log
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.security.MessageDigest

/**
 * 시스템 APN 테이블(Telephony.Carriers)을 Shizuku로 읽고/쓴다.
 * `dun` 토글: 핫스팟이 DUN 베어러(공유데이터)냐, 기본 베어러(본체 데이터)냐를 결정한다.
 *
 * 일부 폰(예: Fold 5)은 shell 사용자가 WRITE_APN_SETTINGS를 가져 있지 않아
 * `content query`가 "No permission to access APN settings"로 실패한다.
 * 그래서 carrier privilege를 잠깐 부여해 앱 자체 ContentResolver로 읽는다
 * (DunUnlocker 방식: ICarrierConfigLoader로 자체 인증서 규칙을 추가).
 */
object ApnManager {

    private const val TAG = "ApnManager"
    private const val SHELL_PACKAGE = "com.android.shell"
    private const val KEY_CARRIER_CERT = "carrier_certificate_string_array"
    private const val URI = "content://telephony/carriers"
    private const val PRIVILEGE_WAIT_TIMEOUT_MS = 5_000L
    private const val PRIVILEGE_POLL_INTERVAL_MS = 50L

    data class Apn(
        val id: Long,
        val name: String,
        val apn: String,
        val type: String,
        val current: Boolean,
        val subId: Int,
    ) {
        val hasDun: Boolean get() = type.split(",").any { it.trim().equals("dun", ignoreCase = true) }
    }

    data class Sim(
        val subId: Int,
        val slotIndex: Int,
        val carrierName: String,
        val displayName: String,
        val mcc: String,
        val mnc: String,
    ) {
        val label: String get() = displayName.ifBlank { carrierName.ifBlank { "SIM ${slotIndex + 1}" } }
    }

    // ---- user service (shell 경로, 권한이 있을 때만 사용) ----
    private var shellService: IShellService? = null
    private var connection: ServiceConnection? = null

    fun bind(context: Context, onReady: () -> Unit) {
        if (shellService?.asBinder()?.isBinderAlive == true) {
            onReady()
            return
        }
        if (connection != null) return // 바인딩 대기 중
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        )
            .processNameSuffix("tetherfree-shell")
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

    // ---- reflection helpers ----
    private fun asInterface(stubClass: String, binder: IBinder): Any? = runCatching {
        Class.forName(stubClass).getMethod("asInterface", IBinder::class.java).invoke(null, binder)
    }.getOrNull()

    private fun invoke(obj: Any, name: String, vararg args: Any?): Any? = runCatching {
        val cls = obj.javaClass
        val types = args.map { arg ->
            when (arg) {
                is Int -> Int::class.javaPrimitiveType
                is Boolean -> Boolean::class.javaPrimitiveType
                is Long -> Long::class.javaPrimitiveType
                is String -> String::class.java
                is PersistableBundle -> PersistableBundle::class.java
                else -> arg?.javaClass ?: Any::class.java
            }
        }.toTypedArray()
        cls.getMethod(name, *types).invoke(obj, *args)
    }.getOrNull()

    private fun invokeTyped(obj: Any, name: String, types: Array<Class<*>>, vararg args: Any?): Any? =
        runCatching { obj.javaClass.getMethod(name, *types).invoke(obj, *args) }.getOrNull()

    // ---- subscriptions ----
    fun listSubscriptions(): List<Sim> {
        val json = runCatching { shellService?.getSubscriptionsJson() }.getOrNull().orEmpty()
        if (json.isBlank()) {
            Log.w(TAG, "getSubscriptionsJson returned blank")
            return emptyList()
        }
        return runCatching {
            val arr = org.json.JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Sim(
                    subId = o.optInt("subId"),
                    slotIndex = o.optInt("slotIndex", -1),
                    carrierName = o.optString("carrierName"),
                    displayName = o.optString("displayName"),
                    mcc = o.optString("mcc"),
                    mnc = o.optString("mnc"),
                )
            }
        }.getOrDefault(emptyList())
    }

    // ---- carrier privilege ----
    private fun shellHasWriteApnPermission(context: Context): Boolean =
        context.packageManager.checkPermission(
            android.Manifest.permission.WRITE_APN_SETTINGS, SHELL_PACKAGE
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun carrierConfigLoader(): Any? {
        val raw = SystemServiceHelper.getSystemService(Context.CARRIER_CONFIG_SERVICE)
            ?: return null
        return asInterface(
            "com.android.internal.telephony.ICarrierConfigLoader\$Stub",
            ShizukuBinderWrapper(raw)
        )
    }

    private fun overrideCertificates(loader: Any, subId: Int, certificates: Array<String>) {
        val bundle = PersistableBundle().apply {
            putStringArray(KEY_CARRIER_CERT, certificates)
        }
        invoke(loader, "overrideConfig", subId, bundle, false)
            ?: error("ICarrierConfigLoader.overrideConfig failed")
    }

    private fun readExistingCertificates(loader: Any, subId: Int): List<String> {
        val bundle = invokeTyped(
            loader, "getConfigForSubIdWithFeature",
            arrayOf<Class<*>>(Integer.TYPE, String::class.java, String::class.java),
            subId, SHELL_PACKAGE, null
        ) as? PersistableBundle ?: error("Could not read carrier config")
        if (bundle.isEmpty) error("Could not read carrier config (empty bundle)")
        return bundle.getStringArray(KEY_CARRIER_CERT)?.toList() ?: emptyList()
    }

    private fun selfCertificateRules(context: Context): List<String> {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        )
        val signatures = packageInfo.signingInfo?.let { info ->
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        }.orEmpty()
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            val hex = digest.digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
            "$hex:${context.packageName}"
        }
    }

    private fun telephonyManagerForSub(context: Context, subId: Int): TelephonyManager? =
        runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            tm.javaClass.getMethod("createForSubscriptionId", Int::class.javaPrimitiveType)
                .invoke(tm, subId) as? TelephonyManager
        }.getOrNull()

    private fun hasCarrierPrivileges(tm: TelephonyManager): Boolean = runCatching {
        tm.javaClass.getMethod("hasCarrierPrivileges").invoke(tm) as? Boolean
    }.getOrNull() ?: false

    private fun <T> withCarrierPrivileges(context: Context, subId: Int, block: () -> T): T {
        require(subId >= 0) { "subId must be >= 0" }
        val tm = telephonyManagerForSub(context, subId)
            ?: error("TelephonyManager for subId $subId unavailable")
        val selfCertRules = selfCertificateRules(context)
        check(selfCertRules.isNotEmpty()) { "Could not read app signing certificate" }
        val loader = carrierConfigLoader() ?: error("CarrierConfig service unavailable")
        val existing = readExistingCertificates(loader, subId)
        val hasStale = existing.any { e -> selfCertRules.any { r -> e.equals(r, ignoreCase = true) } }
        val base = existing.filterNot { e ->
            selfCertRules.any { r -> e.equals(r, ignoreCase = true) }
        }
        if (hasCarrierPrivileges(tm) && !hasStale) return block()
        if (!hasCarrierPrivileges(tm)) {
            overrideCertificates(loader, subId, (base + selfCertRules).distinctBy { it.lowercase() }.toTypedArray())
        }
        try {
            val deadline = System.currentTimeMillis() + PRIVILEGE_WAIT_TIMEOUT_MS
            while (!hasCarrierPrivileges(tm) && System.currentTimeMillis() < deadline) {
                Thread.sleep(PRIVILEGE_POLL_INTERVAL_MS)
            }
            check(hasCarrierPrivileges(tm)) { "Carrier privilege timeout" }
            return block()
        } finally {
            runCatching { overrideCertificates(loader, subId, base.toTypedArray()) }
                .onFailure { Log.w(TAG, "Failed to restore carrier certificate override", it) }
        }
    }

    // ---- APN read/write ----
    private fun simApnsUri(subId: Int): Uri =
        Uri.withAppendedPath(Telephony.Carriers.SIM_APN_URI, subId.toString())

    private fun preferredUri(subId: Int): Uri =
        Uri.parse("content://telephony/carriers/preferapn/subId/$subId")

    private fun preferredId(context: Context, subId: Int): Long? = runCatching {
        context.contentResolver.query(preferredUri(subId), arrayOf("_id"), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }.getOrNull()

    fun listApns(context: Context, subId: Int): List<Apn> {
        if (shellHasWriteApnPermission(context)) {
            val raw = runShell("content query --uri ${simApnsUri(subId)} --projection _id:name:apn:type:current")
            if (raw.isNotBlank()) {
                return raw.lineSequence()
                    .filter { it.startsWith("Row:") }
                    .mapNotNull { parseRow(it, subId) }
                    .toList()
            }
        }
        return withCarrierPrivileges(context, subId) {
            val preferred = preferredId(context, subId)
            val cursor = context.contentResolver.query(
                simApnsUri(subId), arrayOf("_id", "name", "apn", "type"), null, null, "name ASC, _id ASC"
            ) ?: return@withCarrierPrivileges emptyList()
            cursor.use {
                buildList {
                    while (it.moveToNext()) {
                        val id = it.getLong(0)
                        add(
                            Apn(
                                id = id,
                                name = it.getString(1).orEmpty(),
                                apn = it.getString(2).orEmpty(),
                                type = it.getString(3).orEmpty(),
                                current = id == preferred,
                                subId = subId,
                            )
                        )
                    }
                }
            }
        }
    }

    private fun parseRow(row: String, subId: Int): Apn? {
        // Row: 1, name=LGU_5G_DUN, apn=internet.lguplus.co.kr, type=default,supl,rcs,mms,dun, current=1
        // type 값 안에 쉼표가 들어 있으므로 다음 필드(, key=) 전까지는 쉼표를 허용하며 캡처한다.
        val fields = Regex("""(\w+)=(.*?)(?=, \w+=|$)""").findAll(row)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val id = fields["_id"]?.toLongOrNull() ?: return null
        return Apn(
            id = id,
            name = fields["name"] ?: "",
            apn = fields["apn"] ?: "",
            type = fields["type"] ?: "",
            current = fields["current"] == "1",
            subId = subId,
        )
    }

    /** apn_type에서 dun을 넣거나 뺀다. 변경 후 실제 저장 값을 다시 읽어 확인한다. */
    fun setDun(context: Context, apn: Apn, enable: Boolean): Boolean {
        val parts = apn.type.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        val hasDun = parts.any { it.equals("dun", ignoreCase = true) }
        if (enable && !hasDun) parts.add("dun")
        if (!enable && hasDun) parts.removeAll { it.equals("dun", ignoreCase = true) }
        if (parts.isEmpty()) parts.add("default") // 빈 type은 "모든 타입"으로 해석되므로 dun이 다시 붙는다
        val newType = parts.joinToString(",")
        // 셸 명령 문자열에 보간하기 전에 허용 문자만 포함하는지 검증한다 (셸 인젝션 방지).
        if (!newType.matches(Regex("""^[A-Za-z0-9_,*-]+$"""))) return false
        if (shellHasWriteApnPermission(context)) {
            val cmd = "content update --uri $URI --where \"_id=${apn.id}\" --bind type:s:\"$newType\""
            runShell(cmd)
        } else {
            withCarrierPrivileges(context, apn.subId) {
                context.contentResolver.update(
                    Telephony.Carriers.CONTENT_URI,
                    ContentValues().apply { put("type", newType) },
                    "_id=?", arrayOf(apn.id.toString())
                )
            }
        }
        // read-back 검증
        val after = listApns(context, apn.subId).firstOrNull { it.id == apn.id } ?: return false
        return after.type == newType
    }
}
