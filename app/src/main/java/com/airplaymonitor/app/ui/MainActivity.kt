package com.airplaymonitor.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.airplaymonitor.app.R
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
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            initializeServices()
        } else {
            Timber.w("Some permissions were denied")
        }
    }
    
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (Settings.canDrawOverlays(this)) {
            Timber.d("Overlay permission granted")
        } else {
            Timber.w("Overlay permission denied")
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        
        setupUI()
        checkPermissions()
        observeViewModel()
    }
    
    private fun setupUI() {
        binding.apply {
            btnStartService.setOnClickListener {
                startAirPlayService()
            }
            
            btnStopService.setOnClickListener {
                stopAirPlayService()
            }
            
            btnSettings.setOnClickListener {
                // TODO: Open settings activity
            }
        }
    }
    
    private fun observeViewModel() {
        viewModel.serviceStatus.observe(this) { isRunning ->
            binding.apply {
                btnStartService.isEnabled = !isRunning
                btnStopService.isEnabled = isRunning
                tvStatus.text = if (isRunning) "AirPlay Service Running" else "AirPlay Service Stopped"
            }
        }
        
        viewModel.connectionInfo.observe(this) { info ->
            binding.tvConnectionInfo.text = info
        }
    }
    
    private fun checkPermissions() {
        val requiredPermissions = mutableListOf<String>().apply {
            add(Manifest.permission.INTERNET)
            add(Manifest.permission.ACCESS_NETWORK_STATE)
            add(Manifest.permission.ACCESS_WIFI_STATE)
            add(Manifest.permission.CHANGE_WIFI_MULTICAST_STATE)
            add(Manifest.permission.WAKE_LOCK)
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        
        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        
        if (missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        } else {
            checkOverlayPermission()
        }
    }
    
    private fun checkOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
        } else {
            initializeServices()
        }
    }
    
    private fun initializeServices() {
        viewModel.initializeServices(this)
    }
    
    private fun startAirPlayService() {
        val intent = Intent(this, AirPlayReceiverService::class.java)
        startForegroundService(intent)
        
        val discoveryIntent = Intent(this, NetworkDiscoveryService::class.java)
        startService(discoveryIntent)
        
        viewModel.setServiceRunning(true)
    }
    
    private fun stopAirPlayService() {
        val intent = Intent(this, AirPlayReceiverService::class.java)
        stopService(intent)
        
        val discoveryIntent = Intent(this, NetworkDiscoveryService::class.java)
        stopService(discoveryIntent)
        
        viewModel.setServiceRunning(false)
    }
}
