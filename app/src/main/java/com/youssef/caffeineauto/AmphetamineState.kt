package com.youssef.caffeineauto

/**
 * Shared in-process state. The accessibility service is the only writer; the activity reads it.
 */
object AmphetamineState {
    const val ACTION_STATE = "com.youssef.amphetamine.STATE_CHANGED"
    const val ACTION_REFRESH = "com.youssef.amphetamine.REFRESH"

    @Volatile
    var serviceConnected: Boolean = false

    @Volatile
    var active: Boolean = false

    @Volatile
    var activePackage: String? = null

    @Volatile
    var reason: String = ""
}
