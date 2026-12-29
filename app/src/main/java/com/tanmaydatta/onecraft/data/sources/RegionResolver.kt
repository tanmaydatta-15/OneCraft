package com.tanmaydatta.onecraft.data.sources

import android.content.Context
import android.telephony.TelephonyManager
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

data class CountryOption(
    val code: String,
    val label: String,
)

/**
 * Resolves the active 2-letter ISO content country in strict priority order:
 *  1. User-selected Content country override in Settings (default: "AUTO")
 *  2. TelephonyManager.networkCountryIso
 *  3. TelephonyManager.simCountryIso
 *  4. Locale.getDefault().country
 *  5. Fallback "US"
 */
object RegionResolver {
    const val AUTO_CODE = "AUTO"
    const val FALLBACK_CODE = "US"

    @Volatile
    private var overrideCode: String = AUTO_CODE

    @Volatile
    private var lastResolvedCode: String = FALLBACK_CODE

    val availableCountries: List<CountryOption> = listOf(
        CountryOption(AUTO_CODE, "Auto (device / network)"),
        CountryOption("US", "United States"),
        CountryOption("IN", "India"),
        CountryOption("GB", "United Kingdom"),
        CountryOption("CA", "Canada"),
        CountryOption("AU", "Australia"),
        CountryOption("DE", "Germany"),
        CountryOption("FR", "France"),
        CountryOption("JP", "Japan"),
        CountryOption("KR", "South Korea"),
        CountryOption("BR", "Brazil"),
        CountryOption("MX", "Mexico"),
        CountryOption("ES", "Spain"),
        CountryOption("IT", "Italy"),
        CountryOption("NL", "Netherlands"),
        CountryOption("SE", "Sweden"),
        CountryOption("NO", "Norway"),
        CountryOption("DK", "Denmark"),
        CountryOption("FI", "Finland"),
        CountryOption("PL", "Poland"),
        CountryOption("PT", "Portugal"),
        CountryOption("IE", "Ireland"),
        CountryOption("CH", "Switzerland"),
        CountryOption("AT", "Austria"),
        CountryOption("BE", "Belgium"),
        CountryOption("ID", "Indonesia"),
        CountryOption("PH", "Philippines"),
        CountryOption("MY", "Malaysia"),
        CountryOption("SG", "Singapore"),
        CountryOption("TH", "Thailand"),
        CountryOption("VN", "Vietnam"),
        CountryOption("TW", "Taiwan"),
        CountryOption("HK", "Hong Kong"),
        CountryOption("NZ", "New Zealand"),
        CountryOption("AE", "United Arab Emirates"),
        CountryOption("SA", "Saudi Arabia"),
        CountryOption("TR", "Turkey"),
        CountryOption("ZA", "South Africa"),
        CountryOption("NG", "Nigeria"),
        CountryOption("EG", "Egypt"),
        CountryOption("AR", "Argentina"),
        CountryOption("CO", "Colombia"),
        CountryOption("CL", "Chile"),
        CountryOption("BD", "Bangladesh"),
        CountryOption("PK", "Pakistan"),
        CountryOption("LK", "Sri Lanka"),
    )

    fun setOverride(code: String?) {
        val normalized = code?.trim()?.uppercase(Locale.US).orEmpty()
        overrideCode = if (normalized.length == 2) normalized else AUTO_CODE
    }

    fun getOverride(): String = overrideCode

    fun getLastResolved(): String = lastResolvedCode

    fun labelFor(code: String): String {
        val upper = code.trim().uppercase(Locale.US).ifBlank { AUTO_CODE }
        return availableCountries.firstOrNull { it.code == upper }?.label
            ?: runCatching { Locale("", upper).getDisplayCountry(Locale.getDefault()).ifBlank { upper } }
                .getOrDefault(upper)
    }

    fun resolve(context: Context? = null, explicitOverride: String? = null): String {
        val override = (explicitOverride ?: overrideCode).trim().uppercase(Locale.US)
        if (override.length == 2 && override != AUTO_CODE) {
            lastResolvedCode = override
            return override
        }

        val tm = runCatching {
            context?.applicationContext?.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()

        val networkIso = runCatching { tm?.networkCountryIso?.trim()?.uppercase(Locale.US) }.getOrNull()
        if (!networkIso.isNullOrBlank() && networkIso.length == 2) {
            lastResolvedCode = networkIso
            return networkIso
        }

        val simIso = runCatching { tm?.simCountryIso?.trim()?.uppercase(Locale.US) }.getOrNull()
        if (!simIso.isNullOrBlank() && simIso.length == 2) {
            lastResolvedCode = simIso
            return simIso
        }

        val localeIso = Locale.getDefault().country.trim().uppercase(Locale.US)
        val finalCode = if (localeIso.length == 2) localeIso else FALLBACK_CODE
        lastResolvedCode = finalCode
        return finalCode
    }

    fun contentCountry(context: Context? = null, explicitOverride: String? = null): ContentCountry =
        ContentCountry(resolve(context, explicitOverride))

    fun localization(context: Context? = null, explicitOverride: String? = null): Localization {
        val lang = Locale.getDefault().language.takeIf { it.length == 2 } ?: "en"
        return Localization(lang, resolve(context, explicitOverride))
    }
}
