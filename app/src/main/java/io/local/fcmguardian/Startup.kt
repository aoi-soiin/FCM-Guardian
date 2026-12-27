package io.local.fcmguardian

enum class Startup {
    CONNECTING, READY, PERMISSION, UNAVAILABLE;
    val needsPermission get() = this == PERMISSION
    fun showDashboard(hasData:Boolean) = hasData && (this == READY || this == CONNECTING)
}

object HomePreview {
    // Never persist an authorization decision. Only a short-lived UI preview survives recreation.
    private var value:String?=null
    private var savedAt=0L
    fun save(json:String,now:Long) { value=json; savedAt=now }
    fun read(now:Long):String? = value?.takeIf { now-savedAt in 0L..25000L }
    fun clear(){value=null}
}
