package com.airplaymonitor.app.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.airplaymonitor.app.databinding.ActivityMainBinding
import com.airplaymonitor.app.service.AirPlayAdvertiser
import com.airplaymonitor.app.service.AirPlayReceiverService
import com.airplaymonitor.app.viewmodel.MainViewModel
import timber.log.Timber

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            startAirPlayService()
        } else {
            Toast.makeText(this, "Notifications permission helps keep the receiver alive", Toast.LENGTH_LONG).show()
            startAirPlayService()
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AirPlayReceiverService.ACTION_STATUS) return
            val running = intent.getBooleanExtra(AirPlayReceiverService.EXTRA_RUNNING, false)
            val message = intent.getStringExtra(AirPlayReceiverService.EXTRA_MESSAGE) ?: ""
            val discovery = intent.getStringExtra(AirPlayReceiverService.EXTRA_DISCOVERY) ?: ""
            val ip = intent.getStringExtra(AirPlayReceiverService.EXTRA_IP)
                ?: getDeviceIpAddress()
            viewModel.setServiceRunning(running)
            viewModel.updateConnectionInfo(formatStatus(message, ip, discovery, running))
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
            @Suppress("UnspecifiedRegisterReceiverFlag")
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
            startAirPlayService()
        }
    }

    private fun startAirPlayService() {
        val intent = Intent(this, AirPlayReceiverService::class.java)
        ContextCompat.startForegroundService(this, intent)
        viewModel.setServiceRunning(true)
        val ip = getDeviceIpAddress()
        viewModel.updateConnectionInfo(
            formatStatus(
                message = "Starting server + mDNS…",
                ip = ip,
                discovery = "pending",
                running = true
            )
        )
        Timber.i("Requested AirPlayReceiverService start, local IP=$ip")
    }

    private fun stopAirPlayService() {
        stopService(Intent(this, AirPlayReceiverService::class.java))
        viewModel.setServiceRunning(false)
        viewModel.updateConnectionInfo("AirPlay service stopped")
    }

    private fun formatStatus(
        message: String,
        ip: String,
        discovery: String,
        running: Boolean
    ): String = buildString {
        appendLine(message)
        appendLine()
        appendLine("Device IP: $ip")
        appendLine("AirPlay port: ${AirPlayAdvertiser.PORT}")
        appendLine("Name: ${AirPlayAdvertiser.SERVICE_NAME}")
        if (discovery.isNotBlank()) {
            appendLine("Discovery: $discovery")
        }
        appendLine()
        if (running) {
            appendLine("On your Mac (same Wi‑Fi):")
            appendLine("Control Center → Screen Mirroring")
            appendLine("→ “${AirPlayAdvertiser.SERVICE_NAME}”")
            appendLine()
            appendLine("If missing: disable VPN, avoid guest Wi‑Fi,")
            appendLine("and ensure AP/client isolation is off.")
        }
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
