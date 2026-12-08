package com.example

import com.example.engine.render.IsoVec3
import com.example.engine.render.IsometricProjection
import com.example.engine.render.ViewportRect
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class IsometricProjectionTest {

    @Test
    fun cameraBasisVectorsAreNormalizedAndMutuallyOrthogonal() {
        val right = IsometricProjection.right
        val rayDir = IsometricProjection.rayDir
        val up = IsometricProjection.up

        assertEquals(1f, right.length(), 1e-5f)
        assertEquals(1f, rayDir.length(), 1e-5f)
        assertEquals(1f, up.length(), 1e-5f)

        assertEquals(0f, right.dot(rayDir), 1e-5f)
        assertEquals(0f, right.dot(up), 1e-5f)
        assertEquals(0f, rayDir.dot(up), 1e-5f)

        // Right-handed frame: right x up == -rayDir
        val forwardToViewer = right.cross(up)
        assertEquals(-rayDir.x, forwardToViewer.x, 1e-5f)
        assertEquals(-rayDir.y, forwardToViewer.y, 1e-5f)
        assertEquals(-rayDir.z, forwardToViewer.z, 1e-5f)
    }

    @Test
    fun kotlinBasisMatchesSvdagShaderCameraUpVector() {
        // Equivalent to GLSL:
        // vec3 right = normalize(vec3(1.0, 0.0, -1.0));
        // vec3 rayDir = normalize(vec3(-1.0, -1.25, -1.0));
        // vec3 up = normalize(cross(-rayDir, right));
        val shaderRight = IsoVec3(1f, 0f, -1f).normalized()
        val shaderRayDir = IsoVec3(-1f, -1.25f, -1f).normalized()
        val shaderUp = (-shaderRayDir).cross(shaderRight).normalized()

        assertEquals(shaderRight.x, IsometricProjection.right.x, 1e-6f)
        assertEquals(shaderRight.y, IsometricProjection.right.y, 1e-6f)
        assertEquals(shaderRight.z, IsometricProjection.right.z, 1e-6f)

        assertEquals(shaderUp.x, IsometricProjection.up.x, 1e-6f)
        assertEquals(shaderUp.y, IsometricProjection.up.y, 1e-6f)
        assertEquals(shaderUp.z, IsometricProjection.up.z, 1e-6f)

        // Explicitly confirm world +Y up orientation (-0.4683, +0.7493, -0.4683)
        assertEquals(-0.4682929f, IsometricProjection.up.x, 1e-4f)
        assertEquals(0.7492686f, IsometricProjection.up.y, 1e-4f)
        assertEquals(-0.4682929f, IsometricProjection.up.z, 1e-4f)
        assertTrue("up.y must be positive so world elevation rises upward", IsometricProjection.up.y > 0f)
    }

    @Test
    fun worldToScreenAndScreenToWorldRoundTripAcrossOffCenterPositions() {
        val camX = 16f
        val camZ = 23f
        val viewW = 1280f
        val viewH = 720f

        val worldPoints = listOf(
            16f to 23f,
            4.5f to 4.5f,
            27.5f to 27.5f,
            8.25f to 19.75f,
            24.6f to 11.3f,
            12.0f to 6.0f
        )

        worldPoints.forEach { (wx, wz) ->
            val (sx, sy) = IsometricProjection.worldToComposeScreen(
                worldX = wx,
                worldY = IsometricProjection.GROUND_PLANE_Y,
                worldZ = wz,
                camX = camX,
                camZ = camZ,
                viewportW = viewW,
                viewportH = viewH
            )
            val (rtX, rtZ) = IsometricProjection.composeScreenToWorld(
                screenX = sx,
                screenY = sy,
                camX = camX,
                camZ = camZ,
                viewportW = viewW,
                viewportH = viewH
            )
            assertEquals("Round-trip X failed for ($wx, $wz)", wx, rtX, 1e-3f)
            assertEquals("Round-trip Z failed for ($wx, $wz)", wz, rtZ, 1e-3f)
        }
    }

    @Test
    fun roundTripHoldsAcrossMultipleAspectRatiosAndViewportDimensions() {
        val viewports = listOf(
            1280f to 720f,   // 16:9 landscape
            2400f to 1080f,  // 20:9 physical phone landscape (beyond 1920px FBO clamp)
            1080f to 2400f,  // 9:20 portrait
            1920f to 1200f,  // 16:10 tablet
            800f to 600f     // 4:3
        )
        val camX = 14.2f
        val camZ = 17.8f
        val testPoints = listOf(9.4f to 22.1f, 21.7f to 10.5f, 16.0f to 16.0f)

        viewports.forEach { (w, h) ->
            testPoints.forEach { (wx, wz) ->
                val (sx, sy) = IsometricProjection.worldToComposeScreen(
                    worldX = wx,
                    worldY = IsometricProjection.GROUND_PLANE_Y,
                    worldZ = wz,
                    camX = camX,
                    camZ = camZ,
                    viewportW = w,
                    viewportH = h
                )
                val (rtX, rtZ) = IsometricProjection.composeScreenToWorld(
                    screenX = sx,
                    screenY = sy,
                    camX = camX,
                    camZ = camZ,
                    viewportW = w,
                    viewportH = h
                )
                assertTrue("Viewport ${w}x${h} X error=${abs(wx - rtX)}", abs(wx - rtX) < 1e-3f)
                assertTrue("Viewport ${w}x${h} Z error=${abs(wz - rtZ)}", abs(wz - rtZ) < 1e-3f)
            }
        }
    }

    @Test
    fun roundTripHoldsAcrossDifferentCameraCenterPositions() {
        val cameraCenters = listOf(
            5.0f to 5.0f,
            16.0f to 23.0f,
            26.5f to 8.4f,
            11.1f to 25.9f
        )
        cameraCenters.forEach { (camX, camZ) ->
            val targetX = (camX + 3.2f).coerceIn(4.5f, 27.5f)
            val targetZ = (camZ - 2.7f).coerceIn(4.5f, 27.5f)
            val (sx, sy) = IsometricProjection.worldToComposeScreen(
                worldX = targetX,
                worldY = IsometricProjection.GROUND_PLANE_Y,
                worldZ = targetZ,
                camX = camX,
                camZ = camZ,
                viewportW = 2400f,
                viewportH = 1080f
            )
            val (rtX, rtZ) = IsometricProjection.composeScreenToWorld(
                screenX = sx,
                screenY = sy,
                camX = camX,
                camZ = camZ,
                viewportW = 2400f,
                viewportH = 1080f
            )
            assertEquals(targetX, rtX, 1e-3f)
            assertEquals(targetZ, rtZ, 1e-3f)
        }
    }

    @Test
    fun groundPlaneHeightOffsetIsAccountedForAccurately() {
        val camX = 16f
        val camZ = 23f
        val viewW = 1280f
        val viewH = 720f

        // Camera reference height (y = 1.8) projects to exact screen center
        val (camSx, camSy) = IsometricProjection.worldToComposeScreen(
            camX, IsometricProjection.CAMERA_REF_HEIGHT, camZ, camX, camZ, viewW, viewH
        )
        assertEquals(viewW * 0.5f, camSx, 1e-4f)
        assertEquals(viewH * 0.5f, camSy, 1e-4f)

        // Ground plane (y = 2.0) is above y = 1.8, so Compose screenY is smaller (higher on screen)
        val (gndSx, gndSy) = IsometricProjection.worldToComposeScreen(
            camX, IsometricProjection.GROUND_PLANE_Y, camZ, camX, camZ, viewW, viewH
        )
        assertEquals(viewW * 0.5f, gndSx, 1e-4f)
        assertTrue("Ground y=2.0 must project above camera ref y=1.8 in Compose Y-down", gndSy < camSy)

        // Round-trip at explicit custom ground heights (2.0 and 2.7)
        for (groundY in listOf(2.0f, 2.7f)) {
            val (sx, sy) = IsometricProjection.worldToComposeScreen(
                20.4f, groundY, 17.6f, camX, camZ, viewW, viewH
            )
            val (rtX, rtZ) = IsometricProjection.composeScreenToWorld(
                sx, sy, camX, camZ, viewW, viewH, groundY = groundY
            )
            assertEquals(20.4f, rtX, 1e-3f)
            assertEquals(17.6f, rtZ, 1e-3f)
        }
    }

    @Test
    fun viewportOffsetAndScaleMappingPreservesWorldTarget() {
        val hudRect = ViewportRect(width = 2300, height = 1040, windowX = 64, windowY = 40)
        val glRect = ViewportRect(width = 2400, height = 1080, windowX = 0, windowY = 0)
        val renderW = 1920
        val renderH = 864

        val worldX = 19.5f
        val worldZ = 18.25f
        val camX = 16f
        val camZ = 23f

        // Forward: world -> render -> glView -> hudView
        val (rx, ry) = IsometricProjection.worldToComposeScreen(
            worldX, IsometricProjection.GROUND_PLANE_Y, worldZ, camX, camZ, renderW.toFloat(), renderH.toFloat()
        )
        val (glVx, glVy) = IsometricProjection.scalePointToSize(rx, ry, renderW, renderH, glRect.width, glRect.height)
        val (hudX, hudY) = IsometricProjection.mapPointBetweenViewports(glVx, glVy, glRect, hudRect)

        // Inverse: hudView -> glView -> render -> world
        val (backGlVx, backGlVy) = IsometricProjection.mapPointBetweenViewports(hudX, hudY, hudRect, glRect)
        val (backRx, backRy) = IsometricProjection.scalePointToSize(backGlVx, backGlVy, glRect.width, glRect.height, renderW, renderH)
        val (rtX, rtZ) = IsometricProjection.composeScreenToWorld(
            backRx, backRy, camX, camZ, renderW.toFloat(), renderH.toFloat()
        )

        assertEquals(worldX, rtX, 1e-3f)
        assertEquals(worldZ, rtZ, 1e-3f)
    }

    @Test
    fun shaderRayIntersectionOnGroundPlaneMatchesComposeScreenToWorld() {
        val viewW = 2400f
        val viewH = 1080f
        val aspect = viewW / viewH
        val camX = 15.4f
        val camZ = 21.6f
        val uRight = IsometricProjection.right
        val uUp = IsometricProjection.up
        val uRayDir = IsometricProjection.rayDir
        val uCamRefY = IsometricProjection.CAMERA_REF_HEIGHT
        val uZoom = IsometricProjection.DEFAULT_ZOOM
        val uRayDistance = IsometricProjection.RAY_BACKTRACK_DISTANCE
        assertEquals(24f, uRayDistance, 1e-6f)

        val sampleScreenPoints = listOf(
            viewW * 0.5f to viewH * 0.5f,
            420f to 310f,
            1890f to 845f,
            960f to 220f
        )

        sampleScreenPoints.forEach { (sx, sy) ->
            val (kotlinWorldX, kotlinWorldZ) = IsometricProjection.composeScreenToWorld(
                screenX = sx,
                screenY = sy,
                camX = camX,
                camZ = camZ,
                viewportW = viewW,
                viewportH = viewH
            )

            // Exact GLSL SVDAG ray formula from SvdagGlRenderer
            val uvX = sx / viewW
            val uvY = (viewH - sy) / viewH
            val ndcX = (uvX * 2f - 1f) * aspect
            val ndcY = uvY * 2f - 1f

            val rayOrigX = camX + uRight.x * (ndcX * uZoom) + uUp.x * (ndcY * uZoom) - uRayDir.x * uRayDistance
            val rayOrigY = uCamRefY + uRight.y * (ndcX * uZoom) + uUp.y * (ndcY * uZoom) - uRayDir.y * uRayDistance
            val rayOrigZ = camZ + uRight.z * (ndcX * uZoom) + uUp.z * (ndcY * uZoom) - uRayDir.z * uRayDistance

            val t = (IsometricProjection.GROUND_PLANE_Y - rayOrigY) / uRayDir.y
            val hitX = rayOrigX + uRayDir.x * t
            val hitZ = rayOrigZ + uRayDir.z * t

            assertEquals("GLSL ray hit X mismatch for ($sx, $sy)", kotlinWorldX, hitX, 1e-3f)
            assertEquals("GLSL ray hit Z mismatch for ($sx, $sy)", kotlinWorldZ, hitZ, 1e-3f)
        }
    }
}
