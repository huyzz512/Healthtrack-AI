package com.healthtrackai.app.ui.product

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.healthtrackai.app.R


@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ProductExperience(systemDark:Boolean,onConnected:()->Unit,onDarkChange:(Boolean)->Unit) {
 val vm:ProductViewModel=viewModel()
 val state by vm.state.collectAsStateWithLifecycle()
 var dark by rememberSaveable {mutableStateOf<Boolean?>(null)}
 val haptic=LocalHapticFeedback.current
 val event:(ProductEvent)->Unit={if(it !is ProductEvent.Draft)haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove);vm.event(it)}
 val snack=remember {SnackbarHostState()}
 val savedMessage=stringResource(R.string.product_111)
 LaunchedEffect(state.events.size){if(state.events.size>ProductMock.timeline.size)snack.showSnackbar(savedMessage)}
 BackHandler(state.chat || state.consentScreen){event(ProductEvent.Back)}
 ProductTheme(dark?:systemDark){
 val reduced=reducedProductMotion()
 Scaffold(
 containerColor=LocalProductColors.current.background,
 snackbarHost={SnackbarHost(snack)},
 topBar={
 TopAppBar(expandedHeight=if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.5f)ProductSpace.appBarExpanded else ProductSpace.appBar,title={Text(stringResource(R.string.product_75),style=if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.5f)MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)},
 navigationIcon={if(state.chat||state.consentScreen)ProductIconButton(HealthIcon.Back,stringResource(R.string.product_112)){event(ProductEvent.Back)}},
 actions={if(androidx.compose.ui.platform.LocalDensity.current.fontScale<1.5f)Text(stringResource(R.string.product_113),style=MaterialTheme.typography.labelSmall,color=LocalProductColors.current.muted);ProductIconButton(HealthIcon.Refresh,stringResource(R.string.product_114)){event(ProductEvent.Refresh)}})
 },
 bottomBar={if(state.chat&&state.consent&&!state.consentScreen)ProductChatComposer(state,event)
 else if(state.welcomed&&!state.consentScreen&&!state.chat)ProductBottomBar(state.tab,{event(ProductEvent.Tab(it))},{event(ProductEvent.Add)})}
 ){padding->
 PullToRefreshBox(isRefreshing=state.status==ProductStatus.LOADING,onRefresh={event(ProductEvent.Refresh)},modifier=Modifier.fillMaxSize().padding(padding)){
 AnimatedContent(targetState=Triple(state.tab,state.chat,state.consentScreen),transitionSpec={(fadeIn(tween(if(reduced)0 else 240))+slideInVertically(tween(if(reduced)0 else 240,easing=LinearOutSlowInEasing)){if(reduced)0 else it/30}) togetherWith fadeOut(tween(if(reduced)0 else 160))},label="product-page"){page->
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=ProductSpace.medium,end=ProductSpace.medium,top=ProductSpace.medium,bottom=ProductSpace.ring),verticalArrangement=Arrangement.spacedBy(ProductSpace.medium)){
 item{
 if(state.status in listOf(ProductStatus.OFFLINE,ProductStatus.ERROR)){
 Surface(shape=ProductShape.chip,color=LocalProductColors.current.elevated){
 Column(Modifier.padding(ProductSpace.medium),verticalArrangement=Arrangement.spacedBy(ProductSpace.small)){
 Text(if(state.status==ProductStatus.OFFLINE)stringResource(R.string.product_115) else stringResource(R.string.product_116),style=MaterialTheme.typography.titleSmall)
 Text(stringResource(R.string.product_117),style=MaterialTheme.typography.bodySmall)
 TextButton({event(ProductEvent.Refresh)},Modifier.heightIn(min=ProductSpace.touch)){Text(stringResource(R.string.product_65))}
 }
 }
 }
 if(state.welcomed)Text(stringResource(R.string.product_118)+" "+state.updatedAt,style=MaterialTheme.typography.bodySmall,color=LocalProductColors.current.muted)
 }
 if(state.status==ProductStatus.LOADING){
 items(3){ProductSkeleton()}
 }else item {
 Column(verticalArrangement=Arrangement.spacedBy(ProductSpace.medium)){
 when{
 !state.welcomed->WelcomeContent(state,event)
 page.third->ConsentContent(state,event)
 page.second->ChatContent(state,event)
 else->when(page.first){
 ProductTab.HOME->HomeContent(state,event)
 ProductTab.TODAY->TodayContent(state,event)
 ProductTab.ANALYTICS->AnalyticsContent(state,event)
 ProductTab.PROFILE->ProfileContent(state,dark?:systemDark,{val next=!(dark?:systemDark);dark=next;onDarkChange(next)},event,onConnected)
 }
 }
 }
 }
 }
 }
 }
 }
 if(state.sheet)AddRecordSheet({event(ProductEvent.Dismiss)}){kind,value,detail->event(ProductEvent.Save(kind,value,detail))}
 }
}
@Composable fun ProductBottomBar(selected:ProductTab,onSelect:(ProductTab)->Unit,onAdd:()->Unit){
 val labels=listOf(stringResource(R.string.product_119),stringResource(R.string.product_20),stringResource(R.string.product_120),stringResource(R.string.product_47))
 val icons=listOf(HealthIcon.Home,HealthIcon.Today,HealthIcon.Chart,HealthIcon.Person)
 val large=androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.5f
 NavigationBar(containerColor=LocalProductColors.current.surface){
 val c=LocalProductColors.current
 ProductTab.entries.forEachIndexed {i,tab->
 val interaction=remember {MutableInteractionSource()}
 if(i==2){val addInteraction=remember {MutableInteractionSource()};FloatingActionButton(onAdd,modifier=Modifier.size(ProductSpace.touch).pressFeedback(addInteraction),interactionSource=addInteraction,containerColor=c.primary,contentColor=c.onPrimary){ProductIcon(HealthIcon.Plus,label=stringResource(R.string.product_3),color=c.onPrimary)}}
 NavigationBarItem(selected==tab,{onSelect(tab)},modifier=Modifier.pressFeedback(interaction),interactionSource=interaction,icon={ProductIcon(icons[i],label=labels[i],color=if(selected==tab)c.primary else c.muted)},
 label=if(large)null else{{Text(labels[i],style=MaterialTheme.typography.labelSmall)}},alwaysShowLabel=true,
 colors=NavigationBarItemDefaults.colors(selectedTextColor=c.primary,unselectedTextColor=c.muted,indicatorColor=c.elevated))
 }
 }
}
