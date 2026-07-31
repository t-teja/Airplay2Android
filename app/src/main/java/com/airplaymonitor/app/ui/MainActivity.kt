package com.airplaymonitor.app.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.airplaymonitor.app.databinding.ActivityMainBinding
import com.airplaymonitor.app.service.AirPlayReceiverService
import com.airplaymonitor.app.service.NetworkDiscoveryService
import com.airplaymonitor.app.viewmodel.MainViewModel
import timber.log.Timber

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            maybeStartService()
        } else {
            Toast.makeText(this, "Permissions needed for AirPlay discovery", Toast.LENGTH_LONG).show()
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AirPlayReceiverService.ACTION_STATUS) return
            val running = intent.getBooleanExtra(AirPlayReceiverService.EXTRA_RUNNING, false)
            val message = intent.getStringExtra(AirPlayReceiverService.EXTRA_MESSAGE) ?: ""
            viewModel.setServiceRunning(running)
            val ip = getDeviceIpAddress()
            viewModel.updateConnectionInfo(
                buildString {
                    appendLine(message)
                    appendLine("Device IP: $ip")
                    appendLine("AirPlay port: 7000")
                    appendLine()
                    appendLine("On your Mac: Control Center → Screen Mirroring")
                    appendLine("→ select “AirPlay Monitor”")
                    appendLine("Choose Mirror or Use As Separate Display")
                }
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        setupUI()
        observeViewModel()
        requestNeededPermissions()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AirPlayReceiverService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(statusReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(statusReceiver)
        } catch (_: Exception) {
        }
    }

    private fun setupUI() {
        binding.btnStartService.setOnClickListener { startAirPlayService() }
        binding.btnStopService.setOnClickListener { stopAirPlayService() }
        binding.btnSettings.setOnClickListener {
            // Open display activity to preview surface
            startActivity(Intent(this, DisplayActivity::class.java))
        }
        binding.btnSettings.text = "Open Display"
    }

    private fun observeViewModel() {
        viewModel.serviceStatus.observe(this) { isRunning ->
            binding.btnStartService.isEnabled = !isRunning
            binding.btnStopService.isEnabled = isRunning
            binding.tvStatus.text =
                if (isRunning) "AirPlay Service Running" else "AirPlay Service Stopped"
        }
        viewModel.connectionInfo.observe(this) { info ->
            binding.tvConnectionInfo.text = info
        }
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.POST_NOTIFICATIONS
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.NEARBY_WIFI_DEVICES
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            maybeStartService()
        }

        if (!Settings.canDrawOverlays(this)) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                Timber.w(e, "Overlay permission request failed")
            }
        }
    }

    private fun maybeStartService() {
        viewModel.initializeServices(this)
        startAirPlayService()
    }

    private fun startAirPlayService() {
        val intent = Intent(this, AirPlayReceiverService::class.java)
        ContextCompat.startForegroundService(this, intent)
        viewModel.setServiceRunning(true)
        val ip = getDeviceIpAddress()
        viewModel.updateConnectionInfo(
            "Starting…\nDevice IP: $ip\nAirPlay port: 7000\nWaiting for Mac…"
        )
    }

    private fun stopAirPlayService() {
        stopService(Intent(this, AirPlayReceiverService::class.java))
        stopService(Intent(this, NetworkDiscoveryService::class.java))
        viewModel.setServiceRunning(false)
        viewModel.updateConnectionInfo("AirPlay service stopped")
    }

    private fun getDeviceIpAddress(): String {
        return try {
            val wm = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wm.connectionInfo.ipAddress
            if (ip == 0) "Unknown" else String.format(
                "%d.%d.%d.%d",
                ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff
            )
        } catch (e: Exception) {
            "Unknown"
        }
    }
}
