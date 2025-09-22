package com.example.geoposicion2
// Archivo: MainActivity.kt

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
 

class MainActivity : AppCompatActivity() {

    // --- Referencias a TODAS las vistas del diseño XML ---
    private lateinit var txtStatus: TextView
    private lateinit var txtCoordinates: TextView
    private lateinit var txtSpeed: TextView
    private lateinit var txtSteps: TextView
    private lateinit var txtAccelXY: TextView
    private lateinit var txtAccelZ: TextView
    private lateinit var btnToggleService: Button
    private lateinit var btnVerEnMaps: Button

    private var isServiceRunning = false
    private var lastKnownLatitude: Double? = null
    private var lastKnownLongitude: Double? = null

    // Gestor para solicitar múltiples permisos a la vez
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val isLocationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val isActivityGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissions[Manifest.permission.ACTIVITY_RECOGNITION] ?: false
        } else { true }
        if (isLocationGranted && isActivityGranted) {
            toggleService()
        } else {
            Toast.makeText(this, "Se requieren permisos para funcionar", Toast.LENGTH_LONG).show()
        }
    }

    // Receptor que "escucha" los paquetes de datos que envía LocationService
    private val telemetryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            try {
                if (intent?.action == LocationService.ACTION_TELEMETRY_UPDATE) {
                    Log.d("MainActivity", "Datos recibidos del LocationService")
                    
                    val lat = intent.getDoubleExtra(LocationService.EXTRA_LATITUDE, 0.0)
                    val lng = intent.getDoubleExtra(LocationService.EXTRA_LONGITUDE, 0.0)
                    val accuracy = intent.getFloatExtra(LocationService.EXTRA_ACCURACY, 0f)
                    val speedMps = intent.getFloatExtra(LocationService.EXTRA_SPEED, 0f)
                    val accX = intent.getFloatExtra(LocationService.EXTRA_ACC_X, 0f)
                    val accY = intent.getFloatExtra(LocationService.EXTRA_ACC_Y, 0f)
                    val accZ = intent.getFloatExtra(LocationService.EXTRA_ACC_Z, 0f)
                    val steps = intent.getIntExtra(LocationService.EXTRA_STEPS, 0)

                    Log.d("MainActivity", "📱 Datos recibidos del servicio - GPS: ${lat != 0.0 && lng != 0.0}, Pasos: $steps")

                    // Actualizar siempre los datos (incluso si lat/lng son 0)
                    lastKnownLatitude = lat
                    lastKnownLongitude = lng
                    
                    // Habilitar botón Maps solo si hay coordenadas válidas
                    btnVerEnMaps.isEnabled = (lat != 0.0 && lng != 0.0)

                    // Actualizar UI en el hilo principal
                    runOnUiThread {
                        // Formatear coordenadas
                        val coordText = if (lat != 0.0 && lng != 0.0) {
                            "${"%.5f".format(lat)}, ${"%.5f".format(lng)} (±${"%.1f".format(accuracy)}m)"
                        } else {
                            "Buscando GPS..."
                        }
                        
                        txtCoordinates.text = coordText
                        txtSpeed.text = "${"%.1f".format(speedMps * 3.6f)} km/h"
                        txtSteps.text = "$steps pasos"
                        txtAccelXY.text = "${"%.2f".format(accX)}, ${"%.2f".format(accY)}"
                        txtAccelZ.text = "${"%.2f".format(accZ)}"
                        
                        Log.d("MainActivity", "✅ UI actualizada correctamente")
                        
                        // Actualizar estado del servicio con indicador de red
                        if (isServiceRunning) {
                            txtStatus.text = "Servicio activo: Enviando datos al servidor..."
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Error al procesar datos recibidos: ${e.message}", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("MainActivity", "=== MAINACTIVITY CREADA ===")
        setContentView(R.layout.activity_main)

        // Enlazamos las variables de Kotlin con las vistas del archivo XML
        txtStatus = findViewById(R.id.txtStatus)
        txtCoordinates = findViewById(R.id.txtCoordinates)
        txtSpeed = findViewById(R.id.txtSpeed)
        txtSteps = findViewById(R.id.txtSteps)
        txtAccelXY = findViewById(R.id.txtAccelXY)
        txtAccelZ = findViewById(R.id.txtAccelZ)
        btnToggleService = findViewById(R.id.btnGetLocation)
        btnVerEnMaps = findViewById(R.id.btnVerEnMaps)

        // Ponemos tu nombre en la UI
        findViewById<TextView>(R.id.txtStudentName).text = "Fran Jhoel Yapo Huaraya"

        // Asignamos las acciones a los clics de los botones
        btnToggleService.setOnClickListener { checkPermissionAndToggleService() }
        btnVerEnMaps.setOnClickListener {
            if (lastKnownLatitude != null && lastKnownLongitude != null) {
                openLocationInMaps(lastKnownLatitude!!, lastKnownLongitude!!)
            } else {
                Toast.makeText(this, "No hay ubicación disponible", Toast.LENGTH_SHORT).show()
            }
        }
        updateUiState()
        
        // Solicitar exclusión de optimización de batería
        requestBatteryOptimizationExemption()
    }

    private fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                Log.w("MainActivity", "App no está exenta de optimización de batería")
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                    Toast.makeText(this, "Por favor, permite que la app funcione en segundo plano", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error al solicitar exclusión de batería: ${e.message}", e)
                }
            } else {
                Log.d("MainActivity", "App ya está exenta de optimización de batería")
            }
        }
    }

    private fun checkPermissionAndToggleService() {
        val permissionsToRequest = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissionsToRequest.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val permissionsNotGranted = permissionsToRequest.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (permissionsNotGranted.isEmpty()) {
            toggleService()
        } else {
            permissionLauncher.launch(permissionsNotGranted.toTypedArray())
        }
    }

    override fun onResume() {
        super.onResume()
        try {
            val filter = IntentFilter(LocationService.ACTION_TELEMETRY_UPDATE)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(telemetryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(telemetryReceiver, filter)
            }
            Log.d("MainActivity", "TelemetryReceiver registrado exitosamente (system broadcast)")
        } catch (e: Exception) {
            Log.e("MainActivity", "Error al registrar TelemetryReceiver: ${e.message}", e)
        }
    }
    
    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(telemetryReceiver)
            Log.d("MainActivity", "TelemetryReceiver desregistrado exitosamente (system broadcast)")
        } catch (e: Exception) {
            Log.e("MainActivity", "Error al desregistrar TelemetryReceiver: ${e.message}", e)
        }
    }

    private fun openLocationInMaps(lat: Double, lng: Double) {
        try {
            val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(Ubicación Actual)")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            intent.setPackage("com.google.android.apps.maps")
            
            // Verificar si Google Maps está instalado
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
            } else {
                // Si Google Maps no está instalado, usar el navegador web
                val webUri = Uri.parse("https://www.google.com/maps?q=$lat,$lng")
                val webIntent = Intent(Intent.ACTION_VIEW, webUri)
                startActivity(webIntent)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Error al abrir Maps: ${e.message}", Toast.LENGTH_LONG).show()
            Log.e("MainActivity", "Error opening maps", e)
        }
    }

    private fun toggleService() {
        isServiceRunning = !isServiceRunning
        if (isServiceRunning) startLocationService() else stopLocationService()
        updateUiState()
    }

    private fun updateUiState() {
        runOnUiThread {
            if (isServiceRunning) {
                btnToggleService.text = "Detener Monitoreo"
                txtStatus.text = "Servicio activo: Obteniendo datos..."
                Log.d("MainActivity", "Estado actualizado: Servicio activo")
            } else {
                btnToggleService.text = "Iniciar Monitoreo"
                txtStatus.text = "Servicio detenido"
                btnVerEnMaps.isEnabled = false
                lastKnownLatitude = null
                lastKnownLongitude = null
                // Resetear todos los campos
                txtCoordinates.text = "---"
                txtSpeed.text = "---"
                txtSteps.text = "---"
                txtAccelXY.text = "---"
                txtAccelZ.text = "---"
                Log.d("MainActivity", "Estado actualizado: Servicio detenido")
            }
        }
    }

    private fun startLocationService() {
        Log.d("MainActivity", "Iniciando LocationService...")
        val intent = Intent(this, LocationService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val result = startForegroundService(intent)
                Log.d("MainActivity", "startForegroundService result: $result")
            } else {
                val result = startService(intent)
                Log.d("MainActivity", "startService result: $result")
            }
            Toast.makeText(this, "Servicio iniciado.", Toast.LENGTH_SHORT).show()
            Log.d("MainActivity", "Servicio iniciado exitosamente")
        } catch (e: Exception) {
            Log.e("MainActivity", "Error al iniciar servicio: ${e.message}", e)
            Toast.makeText(this, "Error al iniciar servicio: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopLocationService() {
        Log.d("MainActivity", "Deteniendo LocationService...")
        try {
            val result = stopService(Intent(this, LocationService::class.java))
            Log.d("MainActivity", "stopService result: $result")
            Toast.makeText(this, "Servicio detenido.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e("MainActivity", "Error al detener servicio: ${e.message}", e)
        }
    }
}