package com.ideabridge.app.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * يدير موافقة المستخدم (Google UMP) وتهيئة AdMob.
 * لا يُطلب أي إعلان ولا تُهيَّأ المكتبة إلا بعد أن تسمح معلومات الموافقة بذلك (canRequestAds).
 */
object AdsController {
    /** true عندما يسمح وضع الموافقة بطلب إعلانات. تعتمد عليه واجهة البانر. */
    var canRequestAds by mutableStateOf(false)
        private set

    /** true حين يلزم عرض زر «خيارات الخصوصية» في الإعدادات (مثل مستخدمي أوروبا). */
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    private var initialized = false

    /** يُستدعى مع كل تشغيل للنشاط: يحدّث معلومات الموافقة ويعرض النموذج عند الحاجة فقط. */
    fun start(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false) // التطبيق موجّه لمن بلغ 18 سنة
            .build()
        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { refresh(activity, info) }
            },
            { refresh(activity, info) }, // فشل التحديث: قد تكون هناك موافقة سابقة صالحة
        )
        // موافقة محفوظة من تشغيل سابق تسمح بالبدء فورًا دون انتظار الشبكة
        refresh(activity, info)
    }

    /** يفتح نموذج تغيير الموافقة (يُعرض زره في الإعدادات حين يلزم). */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) {
            refresh(activity, UserMessagingPlatform.getConsentInformation(activity))
        }
    }

    private fun refresh(context: Context, info: ConsentInformation) {
        privacyOptionsRequired =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) {
            if (!initialized) {
                initialized = true
                val app = context.applicationContext
                // التهيئة خارج الخيط الرئيسي كما توصي Google
                CoroutineScope(Dispatchers.IO).launch { MobileAds.initialize(app) {} }
            }
            canRequestAds = true
        } else {
            canRequestAds = false
        }
    }
}

/** يجد النشاط خلف أي Context (مفيد داخل Compose). */
fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
