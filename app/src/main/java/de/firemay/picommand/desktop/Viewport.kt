package de.firemay.picommand.desktop

/** Ausschnitt des Pi-Bildschirms auf dem Handy: Vergrößerung und Verschiebung. [zoom] 1 = passt ganz hinein. */
data class Viewport(
    val viewW: Float = 1f, val viewH: Float = 1f,
    val deskW: Int = 1, val deskH: Int = 1,
    val zoom: Float = 1f,
    /** Linke obere Ecke des Pi-Bildes in Handy-Pixeln */
    val x: Float = 0f, val y: Float = 0f
) {
    val scale: Float get() = minOf(viewW / deskW, viewH / deskH) * zoom

    fun toDesktopX(px: Float) = ((px - x) / scale).coerceIn(0f, deskW - 1f)
    fun toDesktopY(py: Float) = ((py - y) / scale).coerceIn(0f, deskH - 1f)

    fun withSizes(vw: Float, vh: Float, dw: Int, dh: Int): Viewport =
        copy(viewW = vw.coerceAtLeast(1f), viewH = vh.coerceAtLeast(1f), deskW = dw.coerceAtLeast(1), deskH = dh.coerceAtLeast(1)).clamped()

    /** Vergrößert um den Punkt unter den Fingern */
    fun zoomBy(factor: Float, focusX: Float, focusY: Float): Viewport {
        val z = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val f = z / zoom
        return copy(zoom = z, x = focusX - (focusX - x) * f, y = focusY - (focusY - y) * f).clamped()
    }

    fun panBy(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy).clamped()

    /**
     * Der Ausschnitt wandert mit dem Mauszeiger (Pi-Koordinaten) mit: weich in Richtung Mitte, damit es nicht springt,
     * und nie so weit hinterher, dass der Zeiger an den Rand gerät. An den Rändern des Desktops bleibt das Bild stehen.
     */
    fun follow(cx: Float, cy: Float): Viewport {
        val eased = panBy((viewW / 2 - (x + cx * scale)) * EASE, (viewH / 2 - (y + cy * scale)) * EASE)
        return eased.keepInside(cx, cy)
    }

    private fun keepInside(cx: Float, cy: Float): Viewport {
        val mx = viewW * 0.2f
        val my = viewH * 0.2f
        val px = x + cx * scale
        val py = y + cy * scale
        val dx = if (px < mx) mx - px else if (px > viewW - mx) viewW - mx - px else 0f
        val dy = if (py < my) my - py else if (py > viewH - my) viewH - my - py else 0f
        return panBy(dx, dy)
    }

    private fun clamped(): Viewport {
        val w = deskW * scale
        val h = deskH * scale
        return copy(
            x = if (w <= viewW) (viewW - w) / 2 else x.coerceIn(viewW - w, 0f),
            y = if (h <= viewH) (viewH - h) / 2 else y.coerceIn(viewH - h, 0f)
        )
    }

    companion object {
        const val MAX_ZOOM = 6f
        private const val EASE = 0.3f
    }
}
