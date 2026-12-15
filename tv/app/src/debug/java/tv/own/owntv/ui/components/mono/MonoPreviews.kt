package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

// Here and not beside the components: sample text in src/main would have to be translated.

@Preview
@Composable
private fun PosterCardPreview() {
    MonoTheme(MonoFormFactor.TV) {
        PosterCard("مدينة الملح والريح", image = null, onClick = {}, year = "2024", rating = 8.4)
    }
}

@Preview
@Composable
private fun LandscapeCardPreview() {
    MonoTheme(MonoFormFactor.TV) {
        LandscapeCard("The Long Road Home", image = null, onClick = {}, year = "2023", rating = 7.1)
    }
}

@Preview
@Composable
private fun ChannelCardPreview() {
    MonoTheme(MonoFormFactor.TV) {
        ChannelCard("الأخبار", logo = null, onClick = {}, programme = "نشرة المساء", progress = 0.4f)
    }
}
