package com.junghoonghae.tetherfree

import android.content.Context
import android.os.IBinder
import android.os.Process
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Shizuku user service — 셸 명령을 실행하고 출력을 돌려준다. */
class ShellService : IShellService.Stub() {

    private val callingPackage: String
        get() = if (Process.myUid() == 2000) "com.android.shell" else "android"

    /**
     * SIM 구독 목록을 읽는다. shell UID(2000)에서는 hidden API 제한이 없으므로
     * 1) ISub를 ServiceManager에서 직접 조회 (가장 신뢰도 높음)
     * 2) 공개 SubscriptionManager API (initializeMainlineModules 선행 필요)
     * 3) dumpsys isub 출력 파싱
     * 순서로 폴백한다.
     */
    override fun getSubscriptionsJson(): String {
        val fromIsub = runCatching { getSubscriptionsViaISub() }.getOrNull()
        if (!fromIsub.isNullOrEmpty()) return toJson(fromIsub)

        val fromSubscriptionManager = runCatching { getSubscriptionsViaSubscriptionManager() }.getOrNull()
        if (!fromSubscriptionManager.isNullOrEmpty()) return toJson(fromSubscriptionManager)

        val fromDumpsys = runCatching { getSubscriptionsViaDumpsys() }.getOrNull()
        return toJson(fromDumpsys.orEmpty())
    }

    private data class SimEntry(
        val subId: Int,
        val slotIndex: Int,
        val carrierName: String,
        val displayName: String,
        val mcc: String,
        val mnc: String,
    )

    private fun toJson(entries: List<SimEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("subId", e.subId)
                put("slotIndex", e.slotIndex)
                put("carrierName", e.carrierName)
                put("displayName", e.displayName)
                put("mcc", e.mcc)
                put("mnc", e.mnc)
            })
        }
        return arr.toString()
    }

    private fun getSubscriptionsViaISub(): List<SimEntry> {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .let { it.invoke(null, "isub") ?: it.invoke(null, "subscription") } as? IBinder
            ?: return emptyList()
        val iSub = Class.forName("com.android.internal.telephony.ISub\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder) ?: return emptyList()
        val cls = iSub.javaClass
        val list = runCatching {
            // API 30+: getActiveSubscriptionInfoList(String callingPackage, String callingFeatureId)
            cls.getMethod("getActiveSubscriptionInfoList", String::class.java, String::class.java)
                .invoke(iSub, callingPackage, null) as? List<*>
        }.getOrNull() ?: runCatching {
            // API 26-29: getActiveSubscriptionInfoList(String callingPackage)
            cls.getMethod("getActiveSubscriptionInfoList", String::class.java)
                .invoke(iSub, callingPackage) as? List<*>
        }.getOrNull() ?: return emptyList()
        return list.filterIsInstance<SubscriptionInfo>().map { it.toSimEntry() }
    }

    private fun getSubscriptionsViaSubscriptionManager(): List<SimEntry> {
        // user service 프로세스는 ActivityThread.main()을 거치지 않아 TelephonyServiceManager가 null이다.
        runCatching {
            Class.forName("android.app.ActivityThread")
                .getMethod("initializeMainlineModules")
                .invoke(null)
        }
        val app = runCatching {
            Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication")
                .invoke(null) as? Context
        }.getOrNull() ?: return emptyList()
        val sm = app.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()
        return sm.activeSubscriptionInfoList.orEmpty().map { it.toSimEntry() }
    }

    private fun SubscriptionInfo.toSimEntry(): SimEntry {
        val mccMnc = runCatching { mccString to mncString }.getOrNull()
        return SimEntry(
            subId = subscriptionId,
            slotIndex = simSlotIndex,
            carrierName = carrierName?.toString() ?: "",
            displayName = displayName?.toString() ?: "",
            mcc = mccMnc?.first ?: mcc.toString(),
            mnc = mccMnc?.second ?: mnc.toString(),
        )
    }

    private fun getSubscriptionsViaDumpsys(): List<SimEntry> {
        val dump = runCommand("dumpsys isub")
        // "  [SubscriptionInfoInternal: id=6 ... simSlotIndex=0 ... carrierName=LG U+ displayName=LGU+ ... mcc=450 mnc=06 ..."
        val entryRegex = Regex("""id=(\d+)\b.*?simSlotIndex=(-?\d+)\b""")
        return dump.lineSequence()
            .filter { it.contains("SubscriptionInfoInternal") && it.contains("simSlotIndex=") }
            .mapNotNull { line ->
                val id = Regex("""\bid=(\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val slot = Regex("""simSlotIndex=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                if (slot < 0) return@mapNotNull null
                val carrierName = Regex("""carrierName=([^ ]*)""").find(line)?.groupValues?.get(1).orEmpty()
                val displayName = Regex("""displayName=([^ ]*)""").find(line)?.groupValues?.get(1).orEmpty()
                val mcc = Regex("""\bmcc=(\d+)""").find(line)?.groupValues?.get(1).orEmpty()
                val mnc = Regex("""\bmnc=(\d+)""").find(line)?.groupValues?.get(1).orEmpty()
                SimEntry(id, slot, carrierName, displayName, mcc, mnc)
            }
            .toList()
    }

    override fun runCommand(command: String): String {
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                android.util.Log.w("ShellService", "runCommand timed out: $command")
            }
            output.trim()
        } catch (e: Exception) {
            android.util.Log.w("ShellService", "runCommand failed: $command", e)
            ""
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
