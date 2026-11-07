package com.oryvii.unscroll.util

object NavigationConstants {
    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_SELECTION = "selection"
    const val ROUTE_CONFIG = "config"
    const val ROUTE_REWARD = "reward"
    const val ROUTE_LEARNING = "learning"
    const val ARG_PACKAGE_NAME = "packageName"
    
    fun getConfigRoute(packageName: String) = "$ROUTE_CONFIG/$packageName"
    const val CONFIG_DESTINATION = "$ROUTE_CONFIG/{$ARG_PACKAGE_NAME}"
}
