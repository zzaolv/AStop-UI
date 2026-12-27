package com.zeaolv.astop.designsystem.morph

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `DROPLET_BLOOM` 三阶段（弧面下垂滴落 -> 空中凝结正圆水球 -> 瞬间绽放目标弹窗）几何与内容过渡测试。 */
class DropletBloomGeometryTest {
    private val anchorTop = Rect(left = 200f, top = 120f, right = 340f, bottom = 160f)
    private val menuBelow = Rect(left = 180f, top = 168f, right = 420f, bottom = 388f)

    private val anchorBottom = Rect(left = 200f, top = 760f, right = 340f, bottom = 800f)
    private val menuAbove = Rect(left = 180f, top = 532f, right = 420f, bottom = 752f)

    private fun frame(p: Float) =
        LiquidMorphGeometry.computeDropletBloomRectAndRadius(anchorTop, menuBelow, 22f, p).first

    @Test
    fun dropletStaysCompactAndTextFadesInDuringExpansion() {
        val ball = frame(LiquidMorphGeometry.DROPLET_SPHERE_END)
        assertEquals(22f, ball.width, 0.01f)
        val (blur, alpha) = LiquidMorphGeometry.computeDropletContentTransition(0.65f)
        assertTrue(blur > 0f && alpha > 0f && alpha < 1f)
    }

    @Test
    fun bulgeGrowsIntoVerticalDropThenFallsBeforeBlooming() {
        val bulge = frame(0.04f)
        val drop = frame(LiquidMorphGeometry.DROPLET_DETACH_END)
        val ball = frame(LiquidMorphGeometry.DROPLET_SPHERE_END)
        assertTrue(bulge.top < anchorTop.bottom)
        assertTrue(bulge.bottom - anchorTop.bottom in 0f..bulge.width * 0.5f)
        var bottom = frame(0f).bottom
        for (step in 1..30) {
            val p = step / 100f
            val rect = frame(p)
            assertTrue(rect.bottom > bottom)
            bottom = rect.bottom
            val up =
                LiquidMorphGeometry.computeDropletBloomRectAndRadius(
                        anchorBottom,
                        menuAbove,
                        22f,
                        p,
                    )
                    .first
            assertEquals(bottom - anchorTop.bottom, anchorBottom.top - up.top, 0.001f)
        }
        assertTrue(drop.height > drop.width * 1.5f)
        assertEquals(anchorTop.center.x, drop.center.x, 0.01f)
        assertTrue(ball.center.y - drop.center.y > ball.height)
        val bloom = frame(0.75f)
        assertTrue(bloom.left < ball.left && bloom.right > ball.right)
        assertTrue(bloom.top < ball.top && bloom.bottom > ball.bottom)
    }

    @Test
    fun verticalSpeedIsContinuousAtDetachAndBloom() {
        val dt = 0.001f
        for (p in
            listOf(
                LiquidMorphGeometry.DROPLET_DETACH_END,
                LiquidMorphGeometry.DROPLET_SPHERE_END,
            )) {
            val before = frame(p).center.y - frame(p - dt).center.y
            val after = frame(p + dt).center.y - frame(p).center.y
            assertEquals(before, after, 0.02f)
        }
    }

    @Test
    fun phaseOneCreatesMetaballBridgeAtAnchorFlatEdge() {
        val (rect, _) =
            LiquidMorphGeometry.computeMorphRectAndRadius(
                spawnRect = anchorTop,
                spawnRadiusPx = 20f,
                targetRect = menuBelow,
                targetRadiusPx = 22f,
                progress = 0.14f,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        val k =
            LiquidMorphGeometry.computeMetaballK(
                progress = 0.14f,
                hostRect = anchorTop,
                currentRect = rect,
                maxKPx = 24f,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertTrue("Phase 1 should enable liquid bridge (k > 0), got $k", k > 0f)
        assertTrue(
            "Phase 1 should report bridging",
            LiquidMorphGeometry.isBridging(LiquidMorphMode.DROPLET_BLOOM, 0.14f),
        )
    }

    @Test
    fun phaseTwoFormsPerfectMidAirSphereWithDetachedBridge() {
        val (sphereRect, sphereRadius) =
            LiquidMorphGeometry.computeMorphRectAndRadius(
                spawnRect = anchorTop,
                spawnRadiusPx = 20f,
                targetRect = menuBelow,
                targetRadiusPx = 22f,
                progress = LiquidMorphGeometry.DROPLET_SPHERE_END,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertEquals(sphereRect.width, sphereRect.height, 0.05f)
        assertEquals(sphereRect.width * 0.5f, sphereRadius, 0.05f)
        assertTrue(
            "Sphere center should hover below anchor bottom",
            sphereRect.center.y > anchorTop.bottom,
        )
        assertTrue(
            "Sphere center should sit above menu center",
            sphereRect.center.y < menuBelow.center.y,
        )
        val k =
            LiquidMorphGeometry.computeMetaballK(
                progress = LiquidMorphGeometry.DROPLET_SPHERE_END,
                hostRect = anchorTop,
                currentRect = sphereRect,
                maxKPx = 24f,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertEquals(0f, k, 1e-4f)
    }

    @Test
    fun phaseThreeBloomsToExactTargetRectAndRadius() {
        val (finalRect, finalRadius) =
            LiquidMorphGeometry.computeMorphRectAndRadius(
                spawnRect = anchorTop,
                spawnRadiusPx = 20f,
                targetRect = menuBelow,
                targetRadiusPx = 22f,
                progress = 1f,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertEquals(menuBelow.left, finalRect.left, 0.05f)
        assertEquals(menuBelow.top, finalRect.top, 0.05f)
        assertEquals(menuBelow.right, finalRect.right, 0.05f)
        assertEquals(menuBelow.bottom, finalRect.bottom, 0.05f)
        assertEquals(22f, finalRadius, 0.05f)
    }

    @Test
    fun upwardDropletMirrorsAboveAnchorEdge() {
        val (sphereRect, sphereRadius) =
            LiquidMorphGeometry.computeMorphRectAndRadius(
                spawnRect = anchorBottom,
                spawnRadiusPx = 20f,
                targetRect = menuAbove,
                targetRadiusPx = 22f,
                progress = LiquidMorphGeometry.DROPLET_SPHERE_END,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertEquals(sphereRect.width, sphereRect.height, 0.05f)
        assertEquals(sphereRect.width * 0.5f, sphereRadius, 0.05f)
        assertTrue(
            "Upward sphere should detach above anchor top",
            sphereRect.center.y < anchorBottom.top,
        )
        assertTrue(
            "Upward sphere should stay below target center",
            sphereRect.center.y > menuAbove.center.y,
        )
    }

    @Test
    fun contentRemainsHiddenUntilSphereFormsThenSharpens() {
        val (_, alphaBefore) = LiquidMorphGeometry.computeDropletContentTransition(progress = 0.40f)
        val (_, alphaAtSphere) =
            LiquidMorphGeometry.computeDropletContentTransition(
                progress = LiquidMorphGeometry.DROPLET_SPHERE_END
            )
        val (blurAtEnd, alphaAtEnd) =
            LiquidMorphGeometry.computeDropletContentTransition(progress = 1f)

        assertEquals(0f, alphaBefore, 1e-4f)
        assertEquals(0f, alphaAtSphere, 1e-4f)
        assertEquals(0f, blurAtEnd, 1e-4f)
        assertEquals(1f, alphaAtEnd, 1e-4f)
    }

    @Test
    fun closingFadesContentBeforeReturningToEdge() {
        var previousAlpha = 1f
        for (i in 100 downTo 0) {
            val p = i / 100f
            val (_, alpha) = LiquidMorphGeometry.computeDropletContentTransition(p)
            assertTrue(alpha <= previousAlpha)
            if (p <= LiquidMorphGeometry.DROPLET_SPHERE_END) assertEquals(0f, alpha, 0.001f)
            previousAlpha = alpha
        }
    }

    @Test
    fun returningSphereKeepsItsDiameterAndMergesIntoEitherEdge() {
        val start = LiquidMorphGeometry.DROPLET_SPHERE_END
        val sphere = frame(start)
        var previous = sphere.center.y
        for (step in 54 downTo 0) {
            val p = step / 100f
            val (rect, radius) =
                LiquidMorphGeometry.computeDropletReturnRectAndRadius(
                    anchorTop,
                    menuBelow,
                    p,
                    start,
                )
            val (up, _) =
                LiquidMorphGeometry.computeDropletReturnRectAndRadius(
                    anchorBottom,
                    menuAbove,
                    p,
                    start,
                )
            assertEquals(sphere.width, rect.width, 0.001f)
            assertEquals(rect.width, rect.height, 0.001f)
            assertEquals(rect.width * 0.5f, radius, 0.001f)
            assertTrue(rect.center.y <= previous + 0.001f)
            assertEquals(rect.center.y - anchorTop.bottom, anchorBottom.top - up.center.y, 0.001f)
            if (step == 54) assertEquals(sphere.center.y, rect.center.y, 0.001f)
            if (step == 0) {
                assertEquals(anchorTop.bottom, rect.bottom, 0.001f)
                assertEquals(anchorBottom.top, up.top, 0.001f)
                assertEquals(anchorTop.center.x, rect.center.x, 0.001f)
            }
            previous = rect.center.y
        }
    }

    @Test
    fun cancellingDuringOpeningStartsAtCurrentOutline() {
        for (p in listOf(0.1f, 0.25f, 0.38f, 0.51f)) {
            val current = frame(p)
            val (rect, _) =
                LiquidMorphGeometry.computeDropletReturnRectAndRadius(anchorTop, menuBelow, p, p)
            assertEquals(current.left, rect.left, 0.001f)
            assertEquals(current.top, rect.top, 0.001f)
            assertEquals(current.right, rect.right, 0.001f)
            assertEquals(current.bottom, rect.bottom, 0.001f)
        }
    }

    @Test
    fun contactPatchSitsOnAnchorEdgeAndRetractsBeforeDetach() {
        val (patch, radius) =
            requireNotNull(
                LiquidMorphGeometry.computeDropletContactRectAndRadius(
                    spawn = anchorTop,
                    target = menuBelow,
                    p = 0.14f,
                )
            )
        assertTrue("Patch should straddle the anchor bottom edge", patch.top < anchorTop.bottom)
        assertTrue("Patch should extend below the edge", patch.bottom > anchorTop.bottom)
        assertTrue(
            "Patch must stay thin, not cover the anchor",
            patch.height < anchorTop.height * 0.5f,
        )
        assertEquals(patch.width, patch.height, 0.001f)
        assertEquals(patch.height * 0.5f, radius, 1e-3f)
        assertEquals(
            null,
            LiquidMorphGeometry.computeDropletContactRectAndRadius(
                spawn = anchorTop,
                target = menuBelow,
                p = LiquidMorphGeometry.DROPLET_CONTACT_END,
            ),
        )

        val (up, _) =
            requireNotNull(
                LiquidMorphGeometry.computeDropletContactRectAndRadius(
                    spawn = anchorBottom,
                    target = menuAbove,
                    p = 0.14f,
                )
            )
        assertTrue("Upward patch should straddle the top edge", up.bottom > anchorBottom.top)
        assertTrue("Upward patch should hang above the edge", up.top < anchorBottom.top)
    }

    @Test
    fun sphereIsPerfectlyRoundWhileHovering() {
        val (rect, radius) =
            LiquidMorphGeometry.computeMorphRectAndRadius(
                spawnRect = anchorTop,
                spawnRadiusPx = 20f,
                targetRect = menuBelow,
                targetRadiusPx = 22f,
                progress =
                    (LiquidMorphGeometry.DROPLET_SPHERE_SETTLED +
                        LiquidMorphGeometry.DROPLET_SPHERE_END) / 2f,
                mode = LiquidMorphMode.DROPLET_BLOOM,
            )
        assertEquals(rect.width, rect.height, 1e-3f)
        assertEquals(rect.width * 0.5f, radius, 1e-3f)
    }
}
