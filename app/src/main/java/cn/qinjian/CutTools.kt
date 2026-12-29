package cn.qinjian

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

// Thin, rounded strokes keep the commands legible on both sizes of toolbar.
private fun outline(name:String, path:String) =
    ImageVector.Builder(name,24.dp,24.dp,24f,24f).apply {
        addPath(pathData=PathParser().parsePathString(path).toNodes(),
            stroke=SolidColor(Color.Black),strokeLineWidth=1.8f,strokeLineCap=StrokeCap.Round,
            strokeLineJoin=StrokeJoin.Round)
    }.build()

object CutTools {
    val snap=outline("snap","M4,4 H9 V12 A3,3 0 0,0 15,12 V4 H20 V12 A8,8 0 0,1 4,12 Z M4,8 H9 M15,8 H20")
    val back=outline("back","M15.5,4 L7.5,12 L15.5,20")
    val undo=outline("undo","M8,4 L3,9 L8,14 M3,9 H14 A6,6 0 0,1 14,21 H11")
    val redo=outline("redo","M16,4 L21,9 L16,14 M21,9 H10 A6,6 0 0,0 10,21 H13")
    val help=outline("help","M12,2 A10,10 0 1,0 12.01,2 M9,9 A3,3 0 1,1 13.5,11.6 Q12,12.5 12,14 M12,17.3 V17.5")
    val plus=outline("plus","M4,12 H20 M12,4 V20")
    val smaller=outline("smaller","M10,3 A7,7 0 1,0 10.01,3 M15,15 L21,21 M7.3,10 H12.7")
    val bigger=outline("bigger","M10,3 A7,7 0 1,0 10.01,3 M15,15 L21,21 M7.3,10 H12.7 M10,7.3 V12.7")
    val fit=outline("fit","M3,9 V5 H7 M17,5 H21 V9 M21,15 V19 H17 M7,19 H3 V15 M7,11 V13 M10.3,9 V15 M13.7,10 V14 M17,11 V13")

    val export=outline("export","M8,9 H5 Q3,9 3,11 V20 Q3,22 5,22 H19 Q21,22 21,20 V11 Q21,9 19,9 H16 M12,15 V2 M7.5,6.5 L12,2 L16.5,6.5")
    val split=outline("split","M5.5,3 A3,3 0 1,0 5.51,9 A3,3 0 1,0 5.5,3 M5.5,15 A3,3 0 1,0 5.51,21 A3,3 0 1,0 5.5,15 M8,8 L21,20 M8,16 L21,4")
    val trim=outline("trim","M3,5 H6 V19 H3 M21,5 H18 V19 H21 M9,10 V14 M12,7 V17 M15,10 V14")
    val level=outline("level","M3,9 H6 L11,5 V19 L6,15 H3 Z M15,8 Q19,12 15,16 M18,5 Q25,12 18,19")
    val fade=outline("fade","M3,19 H21 M3,15 C12,15 9,5 21,5 M3,5 Q5,5 6,5.4 M9,7 L10,8 M14,13 L15,14 M18,15 H21")
    val copy=outline("copy","M10,8 H18 Q21,8 21,11 V18 Q21,21 18,21 H10 Q8,21 8,19 V10 Q8,8 10,8 Z M4,16 Q3,16 3,14 V6 Q3,3 6,3 H14 Q16,3 16,4")
    val trash=outline("trash","M3,6 H21 M9,5 V3 H15 V5 M5,6 L6.1,19 Q6.2,21 8,21 H16 Q17.8,21 17.9,19 L19,6 M10,10 V17 M14,10 V17")
    val move=outline("move","M3,12 H21 M6,9 L3,12 L6,15 M18,9 L21,12 L18,15 M12,3 V21 M9,6 L12,3 L15,6 M9,18 L12,21 L15,18")
}
