package com.healthtrackai.app.ui.product

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import com.healthtrackai.app.R
import com.healthtrackai.app.core.presentation.formatHealthNumber

object ProductSpace { val tiny=4.dp; val small=8.dp; val medium=16.dp; val large=20.dp; val huge=32.dp; val touch=48.dp; val icon=24.dp; val chart=96.dp; val ring=116.dp; val appBar=64.dp; val appBarExpanded=80.dp }
object ProductShape { val card=RoundedCornerShape(20.dp); val chip=RoundedCornerShape(12.dp); val pill=RoundedCornerShape(50) }
object ProductMotion { const val duration=280; val easing=FastOutSlowInEasing }
data class ProductColors(val primary:Color,val onPrimary:Color,val background:Color,val surface:Color,val elevated:Color,val text:Color,val muted:Color,val accent:Color,val semantic:List<Color>,val error:Color,val border:Color,val brand:Color)
val LocalProductColors=staticCompositionLocalOf { productColors(false) }
fun productColors(dark:Boolean)=if(dark)ProductColors(
 Color(0xFF2DD4BF),Color(0xFF00382F),Color(0xFF0B1120),Color(0xFF1E293B),
 Color(0xFF263449),Color(0xFFF8FAFC),Color(0xFF94A3B8),Color(0xFFD0B9E7),
 listOf(Color(0xFF9BD5B7),Color(0xFFEDC397),Color(0xFFCCB8EA),Color(0xFFA2D5ED),Color(0xFFEBB5C5),Color(0xFFDDCF93)),
 Color(0xFFFFB4AB),Color(0xFF334155),Color(0xFF2DD4BF))
 else ProductColors(
 Color(0xFF0F766E),Color.White,Color(0xFFF8FAFC),Color.White,
 Color(0xFFF0FDFA),Color(0xFF0F172A),Color(0xFF64748B),Color(0xFF71568C),
 listOf(Color(0xFF326C58),Color(0xFF795635),Color(0xFF655581),Color(0xFF31647E),Color(0xFF8B5063),Color(0xFF71602D)),
 Color(0xFFAF302E),Color(0xFFE2E8F0),Color(0xFF0D9488))
private val Inter=FontFamily(Font(R.font.inter))
private fun type(size:Int,line:Int,bold:Boolean=false)=TextStyle(fontFamily=Inter,fontSize=size.sp,lineHeight=line.sp,fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal,fontFeatureSettings="tnum")
val ProductTypography=Typography(
 displaySmall=type(32,40,true),headlineLarge=type(32,40,true),headlineMedium=type(28,36,true),headlineSmall=type(24,32,true),
 titleLarge=type(20,28,true),titleMedium=type(18,26,true),titleSmall=type(15,24,true),
 bodyLarge=type(15,24),bodyMedium=type(15,24),bodySmall=type(12,18),
 labelLarge=type(15,24,true),labelMedium=type(12,18,true),labelSmall=type(12,18))
@Composable fun ProductTheme(dark:Boolean,content:@Composable ()->Unit) {
 val c=productColors(dark)
 val reduced=rememberProductReducedMotion()
 CompositionLocalProvider(LocalProductColors provides c,LocalProductReducedMotion provides reduced) {
  MaterialTheme(colorScheme=if(dark)darkColorScheme(primary=c.primary,onPrimary=c.onPrimary,background=c.background,surface=c.surface,onSurface=c.text,onBackground=c.text,onSurfaceVariant=c.muted,secondaryContainer=c.elevated,onSecondaryContainer=c.primary,error=c.error,outlineVariant=c.border,outline=c.muted,surfaceContainer=c.elevated,surfaceContainerLow=c.surface)
  else lightColorScheme(primary=c.primary,onPrimary=c.onPrimary,background=c.background,surface=c.surface,onSurface=c.text,onBackground=c.text,onSurfaceVariant=c.muted,secondaryContainer=c.elevated,onSecondaryContainer=c.primary,error=c.error,outlineVariant=c.border,outline=c.muted,surfaceContainer=c.elevated,surfaceContainerLow=c.surface),
  typography=ProductTypography,content=content)
 }
}
enum class HealthIcon { Home, Today, Chart, Person, Activity, Flame, Moon, Drop, Heart, Smile, Plus, Back, Send, Check, Leaf, Shield, Settings, Sun, Refresh }
fun healthVector(icon:HealthIcon):ImageVector {
 val data=when(icon){
 HealthIcon.Home->"M3,10 L12,3 L21,10 L21,21 L15,21 L15,14 L9,14 L9,21 L3,21 Z"
 HealthIcon.Today->"M5,5 L19,5 Q21,5 21,7 L21,20 L3,20 L3,7 Q3,5 5,5 M7,3 L7,7 M17,3 L17,7 M3,10 L21,10"
 HealthIcon.Chart->"M4,20 L4,14 M10,20 L10,8 M16,20 L16,3 M22,20 L22,11"
 HealthIcon.Person->"M8,7 A4,4 0,1 0,16,7 A4,4 0,1 0,8,7 M4,21 L4,19 Q4,14 12,14 Q20,14 20,19 L20,21"
 HealthIcon.Activity->"M2,12 L6,12 L9,4 L14,20 L18,12 L22,12"
 HealthIcon.Flame->"M13,3 Q15,9 18,10 Q23,18 16,21 Q7,24 4,17 Q2,12 9,7 Q8,13 11,13 Q15,12 13,3 Z"
 HealthIcon.Moon->"M20,15 A9,9 0,1 1,9,3 A7,7 0,0 0,20,15 Z"
 HealthIcon.Drop->"M12,3 Q4,12 4,16 A8,8 0,0 0,20,16 Q20,12 12,3 Z"
 HealthIcon.Heart->"M12,21 L4,13 Q-1,6 5,4 Q9,2 12,7 Q15,2 19,4 Q25,6 20,13 Z"
 HealthIcon.Smile->"M3,12 A9,9 0,1 0,21,12 A9,9 0,1 0,3,12 M8,9 L8,10 M16,9 L16,10 M8,15 Q12,19 16,15"
 HealthIcon.Plus->"M12,4 L12,20 M4,12 L20,12"
 HealthIcon.Back->"M20,12 L4,12 M10,5 L3,12 L10,19"
 HealthIcon.Send->"M3,3 L22,12 L3,21 L7,12 Z M7,12 L22,12"
 HealthIcon.Check->"M5,12 L10,17 L20,6"
 HealthIcon.Leaf->"M20,3 Q3,1 3,14 Q3,24 13,20 Q23,17 20,3 Z M5,19 L15,9"
 HealthIcon.Shield->"M12,2 L21,6 L20,14 Q18,20 12,22 Q6,20 4,14 L3,6 Z M8,12 L11,15 L17,9"
 HealthIcon.Settings->"M3,7 L21,7 M3,17 L21,17 M8,4 L8,10 M16,14 L16,20"
 HealthIcon.Sun->"M8,12 A4,4 0,1 0,16,12 A4,4 0,1 0,8,12 M12,2 L12,4 M12,20 L12,22 M2,12 L4,12 M20,12 L22,12 M5,5 L6,6 M18,18 L19,19"
 HealthIcon.Refresh->"M20,8 A9,9 0,1 0,21,16 M20,3 L20,9 L14,9"
 }
 return ImageVector.Builder(icon.name,24.dp,24.dp,24f,24f).apply { addPath(fill=null,stroke=SolidColor(Color.Black),strokeLineWidth=2f,strokeLineCap=StrokeCap.Round,strokeLineJoin=StrokeJoin.Round,pathData=PathParser().parsePathString(data).toNodes()) }.build()
}
@Composable fun ProductIcon(icon:HealthIcon,modifier:Modifier=Modifier,label:String?=null,color:Color=LocalProductColors.current.primary) {
 val vector=remember(icon){healthVector(icon)}
 Icon(vector,label,modifier.size(ProductSpace.icon),tint=color)
}
@Composable fun ProductButton(label:String,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true) {
 val interaction=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
 Button(onClick,modifier.pressFeedback(interaction).heightIn(min=ProductSpace.touch),enabled=enabled,shape=ProductShape.pill,interactionSource=interaction){Text(label)}
}
@Composable fun ProductIconButton(icon:HealthIcon,label:String,onClick:()->Unit) {
 val interaction=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
 IconButton(onClick,Modifier.size(ProductSpace.touch).pressFeedback(interaction),interactionSource=interaction){ProductIcon(icon,label=label)}
}
@Composable fun ProductCard(modifier:Modifier=Modifier,tonal:Boolean=false,content:@Composable ColumnScope.()->Unit) {
 val c=LocalProductColors.current
 Card(modifier.fillMaxWidth(),shape=ProductShape.card,colors=CardDefaults.cardColors(containerColor=if(tonal)c.elevated else c.surface,contentColor=c.text),
 border=androidx.compose.foundation.BorderStroke(1.dp,c.border),elevation=CardDefaults.cardElevation(defaultElevation=1.dp)) {
 Column(Modifier.padding(ProductSpace.large),verticalArrangement=Arrangement.spacedBy(ProductSpace.medium),content=content)
 }
}
@Composable fun ProductChip(label:String,selected:Boolean=false,onClick:()->Unit) {
 val interaction=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
 FilterChip(selected,onClick,interactionSource=interaction,modifier=Modifier.pressFeedback(interaction).heightIn(min=ProductSpace.touch),shape=ProductShape.chip,label={Text(label,style=MaterialTheme.typography.labelMedium)})
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun SegmentedControl(labels:List<String>,selected:Int,onSelect:(Int)->Unit) {
 FlowRow(horizontalArrangement=Arrangement.spacedBy(ProductSpace.small),verticalArrangement=Arrangement.spacedBy(ProductSpace.small)) { labels.forEachIndexed { i,s->ProductChip(s,i==selected){onSelect(i)} } }
}
@Composable fun ProgressRing(value:Float,label:String) {
 val c=LocalProductColors.current
 var revealed by remember {mutableStateOf(false)}
 LaunchedEffect(Unit){revealed=true}
 val fraction by animateFloatAsState(if(revealed)value.coerceIn(0f,1f) else 0f,tween(ProductMotion.duration,easing=ProductMotion.easing),label="score")
 Box(Modifier.size(ProductSpace.ring).semantics { contentDescription=label; progressBarRangeInfo=ProgressBarRangeInfo(value,0f..1f) },contentAlignment=Alignment.Center) {
 Canvas(Modifier.fillMaxSize()){val w=8.dp.toPx();drawArc(c.primary.copy(alpha=.13f),0f,360f,false,style=Stroke(w));drawArc(c.brand,-90f,360*fraction,false,style=Stroke(w,cap=StrokeCap.Round))}
 Text(formatHealthNumber(value*100),style=MaterialTheme.typography.displaySmall)
 }
}
/** Null observations break both the line and its area. No gaps are filled with zero. */
@Composable fun TrendChart(values:List<Float?>,label:String,modifier:Modifier=Modifier,bars:Boolean=false,color:Color=LocalProductColors.current.primary) {
 var revealed by remember(values) {mutableStateOf(false)}
 LaunchedEffect(values){revealed=true}
 val reveal by animateFloatAsState(if(values.isEmpty()||!revealed)0f else 1f,tween(ProductMotion.duration),label="trend")
 Canvas(modifier.fillMaxWidth().height(ProductSpace.chart).semantics {contentDescription=label}) {
 val actual=values.filterNotNull();if(actual.isEmpty())return@Canvas
 val low=if(bars)0f else actual.min()*.92f;val high=(actual.max()*1.08f).coerceAtLeast(low+1)
 val step=size.width/values.size
 fun x(i:Int)=step*(i+.5f)
 fun y(v:Float)=size.height*(1-(v-low)/(high-low))
 if(bars)values.forEachIndexed {i,v->v?.let {drawRoundRect(color.copy(alpha=.7f),androidx.compose.ui.geometry.Offset(x(i)-step*.25f,size.height-(size.height-y(it))*reveal),androidx.compose.ui.geometry.Size(step*.5f,(size.height-y(it))*reveal),androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))}}
 else {
 clipRect(right=size.width*reveal) {
 var start=0
 while(start<values.size){if(values[start]==null){start++;continue};var end=start;while(end+1<values.size&&values[end+1]!=null)end++
 val line=Path().apply {moveTo(x(start),y(values[start]!!));for(i in start+1..end)lineTo(x(i),y(values[i]!!))}
 val area=Path().apply {addPath(line);lineTo(x(end),size.height);lineTo(x(start),size.height);close()}
 drawPath(area,Brush.verticalGradient(listOf(color.copy(alpha=.15f),Color.Transparent)))
 drawPath(line,color,style=Stroke(2.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round));for(i in start..end)drawCircle(color,3.dp.toPx(),androidx.compose.ui.geometry.Offset(x(i),y(values[i]!!)));start=end+1
 }
 }
 }
 }
}
@Composable fun ProductEmptyState(onAdd:()->Unit) {
 ProductCard {ProductIcon(HealthIcon.Leaf);Text(stringResource(R.string.product_1),style=MaterialTheme.typography.titleLarge);Text(stringResource(R.string.product_2));ProductButton(stringResource(R.string.product_3),onAdd)}
}
@Composable fun ProductListItem(icon:HealthIcon,title:String,detail:String,onClick:(()->Unit)?=null) {
 val c=LocalProductColors.current
 Row(Modifier.fillMaxWidth().padding(vertical=ProductSpace.small),horizontalArrangement=Arrangement.spacedBy(ProductSpace.medium),verticalAlignment=Alignment.CenterVertically){
 ProductIcon(icon)
 Column(Modifier.weight(1f)){Text(title,style=MaterialTheme.typography.titleSmall);Text(detail,style=MaterialTheme.typography.bodySmall,color=c.muted)}
 if(onClick!=null)ProductIconButton(HealthIcon.Plus,stringResource(R.string.product_4),onClick)
 }
}
@Composable fun ProductSkeleton() {
    val c=LocalProductColors.current
    var visible by remember {mutableStateOf(false)}
    LaunchedEffect(Unit){visible=true}
    val phase by animateFloatAsState(if(visible)2f else -1f,tween(ProductMotion.duration),label="finite-loading-sheen")
    val loading=stringResource(R.string.health_loading)
    Canvas(Modifier.fillMaxWidth().height(ProductSpace.ring).semantics {contentDescription=loading}) {
        val brush=Brush.linearGradient(listOf(c.elevated,c.surface,c.elevated),
            start=androidx.compose.ui.geometry.Offset(size.width*phase,0f),
            end=androidx.compose.ui.geometry.Offset(size.width*(phase+1),size.height))
        drawRoundRect(brush,cornerRadius=androidx.compose.ui.geometry.CornerRadius(ProductSpace.large.toPx()))
    }
}
