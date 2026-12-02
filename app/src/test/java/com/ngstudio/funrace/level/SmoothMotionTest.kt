package com.ngstudio.funrace.level

import com.ngstudio.funrace.game.RaceController
import com.ngstudio.funrace.game.sim.Mode
import com.ngstudio.funrace.game.sim.RaceRules
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The simulation runs at a fixed 60 steps a second while phones draw at 60, 90 or 120 Hz with a
 * millisecond or two of wobble. Drawing the latest step as is makes racers stand still one frame and
 * jump two steps the next (the "jiggle" seen on the Samsung). Drawing blends the last two steps
 * (Racer.ps/pd/py and RaceController.renderAlpha), so a runner moves the same distance every frame.
 */
class SmoothMotionTest {
    private val step = RaceController.SIM_DT

    /** Plays [seconds] of a race at the given frame times; returns per-frame (drawn, stepped) movement for a steady runner. */
    private fun run(frameDt: (Int) -> Float, seconds: Float): List<Triple<Float, Float, Float>> {
        val sim = LevelBuilder.createSim(LevelBuilder.build(LevelRepository.get(3)), RaceRules())
        sim.autopilot = true
        sim.started = true
        val p = sim.player
        var accum = 0f
        var t = 0f
        var frame = 0
        var lastDrawn = Float.NaN
        var lastStepped = Float.NaN
        var lastSpeed = 0f
        val out = ArrayList<Triple<Float, Float, Float>>()
        while (t < seconds) {
            val dt = frameDt(frame++)
            t += dt
            // the same fixed-step loop as RaceController.update
            accum += dt
            var steps = 0
            while (accum >= step && steps < 4) { sim.step(step); accum -= step; steps++ }
            if (steps == 4) accum = 0f
            val a = (accum / step).coerceIn(0f, 1f)
            val drawn = if (p.ps.isNaN()) p.s else p.ps + (p.s - p.ps) * a
            // only frames where the player runs on, at a steady pace
            val steady = p.mode == Mode.RUN && p.speed > 3f && abs(p.speed - lastSpeed) < 0.05f
            if (steady && !lastDrawn.isNaN()) out += Triple(drawn - lastDrawn, p.s - lastStepped, p.speed * dt)
            lastDrawn = drawn; lastStepped = p.s; lastSpeed = p.speed
        }
        return out
    }

    @Test
    fun runnersMoveEvenlyOnA90HzScreen() {
        val frames = run({ 1f / 90f }, 20f)
        assertTrue("not enough steady running to measure (${frames.size})", frames.size > 200)
        // stepped positions stand still on every third frame at 90 Hz: that is the jiggle
        assertTrue("the test should see the stepping problem", frames.count { it.second == 0f } > frames.size / 5)
        // blended positions move every frame by the distance actually run in that frame
        val off = frames.count { abs(it.first - it.third) > it.third * 0.2f }
        assertTrue("$off of ${frames.size} frames moved unevenly", off <= frames.size / 50)
    }

    @Test
    fun runnersMoveEvenlyWhenFrameTimesWobble() {
        // the Samsung's measured frame gaps: 15.4 to 18.6 ms around 60 frames a second
        val wobble = floatArrayOf(0.0154f, 0.0186f, 0.0162f, 0.0171f, 0.0158f, 0.0175f, 0.0166f, 0.0169f)
        val frames = run({ wobble[it % wobble.size] }, 20f)
        assertTrue(frames.size > 200)
        assertTrue("stepped positions should show stalls and double steps", frames.count { it.second == 0f } > 10)
        val stalls = frames.count { it.first <= 0f }
        assertTrue("$stalls frames stood still while running", stalls == 0)
    }
}
