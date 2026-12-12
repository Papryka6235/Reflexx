package pl.antoni.reflexx

/**
 * Reklamy z nagrodą (rewarded) Start.io — jedyny format reklam w ReflexX.
 * Służą wyłącznie do odblokowania treningów Premium i dodatkowych
 * statystyk na 12 godzin, po świadomym tapnięciu użytkownika.
 * Bez bannerów, native, interstitiali, splash i return ads.
 * Nic, co było darmowe, nie przechodzi za reklamę.
 */
object AdsConfig {
    /**
     * App ID aplikacji ReflexX z panelu Start.io (konto Antoniego).
     * To JEDYNE miejsce z ID — manifest go nie zawiera, SDK
     * inicjalizowane jest w kodzie po zgodzie prywatności.
     */
    const val STARTIO_APP_ID = "211666351"

    /** Tryb testowy Start.io — TYLKO do testów deweloperskich, nigdy w release. */
    const val STARTIO_TEST_ADS = false

    val adsActive: Boolean
        get() = STARTIO_APP_ID.isNotBlank()
}
