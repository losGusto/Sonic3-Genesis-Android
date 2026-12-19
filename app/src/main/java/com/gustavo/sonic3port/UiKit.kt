package com.gustavo.sonic3port

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** Pecas de visual compartilhadas pelos menus. */
object UiKit {
    val GOLD = 0xFFFFC400.toInt()
    val ORANGE = 0xFFFF8A00.toInt()
    val NAVY = 0xFF0A1330.toInt()
    val CARD = 0xFF13204A.toInt()
    val TILE = 0xFF1B2C66.toInt()
    val STROKE = 0xFF2F4290.toInt()
    val MUTED = 0xFF9FB0DA.toInt()

    fun rounded(ctx: Context, color: Int, radiusDp: Float, strokeColor: Int = 0, strokeDp: Float = 0f): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = radiusDp * ctx.resources.displayMetrics.density
        if (strokeDp > 0f) {
            d.setStroke(maxOf(1, (strokeDp * ctx.resources.displayMetrics.density).toInt()), strokeColor)
        }
        return d
    }

    fun goldGradient(ctx: Context, radiusDp: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(GOLD, ORANGE))
        d.cornerRadius = radiusDp * ctx.resources.displayMetrics.density
        return d
    }

    fun ripple(content: Drawable): Drawable =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null)

    /** Botao em formato de pilula: dourado (principal) ou escuro com borda. */
    fun pill(ctx: Context, label: String, primary: Boolean): TextView {
        val t = TextView(ctx)
        t.text = label
        t.textSize = 15f
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.setPadding(ctx.dp(18), ctx.dp(11), ctx.dp(18), ctx.dp(11))
        if (primary) {
            t.setTextColor(NAVY)
            t.background = ripple(goldGradient(ctx, 24f))
        } else {
            t.setTextColor(Color.WHITE)
            t.background = ripple(rounded(ctx, TILE, 24f, STROKE, 1f))
        }
        t.isClickable = true
        return t
    }

    /** Lista em dialogo com linhas largas e divisorias suaves. Devolve o dialogo (ainda nao mostrado). */
    fun listDialog(ctx: Context, title: String, items: Array<String>, onPick: (Int) -> Unit): AlertDialog {
        val lv = ListView(ctx)
        lv.divider = ColorDrawable(0x22FFFFFF)
        lv.dividerHeight = 1
        lv.adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val t = (convertView as? TextView) ?: TextView(ctx)
                t.text = items[position]
                t.textSize = 16f
                t.setTextColor(Color.WHITE)
                t.setPadding(ctx.dp(22), ctx.dp(15), ctx.dp(22), ctx.dp(15))
                return t
            }
        }
        val dlg = AlertDialog.Builder(ctx).setTitle(title).setView(lv).create()
        lv.setOnItemClickListener { _, _, pos, _ ->
            onPick(pos)
            dlg.dismiss()
        }
        return dlg
    }
}
