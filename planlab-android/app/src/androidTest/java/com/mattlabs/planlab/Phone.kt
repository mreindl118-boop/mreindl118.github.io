package com.mattlabs.planlab

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/** Gives the app a permission on the virtual phone, as if it had been allowed on screen. */
fun allow(permission: String) {
    val inst = InstrumentationRegistry.getInstrumentation()
    val out = inst.uiAutomation.executeShellCommand("pm grant ${inst.targetContext.packageName} $permission")
    ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
}
