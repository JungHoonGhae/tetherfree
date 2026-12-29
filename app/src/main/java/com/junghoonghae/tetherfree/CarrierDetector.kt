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
 * simOperator를 쓴다 — networkOperator는 로밍 중에는 다른 값을 준다.
 */
object CarrierDetector {

    fun detect(context: Context): Carrier {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val numeric = try {
            val subId = defaultSubscriptionId(context)
            if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                tm.createForSubscriptionId(subId).simOperator
            } else {
                tm.simOperator
            }
        } catch (e: Exception) {
            ""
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
