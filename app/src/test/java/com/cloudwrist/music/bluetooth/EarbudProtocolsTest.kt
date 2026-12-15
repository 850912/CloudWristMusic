package com.cloudwrist.music.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class EarbudProtocolsTest {

    @Test
    fun brandDetector_identifiesMajorBrandsByNameAndUuid() {
        assertEquals(EarbudBrand.SAMSUNG_BUDS, EarbudBrandDetector.detect("Galaxy Buds2 Pro"))
        assertEquals(EarbudBrand.HUAWEI_FREEBUDS, EarbudBrandDetector.detect("HUAWEI FreeBuds Pro 3"))
        assertEquals(EarbudBrand.SONY_MDR, EarbudBrandDetector.detect("WH-1000XM5"))
        assertEquals(EarbudBrand.APPLE_AIRPODS, EarbudBrandDetector.detect("AirPods Pro"))
        assertEquals(EarbudBrand.GENERIC_BT, EarbudBrandDetector.detect("My Studio Headset"))
        assertEquals(
            EarbudBrand.SAMSUNG_BUDS,
            EarbudBrandDetector.detect("Renamed Buds", listOf(SamsungBudsCodec.UUID_GEARMANAGER)),
        )
    }

    @Test
    fun samsungBudsCodec_roundTripsFrameAndParsesBattery() {
        val payload = byteArrayOf(0x00, 85, 90, 0x00, 0x00, 0x01, 60)
        val encoded = SamsungBudsCodec.encodeFrame(SamsungBudsCodec.MSG_STATUS_UPDATED, payload)
        assertEquals(SamsungBudsCodec.SOM, encoded.first())
        assertEquals(SamsungBudsCodec.EOM, encoded.last())

        val (frames, rem) = SamsungBudsCodec.parseFrames(encoded)
        assertEquals(0, rem.size)
        assertEquals(1, frames.size)
        assertEquals(SamsungBudsCodec.MSG_STATUS_UPDATED, frames[0].msgId)

        val bat = SamsungBudsCodec.parseBatteryFromFrame(frames[0])
        assertNotNull(bat)
        assertEquals(85, bat!!.left)
        assertEquals(90, bat.right)
        assertEquals(60, bat.caseLevel)
    }

    @Test
    fun huaweiFreeBudsCodec_roundTripsTlvAndParsesAncAndBattery() {
        val batPkt = HuaweiFreeBudsCodec.encodePacket(
            0x01, 0x08,
            listOf(
                2 to byteArrayOf(75, 80, 50),
                3 to byteArrayOf(0, 1, 1),
            ),
        )
        val (pkts, rem) = HuaweiFreeBudsCodec.parsePackets(batPkt)
        assertEquals(0, rem.size)
        assertEquals(1, pkts.size)
        val bat = HuaweiFreeBudsCodec.parseBattery(pkts[0])
        assertNotNull(bat)
        assertEquals(75, bat!!.left)
        assertEquals(80, bat.right)
        assertEquals(50, bat.caseLevel)
        assertTrue(!bat.leftCharging && bat.rightCharging && bat.caseCharging)

        val ancPkt = HuaweiFreeBudsCodec.encodePacket(0x2B, 0x2A, listOf(1 to byteArrayOf(0x00, 0x01)))
        val (ancParsed, _) = HuaweiFreeBudsCodec.parsePackets(ancPkt)
        assertEquals(EarbudAncMode.ANC, HuaweiFreeBudsCodec.parseAncMode(ancParsed[0]))
    }

    @Test
    fun sonyMdrCodec_escapesDelimitersAndParsesNcAsm() {
        // Include 0x3C, 0x3D, 0x3E inside payload to verify byte-stuffing round-trip
        val rawPayload = byteArrayOf(0x67, 0x17, 0x01, 0x01, 0x01, 0x01, 16)
        val encoded = SonyMdrCodec.encodeFrame(SonyMdrCodec.TYPE_DATA_MDR, 1, rawPayload)
        assertEquals(SonyMdrCodec.START_MARKER, encoded.first())
        assertEquals(SonyMdrCodec.END_MARKER, encoded.last())

        val (frames, rem) = SonyMdrCodec.parseFrames(encoded)
        assertEquals(0, rem.size)
        assertEquals(1, frames.size)
        val nc = SonyMdrCodec.parseNcAsm(frames[0])
        assertNotNull(nc)
        assertEquals(EarbudAncMode.AMBIENT, nc!!.mode)
        assertEquals(16, nc.ambientLevel)
        assertTrue(nc.voiceFocus)
    }

    @Test
    fun appleAirPodsBleCodec_decodesProximityPairingBattery() {
        // type=0x07, len=0x19, status=0x2A (left primary + both in ear), bat=0x87 (L=80%, R=70%), flags+case=0x49 (case charging, case=90%)
        val mfg = byteArrayOf(0x07, 0x19, 0x01, 0x20, 0x0E, 0x2A, 0x87.toByte(), 0x49)
        val bat = AppleAirPodsBleCodec.parseProximityPairing(mfg)
        assertNotNull(bat)
        assertEquals(80, bat!!.left)
        assertEquals(70, bat.right)
        assertEquals(90, bat.caseLevel)
        assertTrue(bat.caseCharging)
        assertEquals(true, bat.leftInEar)
        assertEquals(true, bat.rightInEar)
    }

    @Test
    fun brandDetector_identifiesExpandedChineseAndGlobalBrands() {
        assertEquals(EarbudBrand.OPPO_ONEPLUS, EarbudBrandDetector.detect("OPPO Enco X3"))
        assertEquals(EarbudBrand.OPPO_ONEPLUS, EarbudBrandDetector.detect("OnePlus Buds Pro 3"))
        assertEquals(EarbudBrand.OPPO_ONEPLUS, EarbudBrandDetector.detect("realme Buds Air 6 Pro"))
        assertEquals(EarbudBrand.XIAOMI_REDMI, EarbudBrandDetector.detect("Redmi Buds 6 Pro"))
        assertEquals(EarbudBrand.XIAOMI_REDMI, EarbudBrandDetector.detect("Xiaomi Buds 5 Pro"))
        assertEquals(EarbudBrand.ANKER_SOUNDCORE, EarbudBrandDetector.detect("soundcore Liberty 4 NC"))
        assertEquals(EarbudBrand.NOTHING_CMF, EarbudBrandDetector.detect("Nothing Ear (2)"))
        assertEquals(EarbudBrand.NOTHING_CMF, EarbudBrandDetector.detect("CMF Buds Pro 2"))
        assertEquals(EarbudBrand.BOSE_BMAP, EarbudBrandDetector.detect("Bose QuietComfort Ultra"))
        assertEquals(EarbudBrand.QUALCOMM_GAIA, EarbudBrandDetector.detect("EDIFIER NeoBuds Pro 2"))
        assertEquals(EarbudBrand.QUALCOMM_GAIA, EarbudBrandDetector.detect("水月雨 Space Travel"))
        assertEquals(EarbudBrand.QUALCOMM_GAIA, EarbudBrandDetector.detect("MOMENTUM 4"))
        assertEquals(
            EarbudBrand.OPPO_ONEPLUS,
            EarbudBrandDetector.detect("Renamed", listOf(OppoOnePlusCodec.UUID_OPO_PRIMARY)),
        )
        assertEquals(
            EarbudBrand.NOTHING_CMF,
            EarbudBrandDetector.detect("Renamed", listOf(NothingEarCodec.UUID_NT_LINK)),
        )
    }

    @Test
    fun oppoOnePlusCodec_roundTripsAncAndParsesBattery() {
        val setAnc = OppoOnePlusCodec.buildSetAnc(EarbudAncMode.ANC)
        assertEquals(OppoOnePlusCodec.MAGIC, setAnc[0])
        val (frames, rem) = OppoOnePlusCodec.parseFrames(setAnc)
        assertEquals(0, rem.size)
        assertEquals(1, frames.size)
        assertEquals(OppoOnePlusCodec.CMD_SET_ANC, frames[0].cmd)
        assertEquals(0x02, frames[0].payload.last().toInt() and 0xFF)

        val batResp = OppoOnePlusCodec.encodeFrame(
            OppoOnePlusCodec.CMD_RESP_BATTERY,
            byteArrayOf(0x00, 0x01, 88, 0x02, (92 or 0x80).toByte(), 0x03, 65),
        )
        val (batFrames, _) = OppoOnePlusCodec.parseFrames(batResp)
        val bat = OppoOnePlusCodec.parseBattery(batFrames[0])
        assertNotNull(bat)
        assertEquals(88, bat!!.left)
        assertEquals(92, bat.right)
        assertEquals(65, bat.caseLevel)
        assertTrue(!bat.leftCharging && bat.rightCharging && !bat.caseCharging)
    }

    @Test
    fun nothingEarCodec_roundTripsCrc16ArcAndParsesAncAndBattery() {
        val ancFrame = NothingEarCodec.buildSetAnc(EarbudAncMode.AMBIENT, seq = 5)
        val (frames, rem) = NothingEarCodec.parseFrames(ancFrame)
        assertEquals(0, rem.size)
        assertEquals(1, frames.size)
        assertEquals(NothingEarCodec.CMD_SET_ANC, frames[0].cmd)
        assertEquals(0x07, frames[0].payload[1].toInt() and 0xFF)

        val batFrame = NothingEarCodec.encodeFrame(
            NothingEarCodec.CMD_RESP_BATTERY,
            byteArrayOf(3, 0x02, 70, 0x03, 75, 0x04, (50 or 0x80).toByte()),
        )
        val (batFrames, _) = NothingEarCodec.parseFrames(batFrame)
        val bat = NothingEarCodec.parseBattery(batFrames[0])
        assertNotNull(bat)
        assertEquals(70, bat!!.left)
        assertEquals(75, bat.right)
        assertEquals(50, bat.caseLevel)
        assertTrue(bat.caseCharging)
    }

    @Test
    fun soundcoreAndGaiaAndBoseAndXiaomi_encodeValidFrames() {
        val sc = SoundcoreCodec.buildSetAncMode(EarbudAncMode.ANC)
        assertEquals(0x08.toByte(), sc[0])
        assertEquals(0xEE.toByte(), sc[1])
        assertEquals(0x06.toByte(), sc[5])
        assertEquals(0x81.toByte(), sc[6])

        val gaia = QualcommGaiaCodec.buildSetAncCommands(EarbudAncMode.ANC)
        assertEquals(2, gaia.size)
        assertEquals(0xFF.toByte(), gaia[0][0])
        assertEquals(0x03.toByte(), gaia[0][1])

        val boseBat = BoseBmapCodec.parseBatteryFromChunk(byteArrayOf(0x02, 0x02, 0x03, 0x01, 80))
        assertEquals(80, boseBat?.single)

        val mi = XiaomiBudsCodec.buildSetAncMode(EarbudAncMode.ANC)
        assertEquals(0xFE.toByte(), mi[0])
        assertEquals(0xEF.toByte(), mi.last())
    }

    @Test
    fun samsungBuds3And4_detectAndEncodeCorrectNoiseControlMsgId() {
        assertEquals(EarbudBrand.SAMSUNG_BUDS, EarbudBrandDetector.detect("Galaxy Buds3 Pro"))
        assertEquals(EarbudBrand.SAMSUNG_BUDS, EarbudBrandDetector.detect("Galaxy Buds4 Pro"))
        assertEquals(EarbudBrand.SAMSUNG_BUDS, EarbudBrandDetector.detect("Renamed", listOf(UUID.fromString("d908aab5-7a90-4cbe-8641-86a553db0168"))))
        assertEquals(SamsungModelFamily.BUDS3_SERIES, SamsungBudsCodec.detectFamily("Galaxy Buds3 Pro"))
        assertEquals(SamsungModelFamily.BUDS4_SERIES, SamsungBudsCodec.detectFamily("Galaxy Buds4 Pro"))

        val ancFrame = SamsungBudsCodec.buildSetNoiseControl(EarbudAncMode.ANC)
        val (parsed, _) = SamsungBudsCodec.parseFrames(ancFrame)
        assertEquals(1, parsed.size)
        assertEquals(0x78, parsed[0].msgId)
        assertEquals(1, parsed[0].payload[0].toInt())

        val ack = SamsungBudsCodec.encodeFrame(
            SamsungBudsCodec.MSG_UNIVERSAL_ACK,
            byteArrayOf(SamsungBudsCodec.MSG_SET_NOISE_CONTROL.toByte(), 3),
        )
        val (ackFrames, _) = SamsungBudsCodec.parseFrames(ack)
        val snap = SamsungBudsCodec.parseStatusSnapshot(ackFrames[0], SamsungModelFamily.BUDS4_SERIES)
        assertEquals(EarbudAncMode.ADAPTIVE, snap?.ancMode)
    }

    @Test
    fun vivoTwsCodec_detectsModelsAndRoundTripsBatteryAndAnc() {
        assertEquals(EarbudBrand.VIVO_TWS, EarbudBrandDetector.detect("vivo TWS 4"))
        assertEquals(EarbudBrand.VIVO_TWS, EarbudBrandDetector.detect("iQOO TWS 2"))
        assertEquals(
            EarbudBrand.VIVO_TWS,
            EarbudBrandDetector.detect("Renamed TWS", listOf(VivoTwsCodec.UUID_VIVO_GAIA)),
        )

        val hs = VivoTwsCodec.buildHandshake()
        val (hsFrames, hsRem) = VivoTwsCodec.parseFrames(hs)
        assertEquals(0, hsRem.size)
        assertEquals(1, hsFrames.size)
        assertEquals(VivoTwsCodec.VENDOR_GAIA, hsFrames[0].vendor)
        assertEquals(VivoTwsCodec.CMD_HANDSHAKE, hsFrames[0].cmd)

        // Battery frame: [0x00, L=85, R=90, Case=60, chgBits=0x04 (case charging)]
        val batFrame = VivoTwsCodec.encodeFrame(
            version = 4,
            vendor = VivoTwsCodec.VENDOR_VIVO,
            cmd = VivoTwsCodec.CMD_REPORT_BATTERY,
            payload = byteArrayOf(0x00, 85, 90, 60, 0x04),
        )
        val (batFrames, batRem) = VivoTwsCodec.parseFrames(batFrame)
        assertEquals(0, batRem.size)
        val bat = VivoTwsCodec.parseBattery(batFrames[0])
        assertNotNull(bat)
        assertEquals(85, bat!!.left)
        assertEquals(90, bat.right)
        assertEquals(60, bat.caseLevel)
        assertTrue(!bat.leftCharging && !bat.rightCharging && bat.caseCharging)

        // TWS 4 ANC frame: v4 [mode=0 (ANC), 0x03, 0x01]
        val tws4Profile = VivoTwsCodec.detectProfile("vivo TWS 4")
        val ancBytes = VivoTwsCodec.buildSetAnc(EarbudAncMode.ANC, tws4Profile)
        val (ancFrames, _) = VivoTwsCodec.parseFrames(ancBytes)
        assertEquals(1, ancFrames.size)
        assertEquals(4, ancFrames[0].version)
        assertEquals(VivoTwsCodec.CMD_SET_NOISE_MODE, ancFrames[0].cmd)
        assertEquals(0, ancFrames[0].payload[0].toInt())

        // Report frame parsing: [0x00, mode=2 (AMBIENT)]
        val ancReport = VivoTwsCodec.encodeFrame(4, VivoTwsCodec.VENDOR_VIVO, VivoTwsCodec.CMD_REPORT_NOISE_MODE, byteArrayOf(0x00, 0x02))
        val (repFrames, _) = VivoTwsCodec.parseFrames(ancReport)
        assertEquals(EarbudAncMode.AMBIENT, VivoTwsCodec.parseAncMode(repFrames[0]))

        // Air3 Pro ANC frame: v3 [mode=2 (AMBIENT), 0x04, 0x00]
        val air3Profile = VivoTwsCodec.detectProfile("vivo TWS Air3 Pro")
        val air3Bytes = VivoTwsCodec.buildSetAnc(EarbudAncMode.AMBIENT, air3Profile)
        val (air3Frames, _) = VivoTwsCodec.parseFrames(air3Bytes)
        assertEquals(3, air3Frames[0].version)
        assertEquals(2, air3Frames[0].payload[0].toInt())
    }
}
