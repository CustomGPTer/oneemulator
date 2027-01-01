package uk.jj.oneemulator.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import uk.jj.oneemulator.R
import java.util.Locale

// The catalogue is in English. What kind a game is, and where its version is from, are shown in the app's language.

private val genres = mapOf(
    "platform" to R.string.genre_platform,
    "sports" to R.string.genre_sports,
    "action" to R.string.genre_action,
    "role-playing (rpg)" to R.string.genre_rpg,
    "adventure" to R.string.genre_adventure,
    "racing" to R.string.genre_racing,
    "strategy" to R.string.genre_strategy,
    "puzzle" to R.string.genre_puzzle,
    "shooter" to R.string.genre_shooter,
    "shoot'em up" to R.string.genre_shmup,
    "board" to R.string.genre_board,
    "fighting" to R.string.genre_fighting,
    "simulation" to R.string.genre_simulation,
    "beat'em up" to R.string.genre_brawler,
    "compilation" to R.string.genre_compilation,
    "gambling" to R.string.genre_gambling,
    "miscellaneous" to R.string.genre_misc,
    "educational" to R.string.genre_educational,
    "pinball" to R.string.genre_pinball,
    "card" to R.string.genre_card,
    "hunting and fishing" to R.string.genre_hunting,
    "sports with animals" to R.string.genre_animals,
    "various" to R.string.genre_various,
    "quiz" to R.string.genre_quiz,
    "casual game" to R.string.genre_casual,
    "music / dancing" to R.string.genre_dance,
    "music" to R.string.genre_music,
    "lightgun shooter" to R.string.genre_lightgun,
    "thinking" to R.string.genre_thinking,
    "action role-playing" to R.string.genre_arpg,
    "adult" to R.string.genre_adult,
    "beat 'em up" to R.string.genre_brawler,
)

@Composable
fun genre(name: String): String = genres[name.lowercase(Locale.ROOT)]?.let { text(it) } ?: name.takeIf { it != "N/A" } ?: ""

private val places = mapOf("Japan" to "JP", "Spain" to "ES", "Russia" to "RU", "Germany" to "DE", "France" to "FR", "Italy" to "IT", "Korea" to "KR", "China" to "CN", "Taiwan" to "TW", "Hong Kong" to "HK", "Czech Republic" to "CZ", "Poland" to "PL",
    "Netherlands" to "NL", "Portugal" to "PT", "Australia" to "AU", "Brazil" to "BR", "Canada" to "CA", "Sweden" to "SE", "Denmark" to "DK", "Norway" to "NO", "Finland" to "FI", "Greece" to "GR", "Hungary" to "HU", "UK" to "GB", "United Kingdom" to "GB",
    "Argentina" to "AR", "Mexico" to "MX", "Turkey" to "TR", "India" to "IN", "Ireland" to "IE", "Belgium" to "BE", "Austria" to "AT", "Switzerland" to "CH", "Israel" to "IL", "New Zealand" to "NZ", "South Africa" to "ZA", "Ukraine" to "UA")

/** "USA, Europe" in the app's language. */
@Composable
fun place(region: String): String {
    val here = LocalResources.current.configuration.locales[0]; if (here.language == "en") return region
    return region.split(", ").map { r -> when (r) { "USA" -> text(R.string.region_usa); "Europe" -> text(R.string.place_europe); "World" -> text(R.string.place_world); else -> places[r]?.let { Locale("", it).getDisplayCountry(here) } ?: r } }.joinToString(", ")
}
