/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

/**
 * Frames recorded from real accessories and published by other GPL projects. They are what keeps
 * these tests honest: a decoder that only agrees with packets we invented ourselves proves nothing.
 *
 * None of them was recorded with Auralis. See FEATURE_MATRIX.md for what has been validated on
 * hardware with this app.
 *
 * - [Advert]: CAPod issue reports #225, #226, #603 and its test suite (GPL-3.0)
 * - [Pro3], [Pro2]: CAPod session captures, March-December 2026 (GPL-3.0)
 * - [Docs]: LibrePods protocol documentation (GPL-3.0-or-later)
 */
internal object Captures {

    object Advert {
        /** AirPods 4 (ANC), both worn, case out of range. The model this app is built for. */
        const val AIRPODS_4_ANC_WORN = "07 19 01 1B 20 0B 9A 8F 10 00 04 43 DF EC 1D D3 F1 C3 F4 A1 9B 29 26 B9 E7 3A A0"

        /** AirPods 4 without ANC, both worn, left bud broadcasting. */
        const val AIRPODS_4_WORN = "07 19 01 19 20 2B 33 8F 11 00 04 59 D4 57 20 0F 1C 13 38 B2 00 74 E9 DD 70 D7 A5"

        /** Same type and length as a status, but another sub-type. Sent by AirPods 4 on connect. */
        const val AIRPODS_4_NOT_A_STATUS = "07 19 07 19 20 35 DF DE 46 76 CE 66 5C F4 6E BA B6 AC 1B 69 4C A7 D8 09 BF 9A 04"

        /** AirPods Pro 3, right bud charging in the case and broadcasting, left bud worn. */
        const val PRO_3_ONE_IN_CASE = "07 19 01 27 20 53 AA 98 32 00 05 49 0A B8 BF 8E 29 D8 70 12 0D A7 0C CE 77 56 00"
    }

    object Pro3 {
        const val CONNECT_RESPONSE = "01 00 04 00 00 00 01 00 03 00 00 00 00 00 00 00 00 00"
        const val BATTERY_IN_CASE = "04 00 04 00 04 00 03 04 01 50 05 01 02 01 4F 05 01 08 01 30 01 01"
        const val BATTERY_OUT_OF_CASE = "04 00 04 00 04 00 03 02 01 4D 02 01 04 01 50 02 01 08 01 00 04 01"
        const val KEYS = "04 00 04 00 31 00 02 " +
            "01 00 10 00 7C 64 9F C2 6C C1 07 2F 07 A2 BD 34 3A FA 8B A1 " +
            "04 00 10 00 A3 52 94 92 78 52 5F F0 95 E3 A6 C7 10 32 29 8B"
        const val INFORMATION = "04 00 04 00 1D 00 02 ED 00 04 00 " +
            "41 69 72 50 6F 64 73 20 50 72 6F 20 33 00 41 33 30 36 34 00 " +
            "41 70 70 6C 65 20 49 6E 63 2E 00 46 59 4C 39 37 33 30 33 54 39 00 " +
            "38 31 2E 32 36 37 35 30 30 30 30 37 35 30 30 30 30 30 30 2E 36 35 30 33 00 " +
            "38 31 2E 32 36 37 35 30 30 30 30 37 35 30 30 30 30 30 30 2E 36 35 30 33 00 " +
            "31 2E 30 2E 30 00 " +
            "63 6F 6D 2E 61 70 70 6C 65 2E 61 63 63 65 73 73 6F 72 79 2E 75 70 64 61 74 65 72 2E 61 70 70 2E 37 31 00 " +
            "47 4D 50 48 4E 5A 31 36 50 35 5A 30 30 30 30 55 48 5A 00 " +
            "47 4D 56 48 4E 58 31 35 55 45 44 30 30 30 30 55 48 59 00 " +
            "38 34 35 34 36 32 34 00 " +
            "AE 84 20 32 A7 3E 46 46 A8 EA 0B 13 A9 27 8B 79 0D D3 55 98 AC 3D 1A 4F 2F 89 BE 5C 65 F5 FF 1C D9 AE " +
            "31 37 36 37 33 36 34 30 37 34 00 31 37 36 37 33 36 34 30 37 34 00"
        const val STREAM_STATE = "04 00 04 00 2B 00 01 22 00 E9 B4 03"
    }

    object Pro2 {
        /** Directory naming `devmotion6` as service 16. The serial number was replaced with X. */
        const val MOTION_DIRECTORY = "00 00 10 00 D4 01 08 01 10 03 2A CD 03 08 10 12 C8 03 D3 00 00 00 0C 00 00 81 08 00 00 09 56 65 " +
            "6E 64 6F 72 49 44 40 00 00 04 AC 05 00 00 00 00 00 00 02 00 00 09 42 52 02 00 40 00 00 04 01 00 " +
            "00 00 00 00 00 00 0A 00 00 09 4C 6F 63 61 74 69 6F 6E 49 44 02 00 40 00 00 04 02 00 00 00 00 00 " +
            "00 00 10 00 00 09 41 63 63 65 73 73 6F 72 79 53 65 72 76 69 63 65 0A 00 00 09 64 65 76 6D 6F 74 " +
            "69 6F 6E 36 02 00 0D 00 00 09 4D 61 78 52 65 70 6F 72 74 53 69 7A 65 01 00 00 40 00 00 04 BF 00 " +
            "00 00 00 00 00 00 0A 00 00 09 50 72 6F 74 55 70 64 61 74 65 02 00 40 00 00 04 01 00 00 00 00 00 " +
            "00 00 0C 00 00 09 53 65 72 69 61 6C 4E 75 6D 62 65 72 0C 00 00 09 58 58 58 58 58 58 58 58 58 58 " +
            "58 58 04 00 00 09 43 46 47 23 13 00 00 09 58 32 32 39 30 2F 52 52 4D 50 2F 52 4D 30 32 2F 2A 2F " +
            "2A 03 0F 00 00 09 50 72 6F 74 65 63 74 65 64 41 63 63 65 73 73 03 01 00 00 0B 13 00 00 09 50 72 " +
            "69 6D 61 72 79 56 65 6E 64 6F 72 55 73 61 67 65 73 03 40 00 00 04 0D 00 0C FF 00 00 00 00 11 00 " +
            "00 09 48 32 48 54 72 61 6E 73 66 6F 72 6D 61 74 69 6F 6E 01 00 00 08 00 00 0A 10 48 EA 14 52 5D " +
            "33 2D 10 00 00 09 52 65 70 6F 72 74 44 65 73 63 72 69 70 74 6F 72 60 00 00 8A 06 0C FF 09 11 A1 " +
            "01 06 00 FF 09 23 A1 00 85 01 06 15 FF 09 04 95 01 75 40 81 02 06 0C FF 09 0D 76 B0 05 81 02 85 " +
            "02 09 0E 81 02 C0 85 01 05 20 0A 0E 03 75 20 B1 02 85 02 0A 1B 03 B1 02 06 15 FF 0A 01 00 85 03 " +
            "B1 02 85 04 05 20 0A 1A 03 B1 02 85 FF 06 15 FF 0A 20 00 75 08 95 E0 B1 02 C0"
        const val MOTION_WARM_UP = "00 00 10 00 44 00 08 06 10 03 3A 3E 08 10 1A 3A 01 88 48 AC 45 BA 1E 00 00 03 00 00 CE BA B3 01 " +
            "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 62 10 03 00 00 00 3D FD A4 02 22 05 3C FD A4 02 " +
            "21 01 00 00 80 BF 01 00 00 00"
        const val MOTION_SAMPLE = "00 00 10 00 45 00 08 80 01 10 03 3A 3E 08 10 1A 3A 01 A0 C8 A6 66 BB 1E 00 00 03 04 43 4D B5 FD " +
            "01 00 00 00 00 19 9D 23 E5 2C D8 FC FF 05 00 09 00 1C 83 03 0A 2D FB FF FF 01 00 00 00 38 FD A5 " +
            "02 21 01 EE C2 B8 35 D1 03 00 00"
        const val MOTION_CONTROL_ECHO = "00 00 10 00 08 00 08 05 10 03 4A 02 08 10"
    }

    object Docs {
        const val INFORMATION_PRO_2 = "04 00 04 00 1d 00 02 d5 00 04 00 41 69 72 50 6f 64 73 20 50 72 6f 00 41 33 30 34 38 00 " +
            "41 70 70 6c 65 20 49 6e 63 2e 00 51 58 4e 52 48 48 59 58 50 36 00 " +
            "36 31 2e 31 38 36 38 30 34 30 30 30 32 30 30 30 30 30 30 2e 32 37 31 33 00 " +
            "36 31 2e 31 38 36 38 30 34 30 30 30 32 30 30 30 30 30 30 2e 32 37 31 33 00 31 2e 30 2e 30 00 " +
            "63 6f 6d 2e 61 70 70 6c 65 2e 61 63 63 65 73 73 6f 72 79 2e 75 70 64 61 74 65 72 2e 61 70 70 2e 37 31 00 " +
            "48 59 39 4c 54 32 45 46 32 36 4a 59 00 48 33 50 4c 57 48 44 4a 32 36 4b 30 00 36 33 35 37 35 33 36 00 " +
            "89 31 2a 65 67 a5 40 0f 84 a3 ca 23 49 47 ef d4 0b 90 d7 84 36 ae 59 46 74 8d 70 27 3e 66 06 6a 25 89 " +
            "30 00 35 39 33 35 30 36 30 36 34 00"
    }
}

internal fun message(hex: String): AacpPacket.Message = AacpPacket.parse(hexToBytes(hex)) as AacpPacket.Message
