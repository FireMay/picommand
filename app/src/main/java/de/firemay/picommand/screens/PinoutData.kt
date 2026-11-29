package de.firemay.picommand.screens

import de.firemay.picommand.i18n.tr

import androidx.compose.ui.graphics.Color

enum class PinKind(val color: Color, val label: String) {
    POWER33(Color(0xFFFFB300), "3,3 V"),
    POWER5(Color(0xFFE53935), "5 V"),
    GROUND(Color(0xFF616161), tr("Masse (GND)")),
    GPIO(Color(0xFF43A047), "GPIO"),
    I2C(Color(0xFF1E88E5), "I²C"),
    SPI(Color(0xFF8E24AA), "SPI"),
    UART(Color(0xFF00ACC1), "UART"),
    EEPROM(Color(0xFF9E9D24), tr("ID-EEPROM"))
}

/** physischer Pin, Bezeichnung, BCM-Nummer (oder null), Art, Zusatzfunktion */
data class HeaderPin(val physical: Int, val name: String, val bcm: Int?, val kind: PinKind, val alt: String = "")

val headerPins = listOf(
    HeaderPin(1, "3V3", null, PinKind.POWER33),
    HeaderPin(2, "5V", null, PinKind.POWER5),
    HeaderPin(3, "GPIO2", 2, PinKind.I2C, "SDA1"),
    HeaderPin(4, "5V", null, PinKind.POWER5),
    HeaderPin(5, "GPIO3", 3, PinKind.I2C, "SCL1"),
    HeaderPin(6, "GND", null, PinKind.GROUND),
    HeaderPin(7, "GPIO4", 4, PinKind.GPIO, tr("GPCLK0 · 1-Wire")),
    HeaderPin(8, "GPIO14", 14, PinKind.UART, "TXD"),
    HeaderPin(9, "GND", null, PinKind.GROUND),
    HeaderPin(10, "GPIO15", 15, PinKind.UART, "RXD"),
    HeaderPin(11, "GPIO17", 17, PinKind.GPIO),
    HeaderPin(12, "GPIO18", 18, PinKind.GPIO, tr("PWM0 · PCM_CLK")),
    HeaderPin(13, "GPIO27", 27, PinKind.GPIO),
    HeaderPin(14, "GND", null, PinKind.GROUND),
    HeaderPin(15, "GPIO22", 22, PinKind.GPIO),
    HeaderPin(16, "GPIO23", 23, PinKind.GPIO),
    HeaderPin(17, "3V3", null, PinKind.POWER33),
    HeaderPin(18, "GPIO24", 24, PinKind.GPIO),
    HeaderPin(19, "GPIO10", 10, PinKind.SPI, "MOSI"),
    HeaderPin(20, "GND", null, PinKind.GROUND),
    HeaderPin(21, "GPIO9", 9, PinKind.SPI, "MISO"),
    HeaderPin(22, "GPIO25", 25, PinKind.GPIO),
    HeaderPin(23, "GPIO11", 11, PinKind.SPI, "SCLK"),
    HeaderPin(24, "GPIO8", 8, PinKind.SPI, "CE0"),
    HeaderPin(25, "GND", null, PinKind.GROUND),
    HeaderPin(26, "GPIO7", 7, PinKind.SPI, "CE1"),
    HeaderPin(27, "GPIO0", 0, PinKind.EEPROM, "ID_SD"),
    HeaderPin(28, "GPIO1", 1, PinKind.EEPROM, "ID_SC"),
    HeaderPin(29, "GPIO5", 5, PinKind.GPIO),
    HeaderPin(30, "GND", null, PinKind.GROUND),
    HeaderPin(31, "GPIO6", 6, PinKind.GPIO),
    HeaderPin(32, "GPIO12", 12, PinKind.GPIO, "PWM0"),
    HeaderPin(33, "GPIO13", 13, PinKind.GPIO, "PWM1"),
    HeaderPin(34, "GND", null, PinKind.GROUND),
    HeaderPin(35, "GPIO19", 19, PinKind.GPIO, tr("PWM1 · PCM_FS")),
    HeaderPin(36, "GPIO16", 16, PinKind.GPIO),
    HeaderPin(37, "GPIO26", 26, PinKind.GPIO),
    HeaderPin(38, "GPIO20", 20, PinKind.GPIO, "PCM_DIN"),
    HeaderPin(39, "GND", null, PinKind.GROUND),
    HeaderPin(40, "GPIO21", 21, PinKind.GPIO, "PCM_DOUT"),
)

fun physicalForBcm(bcm: Int): Int? = headerPins.firstOrNull { it.bcm == bcm }?.physical
