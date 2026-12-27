package io.local.fcmguardian

internal data class RestorePolicy(val watch:Boolean,val protect:Boolean){
    val active get()=watch || protect
    fun missing(monitoring:Boolean,maintaining:Boolean)=
        RestorePolicy(watch && !monitoring,protect && !maintaining)
    fun canBind(authorized:Boolean,alreadyBinding:Boolean)=active && authorized && !alreadyBinding
}
