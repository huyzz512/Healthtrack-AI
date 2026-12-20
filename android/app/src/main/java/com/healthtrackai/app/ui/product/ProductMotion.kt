package com.healthtrackai.app.ui.product

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.res.stringResource
import com.healthtrackai.app.R
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

/** Decorative UI only. Compose also applies the platform's non-zero duration scale. */
val LocalProductReducedMotion=staticCompositionLocalOf { false }

@Composable fun reducedProductMotion():Boolean=LocalProductReducedMotion.current

@Composable
internal fun rememberProductReducedMotion(): Boolean {
    val resolver=LocalContext.current.contentResolver
    fun disabled()=Settings.Global.getFloat(resolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)==0f
    var reduced by remember(resolver){mutableStateOf(disabled())}
    DisposableEffect(resolver){
        val observer=object:ContentObserver(Handler(Looper.getMainLooper())){
            override fun onChange(selfChange:Boolean){reduced=disabled()}
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),false,observer)
        onDispose {resolver.unregisterContentObserver(observer)}
    }
    return reduced
}

fun Modifier.pressFeedback(source:MutableInteractionSource):Modifier=composed {
    val pressed by source.collectIsPressedAsState()
    val reduced=reducedProductMotion()
    val scale by animateFloatAsState(if(pressed&&!reduced).97f else 1f,
        spring(dampingRatio=.82f,stiffness=Spring.StiffnessMedium),label="tactile-scale")
    graphicsLayer {scaleX=scale;scaleY=scale}
}

@Composable
fun ProductEntrance(key:Any,content:@Composable ()->Unit){
    val reduced=reducedProductMotion()
    var visible by remember(key){mutableStateOf(false)}
    LaunchedEffect(key){visible=true}
    AnimatedVisibility(visible,enter=fadeIn(tween(if(reduced)0 else 240))+
        slideInVertically(tween(if(reduced)0 else 240, easing=LinearOutSlowInEasing)){it/12},
        exit=fadeOut(tween(if(reduced)0 else 160))){content()}
}

/** One finite pulse per response; no perpetual work that keeps test clocks busy. */
@Composable
fun ProductTypingIndicator(){
    val reduced=reducedProductMotion()
    var entered by remember {mutableStateOf(false)}
    LaunchedEffect(Unit){entered=true}
    val pulse by animateFloatAsState(if(entered)1f else .35f,tween(if(reduced)0 else 280),label="typing-pulse")
    val c=LocalProductColors.current
    Row(horizontalArrangement=Arrangement.spacedBy(ProductSpace.small)){
        Canvas(Modifier.size(ProductSpace.icon)){
            repeat(3){i->drawCircle(c.primary.copy(alpha=pulse),size.width/12,
                androidx.compose.ui.geometry.Offset(size.width*(i+1)/4,size.height/2))}
        }
        Text(stringResource(R.string.product_90),style=MaterialTheme.typography.bodySmall,color=c.muted)
    }
}
