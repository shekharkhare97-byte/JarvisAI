package com.jarvis.ai

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

class PhoneAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString()?.lowercase() ?: return
        val financialApp = isFinancialApp(packageName)
        if (financialApp && !financialAppActive) {
            financialAppActive = true
            getSharedPreferences("jarvis_settings", MODE_PRIVATE).edit()
                .putBoolean("wake_word_paused_for_finance", true).apply()
            // Pause microphone listening while a payment or banking app is in use.
            stopService(android.content.Intent(this, JarvisWakeWordService::class.java))
        } else if (!financialApp) {
            financialAppActive = false
        }
    }
    override fun onInterrupt() { if (active === this) active = null }
    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var active: PhoneAccessibilityService? = null
        @Volatile private var financialAppActive: Boolean = false

        private fun isFinancialApp(pkg: String): Boolean {
            val known = setOf(
                "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user",
                "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.axis.mobile",
                "com.csam.icici.bank.imobile", "com.bankofbaroda.mpassbook", "com.msf.kotak",
                "com.hdfc.mobilebanking", "com.fss.pnbpsp", "com.unionbank.ecommerce.mobile.android",
                "com.idbi.mpassbook", "com.indusind.mobilebanking", "com.rblbank.mobank",
                "com.yesbank.mobile", "com.dbs.in.digitalbank", "com.federalbank.mFedMobile",
                "com.canarabank.mobility", "com.bob.bobworld"
            )
            return pkg in known || listOf("bank", "upi", "wallet", "phonepe", "paytm").any { pkg.contains(it) }
        }

        fun execute(command: String): String? {
            if (financialAppActive) return "Banking / payment app सुरक्षिततेसाठी उघडे आहे. J.A.R.V.I.S ने येथे क्लिक किंवा टायपिंग करणार नाही."
            val service = active ?: return null
            val q = command.trim()
            val s = q.lowercase()
            return when {
                s == "back" || s.contains("go back") || s.contains("मागे जा") || s.contains("बॅक") -> {
                    service.performGlobalAction(GLOBAL_ACTION_BACK)
                    "मागील स्क्रीन उघडली."
                }
                s == "home" || s.contains("होम स्क्रीन") || s.contains("मुख्य स्क्रीन") -> {
                    service.performGlobalAction(GLOBAL_ACTION_HOME)
                    "होम स्क्रीन उघडली."
                }
                s.contains("scroll down") || s.contains("खाली स्क्रोल") || s.contains("खाली जा") ||
                    s.contains("next video") || s.contains("next short") || s.contains("पुढचा व्हिडिओ") ||
                    s.contains("पुढचा video") || s.contains("पुढचा शॉर्ट") || s.contains("पुढचा short") -> {
                    val node = service.rootInActiveWindow
                    val target = findScrollable(node, true)
                    val ok = target?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true
                    node?.recycle()
                    if (ok) "स्क्रीन खाली स्क्रोल केली." else "स्क्रोल करता आले नाही."
                }
                s.contains("scroll up") || s.contains("वर स्क्रोल") || s.contains("वर जा") ||
                    s.contains("previous video") || s.contains("previous short") || s.contains("मागचा व्हिडिओ") ||
                    s.contains("मागचा video") || s.contains("मागचा शॉर्ट") || s.contains("मागचा short") -> {
                    val node = service.rootInActiveWindow
                    val target = findScrollable(node, true)
                    val ok = target?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true
                    node?.recycle()
                    if (ok) "स्क्रीन वर स्क्रोल केली." else "स्क्रोल करता आले नाही."
                }
                s.startsWith("tap ") || s.startsWith("tap on ") || s.startsWith("click ") || s.startsWith("click on ") || s.startsWith("दाब ") || s.startsWith("दाबा ") || s.startsWith("क्लिक करा ") -> {
                    val targetText = q.substringAfter(' ').replace(Regex("(?i)^(on\\s+|करा\\s*)"), "").trim()
                    val root = service.rootInActiveWindow
                    val protectedAction = listOf(
                        "pay", "payment", "send", "submit", "confirm", "approve",
                        "purchase", "buy", "delete", "remove", "transfer", "upi",
                        "otp", "pin", "password", "पासवर्ड", "पिन", "ओटीपी",
                        "पैसे", "पेमेंट", "पाठवा", "खरेदी", "हटवा", "डिलीट", "कन्फर्म"
                    ).any { targetText.contains(it, true) }
                    if (protectedAction) {
                        root?.recycle()
                        "हा संवेदनशील पर्याय आहे. सुरक्षिततेसाठी कृपया स्वतः तपासून स्क्रीनवर दाबा."
                    } else {
                        val target = findClickableText(root, targetText)
                        val ok = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                        root?.recycle()
                        if (ok) "$targetText वर क्लिक केले." else "$targetText हा पर्याय सापडला नाही."
                    }
                }
                s.startsWith("type ") || s.startsWith("टाइप ") || s.startsWith("लिही ") -> {
                    val value = q.substringAfter(' ').trim()
                    val root = service.rootInActiveWindow
                    val field = findFocusedEditable(root) ?: findEditable(root)
                    if (field?.isPassword == true) {
                        root?.recycle()
                        "सुरक्षिततेसाठी Password किंवा PIN फील्डमध्ये J.A.R.V.I.S मजकूर टाइप करणार नाही. कृपया स्वतः टाइप करा."
                    } else {
                        val args = android.os.Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                        }
                        val ok = field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true
                        root?.recycle()
                        if (ok) "मजकूर टाइप केला." else "टेक्स्ट फील्ड निवडलेले नाही."
                    }
                }
                s.contains("read screen") || s.contains("स्क्रीन वाच") || s.contains("स्क्रीनवर काय") -> {
                    val root = service.rootInActiveWindow
                    val output = StringBuilder()
                    collectText(root, output)
                    root?.recycle()
                    output.toString().take(900).ifBlank { "स्क्रीनवरील मजकूर उपलब्ध नाही." }
                }
                else -> null
            }
        }

        private fun findScrollable(node: AccessibilityNodeInfo?, recurse: Boolean): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isScrollable) return node
            if (recurse) for (i in 0 until node.childCount) {
                val found = findScrollable(node.getChild(i), true)
                if (found != null) return found
            }
            return null
        }

        private fun findClickableText(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
            if (node == null) return null
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val matches = text.contains(target, true) || desc.contains(target, true)
            if (matches && node.isClickable) return node
            if (matches) {
                val clickableParent = node.parent
                if (clickableParent?.isClickable == true) return clickableParent
            }
            for (i in 0 until node.childCount) {
                val found = findClickableText(node.getChild(i), target)
                if (found != null) return found
            }
            return null
        }

        private fun findFocusedEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isFocused && node.isEditable) return node
            for (i in 0 until node.childCount) {
                val found = findFocusedEditable(node.getChild(i))
                if (found != null) return found
            }
            return null
        }

        private fun findEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val found = findEditable(node.getChild(i))
                if (found != null) return found
            }
            return null
        }

        private fun collectText(node: AccessibilityNodeInfo?, out: StringBuilder) {
            if (node == null || out.length > 900 || node.isPassword) return
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.append(it).append(' ') }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.append(it).append(' ') }
            for (i in 0 until node.childCount) collectText(node.getChild(i), out)
        }
    }
}
