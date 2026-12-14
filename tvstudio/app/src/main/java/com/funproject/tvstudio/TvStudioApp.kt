package com.funproject.tvstudio

import android.app.Application
import android.content.Context
import com.funproject.tvstudio.capability.CapabilityRepository
import com.funproject.tvstudio.control.Hub
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceStore
import com.funproject.tvstudio.discovery.Discovery

class TvStudioApp : Application() {
    lateinit var store: SecureStore; private set
    lateinit var devices: DeviceStore; private set
    lateinit var caps: CapabilityRepository; private set
    lateinit var hub: Hub; private set
    lateinit var discovery: Discovery; private set

    override fun onCreate() {
        super.onCreate()
        store = SecureStore(this)
        devices = DeviceStore(this)
        caps = CapabilityRepository(this)
        hub = Hub(this, store, devices, caps)
        discovery = Discovery(this)
    }

    companion object {
        fun of(ctx: Context) = ctx.applicationContext as TvStudioApp
    }
}
