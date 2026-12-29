package com.junghoonghae.tetherfree

import android.content.Context
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

enum class Carrier(val displayName: String) {
    SKT("SKT"),
    KT("KT"),
    LGU_PLUS("LG U+"),
    UNKNOWN("알 수 없음"),
}

/**
 * 통신사 자동 감지.
 * operator numeric: SKT 450-05, KT 450-08, LG U+ 450-06
 */
object CarrierDetector {

    fun detect(context: Context): Carrier {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val numeric = try {
            tm.networkOperator
        } catch (e: SecurityException) {
            null
        }
        return when (numeric) {
            "45005" -> Carrier.SKT
            "45008" -> Carrier.KT
            "45006" -> Carrier.LGU_PLUS
            else -> Carrier.UNKNOWN
        }
    }

    fun defaultSubscriptionId(context: Context): Int {
        return try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (e: Exception) {
            SubscriptionManager.getDefaultSubscriptionId()
        }
    }
}
