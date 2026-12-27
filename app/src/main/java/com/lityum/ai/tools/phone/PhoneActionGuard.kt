package com.lityum.ai.tools.phone

data class PhoneGuardDecision(
    val allowed: Boolean,
    val reason: String? = null
)

object PhoneActionGuard {
    private val SENSITIVE_ACTIONS = setOf("read_screen", "screenshot", "tap", "tap_xy", "type")

    val DEFAULT_BLOCKED_PACKAGES: Set<String> = setOf(
        "com.akbank.android.apps.akbank_direkt",
        "com.garanti.cepsubesi",
        "com.ykb.android",
        "com.pozitron.iscep",
        "com.finansbank.mobile.cepsube",
        "com.ziraat.ziraatmobil",
        "com.vakifbank.mobile",
        "com.teb",
        "com.denizbank.mobildeniz",
        "com.kuveytturk.mobil",
        "com.ingbanktr.ingmobil",
        "com.papara.app",
        "com.enpara.mobile",
        "com.fibabanka.mobile",
        "com.albaraka.app",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
        "com.onepassword",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "com.bitwarden.authenticator",
        "com.lastpass.lpandroid",
        "com.dashlane",
        "keepass2android.keepass2android",
        "com.kunzisoft.keepass.free",
        "com.microsoft.azureauthenticator",
        "com.duosecurity.duomobile",
        "org.fedorahosted.freeotp",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.keychain",
        "com.android.vpndialogs",
        "com.samsung.android.biometrics.app.setting",
        "com.samsung.android.knox.containercore",
        "com.google.android.gms.auth"
    )

    private val BLOCKED_KEYWORDS: List<String> = listOf(
        "bank", "wallet", "pay", "authenticator", "keepass", "bitwarden",
        "1password", "lastpass", "keychain", "keystore", "lockscreen",
        "packageinstaller", "papara", "enpara", "garanti", "akbank",
        "ziraat", "vakif", "yapikredi", "isbank", "denizbank", "kuveyt"
    )

    fun isSensitivePackage(
        packageName: String?,
        extraBlockedPackages: Set<String> = emptySet()
    ): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg in DEFAULT_BLOCKED_PACKAGES || pkg in extraBlockedPackages) return true
        return BLOCKED_KEYWORDS.any { pkg.contains(it) }
    }

    fun check(
        action: String,
        packageName: String?,
        extraBlockedPackages: Set<String> = emptySet()
    ): PhoneGuardDecision {
        val normalizedAction = action.trim().lowercase()
        if (normalizedAction !in SENSITIVE_ACTIONS) {
            return PhoneGuardDecision(allowed = true)
        }
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (isSensitivePackage(pkg, extraBlockedPackages)) {
            return PhoneGuardDecision(
                allowed = false,
                reason = "Güvenlik engeli: '$normalizedAction' işlemi hassas uygulama ($pkg) üzerinde engellendi."
            )
        }
        return PhoneGuardDecision(allowed = true)
    }
}
