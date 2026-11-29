package fr.juno2.kiadiag

import fr.juno2.kiadiag.obd.BatteryMonitor
import fr.juno2.kiadiag.obd.Chrono
import fr.juno2.kiadiag.obd.DtcKind
import fr.juno2.kiadiag.obd.EcuDef
import fr.juno2.kiadiag.obd.Ecus
import fr.juno2.kiadiag.obd.Elm327
import fr.juno2.kiadiag.obd.ObdParser
import fr.juno2.kiadiag.obd.Pids
import fr.juno2.kiadiag.obd.SimulatedTransport
import fr.juno2.kiadiag.obd.TripStats
import fr.juno2.kiadiag.obd.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests du moteur de diagnostic (sans Android), lancés par GitHub à chaque modification. */
class ObdCoreTest {

    @Test fun decodageReponsesSimples() {
        assertTrue(ObdParser.pidData("410C1AF8", 0x0C)!!.contentEquals(intArrayOf(0x1A, 0xF8)))
        assertEquals(listOf("P0301", "P0171"), ObdParser.parseDtcs("4302030101 71", 3))
        assertTrue(ObdParser.parseDtcs("4300", 3).isEmpty())
        assertEquals("U0100", ObdParser.decodeDtc(0xC1, 0x00))
        assertEquals(12.4, ObdParser.parseVoltage("12.4V")!!, 0.001)
    }

    @Test fun decodageMultiTrames() {
        assertEquals(listOf("P0301", "P0171", "P0234", "P0420"), ObdParser.parseDtcs("00A\n0:43040301017102\n1:340420", 3))
        val uds = ObdParser.parseUdsDtcs("00B\n0:5902FF523513\n1:0BC1218708")!!
        assertEquals(listOf("C1235", "U0121"), uds.map { it.code })
        assertEquals(0x7E9, ObdParser.firstResponseHeader("7E9027E00"))
    }

    @Test fun reconnaissanceVin() {
        assertEquals(Vehicle.KIA_XCEED, Vehicle.fromVin("U5YH2G14GPL123456"))
        assertEquals(Vehicle.TOYOTA_YARIS_CROSS, Vehicle.fromVin("VNKKBAC3X0A123456"))
        assertNull(Vehicle.fromVin("WVWZZZ1KZAW000001"))
    }

    @Test fun simulateurBoutEnBout() {
        val t = SimulatedTransport(Vehicle.KIA_XCEED).also { it.open() }
        val e = Elm327(t)
        e.initialize()
        assertTrue(e.supportedPids().containsAll(Pids.all.map { it.pid }))
        assertEquals("SIMULATEUR0XCEED1", e.readVin())
        assertEquals(listOf("P0301"), e.readDtcs(DtcKind.STORED).map { it.code })
        assertNotNull(e.readFreezeFrame(e.supportedPids()))
        val abs = e.scanEcu(EcuDef(0x7D1, "ABS"))
        assertEquals(listOf("C1235-13"), abs.dtcs.map { it.code })
        e.resetToBroadcast()
        assertTrue(e.clearDtcs())
        assertTrue(e.readDtcs(DtcKind.STORED).isEmpty())
        assertNotNull(e.queryPid(Pids.RPM))
    }

    @Test fun scanCompletTrouveCalculateurInconnu() {
        val t = SimulatedTransport(Vehicle.KIA_XCEED).also { it.open() }
        val e = Elm327(t)
        e.initialize()
        e.beginProbe()
        val found = Ecus.fullRange.mapNotNull { a -> e.probe(a)?.let { a } }
        e.endProbe()
        assertTrue(0x7A6 in found)
        assertTrue(0x7D1 in found)
    }

    @Test fun batterieDemarrageEtStopStart() {
        val m = BatteryMonitor()
        var t = 0L
        val events = mutableListOf<BatteryMonitor.CrankEvent>()
        fun s(rpm: Double?, sp: Double?, v: Double?) { t += 100; m.onSample(t, rpm, sp, v)?.let { events += it } }
        repeat(40) { s(0.0, 0.0, 12.6) }
        repeat(5) { s(null, null, 9.8) }
        s(800.0, 0.0, 13.5)
        repeat(40) { s(800.0, 0.0, 14.1) }
        repeat(50) { s(1500.0, 50.0, 14.1) }
        repeat(80) { s(0.0, 0.0, 12.3) }
        repeat(3) { s(null, null, 10.6) }
        repeat(40) { s(850.0, 5.0, 14.0) }
        assertEquals(2, events.size)
        assertEquals(BatteryMonitor.Kind.START, events[0].kind)
        assertEquals(BatteryMonitor.Health.FAIR, events[0].health)
        assertEquals(BatteryMonitor.Kind.STOP_START, events[1].kind)
        assertEquals(BatteryMonitor.Health.GOOD, events[1].health)
    }

    @Test fun chrono0a100() {
        val c = Chrono(Chrono.Mode.ZERO_100)
        var t = 0L
        for (v in listOf(0.0, 0.0, 0.0, 5.0, 15.0, 30.0, 45.0, 60.0, 72.0, 84.0, 95.0, 104.0)) { t += 900; c.onSpeed(t, v) }
        assertEquals(Chrono.State.DONE, c.state)
        assertEquals(7.6, c.resultSeconds!!, 0.2)
    }

    @Test fun statistiquesTrajet() {
        val ts = TripStats()
        var t = 0L
        repeat(600) { t += 1000; ts.add(t, 90.0, 2200.0, 40.0, 5.4, 90.0) }
        assertEquals(15.0, ts.distanceKm, 0.1)
        assertEquals(6.0, ts.avgConsumption!!, 0.1)
        assertEquals(100, ts.ecoScore)
    }
}
