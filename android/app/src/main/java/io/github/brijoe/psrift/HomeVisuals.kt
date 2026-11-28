// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Original abstract console illustration; decorative, not a live device-state visualization. */
@Composable
internal fun ConsoleStage(modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "" }) {
        val w=size.width; val h=size.height
        drawCircle(Brush.radialGradient(listOf(Color(0x3359bde5),Color.Transparent),Offset(w*.52f,h*.44f),w*.48f),w*.48f,Offset(w*.52f,h*.44f))
        drawOval(Brush.radialGradient(listOf(Color(0x66000000),Color.Transparent)),Offset(w*.13f,h*.83f),Size(w*.77f,h*.13f))
        val back=Path().apply {
            moveTo(w*.51f,h*.13f);cubicTo(w*.67f,h*.11f,w*.68f,h*.12f,w*.72f,h*.21f)
            lineTo(w*.69f,h*.85f);lineTo(w*.50f,h*.88f);close()
        }
        drawPath(back,Brush.linearGradient(listOf(Color(0xffbacbdd),Color(0xff5b7495)),Offset(w*.48f,0f),Offset(w*.75f,h)))
        val core=Path().apply {moveTo(w*.48f,h*.18f);lineTo(w*.61f,h*.17f);lineTo(w*.59f,h*.88f);lineTo(w*.43f,h*.90f);close()}
        drawPath(core,Brush.linearGradient(listOf(Color(0xff25374d),Color(0xff08111e))))
        val wing=Path().apply {
            moveTo(w*.29f,h*.10f);cubicTo(w*.40f,h*.16f,w*.44f,h*.13f,w*.52f,h*.13f)
            cubicTo(w*.48f,h*.33f,w*.48f,h*.67f,w*.50f,h*.88f)
            lineTo(w*.30f,h*.91f);cubicTo(w*.35f,h*.65f,w*.34f,h*.35f,w*.29f,h*.10f);close()
        }
        drawPath(wing,Brush.linearGradient(listOf(Color(0xfff1f7ff),Color(0xffa0b8d3),Color(0xffd3e2f4)),Offset(w*.28f,h*.1f),Offset(w*.54f,h)))
        val highlight=Path().apply {moveTo(w*.30f,h*.12f);cubicTo(w*.40f,h*.18f,w*.44f,h*.15f,w*.50f,h*.15f)}
        drawPath(highlight,Color(0xb3ffffff),style=Stroke(width=1.8.dp.toPx(),cap=StrokeCap.Round))
        val light=Path().apply {moveTo(w*.516f,h*.20f);cubicTo(w*.50f,h*.43f,w*.50f,h*.70f,w*.515f,h*.83f)}
        drawPath(light,Color(0x304eb9ff),style=Stroke(width=7.dp.toPx(),cap=StrokeCap.Round))
        drawPath(light,Color(0xff8cdcff),style=Stroke(width=1.2.dp.toPx(),cap=StrokeCap.Round))
        drawLine(Color(0x228ecbff),Offset(w*.18f,h*.94f),Offset(w*.81f,h*.94f),1.dp.toPx())
    }
}

@Composable
private fun DirectionGlyph(keyboard: Boolean) {
    Canvas(Modifier.size(24.dp)) {
        val w=size.width; val h=size.height; val color=Color(0xffc6d9ec)
        if(keyboard){
            drawLine(color,Offset(w*.15f,h*.53f),Offset(w*.85f,h*.53f),1.5.dp.toPx(),StrokeCap.Round)
            drawLine(color,Offset(w*.5f,h*.16f),Offset(w*.5f,h*.86f),1.5.dp.toPx(),StrokeCap.Round)
            for((a,b) in listOf(Offset(.15f,.53f) to Offset(.28f,.40f),Offset(.15f,.53f) to Offset(.28f,.66f),Offset(.85f,.53f) to Offset(.72f,.40f),Offset(.85f,.53f) to Offset(.72f,.66f),Offset(.5f,.16f) to Offset(.37f,.29f),Offset(.5f,.16f) to Offset(.63f,.29f))){drawLine(color,Offset(w*a.x,h*a.y),Offset(w*b.x,h*b.y),1.4.dp.toPx(),StrokeCap.Round)}
        }else{
            val p=Path().apply{moveTo(w*.37f,h*.08f);lineTo(w*.63f,h*.08f);lineTo(w*.63f,h*.37f);lineTo(w*.92f,h*.37f);lineTo(w*.92f,h*.63f);lineTo(w*.63f,h*.63f);lineTo(w*.63f,h*.92f);lineTo(w*.37f,h*.92f);lineTo(w*.37f,h*.63f);lineTo(w*.08f,h*.63f);lineTo(w*.08f,h*.37f);lineTo(w*.37f,h*.37f);close()}
            drawPath(p,Color(0x1fdbedff));drawPath(p,color,style=Stroke(1.2.dp.toPx()))
            drawCircle(Color(0xff6c93b6),w*.07f,Offset(w*.5f,h*.5f))
        }
    }
}

@Composable
private fun Hint(key: String, label: String, keyboard: Boolean, directional: Boolean = false) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.semantics(mergeDescendants=true) { contentDescription="$key $label" }) {
        if(directional) DirectionGlyph(keyboard)
        else Box(Modifier.defaultMinSize(minWidth=if(keyboard)40.dp else 25.dp,minHeight=25.dp)
            .background(Color(0x123d6282),if(keyboard)RoundedCornerShape(6.dp) else CircleShape)
            .border(1.dp,Color(0x668daac6),if(keyboard)RoundedCornerShape(6.dp) else CircleShape)
            .padding(horizontal=if(keyboard)6.dp else 0.dp),contentAlignment=Alignment.Center){
            Text(key,color=Color(0xffe2effb),fontSize=11.sp,fontWeight=FontWeight.SemiBold)
        }
        Text(label,color=Color(0xffa9c0d7),fontSize=12.sp)
    }
}

@Composable
internal fun ControllerHints(confirm: String, back: String, keyboard: Boolean, visible: Boolean, zh: Boolean) {
    Box(Modifier.fillMaxWidth().height(40.dp)) {
        if(visible) Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(24.dp)) {
            Hint(if(keyboard)"Arrows" else "D-pad",if(zh)"选择" else "Navigate",keyboard,true)
            Spacer(Modifier.weight(1f))
            Hint(if(keyboard)"Enter" else "A",confirm,keyboard)
            Hint(if(keyboard)"Esc" else "B",back,keyboard)
        }
    }
}
