package cn.qinjian

import android.graphics.Rect
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal data class Sides(val left:Dp=0.dp,val right:Dp=0.dp) {
    val total get()=left+right
}
internal data class EditorInsets(val header:Sides=Sides(),val lanes:Sides=Sides(),val dock:Sides=Sides())

// Only a phone in the landscape editor uses immersive mode. System bars
// remain accessible by swiping, and are restored on exit or rotation.
@Composable internal fun MainActivity.EditorBars(immersive:Boolean) {
    DisposableEffect(immersive) {
        val bars=WindowCompat.getInsetsController(window,window.decorView)
        val original=bars.systemBarsBehavior
        val types=WindowInsetsCompat.Type.systemBars()
        if(immersive) {
            bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(types)
        }
        onDispose {
            if(immersive) {
                bars.systemBarsBehavior=original
                bars.show(types)
            }
        }
    }
}

// Portrait tools are taps and horizontal scrolls. Keep their centres clear
// of the swipe-only strip without reserving it twice. The full visible bars,
// keyboard, cutout and any area intercepting taps always take precedence.
@Composable internal fun portraitEditorInsets()=WindowInsets.safeDrawing
    .union(WindowInsets.waterfall)
    .union(WindowInsets.tappableElement)
    .union(WindowInsets.mandatorySystemGestures.exclude(WindowInsets(bottom=24.dp)))
    .union(WindowInsets(bottom=4.dp)) // Plus the dock’s 8 dp, matching its 12 dp sides.

@Composable internal fun editorBarsInsets()=WindowInsets.systemBars.union(WindowInsets.ime)
    .union(WindowInsets.waterfall).union(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))

// A side camera can intersect the track controls without touching either bar.
// Use the actual bounds for the vertical interval, and the OS-reported safe
// inset for depth. With no bounding rectangles, protect only the affected side.
@Composable internal fun editorInsets(width:Dp,height:Dp,holes:List<Rect>,saveFailed:Boolean):EditorInsets {
    val bars=editorBarsInsets()
    val cutout=WindowInsets.displayCutout
    return with(LocalDensity.current) {
        val l=bars.getLeft(this,LayoutDirection.Ltr)
        val r=bars.getRight(this,LayoutDirection.Ltr)
        val top=bars.getTop(this)
        val end=top+height.roundToPx()
        val fullWidth=width.roundToPx()+l+r
        val left=cutout.getLeft(this,LayoutDirection.Ltr)
        val right=cutout.getRight(this,LayoutDirection.Ltr)
        val margin=4.dp.roundToPx()
        fun sides(from:Int,to:Int):Sides {
            fun depth(safe:Int,occupied:Int,isLeft:Boolean):Dp {
                if(safe<=occupied) return 0.dp
                val bounds=holes.filter { if(isLeft) it.left<safe else it.right>fullWidth-safe }
                if(bounds.isNotEmpty() && bounds.none { it.top<to+margin && it.bottom>from-margin }) return 0.dp
                return (safe-occupied).toDp()
            }
            return Sides(depth(left,l,true),depth(right,r,false))
        }
        val first=sides(top,top+52.dp.roundToPx())
        val available=width-first.total
        val split=splitCommands(available.value,fontScale)
        val headerEnd=top+(if(split) 98.dp else 52.dp).roundToPx()
        val dockStart=end-63.dp.roundToPx()
        // The save warning may wrap, so protect its whole column until dismissed.
        val header=sides(top,if(saveFailed) end else headerEnd)
        val tracks=sides(top+52.dp.roundToPx(),dockStart)
        EditorInsets(header,tracks,sides(dockStart,end))
    }
}
internal fun splitCommands(width:Float,fontScale:Float)=width<595 || (width<650 && fontScale>1.2f)
