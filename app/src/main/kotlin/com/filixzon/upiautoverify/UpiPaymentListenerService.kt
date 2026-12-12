package com.filixzon.upiautoverify

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.Executors

class UpiPaymentListenerService : NotificationListenerService() {

    private val workerVerifyUrl = "https://filixupi-api.0line.workers.dev/api/verify-payment"
    private val verifySecret = "DJKIYFDSGKKIGF"
    private val httpClient = OkHttpClient()
    private val executor = Executors.newSingleThreadExecutor()

    private val allowedPackages = setOf(
        "com.paytm.merchants",
        "net.one97.paytm",
        "com.phonepe.app.business",
        "com.phonepe.app",
        "in.org.npci.upiapp",
        "com.google.android.apps.nbu.paisa.merchant",
        "com.google.android.apps.nbu.paisa.user",
        "com.bharatpe.app"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName !in allowedPackages) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString() ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        val bigText = extras.getCharSequence("android.bigText")?.toString() ?: ""
        val combined = "$title $text $bigText"

        val amountRegex = Regex("""(?:₹|Rs\.?|INR)\s*([0-9]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val amountMatch = amountRegex.find(combined) ?: return
        val rawAmt = amountMatch.groupValues[1].toDoubleOrNull() ?: return
        val formattedAmount = String.format("%.2f", rawAmt)

        val utrRegex = Regex("""\b([0-9]{12})\b""")
        val utrMatch = utrRegex.find(combined) ?: return
        val utr = utrMatch.groupValues[1]

        sendVerificationToWorker(formattedAmount, utr)
    }

    private fun sendVerificationToWorker(amount: String, utr: String) {
        executor.execute {
            try {
                val jsonBody = JSONObject().apply {
                    put("amount", amount)
                    put("utr", utr)
                }.toString()

                val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(workerVerifyUrl)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("x-verify-secret", verifySecret)
                    .post(body)
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    Log.d("FilixUpiVerify", "Status=${resp.code} Body=${resp.body?.string()}")
                }
            } catch (e: Exception) {
                Log.e("FilixUpiVerify", "Verify POST failed: ${e.message}", e)
            }
        }
    }
}
