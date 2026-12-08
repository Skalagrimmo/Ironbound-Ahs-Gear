package com.example.engine.render

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Єдине джерело істини для ортонормальної ізометричної проєкції в Ironbound: Ash & Gear.
 *
 * Математична конвенція (права система координат, вісь +Y світу спрямована ВГОРУ):
 * - right  = normalize(+1, 0, -1)       ≈ (+0.70710677,  0.0,       -0.70710677)
 * - rayDir = normalize(-1, -1.25, -1)   ≈ (-0.52981294, -0.6622662, -0.52981294)
 * - up     = normalize(cross(-rayDir, right)) ≈ (-0.4682929, +0.7492686, -0.4682929)
 *
 * Погоджено з GLSL-шейдером SvdagGlRenderer та Y-up OrthographicCamera у LittleKt.
 */
data class IsoVec3(val x: Float, val y: Float, val z: Float) {
    operator fun unaryMinus(): IsoVec3 = IsoVec3(-x, -y, -z)

    fun dot(other: IsoVec3): Float = x * other.x + y * other.y + z * other.z

    fun cross(other: IsoVec3): IsoVec3 = IsoVec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): IsoVec3 {
        val len = length().coerceAtLeast(1e-6f)
        return IsoVec3(x / len, y / len, z / len)
    }
}

data class ViewportRect(
    val width: Int = 0,
    val height: Int = 0,
    val windowX: Int = 0,
    val windowY: Int = 0
) {
    val isValid: Boolean get() = width > 0 && height > 0
}

// REPAIR_HOOK: Єдине джерело істини для ізометричного базису та перетворень світ <-> екран (SVDAG, LittleKt, Compose HUD)
object IsometricProjection {
    const val CAMERA_REF_HEIGHT = 1.8f
    const val GROUND_PLANE_Y = 2.0f
    const val DEFAULT_ZOOM = 11.5f
    const val RAY_BACKTRACK_DISTANCE = 24f

    val right: IsoVec3 = IsoVec3(1f, 0f, -1f).normalized()
    val rayDir: IsoVec3 = IsoVec3(-1f, -1.25f, -1f).normalized()
    val up: IsoVec3 = (-rayDir).cross(right).normalized()

    fun scalePx(viewportHeight: Float, zoom: Float = DEFAULT_ZOOM): Float =
        (viewportHeight.coerceAtLeast(1f) * 0.5f) / zoom

    /**
     * Проєкція світової точки (worldX, worldY, worldZ) у піксельні координати LittleKt / OpenGL (Y-up: 0 знизу, height зверху).
     */
    fun worldToGlScreen(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        camX: Float,
        camZ: Float,
        viewportW: Float,
        viewportH: Float,
        zoom: Float = DEFAULT_ZOOM,
        camRefY: Float = CAMERA_REF_HEIGHT
    ): Pair<Float, Float> {
        val safeW = viewportW.coerceAtLeast(1f)
        val safeH = viewportH.coerceAtLeast(1f)
        val scale = scalePx(safeH, zoom)
        val dx = worldX - camX
        val dy = worldY - camRefY
        val dz = worldZ - camZ
        val sx = safeW * 0.5f + (dx * right.x + dy * right.y + dz * right.z) * scale
        val glY = safeH * 0.5f + (dx * up.x + dy * up.y + dz * up.z) * scale
        return sx to glY
    }

    /**
     * Проєкція світової точки у піксельні координати Jetpack Compose (Y-down: 0 зверху, height знизу).
     */
    fun worldToComposeScreen(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        camX: Float,
        camZ: Float,
        viewportW: Float,
        viewportH: Float,
        zoom: Float = DEFAULT_ZOOM,
        camRefY: Float = CAMERA_REF_HEIGHT
    ): Pair<Float, Float> {
        val safeH = viewportH.coerceAtLeast(1f)
        val (sx, glY) = worldToGlScreen(worldX, worldY, worldZ, camX, camZ, viewportW, safeH, zoom, camRefY)
        return sx to (safeH - glY)
    }

    /**
     * Зворотна проєкція піксельної точки Compose (Y-down) на горизонтальну площину землі y = groundY.
     */
    fun composeScreenToWorld(
        screenX: Float,
        screenY: Float,
        camX: Float,
        camZ: Float,
        viewportW: Float,
        viewportH: Float,
        groundY: Float = GROUND_PLANE_Y,
        zoom: Float = DEFAULT_ZOOM,
        camRefY: Float = CAMERA_REF_HEIGHT
    ): Pair<Float, Float> {
        val safeW = viewportW.coerceAtLeast(1f)
        val safeH = viewportH.coerceAtLeast(1f)
        val scale = scalePx(safeH, zoom)
        val px = (screenX - safeW * 0.5f) / scale
        val glY = safeH - screenY
        val py = (glY - safeH * 0.5f) / scale
        val dy = groundY - camRefY
        val pxGround = px - dy * right.y
        val pyGround = py - dy * up.y

        val det = right.x * up.z - right.z * up.x
        if (abs(det) < 1e-6f) return camX to camZ

        val dx = (pxGround * up.z - right.z * pyGround) / det
        val dz = (right.x * pyGround - pxGround * up.x) / det
        return (camX + dx) to (camZ + dz)
    }

    /**
     * Перетворює локальні координати з одного прямокутника вікна (наприклад, Compose HUD з урахуванням інсетів)
     * у локальні координати іншого (наприклад, GLSurfaceView) з масштабуванням при розбіжності розмірів.
     */
    fun mapPointBetweenViewports(
        x: Float,
        y: Float,
        source: ViewportRect,
        target: ViewportRect
    ): Pair<Float, Float> {
        if (!source.isValid || !target.isValid) return x to y
        val winX = source.windowX + x
        val winY = source.windowY + y
        val relX = winX - target.windowX
        val relY = winY - target.windowY
        return relX to relY
    }

    /**
     * Якщо рендер-буфер LittleKt має іншу піксельну роздільність ніж View (surface scaling),
     * масштабує локальні View-координати до простору рендер-в'юпорту (або назад).
     */
    fun scalePointToSize(
        x: Float,
        y: Float,
        fromW: Int,
        fromH: Int,
        toW: Int,
        toH: Int
    ): Pair<Float, Float> {
        if (fromW <= 0 || fromH <= 0 || toW <= 0 || toH <= 0) return x to y
        if (fromW == toW && fromH == toH) return x to y
        return (x * toW.toFloat() / fromW.toFloat()) to (y * toH.toFloat() / fromH.toFloat())
    }
}
