/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.model

/**
 * Products that can be told apart.
 *
 * Auralis is built for and documented against [AIRPODS_4_ANC]. Other models are recognised so the
 * app can say what is connected and rely on what the accessory itself reports, but their feature
 * sets are not curated.
 *
 * @property broadcastId product id in Bluetooth LE advertisements
 * @property modelNumbers regulatory numbers of the earbuds, as sent in the device information
 */
enum class AirPodsModel(val displayName: String, val broadcastId: Int, val modelNumbers: Set<String>) {
    AIRPODS_1("AirPods (1st generation)", 0x2002, setOf("A1523", "A1722")),
    AIRPODS_2("AirPods (2nd generation)", 0x200F, setOf("A2031", "A2032")),
    AIRPODS_3("AirPods (3rd generation)", 0x2013, setOf("A2564", "A2565")),
    AIRPODS_4("AirPods 4", 0x2019, setOf("A3050", "A3053", "A3054")),
    AIRPODS_4_ANC("AirPods 4 (ANC)", 0x201B, setOf("A3055", "A3056", "A3057")),
    AIRPODS_5("AirPods 5", 0x2036, setOf("A3531", "A3532", "A3533")),
    AIRPODS_5_WIRELESS("AirPods 5 (Wireless Charging Case)", 0x2030, setOf("A3439", "A3440", "A3441")),
    AIRPODS_PRO_1("AirPods Pro", 0x200E, setOf("A2083", "A2084")),
    AIRPODS_PRO_2("AirPods Pro 2 (Lightning)", 0x2014, setOf("A2698", "A2699", "A2931")),
    AIRPODS_PRO_2_USB_C("AirPods Pro 2 (USB-C)", 0x2024, setOf("A3047", "A3048", "A3049")),
    AIRPODS_PRO_3("AirPods Pro 3", 0x2027, setOf("A3063", "A3064", "A3065")),
    AIRPODS_MAX("AirPods Max", 0x200A, setOf("A2096")),
    AIRPODS_MAX_USB_C("AirPods Max (USB-C)", 0x201F, setOf("A3184")),
    AIRPODS_MAX_2("AirPods Max 2", 0x202D, setOf("A3454"));

    /** Headphones come in a sleeve. The bits that mean the lid of a case say nothing for them. */
    val hasLid: Boolean get() = this != AIRPODS_MAX && this != AIRPODS_MAX_USB_C && this != AIRPODS_MAX_2

    companion object {
        fun ofModelNumber(modelNumber: String): AirPodsModel? = entries.firstOrNull { modelNumber in it.modelNumbers }

        fun ofBroadcastId(id: Int): AirPodsModel? = entries.firstOrNull { it.broadcastId == id }
    }
}
