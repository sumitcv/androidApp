package com.local.cardashboard

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LogicTest {
    private fun fix(second: Int, speed: Double, latitude: Double = 28.6, accuracy: Float = 5f) = Fix(second * 1000L, latitude, 77.2, speed, accuracy)
    private val wall = 1_800_000_000_000L

    @Test fun steadyDriveGivesRightDistanceAndAverage() {
        val meter = TripMeter(); val trip = Trip()
        for (second in 0..3600) meter.add(fix(second, 60.0), trip, wall + second * 1000)
        assertEquals(60_000.0, trip.meters, 1.0); assertEquals(60.0, trip.averageSpeed!!, .01); assertEquals(60.0, trip.maxSpeed, 0.0)
    }
    @Test fun standingStillAddsNothing() {
        val meter = TripMeter(); val trip = Trip()
        for (second in 0..600) meter.add(fix(second, if (second % 2 == 0) 1.4 else .3), trip, wall)
        assertEquals(0.0, trip.meters, 0.0); assertEquals(0L, trip.movingMillis); assertNull(trip.averageSpeed); assertEquals(0.0, meter.speed, 0.0)
    }
    @Test fun oneWildReadingIsNotTheTopSpeedAndRoughOnesAreIgnored() {
        val meter = TripMeter(); val trip = Trip()
        meter.add(fix(0, 50.0), trip, wall); meter.add(fix(1, 190.0), trip, wall); meter.add(fix(2, 50.0), trip, wall)
        assertEquals(50.0, trip.maxSpeed, 0.0)
        assertFalse(meter.add(fix(3, 90.0, accuracy = 200f), trip, wall)); assertEquals(50.0, meter.speed, 0.0)
    }
    @Test fun tunnelUsesTheStraightLineAndAbsenceAddsNothing() {
        val meter = TripMeter(); val trip = Trip()
        meter.add(fix(0, 60.0), trip, wall); meter.add(fix(60, 60.0, 28.609), trip, wall)
        assertEquals(1000.8, trip.meters, 2.0)
        meter.pause(); meter.add(fix(600, 60.0, 28.7), trip, wall); assertEquals(1000.8, trip.meters, 2.0)
    }
    @Test fun aLongStopStartsANewTrip() {
        val meter = TripMeter(); val trip = Trip(5000.0, 600_000, 80.0, wall)
        meter.add(fix(0, 30.0), trip, wall + 3 * 3_600_000)
        assertEquals(0.0, trip.meters, 0.0); assertEquals(0.0, trip.maxSpeed, 0.0)
        val short = Trip(5000.0, 600_000, 80.0, wall); TripMeter().add(fix(0, 30.0), short, wall + 3_600_000); assertEquals(5000.0, short.meters, 0.0)
    }
    @Test fun fuelAverageLeavesOutTheOldestFill() {
        fun log(odometer: Double, litres: Double, type: String = "Petrol") = FuelLog(type, odometer, litres, 100.0, "", "2026-12-01T10:00")
        val summary = FuelSummary(listOf(log(10_000.0, 30.0), log(10_800.0, 40.0), log(10_400.0, 20.0), log(10_500.0, 9.0, "CNG")), "Petrol")
        assertEquals(800.0, summary.distance, 0.0); assertEquals(800.0 / 60, summary.average!!, .001); assertNull(FuelSummary(listOf(log(1.0, 2.0)), "Petrol").average)
    }
    @Test fun papersAreDueOnTheRightDays() {
        val today = LocalDate.of(2027, 1, 2); val car = Vehicle(1, Kind.Car, "Swift", "Petrol", 33, 33)
        fun due(days: Long, reminder: Int): Boolean { car.papers = mapOf(PaperKind.PUC to Paper(today.plusDays(days).toString(), "")); return getDuePapers(car, reminder, today).isNotEmpty() }
        assertTrue(due(15, 15)); assertFalse(due(16, 15)); assertTrue(due(30, 30)); assertTrue(due(-1, 15))
        assertEquals("1 day left", describePaper(PaperKind.PUC, 1)); assertEquals("Ends today", describePaper(PaperKind.PUC, 0)); assertEquals("Expired 1 day ago", describePaper(PaperKind.PUC, -1)); assertEquals("Overdue by 3 days", describePaper(PaperKind.Service, -3))
    }
    @Test fun everythingSavedComesBack() {
        val bike = Vehicle(7, Kind.Bike, "Scooty", "CNG", 28, 32).apply { limit = 60; isAutoVolume = true; trip = Trip(12.5, 99, 44.0, 5); fuelLogs = listOf(FuelLog("CNG", 1.5, 2.5, 3.5, "पंप", "2026-12-01T10:00")); papers = mapOf(PaperKind.Registration to Paper("2030-01-01", "HR 26")) }
        Store.vehicles = listOf(bike); Store.currentId = 7; Store.places = listOf(Place(3, PlaceKind.Food, "मिठाई", "a", "b", 28.123456, 77.5, "2026-12-01T10:00")); Store.home = Anchor("Saket, Delhi", 0.0, 0.0); Store.work = null; Store.palette = "ocean"; Store.isWarm = true; Store.reminderDays = 15
        val saved = Store.write().toString()
        Store.vehicles = emptyList(); Store.places = emptyList(); Store.home = null
        Store.read(JSONObject(saved)); assertEquals(saved, Store.write().toString())
        assertEquals("मिठाई", Store.places[0].name); assertEquals("HR 26", Store.current!!.papers[PaperKind.Registration]!!.note); assertEquals(28.123456, Store.places[0].latitude, 0.0)
    }
    @Test fun indianNumbersAndOrders() {
        assertEquals("1,25,000", formatNumber(125000.0)); assertEquals("48,210.5", formatNumber(48210.5)); assertEquals("999", formatNumber(999.0)); assertEquals("0", formatNumber(-.01)); assertEquals("1,000", formatNumber(999.97))
        assertEquals(Order.Home, readOrder("घर ले चलो")); assertEquals(Order.Pause, readOrder("गाना रोको")); assertEquals(Order.Play, readOrder("गाना चलाओ")); assertEquals(Order.Save, readOrder("यह जगह सेव करो")); assertEquals(Order.Fuel, readOrder("पेट्रोल पंप")); assertEquals(Order.Next, readOrder("अगला गाना")); assertNull(readOrder("शर्मा स्वीट्स"))
    }
}
