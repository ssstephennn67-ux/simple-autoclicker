package com.simple.autoclicker

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class AimResult(
    val activeSlot: Int,
    val activeXNorm: Float,
    val activeYNorm: Float,
    val targetXNorm: Float,
    val targetYNorm: Float,
    val shotAngleRad: Float,
    val pullAngleRad: Float,
    val confidence: Float
)

object MonsterStrikeVision {

    private const val COARSE_STEP = 3
    private const val FINE_RADIUS = 3
    private const val MIN_MATCH_SCORE = 0.42f
    private const val MIN_STDDEV = 10f
    private const val MAX_PEAKS_PER_TEMPLATE = 6
    private const val DUPLICATE_ZNCC_THRESHOLD = 0.88f
    private val TEMPLATE_SCALES = floatArrayOf(1.0f, 0.85f)

    private data class ScaledTemplate(
        val scale: Float,
        val offsetsX: IntArray,
        val offsetsY: IntArray,
        val normR: FloatArray,
        val normG: FloatArray,
        val normB: FloatArray,
        val coarseIndices: IntArray,
        val invSqrtLenFull: Float,
        val invSqrtLenCoarse: Float
    )

    private data class SlotTemplate(
        val slot: Int,
        val cardBorderScore: Float,
        val variants: List<ScaledTemplate>,
        val coreRef: ScaledTemplate
    )

    private data class CandidatePeak(
        val slot: Int,
        val x: Int,
        val y: Int,
        val score: Float
    )

    private data class AssignedMatch(
        val slot: Int,
        val x: Int,
        val y: Int,
        val score: Float,
        val ringScore: Float
    )

    fun analyzeFrame(pixels: IntArray, width: Int, height: Int): AimResult? {
        if (width < 60 || height < 80 || pixels.size < width * height) {
            return null
        }

        // 1. Strip dark uniform letterbox bars
        val (frameTop, frameBottom) = detectActiveVerticalBounds(pixels, width, height)
        val frameH = frameBottom - frameTop
        if (frameH < 60) return null

        // 2. Locate HP bar to anchor battle arena & bottom 4 ally card strip
        val hpY = detectHpBarRow(pixels, width, frameTop, frameBottom)
        val arenaTop: Int
        val arenaBottom: Int
        val cardCenterY: Int
        if (hpY != null) {
            arenaBottom = (hpY - 0.03f * width).toInt()
            arenaTop = max(
                frameTop + (0.12f * frameH).toInt(),
                arenaBottom - (1.12f * width).toInt()
            )
            cardCenterY = (hpY + 0.135f * width).toInt().coerceIn(
                hpY + (0.06f * width).toInt(),
                frameBottom - (0.07f * width).toInt()
            )
        } else {
            arenaTop = frameTop + (0.15f * frameH).toInt()
            arenaBottom = frameTop + (0.74f * frameH).toInt()
            cardCenterY = frameTop + (0.86f * frameH).toInt()
        }

        val r = (0.052f * width).toInt().coerceIn(6, 18)
        if (arenaBottom - arenaTop <= r * 2 + 2) return null

        // 3. Extract 4 bottom ally templates and card highlight scores
        val templates = ArrayList<SlotTemplate>(4)
        for (slot in 0..3) {
            val slotCx = (((slot + 0.5f) * width) / 4f).roundToInt()
            val tpl = extractSlotTemplate(pixels, width, height, slot, slotCx, cardCenterY, r)
            if (tpl != null) {
                templates.add(tpl)
            }
        }
        if (templates.size < 2) return null

        // 4. Coarse-to-fine circular ZNCC template matching in the battle arena
        val marginX = max(r + 1, (0.04f * width).toInt())
        val minX = marginX
        val maxX = width - marginX - 1
        val minY = arenaTop + r
        val maxY = arenaBottom - r
        if (maxX <= minX || maxY <= minY) return null

        val nmsDist = max(r * 1.4f, 0.085f * width)
        val nmsDistSq = nmsDist * nmsDist
        val allCandidates = ArrayList<CandidatePeak>()

        for (tpl in templates) {
            val peaks = ArrayList<CandidatePeak>()
            for (y in minY..maxY step COARSE_STEP) {
                for (x in minX..maxX step COARSE_STEP) {
                    var bestScore = -1f
                    for (variant in tpl.variants) {
                        val score = computeZncc(pixels, width, x, y, variant, coarse = true)
                        if (score > bestScore) bestScore = score
                    }
                    if (bestScore >= MIN_MATCH_SCORE) {
                        peaks.add(CandidatePeak(tpl.slot, x, y, bestScore))
                    }
                }
            }
            peaks.sortByDescending { it.score }
            val keptCoarse = suppressNonMax(peaks, nmsDistSq, MAX_PEAKS_PER_TEMPLATE)

            // Refine each coarse peak with 1px fine search across full disk
            val refined = ArrayList<CandidatePeak>(keptCoarse.size)
            for (peak in keptCoarse) {
                var bestX = peak.x
                var bestY = peak.y
                var bestScore = -1f
                val fxMin = max(minX, peak.x - FINE_RADIUS)
                val fxMax = min(maxX, peak.x + FINE_RADIUS)
                val fyMin = max(minY, peak.y - FINE_RADIUS)
                val fyMax = min(maxY, peak.y + FINE_RADIUS)
                for (fy in fyMin..fyMax) {
                    for (fx in fxMin..fxMax) {
                        var scoreHere = -1f
                        for (variant in tpl.variants) {
                            val s = computeZncc(pixels, width, fx, fy, variant, coarse = false)
                            if (s > scoreHere) scoreHere = s
                        }
                        if (scoreHere > bestScore) {
                            bestScore = scoreHere
                            bestX = fx
                            bestY = fy
                        }
                    }
                }
                if (bestScore >= MIN_MATCH_SCORE) {
                    refined.add(CandidatePeak(tpl.slot, bestX, bestY, bestScore))
                }
            }
            refined.sortByDescending { it.score }
            allCandidates.addAll(suppressNonMax(refined, nmsDistSq, MAX_PEAKS_PER_TEMPLATE))
        }

        // 5. Greedy unique assignment across ally slots (supports duplicate/艦隊 teams)
        allCandidates.sortByDescending { it.score }
        val uniqueDist = max(r * 1.3f, 0.08f * width)
        val uniqueDistSq = uniqueDist * uniqueDist
        val assignedSlots = HashSet<Int>()
        val assignedMatches = ArrayList<AssignedMatch>(4)

        for (cand in allCandidates) {
            if (cand.slot in assignedSlots) continue
            val collides = assignedMatches.any { existing ->
                val dx = (cand.x - existing.x).toFloat()
                val dy = (cand.y - existing.y).toFloat()
                dx * dx + dy * dy < uniqueDistSq
            }
            if (!collides) {
                val ringScore = computeArenaRingScore(pixels, width, height, cand.x, cand.y, r)
                assignedMatches.add(AssignedMatch(cand.slot, cand.x, cand.y, cand.score, ringScore))
                assignedSlots.add(cand.slot)
                if (assignedMatches.size == templates.size) break
            }
        }

        if (assignedMatches.size < 2) return null

        // 6. Pick active ally (A) using card border glow + arena turn ring (duplicate-aware)
        val templateBySlot = templates.associateBy { it.slot }
        val matchedWithCard = assignedMatches.map { match ->
            val cardScore = templateBySlot[match.slot]?.cardBorderScore ?: 0f
            Pair(match, cardScore)
        }
        val topCardScore = matchedWithCard.maxOf { it.second }
        val topSlotPair = matchedWithCard.maxByOrNull { it.second } ?: return null
        val topRef = templateBySlot[topSlotPair.first.slot]?.coreRef

        // Group visually identical portraits (duplicate characters / 艦隊)
        val duplicateGroup = if (topRef != null) {
            matchedWithCard.filter { (match, _) ->
                val otherRef = templateBySlot[match.slot]?.coreRef
                match.slot == topSlotPair.first.slot ||
                    (otherRef != null && templateZncc(topRef, otherRef) > DUPLICATE_ZNCC_THRESHOLD)
            }
        } else {
            listOf(topSlotPair)
        }

        val activeMatch = if (duplicateGroup.size > 1) {
            // Identical portraits: rely on the glowing turn ring on the battle field
            duplicateGroup.maxByOrNull { (match, cardScore) ->
                match.ringScore + cardScore * 0.05f
            }?.first ?: topSlotPair.first
        } else {
            // Unique top card: break very close card-highlight ties using arena ring glow
            val closeCardCandidates = matchedWithCard.filter { (_, cardScore) ->
                topCardScore - cardScore <= 0.06f
            }
            closeCardCandidates.maxByOrNull { (match, cardScore) ->
                cardScore + match.ringScore * 0.6f
            }?.first ?: topSlotPair.first
        }

        // 7. Choose nearest teammate B != A
        val minTeammateDist = 0.06f * width
        val minTeammateDistSq = minTeammateDist * minTeammateDist
        val targetMatch = assignedMatches
            .filter { it !== activeMatch }
            .map { cand ->
                val dx = (cand.x - activeMatch.x).toFloat()
                val dy = (cand.y - activeMatch.y).toFloat()
                Pair(cand, dx * dx + dy * dy)
            }
            .filter { (_, distSq) -> distSq >= minTeammateDistSq }
            .minByOrNull { (_, distSq) -> distSq }
            ?.first ?: return null

        val shotAngle = atan2(
            (targetMatch.y - activeMatch.y).toDouble(),
            (targetMatch.x - activeMatch.x).toDouble()
        )
        val pullAngle = normalizeAngle(shotAngle + PI)
        val confidence = min(activeMatch.score, targetMatch.score).coerceIn(0f, 1f)

        return AimResult(
            activeSlot = activeMatch.slot,
            activeXNorm = activeMatch.x.toFloat() / width.toFloat(),
            activeYNorm = activeMatch.y.toFloat() / height.toFloat(),
            targetXNorm = targetMatch.x.toFloat() / width.toFloat(),
            targetYNorm = targetMatch.y.toFloat() / height.toFloat(),
            shotAngleRad = shotAngle.toFloat(),
            pullAngleRad = pullAngle.toFloat(),
            confidence = confidence
        )
    }

    private fun detectActiveVerticalBounds(pixels: IntArray, width: Int, height: Int): Pair<Int, Int> {
        var top = 0
        while (top < height / 3 && isDarkUniformRow(pixels, width, top)) {
            top += 1
        }
        var bottom = height
        while (bottom > height * 2 / 3 && isDarkUniformRow(pixels, width, bottom - 1)) {
            bottom -= 1
        }
        return Pair(top, bottom)
    }

    private fun isDarkUniformRow(pixels: IntArray, width: Int, y: Int): Boolean {
        val rowOffset = y * width
        var sum = 0f
        var maxLuma = 0
        var count = 0
        for (x in 0 until width step 2) {
            val c = pixels[rowOffset + x]
            val luma = (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10
            sum += luma
            if (luma > maxLuma) maxLuma = luma
            count += 1
        }
        val mean = if (count > 0) sum / count else 0f
        return mean < 12f && maxLuma < 28
    }

    private fun detectHpBarRow(
        pixels: IntArray,
        width: Int,
        frameTop: Int,
        frameBottom: Int
    ): Int? {
        val frameH = frameBottom - frameTop
        val startY = frameTop + (0.60f * frameH).toInt()
        val endY = (frameTop + (0.88f * frameH).toInt()).coerceAtMost(frameBottom - 1)
        val startX = (0.18f * width).toInt()
        val endX = (0.92f * width).toInt().coerceAtMost(width - 1)
        val span = (endX - startX + 1).coerceAtLeast(1)
        val threshold = (0.25f * span).toInt()

        var bestRow = -1
        var bestCount = 0
        for (y in startY..endY) {
            val rowOffset = y * width
            var count = 0
            for (x in startX..endX) {
                val c = pixels[rowOffset + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val isGreenHp = g > 140 && (g - r) > 35 && (g - b) > 35
                val isLowHp = r > 180 && b < 70 && (r - b) > 100
                if (isGreenHp || isLowHp) {
                    count += 1
                }
            }
            if (count > bestCount) {
                bestCount = count
                bestRow = y
            }
        }
        return if (bestCount >= threshold && bestRow >= 0) bestRow else null
    }

    private fun extractSlotTemplate(
        pixels: IntArray,
        width: Int,
        height: Int,
        slot: Int,
        cx: Int,
        cy: Int,
        baseRadius: Int
    ): SlotTemplate? {
        if (cx - baseRadius < 0 || cx + baseRadius >= width || cy - baseRadius < 0 || cy + baseRadius >= height) {
            return null
        }

        val variants = ArrayList<ScaledTemplate>(TEMPLATE_SCALES.size)
        for (scale in TEMPLATE_SCALES) {
            val scaledR = max(5, (baseRadius * scale).roundToInt())
            val offsX = ArrayList<Int>()
            val offsY = ArrayList<Int>()
            val valsR = ArrayList<Float>()
            val valsG = ArrayList<Float>()
            val valsB = ArrayList<Float>()
            val coarseIdx = ArrayList<Int>()

            val rSq = scaledR * scaledR
            for (dy in -scaledR..scaledR) {
                for (dx in -scaledR..scaledR) {
                    if (dx * dx + dy * dy <= rSq) {
                        // Sample from original bottom portrait scaled uniformly by (1 / scale)
                        val srcX = (cx + dx / scale).roundToInt().coerceIn(0, width - 1)
                        val srcY = (cy + dy / scale).roundToInt().coerceIn(0, height - 1)
                        val c = pixels[srcY * width + srcX]
                        val idx = offsX.size
                        offsX.add(dx)
                        offsY.add(dy)
                        valsR.add(((c shr 16) and 0xFF).toFloat())
                        valsG.add(((c shr 8) and 0xFF).toFloat())
                        valsB.add((c and 0xFF).toFloat())
                        if ((dx and 1) == 0 && (dy and 1) == 0) {
                            coarseIdx.add(idx)
                        }
                    }
                }
            }

            val n = offsX.size
            if (n < 16) continue
            val normR = normalizeChannel(valsR) ?: continue
            val normG = normalizeChannel(valsG) ?: continue
            val normB = normalizeChannel(valsB) ?: continue

            val meanStd = (channelStd(valsR) + channelStd(valsG) + channelStd(valsB)) / 3f
            if (meanStd < MIN_STDDEV) {
                return null
            }

            variants.add(
                ScaledTemplate(
                    scale = scale,
                    offsetsX = offsX.toIntArray(),
                    offsetsY = offsY.toIntArray(),
                    normR = normR,
                    normG = normG,
                    normB = normB,
                    coarseIndices = if (coarseIdx.size >= 8) coarseIdx.toIntArray() else IntArray(n) { it },
                    invSqrtLenFull = 1f / n.toFloat(),
                    invSqrtLenCoarse = 1f / max(1, coarseIdx.size).toFloat()
                )
            )
        }

        if (variants.isEmpty()) return null
        val borderScore = computeCardBorderScore(pixels, width, height, cx, cy, baseRadius)
        return SlotTemplate(
            slot = slot,
            cardBorderScore = borderScore,
            variants = variants,
            coreRef = variants.first()
        )
    }

    private fun channelStd(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        var sum = 0.0
        for (v in values) sum += v
        val mean = sum / values.size
        var varSum = 0.0
        for (v in values) {
            val d = v - mean
            varSum += d * d
        }
        return sqrt(varSum / values.size).toFloat()
    }

    private fun normalizeChannel(values: List<Float>): FloatArray? {
        val n = values.size
        if (n == 0) return null
        var sum = 0.0
        for (v in values) sum += v
        val mean = (sum / n).toFloat()
        var normSq = 0.0
        val out = FloatArray(n)
        for (i in 0 until n) {
            val d = values[i] - mean
            out[i] = d
            normSq += d * d
        }
        val std = sqrt(normSq / n).toFloat()
        if (std < 1e-3f) {
            return FloatArray(n)
        }
        val invStd = 1f / std
        for (i in 0 until n) {
            out[i] *= invStd
        }
        return out
    }

    private fun computeZncc(
        pixels: IntArray,
        width: Int,
        cx: Int,
        cy: Int,
        tpl: ScaledTemplate,
        coarse: Boolean
    ): Float {
        val ox = tpl.offsetsX
        val oy = tpl.offsetsY
        val tr = tpl.normR
        val tg = tpl.normG
        val tb = tpl.normB

        val indices = if (coarse) tpl.coarseIndices else null
        val count = indices?.size ?: ox.size
        if (count == 0) return -1f

        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        var sumR2 = 0f
        var sumG2 = 0f
        var sumB2 = 0f
        var dotR = 0f
        var dotG = 0f
        var dotB = 0f

        if (indices != null) {
            for (idx in indices) {
                val c = pixels[(cy + oy[idx]) * width + (cx + ox[idx])]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                sumR += r
                sumG += g
                sumB += b
                sumR2 += r * r
                sumG2 += g * g
                sumB2 += b * b
                dotR += r * tr[idx]
                dotG += g * tg[idx]
                dotB += b * tb[idx]
            }
        } else {
            for (i in 0 until count) {
                val c = pixels[(cy + oy[i]) * width + (cx + ox[i])]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                sumR += r
                sumG += g
                sumB += b
                sumR2 += r * r
                sumG2 += g * g
                sumB2 += b * b
                dotR += r * tr[i]
                dotG += g * tg[i]
                dotB += b * tb[i]
            }
        }

        val invN = if (coarse) tpl.invSqrtLenCoarse else tpl.invSqrtLenFull
        val stdR = sqrt(max(0f, sumR2 * invN - (sumR * invN) * (sumR * invN)))
        val stdG = sqrt(max(0f, sumG2 * invN - (sumG * invN) * (sumG * invN)))
        val stdB = sqrt(max(0f, sumB2 * invN - (sumB * invN) * (sumB * invN)))

        var total = 0f
        var channels = 0
        if (stdR > 4f) {
            total += (dotR * invN) / stdR
            channels += 1
        }
        if (stdG > 4f) {
            total += (dotG * invN) / stdG
            channels += 1
        }
        if (stdB > 4f) {
            total += (dotB * invN) / stdB
            channels += 1
        }
        return if (channels > 0) total / channels else -1f
    }

    private fun templateZncc(a: ScaledTemplate, b: ScaledTemplate): Float {
        val n = min(a.normR.size, b.normR.size)
        if (n == 0) return 0f
        var sum = 0f
        for (i in 0 until n) {
            sum += a.normR[i] * b.normR[i] + a.normG[i] * b.normG[i] + a.normB[i] * b.normB[i]
        }
        return sum / (n * 3f)
    }

    private fun computeCardBorderScore(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Int,
        cy: Int,
        r: Int
    ): Float {
        val inner = (r * 1.15f).roundToInt()
        val outer = (r * 1.65f).roundToInt()
        val xMin = max(0, cx - outer)
        val xMax = min(width - 1, cx + outer)
        val yMin = max(0, cy - outer)
        val yMax = min(height - 1, cy + outer)

        var scoreSum = 0f
        var count = 0
        for (y in yMin..yMax) {
            val dyAbs = kotlin.math.abs(y - cy)
            val rowOffset = y * width
            for (x in xMin..xMax) {
                val dxAbs = kotlin.math.abs(x - cx)
                val maxDist = max(dxAbs, dyAbs)
                if (maxDist in inner..outer) {
                    val c = pixels[rowOffset + x]
                    val red = (c shr 16) and 0xFF
                    val green = (c shr 8) and 0xFF
                    val blue = c and 0xFF
                    val luma = (red * 0.3f + green * 0.59f + blue * 0.11f) / 255f
                    val gold = if (red > 170 && green > 140 && blue < 150) 0.45f else 0f
                    val cyan = if (green > 170 && blue > 170 && red < 160) 0.45f else 0f
                    scoreSum += luma + gold + cyan
                    count += 1
                }
            }
        }
        return if (count > 0) scoreSum / count else 0f
    }

    private fun computeArenaRingScore(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Int,
        cy: Int,
        r: Int
    ): Float {
        val inner = r * 1.08f
        val outer = r * 1.50f
        val innerSq = inner * inner
        val outerSq = outer * outer
        val outerInt = outer.roundToInt()
        val xMin = max(0, cx - outerInt)
        val xMax = min(width - 1, cx + outerInt)
        val yMin = max(0, cy - outerInt)
        val yMax = min(height - 1, cy + outerInt)

        var sum = 0f
        var count = 0
        for (y in yMin..yMax) {
            val dy = (y - cy).toFloat()
            val dySq = dy * dy
            val rowOffset = y * width
            for (x in xMin..xMax) {
                val dx = (x - cx).toFloat()
                val dSq = dx * dx + dySq
                if (dSq in innerSq..outerSq) {
                    val c = pixels[rowOffset + x]
                    val red = (c shr 16) and 0xFF
                    val green = (c shr 8) and 0xFF
                    val blue = c and 0xFF
                    val luma = (red * 0.3f + green * 0.59f + blue * 0.11f) / 255f
                    val bright = if (luma > 0.72f) 0.5f else 0f
                    val warmGlow = if (red > 190 && green > 155 && blue < 150) 0.55f else 0f
                    val cyanGlow = if (green > 175 && blue > 180) 0.55f else 0f
                    sum += luma + bright + max(warmGlow, cyanGlow)
                    count += 1
                }
            }
        }
        return if (count > 0) sum / count else 0f
    }

    private fun suppressNonMax(
        sortedPeaks: List<CandidatePeak>,
        minDistSq: Float,
        limit: Int
    ): List<CandidatePeak> {
        val kept = ArrayList<CandidatePeak>(limit)
        for (peak in sortedPeaks) {
            val tooClose = kept.any { existing ->
                val dx = (peak.x - existing.x).toFloat()
                val dy = (peak.y - existing.y).toFloat()
                dx * dx + dy * dy < minDistSq
            }
            if (!tooClose) {
                kept.add(peak)
                if (kept.size >= limit) break
            }
        }
        return kept
    }

    private fun normalizeAngle(angleRad: Double): Double {
        var a = angleRad
        while (a > PI) a -= 2.0 * PI
        while (a <= -PI) a += 2.0 * PI
        return a
    }
}
