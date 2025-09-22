package com.example.geoposicion2
// Archivo: LocationService.kt

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import android.provider.Settings

// El Servicio debe implementar SensorEventListener para recibir datos de los sensores de movimiento
class LocationService : Service(), SensorEventListener {

    companion object {
        // Estas son las "claves" para el paquete de datos que se envía a MainActivity
        const val ACTION_TELEMETRY_UPDATE = "com.example.geoposicion2.TELEMETRY_UPDATE"
        const val EXTRA_LATITUDE = "extra_latitude"
        const val EXTRA_LONGITUDE = "extra_longitude"
        const val EXTRA_ACCURACY = "extra_accuracy"
        const val EXTRA_SPEED = "extra_speed"
        const val EXTRA_ACC_X = "extra_acc_x"
        const val EXTRA_ACC_Y = "extra_acc_y"
        const val EXTRA_ACC_Z = "extra_acc_z"
        const val EXTRA_STEPS = "extra_steps"
    }

    // Usaremos el FusedLocationProvider para MÁXIMA PRECISIÓN
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager

    private var accelerometer: Sensor? = null
    private var stepCounterSensor: Sensor? = null

    // Variables para un conteo de pasos robusto (solo de la sesión actual)
    private var initialStepCount: Int? = null
    private var sessionSteps: Int = 0

    // Variables para almacenar los últimos valores del acelerómetro
    private var lastAccX: Float = 0f
    private var lastAccY: Float = 0f
    private var lastAccZ: Float = 0f
    
    // Coroutine scope para operaciones de red
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    // Device ID único para identificar este dispositivo
    private val deviceId by lazy {
        Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
    }

    // Callback que se ejecuta CADA VEZ que el Fused Provider tiene una nueva ubicación
    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(locationResult: LocationResult) {
            locationResult.lastLocation?.let { location ->
                Log.d("LocationService", "SUCCESS: Nueva ubicación precisa recibida. Precisión: ${location.accuracy}m")
                // El GPS es el "disparador" que junta todos los datos y los envía
                processSensorData(location)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d("LocationService", "=== SERVICIO CREADO ===")
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        Log.d("LocationService", "Sensores inicializados - Acelerómetro: ${accelerometer != null}, Pasos: ${stepCounterSensor != null}")
    }

    override fun onSensorChanged(event: SensorEvent?) {
        when (event?.sensor?.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lastAccX = event.values[0]
                lastAccY = event.values[1]
                lastAccZ = event.values[2]
                // Solo log cada 50 lecturas para no saturar LogCat
                if (System.currentTimeMillis() % 5000 < 100) {
                    Log.d("LocationService", "📱 Acelerómetro activo - X: ${"%.2f".format(lastAccX)}, Y: ${"%.2f".format(lastAccY)}, Z: ${"%.2f".format(lastAccZ)}")
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                val totalStepsSinceReboot = event.values[0].toInt()
                if (initialStepCount == null) {
                    initialStepCount = totalStepsSinceReboot
                    Log.i("LocationService", "👟 Contador de pasos inicializado: $totalStepsSinceReboot pasos desde reinicio")
                }
                val previousSteps = sessionSteps
                sessionSteps = totalStepsSinceReboot - (initialStepCount ?: 0)

                // Solo log cuando hay cambio en los pasos
                if (sessionSteps != previousSteps) {
                    Log.i("LocationService", "👟 Nuevo paso detectado - Pasos de sesión: $sessionSteps")
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // Une todos los datos recolectados y los transmite a la MainActivity
    private fun processSensorData(location: android.location.Location) {
        try {
            // Crear timestamp para el registro
            val timestamp = System.currentTimeMillis()
            val speedKmh = location.speed * 3.6f

            Log.i("LocationService", "🌍 === DATOS CAPTURADOS ===")
            Log.i("LocationService", "📍 GPS: ${location.latitude}, ${location.longitude} (±${location.accuracy}m)")
            Log.i("LocationService", "🚀 Velocidad: ${"%.1f".format(speedKmh)} km/h")
            Log.i("LocationService", "👟 Pasos: $sessionSteps")
            Log.i("LocationService", "📱 Acelerómetro: X=${"%.2f".format(lastAccX)}, Y=${"%.2f".format(lastAccY)}, Z=${"%.2f".format(lastAccZ)}")
            Log.i("LocationService", "⏰ Timestamp: $timestamp")

            // Preparar datos para envío (futuro servidor)
            val telemetryData = mapOf(
                "timestamp" to timestamp,
                "latitude" to location.latitude,
                "longitude" to location.longitude,
                "accuracy" to location.accuracy,
                "speed_kmh" to speedKmh,
                "steps" to sessionSteps,
                "accelerometer_x" to lastAccX,
                "accelerometer_y" to lastAccY,
                "accelerometer_z" to lastAccZ
            )

            Log.i("LocationService", "📦 Datos preparados para servidor: $telemetryData")
            
            // Enviar datos al servidor
            sendToServer(location, timestamp)

            val intent = Intent(ACTION_TELEMETRY_UPDATE).apply {
                putExtra(EXTRA_LATITUDE, location.latitude)
                putExtra(EXTRA_LONGITUDE, location.longitude)
                putExtra(EXTRA_ACCURACY, location.accuracy)
                putExtra(EXTRA_SPEED, location.speed)
                putExtra(EXTRA_ACC_X, lastAccX)
                putExtra(EXTRA_ACC_Y, lastAccY)
                putExtra(EXTRA_ACC_Z, lastAccZ)
                putExtra(EXTRA_STEPS, sessionSteps)
            }
            // Limitar el broadcast a nuestro paquete para seguridad
            intent.setPackage(packageName)
            sendBroadcast(intent)
            Log.d("LocationService", "✅ Broadcast enviado a MainActivity")
        } catch (e: Exception) {
            Log.e("LocationService", "❌ Error al procesar datos: ${e.message}", e)
        }
    }

    @Suppress("MissingPermission")
    private fun startSensors() {
        Log.d("LocationService", "Iniciando FusedLocationProvider y sensores de movimiento...")
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMaxUpdateDelayMillis(5000L)
            .build()
        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
            .addOnSuccessListener {
                Log.d("LocationService", "FusedLocationProvider iniciado exitosamente")
            }
            .addOnFailureListener { e ->
                Log.e("LocationService", "FATAL: FusedLocationProvider falló al iniciar.", e)
            }

        // Registrar acelerómetro
        accelerometer?.also { s ->
            if (sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)) {
                Log.i("LocationService", "✅ Acelerómetro registrado: ${s.name}")
            } else {
                Log.w("LocationService", "❌ No se pudo registrar el acelerómetro")
            }
        } ?: Log.w("LocationService", "⚠️ Acelerómetro no disponible")

        // Registrar contador de pasos
        stepCounterSensor?.also { s ->
            if (sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)) {
                Log.i("LocationService", "✅ Contador de pasos registrado: ${s.name}")
            } else {
                Log.w("LocationService", "❌ No se pudo registrar el contador de pasos")
            }
        } ?: Log.w("LocationService", "⚠️ Contador de pasos no disponible")

        // Resumen de sensores críticos
        val criticalSensors = listOf(
            "GPS" to true, // Siempre disponible si tenemos permisos
            "Acelerómetro" to (accelerometer != null),
            "Contador de pasos" to (stepCounterSensor != null)
        )

        Log.i("LocationService", "📊 Estado de sensores críticos:")
        criticalSensors.forEach { (name, available) ->
            val status = if (available) "✅ Disponible" else "❌ No disponible"
            Log.i("LocationService", "   $name: $status")
        }
    }

    private fun stopSensors() {
        Log.d("LocationService", "Deteniendo todos los sensores.")
        initialStepCount = null
        sessionSteps = 0
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
            sensorManager.unregisterListener(this)
        } catch (e: Exception) { Log.e("LocationService", "Error al detener sensores: ${e.message}") }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("LocationService", "=== SERVICIO INICIADO ===")
        startForegroundWithNotification()
        startSensors()
        Log.d("LocationService", "Servicio configurado como START_STICKY para reinicio automático")
        return START_STICKY
    }

    override fun onDestroy() {
        Log.w("LocationService", "=== SERVICIO DESTRUIDO ===")
        super.onDestroy()
        stopSensors()
        Log.w("LocationService", "Servicio completamente detenido")
    }

    private fun startForegroundWithNotification() {
        val channelId = "telemetry_notification_channel"
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Servicio de Telemetría",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notificación para el servicio de geolocalización"
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("🌍 Geoposición Activa")
            .setContentText("Monitoreando ubicación y sensores...")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true) // Hace que la notificación no se pueda deslizar para cerrar
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        Log.d("LocationService", "Iniciando servicio en primer plano con notificación")
        startForeground(1, notification)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // Función para envío al servidor
    private fun sendToServer(location: android.location.Location, timestamp: Long) {
        serviceScope.launch {
            try {
                val locationData = LocationData(
                    deviceId = deviceId,
                    timestamp = timestamp,
                    lat = location.latitude,
                    lng = location.longitude,
                    accuracy = location.accuracy,
                    speed = location.speed,
                    accX = lastAccX,
                    accY = lastAccY,
                    accZ = lastAccZ,
                    steps = sessionSteps
                )
                
                val success = NetworkManager.sendLocationData(locationData)
                if (success) {
                    Log.i("LocationService", "🌐 ✅ Datos enviados al servidor exitosamente")
                } else {
                    Log.w("LocationService", "🌐 ⚠️ No se pudieron enviar datos al servidor")
                }
            } catch (e: Exception) {
                Log.e("LocationService", "🌐 ❌ Error al enviar datos: ${e.message}", e)
            }
        }
    }
}