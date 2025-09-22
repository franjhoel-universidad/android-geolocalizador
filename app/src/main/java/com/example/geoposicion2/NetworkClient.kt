// Archivo: NetworkClient.kt
package com.example.geoposicion2

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

/**
 * Define la estructura exacta de los datos que enviaremos al servidor.
 * Es crucial que coincida con lo que el servidor espera recibir.
 */
data class LocationData(
    val deviceId: String,
    val timestamp: Long,
    val lat: Double,
    val lng: Double,
    val accuracy: Float,
    val speed: Float,
    val accX: Float,
    val accY: Float,
    val accZ: Float,
    val steps: Int
)

/**
 * Define los "endpoints" (las rutas de la API) a los que podemos llamar.
 */
interface ApiService {
    // Declara una función para hacer una petición POST a la ruta "/api/location"
    // y enviar un objeto LocationData en el cuerpo de la petición.
    @POST("api/location")
    suspend fun sendLocation(@Body locationData: LocationData): Response<Unit>
}

/**
 * Objeto Singleton que crea y configura una instancia de Retrofit.
 * Esto asegura que solo tengamos una conexión de red para toda la app.
 */
object RetrofitClient {
    // --- ¡IMPORTANTE! REEMPLAZA ESTA LÍNEA CON TU IP PÚBLICA DE AWS EC2 ---
    private const val BASE_URL = "http://3.142.69.208/"

    // Cliente HTTP con logging y timeouts configurados
    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        })
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Creación "perezosa" (lazy) de la instancia de Retrofit.
    val instance: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}

/**
 * Clase para manejar el envío de datos al servidor de forma segura
 */
object NetworkManager {
    private const val TAG = "NetworkManager"
    
    suspend fun sendLocationData(locationData: LocationData): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "🚀 Enviando datos al servidor: $locationData")
                
                val response = RetrofitClient.instance.sendLocation(locationData)
                
                if (response.isSuccessful) {
                    Log.i(TAG, "✅ Datos enviados exitosamente al servidor")
                    true
                } else {
                    Log.e(TAG, "❌ Error del servidor: ${response.code()} - ${response.message()}")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error de red: ${e.message}", e)
                false
            }
        }
    }
}