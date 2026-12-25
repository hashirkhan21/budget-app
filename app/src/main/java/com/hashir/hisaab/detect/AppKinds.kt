package com.hashir.hisaab.detect

/** Apps whose notifications are read differently, or not at all, when you haven't linked them. */
object AppKinds {
    /** SMS apps. Their notifications carry bank SMS, so they're read like SMS when the SMS reader is off. */
    private val messages = setOf(
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "com.android.messaging", "com.miui.mms", "com.oneplus.mms", "com.motorola.messaging",
        "com.textra", "com.microsoft.android.smsorganizer",
    )

    /**
     * Chat, social, email and system apps. People write amounts in chats ("I sent you Rs 500"), and bank
     * emails come in through your Sheet, so these are never read unless you link one yourself.
     */
    private val never = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thunderdog.challegram", "com.facebook.orca",
        "com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.snapchat.android", "com.discord",
        "com.viber.voip", "com.imo.android.imoim", "com.twitter.android", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.google.android.youtube", "com.google.android.gm", "com.microsoft.office.outlook",
        "com.samsung.android.email.provider", "com.yahoo.mobile.client.android.mail", "com.linkedin.android",
        "com.google.android.apps.dynamite", "com.slack", "com.microsoft.teams", "us.zoom.videomeetings",
        "com.android.systemui", "android", "com.google.android.gms", "com.android.vending",
        "com.google.android.apps.photos", "com.google.android.calendar", "com.samsung.android.calendar",
    )

    fun isMessages(pkg: String) = pkg in messages
    fun isNever(pkg: String) = pkg in never

    /** Signs a notification from an app you haven't linked is about your own bank account or wallet, not a shop order or an ad. */
    val bankish = Regex(
        "\\b(debited|credited|deducted|a/c|acct|account|wallet|ibft|raast|transferred|card ending|card no|" +
            "sent you|you sent|you received|received from|paid to|withdrawn|cash ?out)\\b",
        RegexOption.IGNORE_CASE,
    )
}
