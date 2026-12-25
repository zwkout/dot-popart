package com.dotpopart.engine

import com.dotpopart.engine.toys.MeteorToy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

/**
 * Phone (3)（25×25）で変える値（速さ・大きさ・位置・数）を、(4a) Pro と並べて確かめる。
 * Phone (3) は実機で確かめていないので、期待値は docs/spec.md の 3.2 と、そこにない寸法は参照実装
 * （docs/prototype/toys.js）から取り、描かれたコマで測る。
 */
class BigMatrixTest {
    private val small = Geo.PHONE_4A_PRO
    private val big = Geo.PHONE_3
    private val geos = listOf(small, big)
    private val zone = ZoneId.of("Asia/Tokyo")
    private val noon = ZonedDateTime.of(2026, 9, 24, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun runner(id: String, geo: Geo, inputs: Inputs = Inputs(epochMillis = noon, zone = zone), values: Map<String, Float> = emptyMap(), seed: Int = 11) =
        ToyRunner(ToyCatalog[id]!!, geo, ToyCatalog[id]!!.params(values), inputs, Random(seed))

    private fun frame(r: ToyRunner) = FloatArray(r.geo.size).also { r.draw(it) }

    private fun near(v: Float, want: Double) = abs(v - want) < 1e-4

    /** 速さ「普通」の、1秒あたりのステップ数（spec 3.2。Phone (3) は盤面が広いぶん速い）。 */
    @Test
    fun stepRates() {
        val expected = mapOf(
            "pong" to (20.0 to 20 * 1.6), "othello" to (2.0 to 2 * 3.0), "life" to (5.0 to 5.0), "maze" to (10.0 to 10 * 2.0),
            "dodge" to (9.0 to 9 * 1.7), "merge" to (12.0 to 12.0), "marble" to (14.0 to 14.0), "sand" to (20.0 to 20 * 1.5),
            "aquarium" to (10.0 to 10 * 1.4),
        )
        for ((id, rate) in expected) {
            assertEquals(id, rate.first, runner(id, small).toy.stepsPerSecond, 1e-9)
            assertEquals("$id (3)", rate.second, runner(id, big).toy.stepsPerSecond, 1e-9)
        }
    }

    /**
     * DODGE：道の端の破線は1ステップに1段流れるので、コマが変わった回数で速さが分かる。
     * 6／9／13 段/秒、Phone (3) では 1.7 倍（10.2／15.3／22.1）。車に当たる前の 0.8 秒で数える。
     */
    @Test
    fun dodgeScrollSpeed() {
        for ((geo, rates) in listOf(small to listOf(6.0, 9.0, 13.0), big to listOf(10.2, 15.3, 22.1))) for ((k, rate) in rates.withIndex()) {
            val r = runner("dodge", geo, values = mapOf("speed" to k.toFloat()))
            fun dashes() = frame(r).let { f -> (0 until geo.n).map { y -> near(f[geo.idx(1, y)], 0.18) } }
            var last = dashes()
            var changes = 0
            repeat(800) {
                r.advance(0.001)
                val now = dashes()
                if (now != last) changes++
                last = now
            }
            assertEquals("n=${geo.n} speed=$k", floor(rate * 0.8).toInt(), changes)
        }
    }

    /**
     * DODGE：車の大きさ（4a は 3×2、3 は 5×4）と、レーンの位置、列の間隔。必ず1レーンは空く。
     * 間隔は 4a が 7 段＋上乗せ2段＋0〜3段、3 が 13 段＋上乗せ4段＋0〜7段。
     */
    @Test
    fun dodgeCarsAndGaps() {
        class Case(val geo: Geo, val lanes: List<Int>, val half: Int, val height: Int, val gaps: IntRange)
        for (c in listOf(Case(small, listOf(3, 6, 9), 1, 2, 9..12), Case(big, listOf(5, 12, 19), 2, 4, 17..24))) {
            val seen = HashSet<Int>()
            for (seed in 0 until 20) {
                val r = runner("dodge", c.geo, seed = seed)
                var lastRow = -1
                var lastResets = 0
                // 車の一番手前の段（0.6）が、どのレーンも円に入っている段 y を通る瞬間を見る
                val y = c.geo.n / 2 - 2
                for (step in 0 until 600) {
                    r.toy.step()
                    val f = frame(r)
                    val front = (0 until c.geo.n).filter { near(f[c.geo.idx(it, y)], 0.6) }
                    if (front.isEmpty()) continue
                    val label = "n=${c.geo.n} seed=$seed step=$step"
                    val lanes = c.lanes.filter { it in front }
                    assertTrue(label, lanes.size in 1..2)
                    assertEquals(label, lanes.flatMap { it - c.half..it + c.half }, front)
                    for (x in front) {
                        for (dy in 1 until c.height) assertTrue(label, near(f[c.geo.idx(x, y - dy)], 0.45))
                        assertTrue(label, f[c.geo.idx(x, y - c.height)] == 0f)
                    }
                    // ぶつかって最初からになったところは、間隔に数えない
                    if (lastRow >= 0 && r.toy.resets == lastResets) seen.add(step - lastRow)
                    lastRow = step
                    lastResets = r.toy.resets
                }
            }
            assertEquals("n=${c.geo.n}", c.gaps.toSet(), seen)
        }
    }

    /** DODGE：プレイヤーの形。4a は「▲」形の4点（下から2〜3段目）、3 はタイヤ付きの11点（下から5〜8段目）。 */
    @Test
    fun dodgePlayerShape() {
        fun shape(geo: Geo) = frame(runner("dodge", geo)).let { f -> f.indices.filter { f[it] == 1f }.map { it % geo.n to it / geo.n }.toSet() }
        assertEquals(setOf(6 to 10, 5 to 11, 6 to 11, 7 to 11), shape(small))
        assertEquals(
            setOf(12 to 17, 11 to 18, 12 to 18, 13 to 18, 10 to 19, 11 to 19, 12 to 19, 13 to 19, 14 to 19, 11 to 20, 13 to 20),
            shape(big),
        )
    }

    /** 玉の倍率（spec：4a が1、3 が1.9）。 */
    private fun scale(geo: Geo) = if (geo.big) 1.9 else 1.0

    /** MARBLE：中央で止まっている玉。参照実装の disc と同じく、倍率あたりの距離 0.75／1.2／1.65 までを 1／0.85／0.38 で描く。 */
    @Test
    fun marbleSize() {
        for ((geo, width) in listOf(small to 3, big to 7)) {
            val f = frame(runner("marble", geo))
            for (i in f.indices) {
                val d = hypot(i % geo.n - geo.c, i / geo.n - geo.c) / scale(geo)
                val want = if (d < 0.75) 1f else if (d < 1.2) 0.85f else if (d < 1.65) 0.38f else 0f
                assertEquals("n=${geo.n} (${i % geo.n}, ${i / geo.n})", want, f[i])
            }
            assertEquals("n=${geo.n}", width, (0 until geo.n).count { f[geo.idx(it, geo.n / 2)] > 0f })
        }
    }

    /** 最も明るい点の中心。玉の位置とみなす（マスの丸めで 0.5 マスほどずれる）。 */
    private fun ballX(r: ToyRunner): Double {
        val f = frame(r)
        return f.indices.filter { f[it] == 1f }.map { it % r.geo.n }.average()
    }

    /**
     * 中央から転がして、縁（半径 R − 1.6×倍率）に着くまでの位置と、着いたときの速さ（マス/ステップ）。
     * 1G で 0.12×倍率 マス/ステップ²、毎ステップ摩擦 0.985（spec 3.2）。
     */
    private fun roll(geo: Geo, gravity: Double): Pair<List<Double>, Double> {
        val xs = ArrayList<Double>()
        var x = 0.0
        var v = 0.0
        while (true) {
            v = (v + gravity / 9.80665 * 0.12 * scale(geo)) * 0.985
            x += v
            if (x > geo.r - 1.6 * scale(geo)) return xs to v
            xs.add(x)
        }
    }

    /** MARBLE：転がる速さと、縁で止まる位置。 */
    @Test
    fun marbleRollsToTheRim() {
        for (geo in geos) {
            val r = runner("marble", geo, Inputs(gravityX = 9.80665f))
            val (xs, _) = roll(geo, 9.80665)
            for ((k, x) in xs.withIndex()) {
                r.toy.step()
                assertEquals("n=${geo.n} step=${k + 1}", geo.c + x, ballX(r), 0.6)
            }
            repeat(200) { r.toy.step() }
            assertEquals("n=${geo.n}", geo.c + geo.r - 1.6 * scale(geo), ballX(r), 0.6)
        }
    }

    /**
     * MARBLE：縁に当たった速さで決まる、バイブ（0.1×倍率を超えたら）と縁の光（0.5×倍率以上）。
     * 傾きを変えて、しきい値の両側の速さで最初に当てる。
     */
    @Test
    fun marbleHitThresholds() {
        for (geo in geos) {
            var glowing = 0
            var quiet = 0
            for (k in 1..400) {
                val gravity = k * 0.02
                val v = roll(geo, gravity).takeIf { gravity > 0.05 }?.second ?: continue
                val perScale = v / scale(geo)
                if (abs(perScale - 0.5) < 0.01 || abs(perScale - 0.1) < 0.01) continue // しきい値の際は見ない
                val r = runner("marble", geo, Inputs(gravityX = gravity.toFloat()))
                var haptic = 0f
                var steps = 0
                while (haptic == 0f && steps <= roll(geo, gravity).first.size) {
                    r.toy.step()
                    steps++
                    haptic = r.toy.consumeHaptic()
                }
                val label = "n=${geo.n} g=$gravity v=$v"
                // 弱（0.55）× 当たった強さ min(1, 速さ × 1.6)
                val want = if (perScale > 0.1) 0.55 * min(1.0, perScale * 1.6) else 0.0
                assertEquals(label, want, haptic.toDouble(), 0.01)
                // 玉（端から約 0.35 rad まで）の届かない縁が光っているか
                val f = frame(r)
                val glow = f.indices.any { i ->
                    val dx = i % geo.n - geo.c
                    val dy = i / geo.n - geo.c
                    geo.inside(i) && hypot(dx, dy) > geo.r - 1 && abs(atan2(dy, dx)) in 0.6..0.9 && f[i] > 0f
                }
                assertEquals(label, perScale >= 0.5, glow)
                if (glow) glowing++ else quiet++
            }
            assertTrue("n=${geo.n} glowing=$glowing quiet=$quiet", glowing > 10 && quiet > 10)
        }
    }

    /**
     * SAND：上下を返すと、落ちている間は毎ステップどれかの粒が動くので、コマが変わった回数で速さが分かる。
     * 20 ステップ/秒、Phone (3) では 1.5 倍。粒の数は LED の半分で、落ちても変わらない。
     */
    @Test
    fun sandSpeedAndAmount() {
        for ((geo, rate) in listOf(small to 20, big to 30)) {
            val r = runner("sand", geo, Inputs(gravityY = -9.8f))
            val half = Math.round(geo.ledCount * 0.5).toInt()
            var last = frame(r).toList()
            assertEquals("n=${geo.n}", half, last.count { it > 0f })
            var changes = 0
            repeat(500) {
                r.advance(0.001)
                val now = frame(r).toList()
                if (now != last) changes++
                last = now
            }
            assertEquals("n=${geo.n}", rate / 2, changes)
            assertEquals("n=${geo.n}", half, last.count { it > 0f })
        }
    }

    /** METEOR：星の数は 4a が 7／16、3 が 20／48。 */
    @Test
    fun meteorStarCounts() {
        for ((geo, counts) in listOf(small to listOf(7, 16), big to listOf(20, 48))) for ((k, count) in counts.withIndex()) {
            assertEquals("n=${geo.n}", count, frame(runner("meteor", geo, values = mapOf("stars" to k.toFloat()))).count { it > 0f })
        }
    }

    /** METEOR：流れ星の尾は 4a が5マス、3 が8マス（先頭を足して6マスと9マス）。1ステップに横へ 0.9／1.3 マス進む。 */
    @Test
    fun meteorTailAndSpeed() {
        for ((geo, tail, speed) in listOf(Triple(small, 5, 0.9), Triple(big, 8, 1.3))) {
            // 尾が星に重なったり円の外に出たりすると短く数えるので、10回のうちいちばん長いもので見る
            var longest = 0
            for (seed in 0 until 10) {
                // 同じ乱数の星だけのコマとの差が、流れ星
                val sky = runner("meteor", geo, values = mapOf("stars" to 0f), seed = seed)
                val r = runner("meteor", geo, values = mapOf("stars" to 0f), seed = seed)
                r.toy.step() // 予定を作ってから呼ぶ
                assertEquals(10, (r.toy as MeteorToy).scheduled.size)
                r.toy.act()
                val heads = ArrayList<Int>()
                for (step in 0 until 60) {
                    val a = frame(sky)
                    val b = frame(r)
                    longest = maxOf(longest, b.indices.count { b[it] != a[it] })
                    b.indices.firstOrNull { b[it] == 1f }?.let { heads.add(it % geo.n) }
                    r.toy.step()
                }
                assertEquals("n=${geo.n} seed=$seed", speed, abs(heads.last() - heads.first()) / (heads.size - 1.0), 0.15)
            }
            assertEquals("n=${geo.n}", tail + 1, longest)
        }
    }

    /** OTHELLO：1ステップに1手。1秒で 4a は2手、3 は6手打つ（始めの4石に足す）。 */
    @Test
    fun othelloMovesPerSecond() {
        for ((geo, stones) in listOf(small to 4 + 2, big to 4 + 6)) {
            val r = runner("othello", geo)
            repeat(101) { r.advance(0.01) }
            assertEquals("n=${geo.n}", stones, frame(r).count { it > 0f })
        }
    }

    /** MAZE：掘る様子は1ステップに 4a が2マス、3 が4マス。スタートは (1, C−1)、ゴールは (N−2, C+1)。 */
    @Test
    fun mazeDigsAndSolves() {
        for ((geo, dig) in listOf(small to 2, big to 4)) {
            val r = runner("maze", geo)
            val c = geo.n / 2
            // 壁（0.14）でないマスが掘ったところ
            fun open() = frame(r).let { f -> f.indices.filter { geo.inside(it) && !near(f[it], 0.14) } }
            assertEquals("n=${geo.n}", listOf(geo.idx(1, c - 1)), open())
            for (k in 1..8) {
                r.toy.step()
                assertEquals("n=${geo.n} step=$k", 1 + dig * k, open().size)
            }
            // 掘り終えたところから始めると、ゴールが点滅し（0.8／0.14）、最後に探索中の点（1）がゴールに着く
            val solving = runner("maze", geo, values = mapOf("gen" to 1f))
            val goal = geo.idx(geo.n - 2, c + 1)
            val seen = HashSet<Float>()
            while (solving.toy.resets == 0 && 1f !in seen) {
                solving.advance(0.05)
                seen.add(frame(solving)[goal])
            }
            assertEquals("n=${geo.n}", setOf(0.14f, 0.8f, 1f), seen)
        }
    }

    /** SPROUT：100% で茎は 4a が7マス、3 が13マス。花は円からはみ出さず、中心が点滅する。 */
    @Test
    fun sproutFullHeightAndFlower() {
        for (geo in geos) for (shape in 0..1) {
            val stemCells = if (geo.big) 13 else 7
            val base = geo.n - (if (geo.big) 5 else 3)
            val r = runner("sprout", geo, Inputs(batteryLevel = 100, charging = true), mapOf("shape" to shape.toFloat()))
            repeat(100) { r.advance(0.1) }
            val f = frame(r)
            val x = geo.n / 2
            val label = "n=${geo.n} shape=$shape"
            for (y in base - stemCells + 1..base) assertTrue("$label y=$y", f[geo.idx(x, y)] >= 0.75f)
            // 花の中心は、茎の先から 2／3 マス上（参照実装）
            val cy = base - stemCells + 1 - (if (geo.big) 3 else 2)
            val centers = (0 until 10).map { r.advance(0.1); frame(r)[geo.idx(x, cy)] }.toSet()
            assertEquals(label, setOf(0.6f, 1f), centers)
            // 上下左右に花びらがあり、左右対称
            val reach = if (geo.big) 2 else 1
            for ((dx, dy) in listOf(reach to 0, -reach to 0, 0 to -reach, 0 to reach)) assertTrue(label, f[geo.idx(x + dx, cy + dy)] >= 0.8f)
            for (y in 0 until cy + reach) for (dx in 1..4) assertEquals(label, f[geo.idx(x - dx, y)], f[geo.idx(x + dx, y)])
        }
    }

    /** AQUARIUM：魚のいる段と、魚の大きさ（4a は 5×3、3 は 10×5。どちらも目は点灯しない1マス）。 */
    @Test
    fun aquariumLanesAndFishSize() {
        val lanes = mapOf(
            small to listOf(listOf(6), listOf(3, 8), listOf(2, 6, 10)),
            big to listOf(listOf(12), listOf(7, 17), listOf(5, 12, 19)),
        )
        for ((geo, byCount) in lanes) {
            for ((k, ys) in byCount.withIndex()) {
                val f = frame(runner("aquarium", geo, values = mapOf("fish" to k + 1f)))
                for ((j, y) in ys.withIndex()) {
                    // 体の中央の段は、鼻先から尾まで体の明るさ（1.0／0.8／0.62）が並ぶ（4a は目を除いて2マス、3 は7マス）
                    val v = listOf(1.0, 0.8, 0.62)[j]
                    assertEquals("n=${geo.n} fish=${k + 1} y=$y", if (geo.big) 7 else 2, (0 until geo.n).count { near(f[geo.idx(it, y)], v) })
                }
            }
            val f = frame(runner("aquarium", geo, values = mapOf("fish" to 1f)))
            val fish = f.indices.filter { f[it] >= 0.5f }
            val w = fish.maxOf { it % geo.n } - fish.minOf { it % geo.n } + 1
            val h = fish.maxOf { it / geo.n } - fish.minOf { it / geo.n } + 1
            assertEquals("n=${geo.n}", if (geo.big) 10 to 5 else 5 to 3, w to h)
        }
    }

    /** MERGE：始めのタイルは 4a が8枚、3 が28枚。1手ごとに4枚／14枚（マスの数 ÷ 36 を四捨五入）を足す。 */
    @Test
    fun mergeSpawnsByBoardSize() {
        for ((geo, spawn) in listOf(small to 4, big to 14)) {
            val inputs = Inputs(gravityX = 9.8f)
            val r = runner("merge", geo, inputs)
            // タイルの明るさは 0.4 以上（新しいタイルはふわっと現れるので、落ち着いてから数える）
            fun tiles() = frame(r).count { it >= 0.399f }
            repeat(5) { r.toy.step() }
            assertEquals("n=${geo.n}", spawn * 2, tiles())
            val before = frame(r)
            // 右へ寄せる。1ステップに 4a は1マス、3 は2マス流れるので、いちばん長い列でも 12 ステップで寄り終わる
            repeat(2) { r.toy.step() }
            val far = geo.n - 1 - before.indices.filter { before[it] >= 0.399f }.minOf { it % geo.n }
            assertTrue("n=${geo.n} far=$far", !geo.big || far > 12)
            repeat(ceil(far / (if (geo.big) 2.0 else 1.0)).toInt()) { r.toy.step() }
            // 弾ける光が消え、新しいタイルが出そろうのを待つ（傾けたままなので次の手は始まらない）
            repeat(6) { r.toy.step() }
            val after = frame(r)
            // 合体のたびに1枚減るが、点の合計（2・4・8・16）は変わらない。新しいタイルは 2 か 4
            fun value(v: Float) = when {
                near(v, 0.4) -> 2
                near(v, 0.6) -> 4
                near(v, 0.8) -> 8
                near(v, 1.0) -> 16
                else -> 0
            }
            val added = after.sumOf { value(it) } - before.sumOf { value(it) }
            assertTrue("n=${geo.n} added=$added", added in spawn * 2..spawn * 4)
            // 寄せ終わった盤面は、新しいタイルを除けば右端から詰まっているので、合体の数が列ごとに数え直せる
            var merged = 0
            for (y in 0 until geo.n) {
                val row = (geo.n - 1 downTo 0).map { value(before[geo.idx(it, y)]) }.filter { it > 0 }
                var k = 0
                while (k < row.size) {
                    if (k + 1 < row.size && row[k] == row[k + 1]) {
                        merged++
                        k++
                    }
                    k++
                }
            }
            assertEquals("n=${geo.n}", spawn * 2 - merged + spawn, tiles())
        }
    }
}
