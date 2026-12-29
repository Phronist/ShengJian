package cn.qinjian

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.*

// One lighting model for floating commands. Embedded groups sit closer to the
// work surface. Only the scrolling library needs a live backdrop.
@Composable fun Modifier.glass(scene:GlassScene?=null,embedded:Boolean=false,
                               corner:CornerSize=CornerSize(50)):Modifier {
    val dark=LocalPalette.current.dark
    val panel=Panel
    val shadow=drawWithCache {
        val r=CornerRadius(corner.toPx(size,this).coerceAtMost(size.minDimension/2))
        val cut=Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero,size),r)) }
        val unit=1.dp.toPx()*(if(embedded) .52f else 1f)
        val shade=if(dark) Color.Black else Color(0xff20232e)
        onDrawBehind {
            clipPath(cut,ClipOp.Difference) {
                for(i in 1..5) {
                    val spread=i*unit*1.32f
                    val opacity=(6-i)*(if(dark) .013f else .0053f)*(if(embedded) .65f else 1f)
                    drawRoundRect(shade.copy(opacity),Offset(-spread,unit*1.65f-spread),
                        Size(size.width+2*spread,size.height+2*spread),CornerRadius(r.x+spread))
                }
            }
        }
    }
    return shadow.clip(RoundedCornerShape(corner)).refracted(scene).drawWithCache {
        val w=.85.dp.toPx()
        val radius=corner.toPx(size,this).coerceAtMost(size.minDimension/2)
        val r=CornerRadius((radius-w/2).coerceAtLeast(0f))
        val rim=Brush.linearGradient(
            0f to Color.White.copy(if(dark) .43f else 1f),
            .28f to Color.White.copy(if(dark) .09f else .64f),
            .53f to (if(dark) Color(0x0cffffff) else Color(0x12828a97)),
            .8f to Color.White.copy(if(dark) .19f else .7f),
            1f to Color.White.copy(if(dark) .35f else 1f),end=Offset(size.width,size.height))
        val tint=Brush.verticalGradient(if(dark)
            listOf(Color(0x27ffffff),Color(0x12ffffff),Color(0x1effffff))
            else listOf(Color(0xe8ffffff),Color(0x548a919e).copy(.065f),Color(0xbaffffff)))
        onDrawBehind {
            if(scene!=null) {
                val live=Build.VERSION.SDK_INT>=31 && drawContext.canvas.nativeCanvas.isHardwareAccelerated
                drawRect(if(live) panel.copy(if(dark) .65f else .46f) else panel.copy(.95f))
            }
            drawRect(tint)
            drawRoundRect(rim,Offset(w/2,w/2),Size(size.width-w,size.height-w),r,style=Stroke(w))
        }
    }
}

// A grouped key touches the outside edge of its container. Inset its
// entire face equally, without adding another horizontal-only spacer.
internal val GroupGap=3.dp
internal val DockCorner=18.dp
internal val ToolGap=6.dp

// A selection lives inside its parent, without another outer edge or shadow.
@Composable fun Modifier.selectionLens(active:Boolean,accent:Color=Blue,gap:Dp=GroupGap):Modifier {
    val phase=animateFloatAsState(if(active) 1f else 0f,spring(.8f,520f),label="选中")
    val dark=LocalPalette.current.dark
    return drawWithCache {
        val wash=Brush.verticalGradient(listOf(accent.copy(if(dark) .28f else .19f),
            accent.copy(if(dark) .17f else .115f)))
        onDrawBehind {
            val f=phase.value.coerceIn(0f,1f)
            if(f>0f) {
                val inset=gap.toPx()
                val face=Size(size.width-2*inset,size.height-2*inset)
                if(face.minDimension>0f) drawRoundRect(wash,Offset(inset,inset),face,
                    CornerRadius(face.minDimension/2),alpha=f)
            }
        }
    }
}

// Scale and fade together. No full-screen blur or abrupt filter switch.
@Composable fun Modifier.sheetDepth(open:Boolean):Modifier {
    val depth=animateFloatAsState(if(open) 1f else 0f,spring(.93f,360f),label="面板景深")
    return graphicsLayer {
        val t=depth.value.coerceIn(0f,1f)
        scaleX=1f-.025f*t
        scaleY=scaleX
        translationY=6.dp.toPx()*t
        shape=RoundedCornerShape((22*t).dp)
        clip=t>.01f
    }
}

@Composable fun PlaySymbol(playing:Boolean,small:Boolean) {
    val phase=animateFloatAsState(if(playing) 1f else 0f,spring(.78f,480f),label="播放暂停变形")
    val name=if(playing) "暂停" else "播放"
    val ink=Panel
    Canvas(Modifier.size(if(small) 25.dp else 32.dp).semantics {contentDescription=name}) {
        // The two trapezoids share an edge when paused and separate into bars.
        val t=phase.value.coerceIn(0f,1f)
        val d=size.minDimension
        fun blend(a:Float,b:Float)=d*(a+(b-a)*t)
        fun piece(l:Float,r:Float,a:Float,b:Float) {
            val path=Path().apply {
                moveTo(l,a); lineTo(r,b);lineTo(r,d-b);lineTo(l,d-a);close()
            }
            drawPath(path,ink)
            drawPath(path,ink,style=Stroke(width=.098f*d,join=StrokeJoin.Round))
        }
        piece(blend(.24f,.17f),blend(.57f,.36f),blend(.11f,.14f),blend(.305f,.14f))
        piece(blend(.57f,.64f),blend(.9f,.83f),blend(.305f,.14f),blend(.5f,.14f))
    }
}

// Keep the foreground label outside the filter. Only the project list under
// the import control participates in the blur and lens effect.
// Record the scene before the controls are drawn, never a screenshot. A
// RenderNode may be replayed through several small lenses without CPU readback.
class GlassScene(val layer:GraphicsLayer) {
    var location by mutableStateOf<LayoutCoordinates?>(null)
}
@Composable fun rememberScene():GlassScene {
    val layer=rememberGraphicsLayer()
    return remember(layer) { GlassScene(layer) }
}
fun Modifier.recordScene(scene:GlassScene)=onGloballyPositioned { scene.location=it }
    .drawWithContent {
        if(drawContext.canvas.nativeCanvas.isHardwareAccelerated && Build.VERSION.SDK_INT>=31) {
            scene.layer.record { this@drawWithContent.drawContent() }
            drawLayer(scene.layer)
        } else drawContent()
    }

@Composable private fun Modifier.refracted(scene:GlassScene?):Modifier {
    if(scene==null || Build.VERSION.SDK_INT<31) return this
    val patch=rememberGraphicsLayer()
    val effect=if(Build.VERSION.SDK_INT>=33) rememberLens() else null
    val density=LocalDensity.current.density
    val blur=remember(density) {
        android.graphics.RenderEffect.createBlurEffect(8*density,8*density,android.graphics.Shader.TileMode.CLAMP)
    }
    var destination by remember(scene) { mutableStateOf<LayoutCoordinates?>(null) }
    var offset by remember(scene) { mutableStateOf<Offset?>(null) }
    return onGloballyPositioned { target ->
        destination=target
        val origin=scene.location
        if(origin!=null && origin.isAttached && target.isAttached) offset=origin.localPositionOf(target,Offset.Zero)
    }.drawWithCache {
        val lens=effect?.invoke(size,size.minDimension*.5f)
        patch.renderEffect=(if(lens!=null)
            android.graphics.RenderEffect.createChainEffect(lens.asAndroidRenderEffect(),blur)
            else blur).asComposeRenderEffect()
        onDrawBehind {
            val origin=scene.location
            val target=destination
            val at=offset ?: if(origin?.isAttached==true && target?.isAttached==true)
                origin.localPositionOf(target,Offset.Zero) else null
            if(at!=null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                patch.record { translate(-at.x,-at.y) { drawLayer(scene.layer) } }
                drawLayer(patch)
            }
        }
    }
}

@androidx.annotation.RequiresApi(33)
@Composable private fun rememberLens():((Size,Float)->RenderEffect)? {
    val lens=remember {
        runCatching { android.graphics.RuntimeShader("""
            uniform shader art;
            uniform float2 bounds;
            uniform float radius;
            half4 main(float2 pixel) {
                float2 center = bounds * 0.5;
                float2 p = pixel - center;
                float2 q = abs(p) - (center - radius);
                float2 curve = max(q, float2(0.0));
                float distanceIn = radius - length(curve) - min(max(q.x, q.y), 0.0);
                float2 normal = sign(p) * curve / max(length(curve), 0.001);
                float t = clamp(distanceIn / radius, 0.0, 1.0);
                float slope = (1.0-t)*(1.0-t);
                float2 sampleAt = pixel - normal * (radius * 0.24 * slope);
                half4 col = art.eval(sampleAt);
                float light = dot(normal, float2(-0.48,-0.88));
                float spec = pow(abs(light),6.0) * slope;
                return half4(mix(col.rgb,half3(col.a),half(0.22 * spec)),col.a);
            }
        """.trimIndent()) }.getOrNull()
    } ?: return null
    return remember(lens) {
        { size:Size, radius:Float ->
            lens.setFloatUniform("bounds",size.width,size.height)
            lens.setFloatUniform("radius",radius.coerceAtLeast(1f))
            android.graphics.RenderEffect.createRuntimeShaderEffect(lens,"art").asComposeRenderEffect()
        }
    }
}
