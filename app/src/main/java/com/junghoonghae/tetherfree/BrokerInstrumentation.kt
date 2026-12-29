package com.junghoonghae.tetherfree

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.os.Process
import android.provider.Telephony
import android.system.Os
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.util.ArrayList

/**
 * startInstrumentation로 띄워지는 브로커. 실행 중인 instrumentation에만
 * ActivityManagerService가 shell 권한 위임을 주므로, 이 프로세스에서
 * ContentResolver로 APN 테이블을 직접 읽고/쓴다 (DunUnlocker 방식).
 */
class BrokerInstrumentation : android.app.Instrumentation() {

    override fun onCreate(arguments: Bundle?) {
        HiddenApiBypass.setHiddenApiExemptions("")
        super.onCreate(arguments)
        if (arguments == null) {
            finish(-1, Bundle())
            return
        }
        val result = try {
            Result.success(execute(arguments))
        } catch (e: Exception) {
            Log.e(TAG, "Broker error", e)
            Result.failure(e)
        }
        // 인스트루먼먼트 종료 시 앱 프로세스가 함께 죽으므로 결과를 파일로도 남긴다
        // 목록이 포함된 응답일 때만 파일에 쓴다 (set_dun은 목록을 함께 돌려준다)
        runCatching {
            if (!result.isSuccess) return@runCatching
            if (result.getOrThrow().getParcelableArrayList<Bundle>("apns").isNullOrEmpty()) return@runCatching
            val obj = org.json.JSONObject().apply {
                put("operation", arguments?.getString("operation") ?: "")
                put("sub_id", arguments?.getInt("sub_id", -1) ?: -1)
            }
            if (result.isSuccess) {
                val arr = org.json.JSONArray()
                result.getOrThrow().getParcelableArrayList<Bundle>("apns")?.forEach { row ->
                    arr.put(org.json.JSONObject().apply {
                        put("id", row.getLong("id"))
                        put("name", row.getString("name").orEmpty())
                        put("apn", row.getString("apn").orEmpty())
                        put("type", row.getString("type").orEmpty())
                        put("preferred", row.getBoolean("preferred"))
                    })
                }
                obj.put("apns", arr)
            } else {
                obj.put("error", result.exceptionOrNull()?.message.orEmpty())
            }
            java.io.File(targetContext.filesDir, "broker_result.json").writeText(obj.toString())
        }
        val response = result.getOrElse { error ->
            Bundle().apply { putString("error", error.message ?: "Unknown error") }
        }
        finish(if (result.isSuccess) 0 else -100, response)
    }

    private fun execute(arguments: Bundle): Bundle {
        // 인스트루먼먼트 프로세스는 Shizuku 바인더를 비동기로 받는다 — 준비될 때까지 기다린다
        val deadline = System.currentTimeMillis() + 3_000L
        while (runCatching { rikka.shizuku.Shizuku.getVersion() }.isFailure
            && System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(50L)
        }
        val amClass = Class.forName("android.app.IActivityManager")
        val am = Class.forName("android.app.IActivityManager\$Stub")
            .getMethod("asInterface", android.os.IBinder::class.java)
            .invoke(
                null,
                ShizukuBinderWrapper(SystemServiceHelper.getSystemService(Context.ACTIVITY_SERVICE))
            )
            ?: error("IActivityManager unavailable")
        val uid = Os.getuid()
        val stopMethod = try {
            amClass.getMethod("stopDelegateShellPermissionIdentity", Integer.TYPE)
        } catch (_: NoSuchMethodException) {
            amClass.getMethod("stopDelegateShellPermissionIdentity")
        }
        return try {
            amClass.getMethod(
                "startDelegateShellPermissionIdentity", Integer.TYPE, Array<String>::class.java
            ).invoke(
                am, uid,
                arrayOf(
                    android.Manifest.permission.WRITE_APN_SETTINGS,
                    "android.permission.READ_PRIVILEGED_PHONE_STATE",
                    "android.permission.MODIFY_PHONE_STATE"
                )
            )
            runOperation(arguments)
        } finally {
            runCatching {
                if (stopMethod.parameterCount == 1) stopMethod.invoke(am, uid)
                else stopMethod.invoke(am)
            }
        }
    }

    private fun runOperation(arguments: Bundle): Bundle {
        val context = targetContext
        val subId = arguments.getInt("sub_id", -1)
        require(subId >= 0) { "sub_id required" }
        return when (arguments.getString("operation")) {
            "list_apns" -> {
                val preferred = runCatching {
                    context.contentResolver.query(
                        "content://telephony/carriers/preferapn/subId/$subId".toUri(),
                        arrayOf("_id"), null, null, null
                    )?.use { if (it.moveToFirst()) it.getLong(0) else null }
                }.getOrNull()
                val rows = ArrayList<Bundle>()
                context.contentResolver.query(
                    Telephony.Carriers.SIM_APN_URI.buildUpon().appendPath(subId.toString()).build(),
                    arrayOf("_id", "name", "apn", "type"), null, null, "name ASC, _id ASC"
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        rows.add(Bundle().apply {
                            putLong("id", cursor.getLong(0))
                            putString("name", cursor.getString(1).orEmpty())
                            putString("apn", cursor.getString(2).orEmpty())
                            putString("type", cursor.getString(3).orEmpty())
                            putBoolean("preferred", cursor.getLong(0) == preferred)
                        })
                    }
                }
                Bundle().apply { putParcelableArrayList("apns", rows) }
            }
            "set_dun" -> {
                val id = arguments.getLong("apn_id", -1L)
                val type = arguments.getString("type").orEmpty()
                require(id >= 0 && type.isNotEmpty()) { "apn_id/type required" }
                val updated = context.contentResolver.update(
                    ContentUris.withAppendedId(Telephony.Carriers.CONTENT_URI, id),
                    ContentValues().apply { put("type", type) }, null, null
                )
                require(updated > 0) { "APN update affected $updated rows" }
                // 변경 후 목록도 함께 돌려줘서 파일 결과가 최신이 되게 한다
                runOperation(Bundle().apply {
                    putString("operation", "list_apns")
                    putInt("sub_id", subId)
                })
            }
            else -> error("Unknown operation: ${arguments.getString("operation")}")
        }
    }

    private fun String.toUri() = android.net.Uri.parse(this)

    companion object {
        private const val TAG = "BrokerInstrumentation"
    }
}
