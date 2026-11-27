package com.example.dlsbot

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * VAI TRÒ CÁC NÚT — chỉnh cho đúng với game của bạn.
 * Mình đoán theo DLS: A = chuyền ngắn, B = chuyền dài/tạt (và đè B để áp sát khi mất bóng),
 * C = sút. Nếu game của bạn khác thì chỉ cần đổi 5 dòng dưới đây.
 */
object Roles {
    val PASS = Btn.A
    val LONG = Btn.B
    val SHOOT = Btn.C
    val PRESS = Btn.B
}

/** Trạng thái trận đấu đã quy về "hướng tấn công": bx = 0 là khung thành nhà, 1 là khung thành đối thủ. */
class State(
    val bx: Float,
    val by: Float,       // 0 = mép trên, 1 = mép dưới (theo màn hình)
    val crowd: Int,      // số đối thủ sát bóng
    val aheadOpp: Int,   // số đối thủ chắn phía trước trong hành lang
    val dir: Int         // +1 tấn công sang phải màn hình, -1 sang trái
) {
    val zone: Int get() = if (bx < 0.33f) 0 else if (bx < 0.66f) 1 else 2
    val wing: Boolean get() = abs(by - 0.5f) > 0.25f
    /** dấu của trục dọc màn hình hướng ra đường biên gần nhất */
    val out: Float get() = if (by < 0.5f) -1f else 1f
}

/**
 * Một bước = giữ joystick theo (fwd, lat) trong ms mili giây.
 * fwd: +1 là về phía khung thành đối thủ. lat: +1 là xuống dưới màn hình, -1 là lên trên.
 */
class Step(
    val fwd: Float,
    val lat: Float,
    val ms: Long,
    val hold: Btn? = null,
    val tap: Btn? = null
)

class Play(
    val id: String,
    val desc: String,
    val score: (State) -> Float,     // 0 = không dùng được trong tình huống này
    val build: (State) -> List<Step>
)

private fun rs(): Float = if (Random.nextBoolean()) 1f else -1f

/** THƯ VIỆN BÀI TẤN CÔNG — muốn thêm bài mới chỉ việc thêm một Play vào danh sách này. */
val PLAYS: List<Play> = listOf(

    Play("RUN_CENTER", "Rê thẳng giữa sân, đảo nhẹ hai bên để rộng đường",
        { s -> if (s.zone < 2) (1.0f - 0.25f * s.aheadOpp).coerceAtLeast(0.1f) + (if (!s.wing) 0.3f else 0f) else 0f }) {
        val z = rs()
        listOf(Step(1f, 0f, 600), Step(1f, 0.3f * z, 400), Step(1f, -0.3f * z, 400))
    },

    Play("WING_CROSS", "Chạy dọc biên rồi tạt bóng vào trong vòng cấm",
        { s -> if (s.wing && s.bx > 0.45f) 1.4f else if (s.wing) 0.7f else 0.1f }) { s ->
        listOf(
            Step(1f, s.out * 0.35f, 800),
            Step(1f, s.out * 0.1f, 700),
            Step(0.7f, -s.out * 0.5f, 160, tap = Roles.LONG)
        )
    },

    Play("PASS_AND_GO", "Chuyền ngắn lên rồi chạy tiếp theo đường chuyền",
        { s -> if (s.crowd >= 2) 0.9f else 0.5f }) {
        listOf(Step(1f, 0f, 130, tap = Roles.PASS), Step(1f, 0f, 700))
    },

    Play("KEY_PASS", "Chọc khe: chuyền chéo lên cho tiền đạo rồi băng theo",
        { s -> if (s.zone >= 1 && s.aheadOpp >= 1) 1.1f else 0.3f }) { s ->
        listOf(Step(1f, -s.out * 0.35f, 140, tap = Roles.PASS), Step(1f, 0f, 600))
    },

    Play("SWITCH_PLAY", "Đổi cánh: bóng dài chéo sang phía thưa người",
        { s -> if (s.crowd >= 3) 1.3f else 0.2f }) { s ->
        listOf(Step(0.5f, -s.out * 0.9f, 170, tap = Roles.LONG), Step(0.8f, -s.out * 0.4f, 500))
    },

    Play("CUT_INSIDE_SHOT", "Từ biên căng vào trong rồi sút",
        { s -> if (s.wing && s.bx > 0.65f) 1.5f else 0f }) { s ->
        listOf(Step(0.7f, -s.out * 0.8f, 650), Step(0.8f, -s.out * 0.5f, 180, tap = Roles.SHOOT))
    },

    Play("LONG_SHOT", "Sút xa từ ngoài vòng cấm",
        { s -> if (s.bx in 0.62f..0.8f && s.crowd <= 1) 0.9f else 0f }) {
        listOf(Step(1f, 0f, 250), Step(1f, 0f, 420, hold = Roles.SHOOT), Step(0.5f, 0f, 150))
    },

    Play("BOX_FINISH", "Trong vòng cấm: dứt điểm ngay",
        { s -> if (s.bx > 0.8f) 2.0f else 0f }) { s ->
        listOf(Step(1f, -s.out * 0.4f, 250), Step(1f, 0f, 120, tap = Roles.SHOOT))
    },

    Play("ZIGZAG_DRIBBLE", "Rê dắt đảo người liên tục để qua hậu vệ",
        { s -> if (s.crowd in 1..3) 1.0f else 0.2f }) {
        val z = rs()
        listOf(
            Step(0.7f, 0.9f * z, 170), Step(0.7f, -0.9f * z, 170),
            Step(0.7f, 0.9f * z, 170), Step(1f, 0f, 350)
        )
    },

    Play("COUNTER_LONG", "Phản công: bóng dài vượt tuyến rồi nước rút",
        { s -> if (s.zone == 0 && s.aheadOpp <= 1) 1.2f else 0f }) {
        listOf(Step(1f, 0f, 150, tap = Roles.LONG), Step(1f, 0f, 900))
    },

    Play("RESET_BACK", "Bị ép: chuyền lùi giữ bóng, tổ chức lại",
        { s -> if (s.crowd >= 4 && s.zone <= 1) 1.4f else 0f }) { s ->
        listOf(Step(-0.6f, s.out * 0.3f, 220, tap = Roles.PASS), Step(0f, 0f, 250))
    },

    Play("CUT_INSIDE_RUN", "Từ cánh bó vào trung lộ, kéo hậu vệ theo",
        { s -> if (s.wing && s.bx in 0.35f..0.7f) 0.9f else 0f }) { s ->
        listOf(Step(0.9f, -s.out * 0.6f, 900), Step(1f, 0f, 400))
    },

    Play("SHOOT_ON_SIGHT", "Thấy khung thành thoáng: sút luôn",
        { s -> if (s.bx > 0.74f && s.aheadOpp == 0) 1.3f else 0f }) {
        listOf(Step(1f, 0f, 150), Step(1f, 0f, 100, tap = Roles.SHOOT))
    }
)

/** Chọn bài theo điểm (có ngẫu nhiên để không lặp), ưu tiên bài AI gợi ý nếu có. */
fun pickPlay(s: State, preferred: String?): Play? {
    val cands = PLAYS.map { it to it.score(s) }.filter { it.second > 0.05f }
    if (cands.isEmpty()) return null
    val w = cands.map { (p, sc) -> val x = sc * sc; if (p.id == preferred) x * 3f else x }
    var r = Random.nextFloat() * w.sum()
    for (i in cands.indices) { r -= w[i]; if (r <= 0f) return cands[i].first }
    return cands.last().first
}

/** Chạy một bài tấn công, có làm "người hoá": lệch góc, lệch lực, lệch thời gian một chút. */
suspend fun runPlay(ctl: Controller, st: State, p: Play) {
    try {
        for (s in p.build(st)) {
            val a = (Random.nextFloat() - 0.5f) * 0.18f
            val vx = s.fwd * st.dir
            val vy = s.lat
            val nx = vx * cos(a) - vy * sin(a)
            val ny = vx * sin(a) + vy * cos(a)
            val mag = 0.88f + Random.nextFloat() * 0.12f
            ctl.stick(nx * mag, ny * mag)
            for (b in Btn.values()) if (b != s.hold) ctl.release(b)
            if (s.hold != null) ctl.hold(s.hold)
            s.tap?.let { delay(Random.nextLong(15, 50)); ctl.tap(it) }
            delay((s.ms * (0.88 + Random.nextDouble() * 0.25)).toLong() + Random.nextLong(0, 60))
        }
    } finally {
        ctl.clearInputs()
    }
}
