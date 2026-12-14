package com.hashir.hisaab.data

/**
 * The same payment often arrives twice: as an SMS and as the app's notification, or as an alert and a
 * receipt from the same app a moment apart. Two real payments of the same amount are kept.
 * - Another channel (SMS, notification, email, a manual entry, a bill) within 15 minutes is the same
 *   payment. A manual entry or a bill only counts when it's on the same account; two detected channels
 *   count even on different account names, because the SMS often lands as "Bank" and the app as "UBL".
 * - The same channel and account within 2 minutes is the same payment's second alert.
 * - Anything else, such as two Rs 500 loads ten minutes apart, is kept as two payments.
 */
object Dedupe {
    const val WIDE = 15 * 60 * 1000L
    const val NEAR = 2 * 60 * 1000L
    private val detected = setOf(TxnSource.SMS, TxnSource.NOTIFICATION, TxnSource.EMAIL)

    /** [candidates] are kept transactions of the same amount within [WIDE] of [at]. */
    fun isDuplicate(candidates: List<Txn>, type: String, account: String, source: String, at: Long): Boolean =
        candidates.any { c ->
            if (c.deleted || c.type != type || kotlin.math.abs(c.timestamp - at) > WIDE) return@any false
            if (c.source == source) {
                c.account == account && kotlin.math.abs(c.timestamp - at) <= NEAR
            } else {
                c.account == account || (c.source in detected && source in detected)
            }
        }
}
