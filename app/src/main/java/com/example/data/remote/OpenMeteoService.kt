package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class OpenMeteoResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val timezone: String = "",
    val current: OpenMeteoCurrent? = null,
    val daily: OpenMeteoDaily? = null
)

@JsonClass(generateAdapter = true)
data class OpenMeteoCurrent(
    val time: String = "",
    @Json(name = "temperature_2m") val temperatureC: Double = 0.0,
    @Json(name = "relative_humidity_2m") val humidityPct: Int = 0,
    @Json(name = "wind_speed_10m") val windSpeedKmh: Double = 0.0,
    @Json(name = "weather_code") val weatherCode: Int = 0,
    val precipitation: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class OpenMeteoDaily(
    val time: List<String> = emptyList(),
    @Json(name = "weather_code") val weatherCode: List<Int> = emptyList(),
    @Json(name = "temperature_2m_max") val tempMax: List<Double> = emptyList(),
    @Json(name = "temperature_2m_min") val tempMin: List<Double> = emptyList(),
    @Json(name = "precipitation_probability_max") val rainProbabilityMax: List<Int> = emptyList(),
    @Json(name = "precipitation_sum") val precipitationSumMm: List<Double> = emptyList()
)

interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code,precipitation",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum",
        @Query("timezone") timezone: String = "Asia/Kolkata",
        @Query("forecast_days") forecastDays: Int = 7
    ): OpenMeteoResponse
}

data class DailyForecastPoint(
    val date: String,
    val condition: String,
    val minTempC: Double,
    val maxTempC: Double,
    val rainProbabilityPct: Int,
    val precipitationMm: Double
)

data class LiveWeatherReport(
    val locationLabel: String,
    val temperatureC: Double,
    val humidityPct: Int,
    val windSpeedKmh: Double,
    val rainfallProbabilityPct: Int,
    val conditionLabel: String,
    val alerts: List<String>,
    val sevenDayForecast: List<DailyForecastPoint>,
    val observedAt: String
)

class WeatherRepository {
    private val api: OpenMeteoApi by lazy {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val client = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OpenMeteoApi::class.java)
    }

    suspend fun fetchLiveWeather(
        locationLabel: String,
        latitude: Double,
        longitude: Double
    ): Result<LiveWeatherReport> {
        return try {
            val response = api.getForecast(latitude = latitude, longitude = longitude)
            val current = response.current
                ?: return Result.failure(IllegalStateException("Weather service returned no current observation."))
            val daily = response.daily

            val forecast = buildList {
                if (daily != null) {
                    val count = daily.time.size
                    for (i in 0 until count) {
                        add(
                            DailyForecastPoint(
                                date = daily.time.getOrElse(i) { "" },
                                condition = describeWmoCode(daily.weatherCode.getOrElse(i) { 0 }),
                                minTempC = daily.tempMin.getOrElse(i) { 0.0 },
                                maxTempC = daily.tempMax.getOrElse(i) { 0.0 },
                                rainProbabilityPct = daily.rainProbabilityMax.getOrElse(i) { 0 },
                                precipitationMm = daily.precipitationSumMm.getOrElse(i) { 0.0 }
                            )
                        )
                    }
                }
            }

            val todayRainProb = forecast.firstOrNull()?.rainProbabilityPct ?: 0
            val alerts = deriveWeatherAlerts(current, forecast)

            Result.success(
                LiveWeatherReport(
                    locationLabel = locationLabel,
                    temperatureC = current.temperatureC,
                    humidityPct = current.humidityPct,
                    windSpeedKmh = current.windSpeedKmh,
                    rainfallProbabilityPct = todayRainProb,
                    conditionLabel = describeWmoCode(current.weatherCode),
                    alerts = alerts,
                    sevenDayForecast = forecast,
                    observedAt = current.time
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun deriveWeatherAlerts(
        current: OpenMeteoCurrent,
        forecast: List<DailyForecastPoint>
    ): List<String> {
        val alerts = mutableListOf<String>()
        if (current.temperatureC >= 39.0 || forecast.any { it.maxTempC >= 40.0 }) {
            alerts.add("Heat Advisory: Peak temperature approaching 40°C. Schedule irrigation early morning or late evening.")
        }
        if (current.weatherCode in 95..99) {
            alerts.add("Thunderstorm Alert: Active convective storm detected. Suspend spraying and open-field work.")
        }
        if (forecast.take(3).any { it.precipitationMm >= 25.0 || it.rainProbabilityPct >= 80 }) {
            alerts.add("Heavy Rain Advisory: High rainfall forecast within 72 hours. Clear farm drainage bunds and protect harvested produce.")
        }
        if (current.windSpeedKmh >= 35.0) {
            alerts.add("High Wind Advisory: Wind speeds at ${current.windSpeedKmh.toInt()} km/h. Avoid foliar spraying.")
        }
        return alerts
    }

    private fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear Sky"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog / Mist"
        51, 53, 55 -> "Light Drizzle"
        61, 63 -> "Moderate Rain"
        65 -> "Heavy Rain"
        80, 81, 82 -> "Rain Showers"
        95 -> "Thunderstorm"
        96, 99 -> "Severe Thunderstorm"
        else -> "Variable Conditions (WMO $code)"
    }
}
