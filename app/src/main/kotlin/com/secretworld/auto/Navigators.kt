package com.secretworld.auto

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.secretworld.auto.domain.Coordinates
import com.secretworld.auto.domain.Place
import java.util.Locale

/**
 * Los navegadores instalados a los que se puede entregar un destino, y el que
 * eligió el usuario en los ajustes.
 *
 * Sin elegir ninguno, lo de siempre: en Pleos su navegador, por NaviHelper; si
 * no, Google Maps o Waze. Elegido uno, la ruta va a ese, también en Pleos: su
 * navegador solo tiene mapas de Corea del Sur, y para probar o conducir fuera
 * sirve cualquier otro instalado (Organic Maps, OsmAnd…).
 */
class Navigators(private val context: Context) {

    /** Un navegador instalado: su paquete y cómo se llama. */
    data class App(val packageName: String, val label: String)

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Los que abren un destino: los que entienden `geo:` o `google.navigation:`,
     * más Waze, que solo entiende su enlace. Por nombre, sin la propia app.
     */
    fun installed(): List<App> {
        val pm = context.packageManager
        val packages = probes(Coordinates(0.0, 0.0), "", Coordinates(0.0, 0.0))
            .flatMap { intent -> pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) }
            .map { it.activityInfo.packageName }
            .filter { it != context.packageName && it !in PLEOS_PACKAGES }
            .distinct()
        return packages
            .map { pkg -> App(pkg, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)) }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    /** El elegido, si sigue instalado; `null`, el de siempre. */
    fun chosen(): String? =
        prefs.getString(KEY, null)?.takeIf { pkg -> installed().any { it.packageName == pkg } }

    /** [packageName] `null` vuelve al de siempre. */
    fun choose(packageName: String?) {
        prefs.edit().apply { if (packageName == null) remove(KEY) else putString(KEY, packageName) }.apply()
    }

    /**
     * La orden para llevar a [place] desde [from] con [packageName]: la de
     * navegar si la entiende —deja la ruta hecha—, y si no, `geo:`, que al
     * menos enseña el sitio.
     */
    fun intentFor(packageName: String, place: Place, from: Coordinates): Intent? {
        val pm = context.packageManager
        return probes(place.position, place.name, from)
            .filter { it.`package` == null || it.`package` == packageName }
            .map { it.setPackage(packageName) }
            .firstOrNull { it.resolveActivity(pm) != null }
    }

    private fun probes(to: Coordinates, name: String, from: Coordinates): List<Intent> {
        val ll = latLon(to)
        val label = Uri.encode(name)
        return listOf(
            view("google.navigation:q=$ll&mode=d"),
            // El enlace de Waze también lo abre un navegador web: solo para Waze.
            view("https://waze.com/ul?ll=$ll&navigate=yes").setPackage(WAZE),
            // Organic Maps: con `geo:` solo enseña el sitio; así deja la ruta en coche hecha.
            view("om://route?sll=${latLon(from)}&saddr=&dll=$ll&daddr=$label&type=vehicle"),
            view("geo:$ll?q=$ll($label)"),
        )
    }

    private fun latLon(at: Coordinates) = String.format(Locale.ROOT, "%.6f,%.6f", at.latitude, at.longitude)

    private fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))

    companion object {
        const val WAZE = "com.waze"
        private const val PREFS = "settings"
        private const val KEY = "navigator"

        /** Los de Pleos van por NaviHelper, no por enlace: son la opción por defecto. */
        private val PLEOS_PACKAGES = setOf("ai.umos.maps.android.navigation.app", "com.autoever.navi")
    }
}
