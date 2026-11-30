package com.example.movie.tvui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Нижняя панель как у Lift `Q3.m`: при входе видна, через 4.5 с прячется.
 * «Настр.» открывает скорость и масштаб. Сезоны / Пред. / След. живые, если в сессии больше одной серии.
 */
@UnstableApi
internal class TvPlayerChrome(
    private val root: FrameLayout,
    private val player: () -> ExoPlayer?,
    private val title: String,
    private val quality: String,
    private val audio: String,
    private val host: TvPlayerHost,
    private val onExit: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val density = root.resources.displayMetrics.density
    private val buttons = ArrayList<Button>()
    private var focus = 4
    private var sheet: Sheet = Sheet.Bar
    private var shown = false
    private var sheetIndex = 0
    private var sheetBack = Sheet.Bar
    private var sheetViews = emptyList<TextView>()
    private var sheetScroll: ScrollView? = null
    private var speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    private var textPick = -1
    private var scale = TvScale.Fit
    private var seasonNumbers = emptyList<Int>()
    private var episodeFlat = emptyList<Int>()

    private val bar = FrameLayout(root.context)
    private val sheetLayer = FrameLayout(root.context)
    private lateinit var position: TextView
    private lateinit var duration: TextView
    private lateinit var played: View
    private lateinit var buffered: View
    private lateinit var track: FrameLayout
    private lateinit var titleView: TextView
    private lateinit var counterView: TextView
    private lateinit var qualityView: TextView
    private lateinit var audioView: TextView

    private val hide = Runnable {
        if (sheet == Sheet.Bar) hide()
    }
    private val tick = object : Runnable {
        override fun run() {
            paintTimes()
            if (shown) handler.postDelayed(this, 250L)
        }
    }

    fun onTracks() {
        if (shown && sheet == Sheet.Bar) paintButtons()
    }

    fun onMediaChanged(qualityText: String, audioText: String) {
        if (::qualityView.isInitialized) {
            qualityView.text = "Качество: $qualityText"
            audioView.text = "Озвучка: ${audioText.ifBlank { "—" }}"
        }
        textPick = -1
        refreshMeta()
        if (buttons.isNotEmpty()) paintButtons()
    }

    fun attach() {
        buildBar()
        buildSheet()
        root.addView(bar)
        root.addView(sheetLayer)
        show()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        root.removeView(bar)
        root.removeView(sheetLayer)
    }

    fun onBack(): Boolean {
        if (!shown) return false
        when (sheet) {
            Sheet.Bar -> hide()
            Sheet.Speed -> openMenu(0)
            Sheet.Scale -> openMenu(1)
            Sheet.Episodes -> if (sheetBack == Sheet.Seasons) openSeasons() else closeSheet()
            else -> closeSheet()
        }
        return true
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (!shown) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    show()
                    player()?.seekBy(-30_000)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    show()
                    player()?.seekBy(30_000)
                    return true
                }
            }
            if (isChromeKey(event.keyCode)) {
                show()
                return true
            }
            return false
        }
        if (event.repeatCount > 0 && event.keyCode != KeyEvent.KEYCODE_DPAD_LEFT &&
            event.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT &&
            event.keyCode != KeyEvent.KEYCODE_DPAD_UP &&
            event.keyCode != KeyEvent.KEYCODE_DPAD_DOWN
        ) {
            return true
        }
        if (sheet == Sheet.Bar) poke() else handler.removeCallbacks(hide)
        return when (sheet) {
            Sheet.Bar -> onBar(event.keyCode)
            Sheet.Menu -> onMenu(event.keyCode)
            Sheet.Speed -> onSpeed(event.keyCode)
            Sheet.Scale -> onScale(event.keyCode)
            Sheet.Subs -> onSubs(event.keyCode)
            Sheet.Seasons -> onSeasons(event.keyCode)
            Sheet.Episodes -> onEpisodes(event.keyCode)
        }
    }

    private fun isChromeKey(code: Int): Boolean = code == KeyEvent.KEYCODE_DPAD_LEFT ||
        code == KeyEvent.KEYCODE_DPAD_RIGHT ||
        code == KeyEvent.KEYCODE_DPAD_UP ||
        code == KeyEvent.KEYCODE_DPAD_DOWN ||
        code == KeyEvent.KEYCODE_DPAD_CENTER ||
        code == KeyEvent.KEYCODE_ENTER ||
        code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
        code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE

    private fun onBar(code: Int): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(1)
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            -> activate(buttons[focus].id)
            KeyEvent.KEYCODE_MEDIA_REWIND -> activate("rewind")
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> activate("forward")
            else -> return false
        }
        return true
    }

    private fun onList(code: Int, onPick: () -> Unit): Boolean {
        val count = sheetViews.size
        if (count == 0) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                sheetIndex = (sheetIndex - 1).floorMod(count)
                paintSheet()
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                sheetIndex = (sheetIndex + 1).floorMod(count)
                paintSheet()
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            -> onPick()
            else -> return false
        }
        return true
    }

    private fun onMenu(code: Int): Boolean = onList(code) {
        if (sheetIndex == 0) openSpeed() else openScale()
    }

    private fun onSpeed(code: Int): Boolean = onList(code) {
        player()?.setPlaybackSpeed(speeds[sheetIndex])
        openMenu(0)
    }

    private fun onScale(code: Int): Boolean = onList(code) {
        scale = TvScale.entries.getOrNull(sheetIndex) ?: return@onList
        host.applyScale(scale)
        openMenu(1)
    }

    private fun onSubs(code: Int): Boolean = onList(code) {
        applySubtitle(sheetIndex - 1)
        closeSheet()
    }

    private fun onSeasons(code: Int): Boolean = onList(code) {
        val season = seasonNumbers.getOrNull(sheetIndex) ?: return@onList
        openEpisodeList(season, fromSeasons = true)
    }

    private fun onEpisodes(code: Int): Boolean = onList(code) {
        val flat = episodeFlat.getOrNull(sheetIndex) ?: return@onList
        host.playIndex(flat)
        closeSheet()
    }

    private fun activate(id: String) {
        val exo = player() ?: return
        when (id) {
            "settings" -> openMenu()
            "episodes" -> openEpisodes()
            "prev" -> host.playRelative(-1)
            "rewind" -> exo.seekBy(-30_000)
            "forward" -> exo.seekBy(30_000)
            "playpause" -> if (exo.isPlaying) exo.pause() else exo.play()
            "next" -> host.playRelative(1)
            "subtitles" -> openSubs()
            "collapse" -> onExit()
        }
        paintTimes()
        paintButtons()
    }

    private fun openMenu(at: Int = 0) {
        val speed = player()?.playbackParameters?.speed ?: 1f
        sheet = Sheet.Menu
        sheetBack = Sheet.Bar
        sheetIndex = at.coerceIn(0, 1)
        openSheet(
            "Настройки",
            listOf("Скорость: ${speed.strip()}x", "Масштаб: ${scale.label}"),
        )
    }

    private fun openSpeed() {
        val current = player()?.playbackParameters?.speed ?: 1f
        sheet = Sheet.Speed
        sheetBack = Sheet.Menu
        sheetIndex = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
            .let { if (it < 0) speeds.indexOf(1f) else it }
        openSheet("Скорость", speeds.map { speed ->
            val mark = if (kotlin.math.abs(speed - (speeds.getOrNull(sheetIndex) ?: 1f)) < 0.01f) "✓ " else ""
            "$mark${speed.strip()}x"
        })
    }

    private fun openScale() {
        sheet = Sheet.Scale
        sheetBack = Sheet.Menu
        sheetIndex = TvScale.entries.indexOf(scale).coerceAtLeast(0)
        openSheet("Масштаб", TvScale.entries.map { mode ->
            val mark = if (mode == scale) "✓ " else ""
            "$mark${mode.label}"
        })
    }

    private fun openEpisodes() {
        val episodes = host.episodes()
        if (episodes.size <= 1) return
        val seasons = episodes.map { it.season }.distinct()
        if (seasons.size > 1) openSeasons() else openEpisodeList(seasons.first(), fromSeasons = false)
    }

    private fun openSeasons() {
        val episodes = host.episodes()
        val seasons = episodes.map { it.season }.distinct()
        if (seasons.isEmpty()) return
        val current = episodes.getOrNull(host.episodeIndex())?.season
        seasonNumbers = seasons
        sheet = Sheet.Seasons
        sheetBack = Sheet.Bar
        sheetIndex = seasons.indexOf(current).coerceAtLeast(0)
        openSheet("Выбор сезона", seasons.map { number ->
            val mark = if (number == current) "✓ " else ""
            "${mark}Сезон $number"
        })
    }

    private fun openEpisodeList(season: Int, fromSeasons: Boolean) {
        val episodes = host.episodes()
        val rows = episodes.mapIndexedNotNull { index, episode ->
            if (episode.season == season) index to episode else null
        }
        if (rows.isEmpty()) return
        val current = host.episodeIndex()
        episodeFlat = rows.map { it.first }
        sheet = Sheet.Episodes
        sheetBack = if (fromSeasons) Sheet.Seasons else Sheet.Bar
        sheetIndex = episodeFlat.indexOf(current).coerceAtLeast(0)
        openSheet("Сезон $season", rows.map { (index, episode) ->
            val mark = if (index == current) "✓ " else ""
            "${mark}Серия ${episode.episode}"
        })
    }

    private fun openSubs() {
        val tracks = textTracks()
        val labels = ArrayList<String>()
        labels += if (textPick < 0) "✓ Выкл" else "Выкл"
        tracks.forEachIndexed { index, track ->
            val name = track.first.getTrackFormat(track.second).trackLabel().ifBlank { "Дорожка ${index + 1}" }
            labels += if (index == textPick) "✓ $name" else name
        }
        sheet = Sheet.Subs
        sheetIndex = (textPick + 1).coerceIn(0, labels.lastIndex)
        openSheet("Субтитры", labels)
    }

    private fun openSheet(title: String, rows: List<String>) {
        val column = sheetLayer.getChildAt(0) as LinearLayout
        val scroll = column.getChildAt(1) as ScrollView
        val list = scroll.getChildAt(0) as LinearLayout
        list.removeAllViews()
        scroll.scrollTo(0, 0)
        val views = rows.mapIndexed { index, row ->
            TextView(root.context).apply {
                text = row
                textSize = 18f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), 0, dp(20), 0)
                background = pill(false)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(64),
                ).apply { bottomMargin = dp(12) }
                isFocusable = false
                setOnClickListener {
                    sheetIndex = index
                    confirmSheet()
                }
            }.also { list.addView(it) }
        }
        (column.getChildAt(0) as TextView).text = title
        sheetViews = views
        sheetLayer.visibility = View.VISIBLE
        bar.visibility = View.GONE
        paintSheet()
        handler.removeCallbacks(hide)
    }

    private fun closeSheet() {
        sheet = Sheet.Bar
        sheetLayer.visibility = View.GONE
        bar.visibility = View.VISIBLE
        paintButtons()
        poke()
    }

    private fun confirmSheet() {
        val code = KeyEvent.KEYCODE_DPAD_CENTER
        when (sheet) {
            Sheet.Menu -> onMenu(code)
            Sheet.Speed -> onSpeed(code)
            Sheet.Scale -> onScale(code)
            Sheet.Subs -> onSubs(code)
            Sheet.Seasons -> onSeasons(code)
            Sheet.Episodes -> onEpisodes(code)
            Sheet.Bar -> Unit
        }
    }

    private fun paintSheet() {
        sheetViews.forEachIndexed { index, view ->
            val on = index == sheetIndex
            view.background = pill(on)
            view.setTextColor(if (on) Color.BLACK else Color.WHITE)
        }
        val row = sheetViews.getOrNull(sheetIndex) ?: return
        val scroll = sheetScroll ?: return
        scroll.post {
            val top = row.top
            val bottom = row.bottom
            val y = scroll.scrollY
            val height = scroll.height
            when {
                top < y -> scroll.scrollTo(0, top)
                bottom > y + height -> scroll.scrollTo(0, (bottom - height).coerceAtLeast(0))
            }
        }
    }

    private fun refreshMeta() {
        if (!::titleView.isInitialized) return
        val episodes = host.episodes()
        val index = host.episodeIndex()
        val episode = episodes.getOrNull(index)
        titleView.text = title.ifBlank { "Видео" }
        val counter = if (episodes.size > 1 && episode != null) {
            "${episode.season} сезон ${episode.episode} серия"
        } else {
            ""
        }
        counterView.text = counter
        counterView.visibility = if (counter.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun show() {
        shown = true
        sheet = Sheet.Bar
        sheetLayer.visibility = View.GONE
        bar.visibility = View.VISIBLE
        paintButtons()
        paintTimes()
        refreshMeta()
        handler.removeCallbacks(tick)
        handler.post(tick)
        poke()
    }

    private fun hide() {
        shown = false
        sheet = Sheet.Bar
        bar.visibility = View.GONE
        sheetLayer.visibility = View.GONE
        handler.removeCallbacks(tick)
        handler.removeCallbacks(hide)
    }

    private fun poke() {
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, 4_500L)
    }

    private fun move(delta: Int) {
        val enabled = buttons.indices.filter { buttons[it].enabled }
        if (enabled.isEmpty()) return
        val at = enabled.indexOf(focus).let { if (it < 0) 0 else it }
        focus = enabled[(at + delta).floorMod(enabled.size)]
        paintButtons()
    }

    private fun paintButtons() {
        val subs = textTracks().isNotEmpty()
        buttons.forEachIndexed { index, button ->
            val count = host.episodes().size
            val at = host.episodeIndex()
            button.enabled = when (button.id) {
                "episodes" -> count > 1
                "prev" -> at > 0
                "next" -> at in 0 until count - 1
                "subtitles" -> subs
                else -> true
            }
            val on = index == focus && button.enabled
            button.view.background = pill(on)
            button.view.alpha = if (button.enabled) 1f else 0.35f
            button.label.setTextColor(if (on) Color.BLACK else Color.WHITE)
            if (button.id == "playpause") {
                val playing = player()?.isPlaying == true
                button.label.text = if (playing) "Пауза" else "Play"
            }
        }
        if (!buttons[focus].enabled) {
            val next = buttons.indices.firstOrNull { buttons[it].enabled } ?: return
            focus = next
            paintButtons()
        }
    }

    private fun paintTimes() {
        val exo = player() ?: return
        val length = exo.duration.takeIf { it > 0L } ?: 0L
        val pos = exo.currentPosition.coerceAtLeast(0L).let { if (length > 0L) it.coerceAtMost(length) else it }
        val buf = exo.bufferedPosition.coerceAtLeast(0L).let { if (length > 0L) it.coerceAtMost(length) else it }
        position.text = clock(pos)
        duration.text = clock(length)
        buttons.firstOrNull { it.id == "playpause" }?.label?.text = if (exo.isPlaying) "Пауза" else "Play"
        val width = track.width
        if (width > 0 && length > 0L) {
            buffered.layoutParams.width = (width * (buf.toFloat() / length)).toInt().coerceIn(0, width)
            played.layoutParams.width = (width * (pos.toFloat() / length)).toInt().coerceIn(0, width)
            buffered.requestLayout()
            played.requestLayout()
        }
    }

    private fun applySubtitle(index: Int) {
        val exo = player() ?: return
        val tracks = textTracks()
        textPick = index
        val builder = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (index !in tracks.indices) {
            exo.trackSelectionParameters = builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            return
        }
        val (group, track) = tracks[index]
        exo.trackSelectionParameters = builder
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(track)))
            .build()
    }

    private fun textTracks(): List<Pair<Tracks.Group, Int>> {
        val exo = player() ?: return emptyList()
        val out = ArrayList<Pair<Tracks.Group, Int>>()
        exo.currentTracks.groups.forEach { group ->
            if (group.type != C.TRACK_TYPE_TEXT) return@forEach
            for (track in 0 until group.length) {
                val mime = group.getTrackFormat(track).sampleMimeType
                if (group.isTrackSupported(track) || !mime.isNullOrBlank()) out += group to track
            }
        }
        return out
    }

    private fun buildBar() {
        val screenW = root.resources.displayMetrics.widthPixels
        val screenH = root.resources.displayMetrics.heightPixels
        bar.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM,
        ).apply {
            marginStart = (screenW * 0.04f).toInt().coerceIn(dp(32), dp(72))
            marginEnd = marginStart
            bottomMargin = (screenH * 0.035f).toInt().coerceIn(dp(24), dp(48))
        }
        bar.visibility = View.GONE
        val card = LinearLayout(root.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (screenW * 0.035f).toInt().coerceIn(dp(28), dp(52)),
                (screenH * 0.018f).toInt().coerceIn(dp(14), dp(24)),
                (screenW * 0.035f).toInt().coerceIn(dp(28), dp(52)),
                (screenH * 0.018f).toInt().coerceIn(dp(14), dp(24)),
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#D91A1A1A"))
            }
        }
        titleView = label(title.ifBlank { "Видео" }, 18f, true)
        counterView = label("", 16f, true).apply {
            setTextColor(Color.parseColor("#DADADA"))
            visibility = View.GONE
        }
        card.addView(row {
            addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(counterView)
        })
        track = FrameLayout(root.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(16),
            ).apply { topMargin = dp(8) }
        }
        val rail = FrameLayout(root.context).apply {
            setBackgroundColor(Color.parseColor("#3F3F3F"))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(4),
                Gravity.BOTTOM,
            ).apply { bottomMargin = dp(6) }
        }
        buffered = View(root.context).apply {
            setBackgroundColor(Color.parseColor("#6A6A6A"))
            layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        played = View(root.context).apply {
            setBackgroundColor(Color.parseColor("#D3D3D3"))
            layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        rail.addView(buffered)
        rail.addView(played)
        track.addView(rail)
        card.addView(track)
        position = label("00:00:00", 16f, false).apply { setTextColor(Color.parseColor("#A8A8A8")) }
        duration = label("00:00:00", 16f, false).apply {
            setTextColor(Color.parseColor("#A8A8A8"))
            gravity = Gravity.END
        }
        card.addView(row {
            addView(position, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(duration)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })
        qualityView = label("Качество: $quality", 15f, true).apply { setTextColor(Color.parseColor("#DADADA")) }
        audioView = label("Озвучка: ${audio.ifBlank { "—" }}", 15f, true).apply {
            setTextColor(Color.parseColor("#DADADA"))
            gravity = Gravity.END
        }
        card.addView(row {
            addView(qualityView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(audioView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })
        val actions = LinearLayout(root.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14) }
        }
        listOf(
            "settings" to "Настр.",
            "episodes" to "Сезоны",
            "prev" to "Пред.",
            "rewind" to "-30",
            "playpause" to "Play",
            "forward" to "+30",
            "next" to "След.",
            "subtitles" to "Субт.",
            "collapse" to "Выход",
        ).forEachIndexed { index, (id, caption) ->
            val captionView = label(caption, 11f, true).apply { gravity = Gravity.CENTER }
            val cell = LinearLayout(root.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = pill(false)
                addView(captionView)
                isFocusable = false
                setOnClickListener {
                    if (!buttons[index].enabled) return@setOnClickListener
                    focus = index
                    activate(id)
                }
            }
            actions.addView(cell, LinearLayout.LayoutParams(
                0,
                (screenH * 0.06f).toInt().coerceIn(dp(48), dp(66)),
                if (id == "playpause") 1.2f else 1f,
            ).apply { if (index > 0) marginStart = dp(10) })
            buttons += Button(id, cell, captionView, true)
        }
        card.addView(actions)
        bar.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ))
    }

    private fun buildSheet() {
        sheetLayer.setBackgroundColor(Color.parseColor("#D9272727"))
        sheetLayer.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        sheetLayer.visibility = View.GONE
        val column = LinearLayout(root.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(56), dp(36), dp(56), dp(36))
        }
        column.addView(label("Опции", 28f, true))
        val list = LinearLayout(root.context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(root.context).apply {
            isFocusable = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ).apply { topMargin = dp(20) }
        }
        sheetScroll = scroll
        column.addView(scroll)
        sheetLayer.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))
    }

    private fun row(fill: LinearLayout.() -> Unit): LinearLayout =
        LinearLayout(root.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            fill()
        }

    private fun label(text: String, size: Float, bold: Boolean): TextView =
        TextView(root.context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = size
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    private fun pill(selected: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        if (selected) {
            setColor(Color.parseColor("#F2F2F2"))
            setStroke(dp(1), Color.WHITE)
        } else {
            setColor(Color.parseColor("#2B2B2B"))
            setStroke(dp(1), Color.parseColor("#5A5A5A"))
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun clock(ms: Long): String {
        val total = (ms / 1000L).toInt().coerceAtLeast(0)
        return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    }

    private fun Float.strip(): String = if (this % 1f == 0f) toInt().toString() else toString()

    private fun Int.floorMod(size: Int): Int = ((this % size) + size) % size

    private fun ExoPlayer.seekBy(delta: Long) {
        val length = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        seekTo((currentPosition + delta).coerceIn(0L, length))
    }

    private fun Format.trackLabel(): String {
        val name = label?.takeIf { it.isNotBlank() }
        val lang = language?.takeIf { it.isNotBlank() && it != "und" }
        return name ?: lang.orEmpty()
    }

    private class Button(
        val id: String,
        val view: LinearLayout,
        val label: TextView,
        var enabled: Boolean,
    )

    private enum class Sheet { Bar, Menu, Speed, Scale, Subs, Seasons, Episodes }
}
