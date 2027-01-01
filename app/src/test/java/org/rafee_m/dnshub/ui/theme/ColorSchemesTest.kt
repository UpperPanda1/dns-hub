package org.rafee_m.dnshub.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.account.DnsService

class ColorSchemesTest {
    @Test
    fun `NextDNS is blue and AdGuard DNS is green, light and dark`() {
        assertSame(AdnsLightColorScheme, serviceColorScheme(DnsService.NEXTDNS, dark = false))
        assertSame(AdnsDarkColorScheme, serviceColorScheme(DnsService.NEXTDNS, dark = true))
        listOf(false, true).forEach { dark ->
            assertTrue(serviceColorScheme(DnsService.NEXTDNS, dark).primary.let { it.blue > it.green })
            assertTrue(serviceColorScheme(DnsService.ADGUARD, dark).primary.let { it.green > it.blue && it.green > it.red })
        }
    }

    @Test
    fun `without an account the app is blue as before`() {
        assertSame(AdnsLightColorScheme, serviceColorScheme(null, dark = false))
        assertSame(AdnsDarkColorScheme, serviceColorScheme(null, dark = true))
    }

    /** 4.5 : 1 is what WCAG AA asks of text (https://www.w3.org/TR/WCAG22/#contrast-minimum). */
    @Test
    fun `text can be read on every colour it stands on`() {
        for (service in DnsService.entries) for (dark in listOf(false, true)) {
            pairs(serviceColorScheme(service, dark)).forEach { (name, text, ground) ->
                assertTrue("$service, dark=$dark, $name: ${contrast(text, ground)}", contrast(text, ground) >= 4.5f)
            }
        }
    }

    /** Red says "off" or "wrong" everywhere: it must not change with the account. */
    @Test
    fun `an error looks the same for both services`() {
        for (dark in listOf(false, true)) {
            val (blue, green) = DnsService.NEXTDNS.let { serviceColorScheme(it, dark) } to serviceColorScheme(DnsService.ADGUARD, dark)
            assertEquals(blue.error, green.error)
            assertEquals(blue.errorContainer, green.errorContainer)
            assertEquals(blue.onErrorContainer, green.onErrorContainer)
        }
    }

    private fun pairs(s: ColorScheme) = listOf(
        Triple("primary", s.onPrimary, s.primary),
        Triple("primaryContainer", s.onPrimaryContainer, s.primaryContainer),
        Triple("secondaryContainer", s.onSecondaryContainer, s.secondaryContainer),
        Triple("tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer),
        Triple("errorContainer", s.onErrorContainer, s.errorContainer),
        Triple("surface", s.onSurface, s.surface),
        Triple("surfaceContainerHighest", s.onSurfaceVariant, s.surfaceContainerHighest),
        Triple("primary as text", s.primary, s.surfaceContainer),
        Triple("inverseSurface", s.inverseOnSurface, s.inverseSurface),
    )

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
