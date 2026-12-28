package dev.watchtracker.ui.components

import dev.watchtracker.ui.components.CameraPermission.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraPermissionTest {
    @Test fun eachTapChecksTheCurrentGrant() {
        val camera = CameraPermission()
        assertEquals(Action.Capture, camera.tap(granted = true))
        assertEquals(Action.Request, camera.tap(granted = false))
        assertEquals(Action.Denied, camera.result(granted = true, stillGranted = false))
        assertEquals(Action.Capture, camera.tap(granted = true))
    }

    @Test fun duplicateTapsAndUnsolicitedOrReplayedResultsDoNotOpenCamera() {
        val camera = CameraPermission()
        assertEquals(Action.Ignore, camera.result(granted = true, stillGranted = true))
        assertEquals(Action.Request, camera.tap(granted = false))
        assertEquals(Action.Ignore, camera.tap(granted = false))
        assertEquals(Action.Ignore, camera.tap(granted = true))
        assertEquals(Action.Capture, camera.result(granted = true, stillGranted = true))
        assertEquals(Action.Ignore, camera.result(granted = true, stillGranted = true))
    }

    @Test fun repeatedDenialsAndCancellationWaitForAnotherUserAction() {
        val camera = CameraPermission()
        repeat(2) {
            assertEquals(Action.Request, camera.tap(granted = false))
            assertEquals(Action.Denied, camera.result(granted = false, stillGranted = false))
            assertEquals(Action.Ignore, camera.result(granted = true, stillGranted = true))
        }
        assertEquals(Action.Request, camera.tap(granted = false))
        assertEquals(Action.Denied, camera.result(granted = false, stillGranted = true))
    }
}
