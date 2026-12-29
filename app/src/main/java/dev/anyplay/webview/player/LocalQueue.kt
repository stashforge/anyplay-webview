package dev.anyplay.webview.player

import android.net.Uri
import android.view.*
import android.widget.*
import dev.anyplay.webview.R
import dev.anyplay.webview.pressFeedback
import java.util.concurrent.Executors

internal data class QueueVideo(val uri: Uri, val name: String, val duration: Long, val documentId: String = "")

internal class LocalQueue(val original: List<QueueVideo>, var current: QueueVideo) {
    val items = original.toMutableList()
    var repeat = 0
    var shuffled = false
    fun neighbor(delta: Int): QueueVideo? {
        val index = items.indexOf(current) + delta
        return if (repeat == 2 && items.size > 1) items[Math.floorMod(index, items.size)] else items.getOrNull(index)
    }
    fun shuffle() {
        shuffled = !shuffled
        if (shuffled) {
            items.remove(current)
            items.shuffle()
            items.add(0,current)
        } else {
            val order = original.withIndex().associate { it.value to it.index }
            items.sortBy { order[it] }
        }
    }
}

internal fun PlayerChoices.playlist(queue: LocalQueue, play: (QueueVideo) -> Unit, changed: () -> Unit) {
    val worker = Executors.newSingleThreadExecutor()
    val list = ListView(context).apply {
        divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        dividerHeight = dp(8)
        isVerticalScrollBarEnabled = false
        setPadding(dp(8),dp(8),dp(8),dp(8))
        clipToPadding = false
    }
    val parent = scroll.parent as LinearLayout
    parent.removeView(scroll)
    parent.addView(list, LinearLayout.LayoutParams(-1,-2,1f))
    list.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {}
        override fun onViewDetachedFromWindow(view: View) { worker.shutdownNow() }
    })
    var dragging: QueueVideo? = null
    list.adapter = object : BaseAdapter() {
        override fun getCount() = queue.items.size
        override fun getItem(i: Int) = queue.items[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val item = getItem(i)
            val active = item == queue.current
            return LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(72)
                setPadding(0,dp(6),0,dp(6))
                background = rounded(if (active) tint else 0,16)
                pressFeedback(16)
                fun icon(id: Int, label: String) = ImageButton(context).apply {
                    background = null
                    setImageResource(id)
                    contentDescription = label
                    setColorFilter(if (active) accent else ink)
                }.also { addView(it, LinearLayout.LayoutParams(dp(48),dp(48))) }
                val row = this
                val handle = icon(R.drawable.ms_drag_handle,"Move")
                fun beginDrag(anchor: View): Boolean {
                    val shadow = object : View.DragShadowBuilder(row) {
                        override fun onProvideShadowMetrics(size: android.graphics.Point, touch: android.graphics.Point) {
                            size.set(row.width,row.height)
                            touch.set(if (anchor === handle) handle.left+handle.width/2 else row.width/2,row.height/2)
                        }
                        override fun onDrawShadow(canvas: android.graphics.Canvas) {
                            val bg = rounded(palette.color(R.color.player_feedback),16)
                            bg.setBounds(0,0,row.width,row.height)
                            bg.draw(canvas)
                            row.draw(canvas)
                        }
                    }
                    dragging = item
                    if (!row.startDragAndDrop(null,shadow,item,0)) {
                        dragging = null
                        return false
                    }
                    row.alpha = .32f
                    return true
                }
                handle.setOnLongClickListener { beginDrag(it) }
                setOnLongClickListener { beginDrag(it) }
                val preview = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = rounded(tint,8)
                    clipToOutline = true
                }
                addView(FrameLayout(context).apply {
                    addView(preview)
                    val seconds = item.duration / 1000
                    if (seconds > 0) addView(TextView(context).apply {
                        text = context.getString(R.string.queue_time,seconds/60,seconds%60)
                        textSize = 11f
                        setTextColor(android.graphics.Color.WHITE)
                        background = rounded(context.getColor(R.color.duration_surface),4)
                        setPadding(dp(3),0,dp(3),0)
                    },FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply {
                        marginEnd = dp(4)
                        bottomMargin = dp(4)
                    })
                },LinearLayout.LayoutParams(dp(if (list.width < dp(340)) 80 else 96),dp(if (list.width < dp(340)) 52 else 60)))
                addView(TextView(context).apply {
                    text = item.name
                    textSize = 14f
                    typeface = android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
                    setLineSpacing(dp(4).toFloat(),1f)
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(ink)
                    setPadding(dp(12),0,dp(4),0)
                },LinearLayout.LayoutParams(0,-2,1f))
                if (queue.items.size > 1) icon(R.drawable.ms_close,"Remove from queue").setOnClickListener {
                    if (active) {
                        val next = queue.items[(i+1)%count]
                        play(next)
                        if (queue.current != next) return@setOnClickListener
                    }
                    queue.items.remove(item)
                    notifyDataSetChanged()
                    changed()
                }
                setOnClickListener { dismiss(); if (!active) play(item) }
                setOnDragListener { target,event ->
                    if (event.action == DragEvent.ACTION_DRAG_ENDED) {
                        target.alpha = 1f
                        target.translationY = 0f
                        dragging = null
                        return@setOnDragListener true
                    }
                    if (dragging == null || event.localState !== dragging) false else {
                        if (event.action == DragEvent.ACTION_DRAG_ENTERED && dragging != item) {
                            target.translationY = if (i > queue.items.indexOf(dragging!!)) -dp(4).toFloat() else dp(4).toFloat()
                        }
                        if (event.action == DragEvent.ACTION_DRAG_EXITED) target.translationY = 0f
                        if (event.action == DragEvent.ACTION_DROP) {
                            val moving = dragging!!
                            if (queue.items.remove(moving)) queue.items.add(i.coerceAtMost(queue.items.size),moving)
                            notifyDataSetChanged()
                            changed()
                            dragging = null
                        }
                        true
                    }
                }
                if (!worker.isShutdown && android.os.Build.VERSION.SDK_INT >= 29) worker.execute {
                    val bitmap = runCatching {
                        context.contentResolver.loadThumbnail(item.uri,android.util.Size(300,180),null)
                    }.getOrNull()
                    if (bitmap != null) preview.post { preview.setImageBitmap(bitmap) }
                }
            }
        }
    }
    list.setSelection(queue.items.indexOf(queue.current))
}
