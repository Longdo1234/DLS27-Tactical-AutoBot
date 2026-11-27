package com.example.dlsbot

import android.graphics.PointF
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Vòng lặp chính: nhìn minimap -> hiểu tình huống -> chọn bài tấn công (offline, có Gemini gợi ý nếu có key)
 * -> mất bóng thì đè nút ép + kéo joystick về phía bóng.
 */
class Brain(
    private val cfg: Config,
    private val ctl: Controller,
    private val cap: ScreenCapture,
    private val say: (String) -> Unit
) {
    private val gemini = Gemini(cfg)
    private var dir = 1

    @Volatile private var plan: String? = null
    @Volatile private var planT = 0L
    @Volatile private var aiBusy = false

    suspend fun run() {
        coroutineScope {
            var playJob: Job? = null
            var lostSince = 0L
            var lastAi = 0L
            var lastBall: PointF? = null
            var lastBallT = 0L
            var stillAt: PointF? = null
            var stillSince = 0L
            var lastKick = 0L
            var lastPlay = "-"

            try {
                while (isActive) {
                    val now = SystemClock.uptimeMillis()
                    val f = cap.grab()
                    if (f == null) { say("Chưa nhận được hình màn hình"); delay(200); continue }
                    val sc = Vision.analyze(f, cfg)

                    val bl = sc.ball
                    if (bl != null) { lastBall = bl; lastBallT = now }
                    val ball: PointF? = bl ?: (if (now - lastBallT < 1200) lastBall else null)
                    if (ball == null) {
                        say("Không thấy bóng (đỏ ${sc.own.size}, khác ${sc.opp.size}) - kiểm tra khung minimap")
                        if (playJob?.isActive != true) ctl.clearInputs()
                        delay(120); continue
                    }

                    // --- hướng tấn công ---
                    val mode = cfg.dirMode
                    if (mode != 0) {
                        dir = mode
                    } else if (sc.own.isNotEmpty() && sc.opp.isNotEmpty() && abs(ball.x / sc.w - 0.5f) < 0.06f) {
                        val ox = sc.own.map { it.x }.average().toFloat()
                        val px = sc.opp.map { it.x }.average().toFloat()
                        if (abs(ox - px) / sc.w > 0.12f) dir = if (ox < px) 1 else -1   // lúc giao bóng, đối thủ ở phía ta tấn công tới
                    }

                    fun ax(x: Float) = if (dir > 0) x / sc.w else 1f - x / sc.w
                    fun d(a: PointF, b: PointF) = hypot(a.x - b.x, a.y - b.y)

                    val dOwn = sc.own.minOfOrNull { d(it, ball) } ?: Float.MAX_VALUE
                    val dOpp = sc.opp.minOfOrNull { d(it, ball) } ?: Float.MAX_VALUE
                    val has = dOwn < 0.07f * sc.w && dOwn <= dOpp
                    val bx = ax(ball.x)
                    val by = ball.y / sc.h
                    val crowd = sc.opp.count { d(it, ball) < 0.12f * sc.w }
                    val ahead = sc.opp.count {
                        val x = ax(it.x)
                        x > bx && x < bx + 0.25f && abs(it.y - ball.y) < 0.3f * sc.h
                    }
                    val st = State(bx, by, crowd, ahead, dir)

                    if (has) lostSince = 0L else if (lostSince == 0L) lostSince = now
                    val playing = playJob?.isActive == true

                    // --- giao bóng: bóng đứng yên giữa sân và là bóng của mình ---
                    val still = stillAt
                    if (still == null || d(still, ball) > 0.015f * sc.w) { stillAt = PointF(ball.x, ball.y); stillSince = now }
                    val atCenter = abs(bx - 0.5f) < 0.05f && abs(by - 0.5f) < 0.12f
                    if (!playing && has && atCenter && now - stillSince > 1000 && now - lastKick > 4000) {
                        lastKick = now
                        lastPlay = "GIAO_BONG"
                        ctl.stick(dir * 0.6f, 0f)
                        delay(120); ctl.tap(Roles.PASS); delay(350)
                        ctl.clearInputs()
                        continue
                    }

                    if (playing) {
                        // mất bóng quá 0.7s thì bỏ bài đang chạy
                        if (!has && lostSince != 0L && now - lostSince > 700) playJob?.cancelAndJoin()
                    } else if (has) {
                        ctl.release(Roles.PRESS)
                        val pref = if (now - planT < 8000) plan else null
                        val p = pickPlay(st, pref)
                        if (p != null) {
                            lastPlay = p.id
                            playJob = launch { runPlay(ctl, st, p) }
                        }
                        if (!aiBusy && now - lastAi > 6000 && cfg.apiKey.isNotBlank()) {
                            aiBusy = true; lastAi = now
                            val opts = PLAYS.filter { it.score(st) > 0.05f }
                            launch {
                                val r = gemini.suggest(st, opts)
                                if (r != null) { plan = r; planT = SystemClock.uptimeMillis() }
                                aiBusy = false
                            }
                        }
                    } else {
                        // mất bóng: ép về phía bóng (đè nút ép + kéo joystick)
                        lastPlay = "ÉP"
                        val own = sc.own.minByOrNull { d(it, ball) }
                        if (own != null) {
                            val dx = (ball.x - own.x) / sc.w * 105f
                            val dy = (ball.y - own.y) / sc.h * 68f
                            val m = hypot(dx, dy)
                            if (m > 0.5f) ctl.stick(dx / m, dy / m) else ctl.stick(0f, 0f)
                            ctl.hold(Roles.PRESS)
                        }
                    }

                    say("%s | bóng %.2f,%.2f | đỏ %d, khác %d | hướng %s".format(
                        lastPlay, bx, by, sc.own.size, sc.opp.size, if (dir > 0) "→" else "←"))
                    delay(40)
                }
            } finally {
                playJob?.cancel()
                ctl.clearInputs()
            }
        }
    }
}
