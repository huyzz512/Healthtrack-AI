package com.healthtrackai.app.ui.product

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.healthtrackai.app.R
import com.healthtrackai.app.core.presentation.formatHealthNumber
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable fun HomeContent(s:ProductState,event:(ProductEvent)->Unit) {
 val c=LocalProductColors.current
 val greeting=when(LocalTime.now().hour){in 5..11->stringResource(R.string.product_5);in 12..17->stringResource(R.string.product_6);else->stringResource(R.string.product_7)}
 Text(greeting+", "+ProductMock.name,style=MaterialTheme.typography.bodyLarge,color=c.muted)
 Text(stringResource(R.string.product_8),style=MaterialTheme.typography.headlineSmall)
 Text(s.selectedDate.format(DateTimeFormatter.ofPattern("EEEE, dd MMMM",Locale.forLanguageTag("vi"))),style=MaterialTheme.typography.bodySmall,color=c.muted)
 val weekScroll=rememberScrollState()
 LaunchedEffect(weekScroll.maxValue){weekScroll.scrollTo(weekScroll.maxValue)}
 Row(Modifier.fillMaxWidth().horizontalScroll(weekScroll),horizontalArrangement=Arrangement.spacedBy(ProductSpace.small)){
 (6 downTo 0).forEach {offset->val date=LocalDate.now().minusDays(offset.toLong())
 ProductChip(date.format(DateTimeFormatter.ofPattern("EEE dd",Locale.forLanguageTag("vi"))),date==s.selectedDate){event(ProductEvent.Date(date))}
 }
 }
 if(s.status==ProductStatus.EMPTY || s.selectedDate!=LocalDate.now()){ProductEmptyState{event(ProductEvent.Add)};return}
 ProductCard(tonal=true) {
 Text(stringResource(R.string.product_9),style=MaterialTheme.typography.titleLarge)
 if(LocalDensity.current.fontScale>=1.5f){
 ProgressRing(ProductMock.score/100f,stringResource(R.string.product_10))
 HeroCopy()
 }else Row(horizontalArrangement=Arrangement.spacedBy(ProductSpace.large),verticalAlignment=Alignment.CenterVertically){
 ProgressRing(ProductMock.score/100f,stringResource(R.string.product_10));Column(Modifier.weight(1f)){HeroCopy()}
 }
 Text(stringResource(R.string.product_11),style=MaterialTheme.typography.bodySmall,color=c.muted)
 }
 val columns=if(LocalDensity.current.fontScale>=1.5f)1 else 2
 s.metrics.chunked(columns).forEach {row->
 Row(horizontalArrangement=Arrangement.spacedBy(ProductSpace.medium)){
 row.forEach {metric->MetricCard(metric,s.metrics.indexOf(metric),Modifier.weight(1f)){if(metric.id=="mood")event(ProductEvent.Add) else {event(ProductEvent.Metric(s.metrics.indexOf(metric)));event(ProductEvent.Tab(ProductTab.ANALYTICS))}}}
 }
 }
 ProductCard(tonal=true){
 Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ProductSpace.small)){ProductIcon(HealthIcon.Leaf);Text(stringResource(R.string.product_12),style=MaterialTheme.typography.titleLarge)}
 Text(stringResource(R.string.product_13))
 OutlinedTextField(s.draft,{event(ProductEvent.Draft(it))},Modifier.fillMaxWidth(),label={Text(stringResource(R.string.product_14))},shape=ProductShape.card,trailingIcon={ProductIconButton(HealthIcon.Send,stringResource(R.string.product_92)){event(ProductEvent.Chat)}})
 ProductMock.questions.take(2).forEach {question->ProductChip(question){event(ProductEvent.Draft(question));event(ProductEvent.Chat)}}
 }
 Text(stringResource(R.string.product_15),style=MaterialTheme.typography.titleLarge)
 Habits(s,event)
}
@Composable private fun HeroCopy(){
 Text(stringResource(R.string.product_16),style=MaterialTheme.typography.titleMedium,color=LocalProductColors.current.text)
 Text(stringResource(R.string.product_17),style=MaterialTheme.typography.bodyMedium,color=LocalProductColors.current.muted)
}
@Composable fun MetricCard(metric:DemoMetric,index:Int,modifier:Modifier,onClick:()->Unit) {
 val c=LocalProductColors.current;val color=c.semantic[index]
 val interaction=remember {MutableInteractionSource()}
 ProductCard(modifier.pressFeedback(interaction).clickable(interactionSource=interaction,indication=LocalIndication.current,onClickLabel=stringResource(R.string.product_18),onClick=onClick)) {
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){ProductIcon(metric.icon,color=color);ProductIcon(HealthIcon.Chart,color=c.muted)}
 Text(metric.title,style=MaterialTheme.typography.bodySmall,color=c.muted)
 var revealed by remember(metric.id) {mutableStateOf(false)}
 LaunchedEffect(metric.id){revealed=true}
 val value by androidx.compose.animation.core.animateFloatAsState(if(revealed)(metric.value?:0.0).toFloat()else 0f, androidx.compose.animation.core.tween(ProductMotion.duration),label="metric")
 Text(if(metric.value!=null)formatHealthNumber(value.toDouble()) else metric.unit,style=MaterialTheme.typography.headlineSmall,color=color)
 if(metric.value!=null)Text(metric.unit,style=MaterialTheme.typography.bodySmall,color=c.muted)
 if(metric.value!=null && metric.target!=null){
 val progress by animateFloatAsState((metric.value/metric.target).toFloat().coerceIn(0f,1f),tween(ProductMotion.duration,easing=ProductMotion.easing),label="metric-goal")
 LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth(),color=color,trackColor=color.copy(alpha=.12f))
 Text(stringResource(R.string.motion_metric_goal,formatHealthNumber(metric.target),metric.unit),style=MaterialTheme.typography.bodySmall,color=c.muted)
 }
 if(metric.trend.isNotEmpty())TrendChart(metric.trend,metric.title,Modifier,bars=index==0 || index==3,color=color)
 else Text(stringResource(R.string.product_19),style=MaterialTheme.typography.bodySmall)
 }
}
@Composable fun Habits(s:ProductState,event:(ProductEvent)->Unit){
 ProductCard {
 ProductMock.habits.forEachIndexed {index,title->
 Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(ProductSpace.small)){
 Checkbox(index in s.checked,{event(ProductEvent.Check(index))},modifier=Modifier.semantics {contentDescription=title});Text(title,Modifier.weight(1f))
 }
 }
}
}
@Composable fun TodayContent(s:ProductState,event:(ProductEvent)->Unit){
 Text(stringResource(R.string.product_20),style=MaterialTheme.typography.headlineSmall)
 Text(stringResource(R.string.product_21),color=LocalProductColors.current.muted)
 if(s.status==ProductStatus.EMPTY){ProductEmptyState{event(ProductEvent.Add)};return}
 Text(stringResource(R.string.product_22),style=MaterialTheme.typography.titleLarge);Habits(s,event)
 Text(stringResource(R.string.product_23),style=MaterialTheme.typography.titleLarge)
 s.events.sortedBy {it.time}.forEach {item->
 ProductEntrance(item.id) { ProductCard {
 Text(item.time,style=MaterialTheme.typography.labelMedium,color=LocalProductColors.current.primary)
 ProductListItem(item.icon,item.title,item.detail)
 if(item.id=="5") {
 val checked=100 in s.checked
 Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked,{event(ProductEvent.Check(100))});Text(if(checked)stringResource(R.string.product_24) else stringResource(R.string.product_25),Modifier.weight(1f))}
 }
 }
 }
 }
}
@Composable fun AnalyticsContent(s:ProductState,event:(ProductEvent)->Unit){
 Text(stringResource(R.string.product_26),style=MaterialTheme.typography.headlineSmall)
 Text(stringResource(R.string.product_27),color=LocalProductColors.current.muted)
 SegmentedControl(listOf(stringResource(R.string.product_28),stringResource(R.string.product_29),stringResource(R.string.product_30)),s.period){event(ProductEvent.Period(it))}
 if(s.status==ProductStatus.EMPTY){ProductEmptyState{event(ProductEvent.Add)};return}
 Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(ProductSpace.small)){s.metrics.filter {it.trend.isNotEmpty()}.forEachIndexed {i,m->ProductChip(m.title,i==s.metric){event(ProductEvent.Metric(i))}}}
 val index=s.metric.coerceIn(0,4);val metric=s.metrics[index]
 ProductCard {
 Text(metric.title,style=MaterialTheme.typography.titleLarge)
 Text(metric.value?.let(::formatHealthNumber).orEmpty()+" "+metric.unit,style=MaterialTheme.typography.headlineSmall)
 val series=ProductMock.trend(index,s.period)
 TrendChart(series,stringResource(R.string.product_31),bars=index==0,color=LocalProductColors.current.semantic[index])
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
 val labels=when(s.period){0->listOf(stringResource(R.string.product_32),stringResource(R.string.product_33),stringResource(R.string.product_34));1->listOf(stringResource(R.string.product_35),stringResource(R.string.product_36),stringResource(R.string.product_37));else->listOf(stringResource(R.string.product_38),stringResource(R.string.product_39),stringResource(R.string.product_40))}
 labels.forEach {Text(it,style=MaterialTheme.typography.bodySmall)}
 }
 Text(stringResource(R.string.product_41),style=MaterialTheme.typography.bodySmall,color=LocalProductColors.current.muted)
 }
 ProductCard(tonal=true){
 ProductIcon(HealthIcon.Leaf)
 Text(stringResource(R.string.product_42),style=MaterialTheme.typography.titleLarge)
 Text(when(s.period){0->stringResource(R.string.product_43,ProductMock.comparisonPercent[s.period]);1->stringResource(R.string.product_44,ProductMock.comparisonPercent[s.period]);else->stringResource(R.string.product_45,ProductMock.comparisonPercent[s.period])})
 Text(stringResource(R.string.product_46),style=MaterialTheme.typography.bodySmall)
 }
}
@Composable fun ProfileContent(s:ProductState,dark:Boolean,onDark:()->Unit,event:(ProductEvent)->Unit,onConnected:()->Unit){
 Text(stringResource(R.string.product_47),style=MaterialTheme.typography.headlineSmall)
 ProductCard {
 ProductIcon(HealthIcon.Person)
 Text(ProductMock.name,style=MaterialTheme.typography.titleLarge)
 Text(stringResource(R.string.product_48),color=LocalProductColors.current.muted)
 listOf(stringResource(R.string.product_49,formatHealthNumber(ProductMock.heightCm)),stringResource(R.string.product_50, formatHealthNumber(s.weight)),stringResource(R.string.product_51, formatHealthNumber(s.weight / (ProductMock.heightCm / 100 * ProductMock.heightCm / 100)))).forEach {Text(it,style=MaterialTheme.typography.titleMedium)}
 Text(stringResource(R.string.product_52),style=MaterialTheme.typography.bodySmall,color=LocalProductColors.current.muted)
 }
 Text(stringResource(R.string.product_53),style=MaterialTheme.typography.titleLarge);Habits(s,event)
 val darkLabel=stringResource(R.string.product_57)
 ProductCard {
 ProductListItem(HealthIcon.Shield,stringResource(R.string.product_54),if(s.consent)stringResource(R.string.product_55) else stringResource(R.string.product_56)){event(ProductEvent.ConsentPage)}
 Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(stringResource(R.string.product_57));Text(stringResource(R.string.product_58),style=MaterialTheme.typography.bodySmall)};Switch(dark,{onDark()},modifier=Modifier.semantics {contentDescription=darkLabel})}
 }
 ProductCard {
 Text(stringResource(R.string.product_59),style=MaterialTheme.typography.titleMedium)
 Text(stringResource(R.string.product_60),style=MaterialTheme.typography.bodySmall)
 SegmentedControl(listOf(stringResource(R.string.product_61),stringResource(R.string.product_62),stringResource(R.string.product_63),stringResource(R.string.product_64),stringResource(R.string.product_65)),s.status.ordinal){event(ProductEvent.Status(ProductStatus.entries[it]))}
 ProductButton(stringResource(R.string.product_66),{event(ProductEvent.Replay)})
 Text(stringResource(R.string.product_67),style=MaterialTheme.typography.bodySmall)
 ProductButton(stringResource(R.string.product_68),onConnected)
 }
}
@Composable fun WelcomeContent(s:ProductState,event:(ProductEvent)->Unit){
 val titles=listOf(stringResource(R.string.product_69),stringResource(R.string.product_70),stringResource(R.string.product_71))
 val descriptions=listOf(stringResource(R.string.product_72),stringResource(R.string.product_73),stringResource(R.string.product_74))
 val reduced=reducedProductMotion()
 AnimatedContent(targetState=s.onboarding,transitionSpec={
 (fadeIn(tween(if(reduced)0 else 240))+slideInHorizontally(tween(if(reduced)0 else 240)){if(reduced)0 else it/14}) togetherWith fadeOut(tween(if(reduced)0 else 160))
 },label="welcome-step"){step->
 ProductCard(tonal=true){
 ProductIcon(listOf(HealthIcon.Leaf,HealthIcon.Chart,HealthIcon.Shield)[step])
 Text(stringResource(R.string.product_75),style=MaterialTheme.typography.titleLarge)
 Text(titles[step],style=MaterialTheme.typography.headlineSmall,color=LocalProductColors.current.text)
 Text(descriptions[step],color=LocalProductColors.current.muted)
 Text("${step+1} / 3",style=MaterialTheme.typography.labelMedium)
 val progress by animateFloatAsState((step+1)/3f,tween(ProductMotion.duration),label="onboarding-progress")
 LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth())
 ProductButton(if(step<2)stringResource(R.string.product_76) else stringResource(R.string.product_77),{event(if(s.onboarding<2)ProductEvent.Next else ProductEvent.Finish)},Modifier.fillMaxWidth())
 Text(stringResource(R.string.product_78),style=MaterialTheme.typography.bodySmall,color=LocalProductColors.current.muted)
 }
 }
}
@Composable fun ConsentContent(s:ProductState,event:(ProductEvent)->Unit){
 ProductCard {
 ProductIcon(HealthIcon.Shield)
 Text(stringResource(R.string.product_79),style=MaterialTheme.typography.headlineSmall)
 Text(stringResource(R.string.product_80),style=MaterialTheme.typography.titleMedium)
 Text(stringResource(R.string.product_81))
 Text(stringResource(R.string.product_82))
 ProductButton(stringResource(R.string.product_83),{event(ProductEvent.Consent(true))},Modifier.fillMaxWidth())
 OutlinedButton({event(ProductEvent.Consent(false))},Modifier.fillMaxWidth().heightIn(min=ProductSpace.touch)){Text(stringResource(R.string.product_84))}
 if(s.consent)TextButton({event(ProductEvent.Consent(false))}){Text(stringResource(R.string.product_85))}
 }
}
@Composable fun ChatContent(s:ProductState,event:(ProductEvent)->Unit){
 val c=LocalProductColors.current
 Text(stringResource(R.string.product_86),style=MaterialTheme.typography.headlineSmall)
 Text(stringResource(R.string.product_87),style=MaterialTheme.typography.bodySmall,color=c.muted)
 if(s.status==ProductStatus.EMPTY){ProductEmptyState{event(ProductEvent.Add)};return}
 if(!s.consent){ProductCard {Text(stringResource(R.string.product_88));ProductButton(stringResource(R.string.product_89),{event(ProductEvent.ConsentPage)})};return}
 SegmentedControl(ProductMock.questions,-1){event(ProductEvent.Send(ProductMock.questions[it]))}
 s.messages.forEach {message->
 ProductEntrance(message.id){
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(ProductSpace.small),verticalAlignment=Alignment.Top){
 if(message.fromUser)Spacer(Modifier.width(ProductSpace.medium))
 else Surface(shape=ProductShape.pill,color=c.elevated){ProductIcon(HealthIcon.Leaf,Modifier.padding(ProductSpace.small))}
 Surface(shape=ProductShape.card,color=if(message.fromUser)c.primary else c.surface,
 contentColor=if(message.fromUser)c.onPrimary else c.text,border=if(message.fromUser)null else BorderStroke(1.dp,c.border),modifier=Modifier.weight(1f)){
 Text(message.text,Modifier.padding(ProductSpace.medium),style=MaterialTheme.typography.bodyLarge)
 }
 if(!message.fromUser)Spacer(Modifier.width(ProductSpace.medium))
 }
 }
 }
 if(s.typing)ProductTypingIndicator()
}
@Composable fun ProductChatComposer(s:ProductState,event:(ProductEvent)->Unit){
 val c=LocalProductColors.current
 Surface(color=c.surface,shadowElevation=ProductSpace.tiny,border=BorderStroke(1.dp,c.border)){
 Row(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(ProductSpace.medium),horizontalArrangement=Arrangement.spacedBy(ProductSpace.small),verticalAlignment=Alignment.CenterVertically){
 OutlinedTextField(s.draft,{event(ProductEvent.Draft(it))},Modifier.weight(1f),label={Text(stringResource(R.string.motion_chat_input))},maxLines=if(LocalDensity.current.fontScale>=1.5f)2 else 4,shape=ProductShape.card)
 val interaction=remember {MutableInteractionSource()}
 FilledIconButton({event(ProductEvent.Send(s.draft))},Modifier.size(ProductSpace.touch).pressFeedback(interaction),enabled=s.draft.isNotBlank()&&!s.typing,interactionSource=interaction){
 ProductIcon(HealthIcon.Send,label=stringResource(R.string.product_92),color=if(s.draft.isNotBlank()&&!s.typing)c.onPrimary else c.muted)
 }
 }
 }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AddRecordSheet(onDismiss:()->Unit,onSave:(String,Double?,String)->Unit){
 var kind by remember {mutableIntStateOf(0)};var amount by remember {mutableStateOf("")};var mood by remember {mutableIntStateOf(0)}
 val kinds=listOf(stringResource(R.string.product_93),stringResource(R.string.product_94),stringResource(R.string.product_95),stringResource(R.string.product_96),stringResource(R.string.product_97))
 val keys=listOf("steps","mood","sleep","water","weight")
 val moods=listOf(stringResource(R.string.product_98),stringResource(R.string.product_99),stringResource(R.string.product_100),stringResource(R.string.product_101),stringResource(R.string.product_102))
 ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=LocalProductColors.current.surface,shape=ProductShape.card){
 Column(Modifier.fillMaxWidth().verticalScrollCompat().imePadding().navigationBarsPadding().padding(ProductSpace.large),verticalArrangement=Arrangement.spacedBy(ProductSpace.medium)){
 Text(stringResource(R.string.product_3),style=MaterialTheme.typography.titleLarge)
 Text(stringResource(R.string.product_103),style=MaterialTheme.typography.bodySmall)
 SegmentedControl(kinds,kind){kind=it;amount=""}
 ProductIcon(listOf(HealthIcon.Activity,HealthIcon.Smile,HealthIcon.Moon,HealthIcon.Drop,HealthIcon.Person)[kind])
 if(kind==1)SegmentedControl(moods,mood){mood=it}
 else{
 val labels=listOf(stringResource(R.string.product_104),"",stringResource(R.string.product_105),stringResource(R.string.product_106),stringResource(R.string.product_107))
 OutlinedTextField(amount,{amount=it},Modifier.fillMaxWidth(),label={Text(labels[kind])},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,shape=ProductShape.chip)
 if(kind==3)SegmentedControl(listOf("+250 ml","+500 ml"),-1){onSave("water",if(it==0)250.0 else 500.0,kinds[kind])}
 }
 val parsed=amount.replace(',','.').toDoubleOrNull()
 val valid=validDemoRecord(keys[kind],parsed,if(kind==1)moods[mood]else kinds[kind])
 if(amount.isNotBlank()&&!valid)Text(stringResource(R.string.product_108),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
 ProductButton(stringResource(R.string.product_109),{onSave(keys[kind],parsed,if(kind==1)moods[mood]else kinds[kind])},Modifier.fillMaxWidth(),valid)
 Text(stringResource(R.string.product_110),style=MaterialTheme.typography.bodySmall)
 }
 }
}
@Composable private fun Modifier.verticalScrollCompat()=this.then(Modifier.verticalScroll(rememberScrollState()))
